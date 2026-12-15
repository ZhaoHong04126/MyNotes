package com.example.mynotes.engine.ocr

import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/**
 * Supported offline handwriting recognition language models for ML Kit Digital Ink.
 *
 * - [ZH_HANT] (`ZH_HANI_TW`) supports mixed Traditional Chinese + English letters and digits.
 * - [EN_US] (`EN_US`) specializes in pure English print and cursive text.
 */
enum class TextRecognitionLanguage(
    val modelIdentifier: DigitalInkRecognitionModelIdentifier,
    val displayName: String,
) {
    ZH_HANT(DigitalInkRecognitionModelIdentifier.ZH_HANI_TW, "繁體中文 / 英文"),
    EN_US(DigitalInkRecognitionModelIdentifier.EN_US, "英文 (EN-US)"),
}

data class TextRecognitionResult(
    val text: String,
    val candidates: List<String>,
    val language: TextRecognitionLanguage,
    val downloadedModelNow: Boolean = false,
)

/**
 * Abstraction for offline vector handwritten text recognition from Jetpack Ink strokes.
 */
interface HandwrittenTextRecognizer {
    suspend fun recognize(
        strokes: List<Stroke>,
        language: TextRecognitionLanguage = TextRecognitionLanguage.ZH_HANT,
    ): TextRecognitionResult

    fun close()
}

/**
 * Offline vector handwriting recognizer powered by Google ML Kit Digital Ink Recognition.
 *
 * Directly consumes `(x, y, t)` coordinates from `androidx.ink.strokes.Stroke` without image
 * rasterization. Downloads the selected language model once via [RemoteModelManager] if not yet
 * cached on device, after which all recognition runs 100% offline.
 */
class DigitalInkTextRecognizer(
    private val remoteModelManager: RemoteModelManager = RemoteModelManager.getInstance(),
) : HandwrittenTextRecognizer {

    private val recognizers = ConcurrentHashMap<TextRecognitionLanguage, DigitalInkRecognizer>()

    override suspend fun recognize(
        strokes: List<Stroke>,
        language: TextRecognitionLanguage,
    ): TextRecognitionResult = withContext(Dispatchers.Default) {
        require(strokes.isNotEmpty()) { "No strokes provided for text recognition." }

        val (resolvedLanguage, downloadedNow) = ensureModelReady(language)
        val (ink, writingArea) = convertStrokesToInk(strokes)

        val recognizer = recognizers.computeIfAbsent(resolvedLanguage) { lang ->
            val model = DigitalInkRecognitionModel.builder(lang.modelIdentifier).build()
            DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build(),
            )
        }

        val recognitionContext = RecognitionContext.builder()
            .setPreContext("")
            .setWritingArea(writingArea)
            .build()

        val result = recognizer.recognize(ink, recognitionContext).awaitTask()
        val candidates = result.candidates
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        TextRecognitionResult(
            text = candidates.firstOrNull().orEmpty(),
            candidates = candidates,
            language = resolvedLanguage,
            downloadedModelNow = downloadedNow,
        )
    }

    override fun close() {
        recognizers.values.forEach { recognizer ->
            runCatching { recognizer.close() }
        }
        recognizers.clear()
    }

    private suspend fun ensureModelReady(
        preferred: TextRecognitionLanguage,
    ): Pair<TextRecognitionLanguage, Boolean> {
        val preferredModel = DigitalInkRecognitionModel.builder(preferred.modelIdentifier).build()
        val alreadyDownloaded = remoteModelManager.isModelDownloaded(preferredModel).awaitTask()
        if (alreadyDownloaded) {
            return preferred to false
        }

        // Try downloading the preferred model once; once cached on device it works 100% offline.
        val downloadAttempt = runCatching {
            val conditions = DownloadConditions.Builder().build()
            remoteModelManager.download(preferredModel, conditions).awaitTask()
        }
        if (downloadAttempt.isSuccess) {
            return preferred to true
        }

        // Offline fallback: if the alternate supported model is already cached locally, use it.
        val alternate = if (preferred == TextRecognitionLanguage.ZH_HANT) {
            TextRecognitionLanguage.EN_US
        } else {
            TextRecognitionLanguage.ZH_HANT
        }
        val alternateModel = DigitalInkRecognitionModel.builder(alternate.modelIdentifier).build()
        val alternateReady = runCatching {
            remoteModelManager.isModelDownloaded(alternateModel).awaitTask()
        }.getOrDefault(false)

        if (alternateReady) {
            return alternate to false
        }

        throw IllegalStateException(
            "首次使用手寫轉文字需連線下載離線語系模型（${preferred.displayName}），下載完成後即可 100% 離線辨識。",
            downloadAttempt.exceptionOrNull(),
        )
    }

    companion object {
        private const val INTER_STROKE_GAP_MS = 120L

        /**
         * Converts Jetpack Ink [Stroke] list into an ML Kit [Ink] object with normalized origin
         * and strictly monotonic timestamps across strokes, plus a [WritingArea] context hint.
         */
        internal fun convertStrokesToInk(strokes: List<Stroke>): Pair<Ink, WritingArea> {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY

            val scratch = StrokeInput()
            for (stroke in strokes) {
                val inputs = stroke.inputs
                for (i in 0 until inputs.size) {
                    inputs.populate(i, scratch)
                    minX = min(minX, scratch.x)
                    minY = min(minY, scratch.y)
                    maxX = max(maxX, scratch.x)
                    maxY = max(maxY, scratch.y)
                }
            }

            val originX = if (minX.isFinite()) minX else 0f
            val originY = if (minY.isFinite()) minY else 0f
            val areaWidth = if (maxX.isFinite() && minX.isFinite()) {
                (maxX - minX).coerceAtLeast(10f)
            } else {
                200f
            }
            val areaHeight = if (maxY.isFinite() && minY.isFinite()) {
                (maxY - minY).coerceAtLeast(10f)
            } else {
                80f
            }

            val inkBuilder = Ink.builder()
            var timeCursorMs = 0L

            for (stroke in strokes) {
                val inputs = stroke.inputs
                if (inputs.size == 0) continue

                val strokeBuilder = Ink.Stroke.builder()
                var maxStrokeElapsed = 0L
                for (i in 0 until inputs.size) {
                    inputs.populate(i, scratch)
                    val elapsed = scratch.elapsedTimeMillis.coerceAtLeast(0L)
                    if (elapsed > maxStrokeElapsed) {
                        maxStrokeElapsed = elapsed
                    }
                    strokeBuilder.addPoint(
                        Ink.Point.create(
                            scratch.x - originX,
                            scratch.y - originY,
                            timeCursorMs + elapsed,
                        ),
                    )
                }
                inkBuilder.addStroke(strokeBuilder.build())
                timeCursorMs += maxStrokeElapsed + INTER_STROKE_GAP_MS
            }

            return inkBuilder.build() to WritingArea(areaWidth, areaHeight)
        }
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
