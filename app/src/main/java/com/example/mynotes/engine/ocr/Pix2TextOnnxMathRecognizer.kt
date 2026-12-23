package com.example.mynotes.engine.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Offline Pix2Text MFR 1.5 (VisionEncoderDecoder: DeiT encoder + TrOCR decoder) recognizer
 * powered by ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime-android`).
 *
 * Loads from `assets/math_ocr/`:
 * - `encoder_model.onnx`: `pixel_values [1, 3, 384, 384]` -> `last_hidden_state [1, 578, 384]`
 * - `decoder_model.onnx`: `input_ids [1, seq_len]` + `encoder_hidden_states [1, 578, 384]` -> `logits [1, seq_len, 1868]`
 * - `tokenizer.json` (ByteLevel BPE vocab & special tokens)
 * - `generation_config.json` (optional: `decoder_start_token_id`, `eos_token_id`, `max_new_tokens`)
 *
 * Automatically falls back to [MockMathRecognizer] if the model files are absent or cannot be loaded.
 */
class Pix2TextOnnxMathRecognizer(
    private val context: Context,
    private val assetDir: String = DEFAULT_ASSET_DIR,
    private val maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
    private val fallbackRecognizer: OnnxMathRecognizer = MockMathRecognizer(),
) : OnnxMathRecognizer {

    private val lock = Mutex()
    private var initialized = false
    private var closed = false

    private var ortEnvironment: OrtEnvironment? = null
    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null
    private var tokenizer: ByteLevelBpeTokenizer? = null
    private var decoderStartTokenId: Int = ByteLevelBpeTokenizer.DEFAULT_BOS_TOKEN_ID
    private var eosTokenId: Int = ByteLevelBpeTokenizer.DEFAULT_EOS_TOKEN_ID
    private var effectiveMaxNewTokens: Int = maxNewTokens

    @Volatile
    private var modelReady: Boolean = false

    override val isModelLoaded: Boolean
        get() = modelReady

    /**
     * Eagerly prepares ONNX sessions and tokenizer off the main thread.
     * Safe to call multiple times; also invoked lazily on the first [recognize] call.
     */
    suspend fun initialize(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            ensureInitializedLocked()
        }
    }

    override suspend fun recognize(croppedBitmap: Bitmap): MathRecognitionResult {
        val ready = withContext(Dispatchers.IO) {
            lock.withLock { ensureInitializedLocked() }
        }
        if (!ready) {
            return fallbackRecognizer.recognize(croppedBitmap)
        }

        return withContext(Dispatchers.Default) {
            lock.withLock {
                if (closed || !modelReady) {
                    return@withLock fallbackRecognizer.recognize(croppedBitmap)
                }
                val env = ortEnvironment ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)
                val encSession = encoderSession ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)
                val decSession = decoderSession ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)
                val tok = tokenizer ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)

                runInferenceLocked(
                    env = env,
                    encoder = encSession,
                    decoder = decSession,
                    tokenizer = tok,
                    bitmap = croppedBitmap,
                )
            }
        }
    }

    override fun close() {
        closed = true
        modelReady = false
        runCatching { encoderSession?.close() }
        runCatching { decoderSession?.close() }
        encoderSession = null
        decoderSession = null
        tokenizer = null
        fallbackRecognizer.close()
    }

    private fun ensureInitializedLocked(): Boolean {
        if (closed) return false
        if (initialized) return modelReady
        initialized = true

        return try {
            val assetFiles = context.assets.list(assetDir)?.toSet().orEmpty()
            val hasRequiredFiles = ENCODER_FILENAME in assetFiles &&
                DECODER_FILENAME in assetFiles &&
                TOKENIZER_FILENAME in assetFiles

            if (!hasRequiredFiles) {
                Log.w(TAG, "Missing ONNX assets in assets/$assetDir; using MockMathRecognizer fallback.")
                modelReady = false
                return false
            }

            val tokenizerJson = context.assets.open("$assetDir/$TOKENIZER_FILENAME")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val parsedTokenizer = ByteLevelBpeTokenizer.fromTokenizerJson(tokenizerJson)
            tokenizer = parsedTokenizer
            decoderStartTokenId = parsedTokenizer.bosTokenId
            eosTokenId = parsedTokenizer.eosTokenId

            if (GENERATION_CONFIG_FILENAME in assetFiles) {
                loadGenerationConfig()
            }

            // Copy large ONNX models once into noBackupFilesDir so ONNX Runtime can load from disk
            // without allocating ~120 MB on the JVM heap.
            val modelCacheDir = File(context.noBackupFilesDir, assetDir).apply { mkdirs() }
            val encoderFile = extractAssetToFile("$assetDir/$ENCODER_FILENAME", File(modelCacheDir, ENCODER_FILENAME))
            val decoderFile = extractAssetToFile("$assetDir/$DECODER_FILENAME", File(modelCacheDir, DECODER_FILENAME))

            val env = OrtEnvironment.getEnvironment()
            val numThreads = min(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(numThreads)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            options.use { sessionOptions ->
                encoderSession = env.createSession(encoderFile.absolutePath, sessionOptions)
                decoderSession = env.createSession(decoderFile.absolutePath, sessionOptions)
            }
            ortEnvironment = env
            modelReady = true
            Log.i(TAG, "Loaded Pix2Text MFR 1.5 ONNX sessions successfully (threads=$numThreads).")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Pix2Text ONNX sessions; falling back to mock.", t)
            runCatching { encoderSession?.close() }
            runCatching { decoderSession?.close() }
            encoderSession = null
            decoderSession = null
            modelReady = false
            false
        }
    }

    private fun loadGenerationConfig() {
        runCatching {
            val json = context.assets.open("$assetDir/$GENERATION_CONFIG_FILENAME")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val config = SimpleJsonParser(json).parseObject()
            (config["decoder_start_token_id"] as? Number)?.toInt()?.let {
                decoderStartTokenId = it
            }
            (config["eos_token_id"] as? Number)?.toInt()?.let {
                eosTokenId = it
            }
            (config["max_new_tokens"] as? Number)?.toInt()?.let { modelMax ->
                effectiveMaxNewTokens = min(maxNewTokens, modelMax)
            }
        }
    }

    private fun extractAssetToFile(assetPath: String, destination: File): File {
        val assetLength = runCatching {
            context.assets.openFd(assetPath).use { it.length }
        }.getOrDefault(-1L)

        if (destination.exists() && destination.length() > 0L && (assetLength < 0L || destination.length() == assetLength)) {
            return destination
        }

        val tempFile = File(destination.parentFile, "${destination.name}.tmp")
        context.assets.open(assetPath).use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
        if (destination.exists()) {
            destination.delete()
        }
        if (!tempFile.renameTo(destination)) {
            tempFile.copyTo(destination, overwrite = true)
            tempFile.delete()
        }
        return destination
    }

    private fun runInferenceLocked(
        env: OrtEnvironment,
        encoder: OrtSession,
        decoder: OrtSession,
        tokenizer: ByteLevelBpeTokenizer,
        bitmap: Bitmap,
    ): MathRecognitionResult {
        val pixelValues = MathImagePreprocessor.preprocess(bitmap)
        val pixelShape = longArrayOf(
            1L,
            MathImagePreprocessor.NUM_CHANNELS.toLong(),
            MathImagePreprocessor.INPUT_HEIGHT.toLong(),
            MathImagePreprocessor.INPUT_WIDTH.toLong(),
        )

        OnnxTensor.createTensor(env, FloatBuffer.wrap(pixelValues), pixelShape).use { pixelTensor ->
            encoder.run(mapOf(INPUT_PIXEL_VALUES to pixelTensor)).use { encoderResult ->
                val encoderHiddenStates = encoderResult.get(OUTPUT_LAST_HIDDEN_STATE)
                    .orElseGet { encoderResult[0] } as OnnxTensor

                val generatedIds = ArrayList<Int>(64)
                generatedIds.add(decoderStartTokenId)

                var logProbSum = 0.0
                var decodedStepCount = 0
                var consecutiveRepeatCount = 0
                var previousTokenId = -1

                while (decodedStepCount < effectiveMaxNewTokens) {
                    val seqLen = generatedIds.size
                    val inputIdsArray = LongArray(seqLen) { idx -> generatedIds[idx].toLong() }
                    val inputIdsShape = longArrayOf(1L, seqLen.toLong())

                    val stepResult = OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(inputIdsArray),
                        inputIdsShape,
                    ).use { inputIdsTensor ->
                        decoder.run(
                            mapOf(
                                INPUT_IDS to inputIdsTensor,
                                INPUT_ENCODER_HIDDEN_STATES to encoderHiddenStates,
                            ),
                        ).use { decoderResult ->
                            val logitsTensor = decoderResult.get(OUTPUT_LOGITS)
                                .orElseGet { decoderResult[0] } as OnnxTensor
                            selectBestTokenFromLastStep(logitsTensor, seqLen)
                        }
                    }

                    val nextTokenId = stepResult.tokenId
                    logProbSum += ln(stepResult.probability.toDouble() + 1e-8)
                    decodedStepCount++

                    if (nextTokenId == eosTokenId) {
                        break
                    }

                    generatedIds.add(nextTokenId)

                    if (nextTokenId == previousTokenId) {
                        consecutiveRepeatCount++
                        if (consecutiveRepeatCount >= MAX_CONSECUTIVE_TOKEN_REPEATS) {
                            Log.w(TAG, "Stopping decoding early due to repeated token id=$nextTokenId")
                            break
                        }
                    } else {
                        previousTokenId = nextTokenId
                        consecutiveRepeatCount = 0
                    }
                }

                val rawLatex = tokenizer.decode(generatedIds, skipSpecialTokens = true)
                val cleanLatex = MathLatexPostProcessor.postProcess(rawLatex)
                val geometricMeanConfidence = if (decodedStepCount > 0) {
                    exp(logProbSum / decodedStepCount).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }

                return MathRecognitionResult(
                    latex = cleanLatex,
                    confidence = geometricMeanConfidence,
                    usedMockFallback = false,
                    candidates = if (cleanLatex.isNotEmpty()) {
                        listOf(MathRecognitionCandidate(latex = cleanLatex, confidence = geometricMeanConfidence))
                    } else {
                        emptyList()
                    },
                )
            }
        }
    }

    private data class StepPrediction(
        val tokenId: Int,
        val probability: Float,
    )

    /**
     * Reads the last sequence step's logits directly from [OnnxTensor.getFloatBuffer] without
     * allocating multidimensional arrays, returning argmax token ID and softmax probability.
     */
    private fun selectBestTokenFromLastStep(logitsTensor: OnnxTensor, seqLen: Int): StepPrediction {
        val shape = logitsTensor.info.shape
        val vocabSize = shape.last().toInt()
        val buffer = logitsTensor.floatBuffer
        val offset = (seqLen - 1) * vocabSize

        var bestId = 0
        var maxLogit = Float.NEGATIVE_INFINITY
        for (i in 0 until vocabSize) {
            val v = buffer.get(offset + i)
            if (v > maxLogit) {
                maxLogit = v
                bestId = i
            }
        }

        // Compute numerically stable softmax probability for the chosen argmax token
        var expSum = 0.0
        for (i in 0 until vocabSize) {
            expSum += exp((buffer.get(offset + i) - maxLogit).toDouble())
        }
        val prob = (1.0 / expSum).toFloat()
        return StepPrediction(tokenId = bestId, probability = prob)
    }

    companion object {
        private const val TAG = "Pix2TextOnnxRecognizer"

        const val DEFAULT_ASSET_DIR = "math_ocr"
        const val ENCODER_FILENAME = "encoder_model.onnx"
        const val DECODER_FILENAME = "decoder_model.onnx"
        const val TOKENIZER_FILENAME = "tokenizer.json"
        const val GENERATION_CONFIG_FILENAME = "generation_config.json"

        const val INPUT_PIXEL_VALUES = "pixel_values"
        const val OUTPUT_LAST_HIDDEN_STATE = "last_hidden_state"
        const val INPUT_IDS = "input_ids"
        const val INPUT_ENCODER_HIDDEN_STATES = "encoder_hidden_states"
        const val OUTPUT_LOGITS = "logits"

        const val DEFAULT_MAX_NEW_TOKENS = 256
        private const val MAX_CONSECUTIVE_TOKEN_REPEATS = 20
    }
}
