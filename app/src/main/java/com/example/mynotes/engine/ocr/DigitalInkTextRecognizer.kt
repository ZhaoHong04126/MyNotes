package com.example.mynotes.engine.ocr

import android.util.Log
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.example.mynotes.engine.ink.InkEraserEngine
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min

/**
 * Supported offline handwriting recognition language modes for ML Kit Digital Ink.
 *
 * - [AUTO] runs both Traditional Chinese (`zh-Hani-TW`) and English (`en-US`) offline models and
 *   automatically selects the best script match while exposing merged alternative candidates.
 * - [ZH_HANT] (`zh-Hani-TW`) forces Traditional Chinese recognition.
 * - [EN_US] (`en-US`) forces English print & cursive recognition.
 */
enum class TextRecognitionLanguage(
    val modelIdentifier: DigitalInkRecognitionModelIdentifier?,
    val displayName: String,
) {
    AUTO(null, "中英自動"),
    ZH_HANT(DigitalInkRecognitionModelIdentifier.ZH_HANI_TW, "繁體中文"),
    EN_US(DigitalInkRecognitionModelIdentifier.EN_US, "英文"),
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
        language: TextRecognitionLanguage = TextRecognitionLanguage.AUTO,
    ): TextRecognitionResult

    fun close()
}

/**
 * Pure-Kotlin timestamp sanitization helper for converting raw stroke point timestamps into
 * strictly monotonic millisecond offsets suitable for ML Kit Digital Ink.
 */
internal object InkTimestampSanitizer {
    const val FALLBACK_POINT_STEP_MS: Long = 12L

    /**
     * Normalizes a single stroke's raw `elapsedTimeMillis` sequence relative to its first point.
     * - If the raw timestamps span > 0ms, preserves relative timing while ensuring strictly
     *   non-decreasing monotonic progression.
     * - If all raw timestamps are identical (e.g., synthetic/clipped 0ms strokes), assigns a
     *   natural [FALLBACK_POINT_STEP_MS] step per point so ML Kit does not see a 0ms teleport.
     */
    fun normalizeStrokeTimestamps(rawElapsedMillis: List<Long>): List<Long> {
        if (rawElapsedMillis.isEmpty()) return emptyList()
        val base = rawElapsedMillis.first()
        var hasRealDuration = false
        for (i in 1 until rawElapsedMillis.size) {
            if (rawElapsedMillis[i] > base) {
                hasRealDuration = true
                break
            }
        }
        val out = ArrayList<Long>(rawElapsedMillis.size)
        if (!hasRealDuration) {
            for (i in rawElapsedMillis.indices) {
                out.add(i * FALLBACK_POINT_STEP_MS)
            }
            return out
        }
        var last = 0L
        for (i in rawElapsedMillis.indices) {
            val relative = (rawElapsedMillis[i] - base).coerceAtLeast(0L)
            val monotonic = if (i == 0) 0L else relative.coerceAtLeast(last + 1L)
            out.add(monotonic)
            last = monotonic
        }
        return out
    }
}

/**
 * Pure-Kotlin language arbitrage between `zh-Hani-TW` and `en-US` ML Kit recognition candidates
 * for [TextRecognitionLanguage.AUTO] mode.
 */
internal object TextRecognitionLanguageSelector {

    data class Selection(
        val text: String,
        val candidates: List<String>,
        val chosenLanguage: TextRecognitionLanguage,
    )

    fun containsCjkScript(text: String): Boolean {
        for (ch in text) {
            val block = Character.UnicodeBlock.of(ch)
            if (
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B ||
                block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
                block == Character.UnicodeBlock.BOPOMOFO ||
                block == Character.UnicodeBlock.BOPOMOFO_EXTENDED
            ) {
                return true
            }
        }
        return false
    }

    fun containsAsciiLetter(text: String): Boolean = text.any { it in 'A'..'Z' || it in 'a'..'z' }

    fun isCleanEnglishWordOrPhrase(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return false
        var letterCount = 0
        var longestWord = 0
        var currentWord = 0
        var allowedCount = 0
        for (ch in trimmed) {
            val isLetter = ch in 'A'..'Z' || ch in 'a'..'z'
            if (isLetter) {
                letterCount++
                currentWord++
                if (currentWord > longestWord) longestWord = currentWord
                allowedCount++
            } else {
                currentWord = 0
                if (ch.isDigit() || ch == ' ' || ch == '\'' || ch == '-' || ch == '.' || ch == ',' || ch == '?' || ch == '!') {
                    allowedCount++
                }
            }
        }
        return letterCount >= 2 &&
            longestWord >= 2 &&
            allowedCount * 100 / trimmed.length >= 90
    }

    fun chooseBest(
        zhCandidates: List<String>,
        enCandidates: List<String>,
    ): Selection {
        val zhClean = zhCandidates.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val enClean = enCandidates.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        val zhTop = zhClean.firstOrNull().orEmpty()
        val enTop = enClean.firstOrNull().orEmpty()

        if (zhTop.isEmpty() && enTop.isEmpty()) {
            return Selection("", emptyList(), TextRecognitionLanguage.ZH_HANT)
        }
        if (enTop.isEmpty()) {
            return Selection(zhTop, zhClean, TextRecognitionLanguage.ZH_HANT)
        }
        if (zhTop.isEmpty()) {
            return Selection(enTop, enClean, TextRecognitionLanguage.EN_US)
        }

        val zhHasCjk = containsCjkScript(zhTop)
        val zhHasLatin = containsAsciiLetter(zhTop)

        val preferEnglish = when {
            // ZH_HANI_TW itself produced zero Chinese characters (e.g., "ey" for "Henry"):
            // the input is Latin/digits/symbols, where EN_US is far more accurate.
            !zhHasCjk -> true

            // ZH_HANI_TW produced garbled mixed Latin+CJK (e.g., "Hen了" for "Henry"),
            // whereas EN_US decoded a clean pure-letter English word (>= 3 letters).
            zhHasCjk && zhHasLatin &&
                isCleanEnglishWordOrPhrase(enTop) &&
                enTop.all { it in 'A'..'Z' || it in 'a'..'z' || it == ' ' || it == '\'' || it == '-' } &&
                enTop.count { it in 'A'..'Z' || it in 'a'..'z' } >= 3 -> true

            else -> false
        }

        return if (preferEnglish) {
            val merged = (enClean.take(4) + zhClean.take(3)).distinct()
            Selection(
                text = enTop,
                candidates = merged,
                chosenLanguage = TextRecognitionLanguage.EN_US,
            )
        } else {
            val merged = (zhClean.take(4) + enClean.take(3)).distinct()
            Selection(
                text = zhTop,
                candidates = merged,
                chosenLanguage = TextRecognitionLanguage.ZH_HANT,
            )
        }
    }
}

/**
 * Offline vector handwriting recognizer powered by Google ML Kit Digital Ink Recognition.
 *
 * Directly consumes `(x, y, t)` coordinates from `androidx.ink.strokes.Stroke` without image
 * rasterization. Downloads the required offline language model(s) once via [RemoteModelManager],
 * after which all recognition runs 100% offline.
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

        // Exclude translucent highlighter overlays when pen ink strokes are also selected
        val nonHighlighterStrokes = strokes.filterNot { InkEraserEngine.isHighlighterStroke(it) }
        val effectiveStrokes = nonHighlighterStrokes.ifEmpty { strokes }
        val ink = convertStrokesToInk(effectiveStrokes)

        if (language == TextRecognitionLanguage.AUTO) {
            return@withContext recognizeAuto(ink, effectiveStrokes.size)
        }

        val [resolvedLanguage, downloadedNow] = ensureSingleModelReady(language)
        val candidates = runModelRecognition(resolvedLanguage, ink)
        Log.d(
            TAG,
            "recognize($resolvedLanguage) strokes=${effectiveStrokes.size} -> top='${candidates.firstOrNull()}' all=$candidates",
        )
        TextRecognitionResult(
            text = candidates.firstOrNull().orEmpty(),
            candidates = candidates,
            language = resolvedLanguage,
            downloadedModelNow = downloadedNow,
        )
    }

    private suspend fun recognizeAuto(
        ink: Ink,
        strokeCount: Int,
    ): TextRecognitionResult = coroutineScope {
        val zhReadyDeferred = async { tryEnsureModelReady(TextRecognitionLanguage.ZH_HANT) }
        val enReadyDeferred = async { tryEnsureModelReady(TextRecognitionLanguage.EN_US) }

        val zhReady = zhReadyDeferred.await()
        val enReady = enReadyDeferred.await()

        if (!zhReady.available && !enReady.available) {
            throw IllegalStateException(
                "首次使用手寫轉文字需連線下載離線語系模型（繁體中文 / 英文），下載完成後即可 100% 離線辨識。",
                zhReady.error ?: enReady.error,
            )
        }

        val zhCandidatesDeferred = if (zhReady.available) {
            async { runModelRecognition(TextRecognitionLanguage.ZH_HANT, ink) }
        } else {
            null
        }
        val enCandidatesDeferred = if (enReady.available) {
            async { runModelRecognition(TextRecognitionLanguage.EN_US, ink) }
        } else {
            null
        }

        val zhCandidates = zhCandidatesDeferred?.await().orEmpty()
        val enCandidates = enCandidatesDeferred?.await().orEmpty()

        val selected = TextRecognitionLanguageSelector.chooseBest(
            zhCandidates = zhCandidates,
            enCandidates = enCandidates,
        )
        Log.d(
            TAG,
            "recognizeAuto strokes=$strokeCount zh=$zhCandidates en=$enCandidates -> chosen=${selected.chosenLanguage}:'${selected.text}'",
        )
        TextRecognitionResult(
            text = selected.text,
            candidates = selected.candidates,
            language = selected.chosenLanguage,
            downloadedModelNow = zhReady.downloadedNow || enReady.downloadedNow,
        )
    }

    private suspend fun runModelRecognition(
        language: TextRecognitionLanguage,
        ink: Ink,
    ): List<String> {
        val identifier = requireNotNull(language.modelIdentifier) {
            "Concrete model identifier required for $language"
        }
        val recognizer = recognizers.computeIfAbsent(language) {
            val model = DigitalInkRecognitionModel.builder(identifier).build()
            DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build(),
            )
        }
        // Call recognize(ink) without a tightly-cropped WritingArea so ML Kit handles ascenders,
        // descenders (e.g., 'y', 'g', 'p'), and multi-line free-canvas handwriting accurately.
        val result = recognizer.recognize(ink).awaitTask()
        return result.candidates
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    override fun close() {
        recognizers.values.forEach { recognizer ->
            try {
                recognizer.close()
            } catch (_: Throwable) {
                // Ignore cleanup errors
            }
        }
        recognizers.clear()
    }

    private data class ModelReadiness(
        val available: Boolean,
        val downloadedNow: Boolean,
        val error: Throwable? = null,
    )

    private suspend fun tryEnsureModelReady(language: TextRecognitionLanguage): ModelReadiness {
        val identifier = language.modelIdentifier ?: return ModelReadiness(available = false, downloadedNow = false)
        val model = DigitalInkRecognitionModel.builder(identifier).build()
        val alreadyDownloaded = runCatching {
            remoteModelManager.isModelDownloaded(model).awaitTask()
        }.getOrDefault(false)
        if (alreadyDownloaded) {
            return ModelReadiness(available = true, downloadedNow = false)
        }
        val downloadAttempt = runCatching {
            val conditions = DownloadConditions.Builder().build()
            remoteModelManager.download(model, conditions).awaitTask()
        }
        return if (downloadAttempt.isSuccess) {
            ModelReadiness(available = true, downloadedNow = true)
        } else {
            ModelReadiness(available = false, downloadedNow = false, error = downloadAttempt.exceptionOrNull())
        }
    }

    private suspend fun ensureSingleModelReady(
        preferred: TextRecognitionLanguage,
    ): Pair<TextRecognitionLanguage, Boolean> {
        val primary = tryEnsureModelReady(preferred)
        if (primary.available) {
            return preferred to primary.downloadedNow
        }

        // Offline fallback: if the alternate concrete model is already cached locally, use it.
        val alternate = if (preferred == TextRecognitionLanguage.ZH_HANT) {
            TextRecognitionLanguage.EN_US
        } else {
            TextRecognitionLanguage.ZH_HANT
        }
        val altId = alternate.modelIdentifier
        if (altId != null) {
            val altModel = DigitalInkRecognitionModel.builder(altId).build()
            val altReady = runCatching {
                remoteModelManager.isModelDownloaded(altModel).awaitTask()
            }.getOrDefault(false)
            if (altReady) {
                return alternate to false
            }
        }

        throw IllegalStateException(
            "首次使用手寫轉文字需連線下載離線語系模型（${preferred.displayName}），下載完成後即可 100% 離線辨識。",
            primary.error,
        )
    }

    companion object {
        private const val TAG = "DigitalInkTextRec"
        private const val INTER_STROKE_GAP_MS = 150L
        private const val MIN_POINT_DELTA = 0.05f

        /**
         * Converts Jetpack Ink [Stroke] list into an ML Kit [Ink] object with normalized origin,
         * deduplicated consecutive points, and strictly monotonic millisecond timestamps.
         */
        internal fun convertStrokesToInk(strokes: List<Stroke>): Ink {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY

            val scratch = StrokeInput()
            for (stroke in strokes) {
                val inputs = stroke.inputs
                for (i in 0 until inputs.size) {
                    inputs.populate(i, scratch)
                    minX = min(minX, scratch.x)
                    minY = min(minY, scratch.y)
                }
            }

            val originX = if (minX.isFinite()) minX else 0f
            val originY = if (minY.isFinite()) minY else 0f

            val inkBuilder = Ink.builder()
            var timeCursorMs = 0L

            for (stroke in strokes) {
                val inputs = stroke.inputs
                val count = inputs.size
                if (count == 0) continue

                val xs = ArrayList<Float>(count)
                val ys = ArrayList<Float>(count)
                val rawTimes = ArrayList<Long>(count)

                for (i in 0 until count) {
                    inputs.populate(i, scratch)
                    val nx = scratch.x - originX
                    val ny = scratch.y - originY
                    // Skip exact zero-movement duplicate points (keep first & last)
                    if (
                        xs.isNotEmpty() &&
                        i < count - 1 &&
                        abs(nx - xs.last()) < MIN_POINT_DELTA &&
                        abs(ny - ys.last()) < MIN_POINT_DELTA
                    ) {
                        continue
                    }
                    xs.add(nx)
                    ys.add(ny)
                    rawTimes.add(scratch.elapsedTimeMillis)
                }

                if (xs.isEmpty()) continue
                val normalizedTimes = InkTimestampSanitizer.normalizeStrokeTimestamps(rawTimes)

                val strokeBuilder = Ink.Stroke.builder()
                for (i in xs.indices) {
                    strokeBuilder.addPoint(
                        Ink.Point.create(
                            xs[i],
                            ys[i],
                            timeCursorMs + normalizedTimes[i],
                        ),
                    )
                }
                inkBuilder.addStroke(strokeBuilder.build())
                val strokeDuration = normalizedTimes.lastOrNull() ?: 0L
                timeCursorMs += strokeDuration + INTER_STROKE_GAP_MS
            }

            return inkBuilder.build()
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
