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
import kotlin.math.pow

/**
 * Pure-Kotlin beam-search scoring, log-softmax, and candidate deduplication utilities shared by
 * ONNX math decoders and unit-tested directly on JVM.
 */
object MathBeamSearchUtils {

    data class ScoredToken(
        val tokenId: Int,
        val logProb: Double,
    )

    data class RawBeamHypothesis(
        val tokenIds: List<Int>,
        val logProbSum: Double,
        val stepCount: Int,
    ) {
        /**
         * Google NMT length-normalized score: `logProbSum / ((5 + len) / 6)^alpha`.
         */
        fun normalizedScore(lengthPenaltyAlpha: Double = DEFAULT_LENGTH_PENALTY_ALPHA): Double {
            val len = stepCount.coerceAtLeast(1).toDouble()
            val penalty = ((5.0 + len) / 6.0).pow(lengthPenaltyAlpha)
            return logProbSum / penalty
        }

        /**
         * Geometric-mean per-token probability in `[0f, 1f]` for display as confidence badge.
         */
        fun confidence(): Float {
            if (stepCount <= 0) return 0f
            return exp(logProbSum / stepCount.toDouble()).toFloat().coerceIn(0f, 1f)
        }
    }

    const val DEFAULT_LENGTH_PENALTY_ALPHA = 0.6

    /**
     * Extracts the top-[k] tokens and their exact log-softmax probabilities from a single row
     * of raw logits (`logits[offset .. offset + vocabSize)`).
     */
    fun topKLogSoftmax(
        logits: FloatArray,
        offset: Int,
        vocabSize: Int,
        k: Int,
    ): List<ScoredToken> {
        val safeK = k.coerceIn(1, vocabSize)
        var maxLogit = Float.NEGATIVE_INFINITY
        for (i in 0 until vocabSize) {
            val v = logits[offset + i]
            if (v > maxLogit) maxLogit = v
        }
        var expSum = 0.0
        for (i in 0 until vocabSize) {
            expSum += exp((logits[offset + i] - maxLogit).toDouble())
        }
        val logZ = maxLogit.toDouble() + ln(expSum)

        // Track top-K via tiny sorted insertion array (K <= 8, O(V * K) with zero boxing)
        val bestIds = IntArray(safeK) { -1 }
        val bestVals = FloatArray(safeK) { Float.NEGATIVE_INFINITY }

        for (i in 0 until vocabSize) {
            val v = logits[offset + i]
            if (v <= bestVals[safeK - 1]) continue
            var pos = safeK - 1
            while (pos > 0 && v > bestVals[pos - 1]) {
                bestVals[pos] = bestVals[pos - 1]
                bestIds[pos] = bestIds[pos - 1]
                pos--
            }
            bestVals[pos] = v
            bestIds[pos] = i
        }

        val result = ArrayList<ScoredToken>(safeK)
        for (j in 0 until safeK) {
            val id = bestIds[j]
            if (id < 0) break
            result.add(ScoredToken(tokenId = id, logProb = bestVals[j].toDouble() - logZ))
        }
        return result
    }

    /**
     * Converts completed beam hypotheses into deduplicated, post-processed, ranked
     * [MathRecognitionCandidate] entries, preferring candidates that pass [isRenderable].
     */
    fun finalizeCandidates(
        hypotheses: List<RawBeamHypothesis>,
        decodeTokens: (List<Int>) -> String,
        postProcess: (String) -> String = MathLatexPostProcessor::postProcess,
        isRenderable: (String) -> Boolean = { true },
        maxCandidates: Int = 3,
        lengthPenaltyAlpha: Double = DEFAULT_LENGTH_PENALTY_ALPHA,
    ): List<MathRecognitionCandidate> {
        if (hypotheses.isEmpty()) return emptyList()

        val sorted = hypotheses.sortedByDescending { it.normalizedScore(lengthPenaltyAlpha) }
        val seen = LinkedHashSet<String>()
        val validCandidates = ArrayList<MathRecognitionCandidate>(maxCandidates)
        val fallbackCandidates = ArrayList<MathRecognitionCandidate>(maxCandidates)

        for (hyp in sorted) {
            val cleaned = postProcess(decodeTokens(hyp.tokenIds)).trim()
            if (cleaned.isEmpty() || !seen.add(cleaned)) continue
            val candidate = MathRecognitionCandidate(
                latex = cleaned,
                confidence = hyp.confidence(),
            )
            if (isRenderable(cleaned)) {
                validCandidates.add(candidate)
                if (validCandidates.size >= maxCandidates) break
            } else if (fallbackCandidates.size < maxCandidates) {
                fallbackCandidates.add(candidate)
            }
        }

        return if (validCandidates.isNotEmpty()) {
            validCandidates
        } else {
            fallbackCandidates
        }
    }
}

/**
 * Offline handwritten-first Math OCR recognizer powered by **TeXlet** (`PP-FormulaNet_plus-S`
 * distilled onto 732 LaTeX atoms and fine-tuned on UniMER-1M + HME100K, 21.6 MB QAT INT8 ONNX).
 *
 * Loads from `assets/math_ocr_texlet/`:
 * - `encoder.onnx` (`pixel_values` `[B, 1, 384, 384]` -> `cross_k_0`, `cross_v_0`, `cross_k_1`, `cross_v_1`)
 * - `decoder.onnx` (`input_ids` `[B, 1]` + `past_k_0..1`, `past_v_0..1` + `cross_k_0..1`, `cross_v_0..1`
 *   -> `logits` `[B, 732]` + `present_k_0..1`, `present_v_0..1`)
 * - `tokenizer_meta.json` (732 LaTeX atom tokens)
 * - `onnx_meta.json` (optional model dimensions & token IDs)
 *
 * Runs batched KV-cached Beam Search (`beamWidth = 4`) and returns both the top LaTeX prediction
 * and up to 3 deduplicated candidates for instant user selection in `MathConversionPreviewCard`.
 *
 * Automatically falls back to [fallbackRecognizer] if assets are missing or fail to load.
 */
class TexletOnnxMathRecognizer(
    private val context: Context,
    private val assetDir: String = DEFAULT_ASSET_DIR,
    private val beamWidth: Int = DEFAULT_BEAM_WIDTH,
    private val maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
    private val maxCandidates: Int = DEFAULT_MAX_CANDIDATES,
    private val fallbackRecognizer: OnnxMathRecognizer = MockMathRecognizer(),
) : OnnxMathRecognizer {

    private val lock = Mutex()
    private var initialized = false
    private var closed = false

    private var ortEnvironment: OrtEnvironment? = null
    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null
    private var tokenizer: TexletAtomTokenizer? = null

    private var bosTokenId: Int = TexletAtomTokenizer.DEFAULT_BOS_TOKEN_ID
    private var eosTokenId: Int = TexletAtomTokenizer.DEFAULT_EOS_TOKEN_ID
    private var numHeads: Int = DEFAULT_NUM_HEADS
    private var headDim: Int = DEFAULT_HEAD_DIM
    private var encoderSeqLen: Int = DEFAULT_ENCODER_SEQ_LEN
    private var effectiveMaxNewTokens: Int = maxNewTokens

    @Volatile
    private var modelReady: Boolean = false

    override val isModelLoaded: Boolean
        get() = modelReady || fallbackRecognizer.isModelLoaded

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
                val enc = encoderSession ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)
                val dec = decoderSession ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)
                val tok = tokenizer ?: return@withLock fallbackRecognizer.recognize(croppedBitmap)

                runInferenceLocked(
                    env = env,
                    encoder = enc,
                    decoder = dec,
                    tokenizer = tok,
                    bitmap = croppedBitmap,
                )
            }
        }
    }

    override fun close() {
        closed = true
        modelReady = false
        closeQuietly(encoderSession)
        closeQuietly(decoderSession)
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
            val hasRequired = ENCODER_FILENAME in assetFiles &&
                DECODER_FILENAME in assetFiles &&
                TOKENIZER_META_FILENAME in assetFiles

            if (!hasRequired) {
                Log.w(TAG, "Missing TeXlet ONNX assets in assets/$assetDir; delegating to fallback.")
                modelReady = false
                return false
            }

            val tokenizerJson = context.assets.open("$assetDir/$TOKENIZER_META_FILENAME")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val parsedTokenizer = TexletAtomTokenizer.fromTokenizerMetaJson(tokenizerJson)
            tokenizer = parsedTokenizer
            bosTokenId = parsedTokenizer.bosTokenId
            eosTokenId = parsedTokenizer.eosTokenId

            if (ONNX_META_FILENAME in assetFiles) {
                loadOnnxMeta()
            }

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
            Log.i(TAG, "Loaded TeXlet INT8 ONNX sessions successfully (threads=$numThreads, beam=$beamWidth).")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize TeXlet ONNX sessions; delegating to fallback.", t)
            closeQuietly(encoderSession)
            closeQuietly(decoderSession)
            encoderSession = null
            decoderSession = null
            modelReady = false
            false
        }
    }

    private fun closeQuietly(session: OrtSession?) {
        try {
            session?.close()
        } catch (_: Throwable) {
            // Ignore cleanup errors
        }
    }

    private fun loadOnnxMeta() {
        try {
            val json = context.assets.open("$assetDir/$ONNX_META_FILENAME")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val meta = SimpleJsonParser(json).parseObject()
            (meta["bos"] as? Number)?.toInt()?.let { bosTokenId = it }
            (meta["eos"] as? Number)?.toInt()?.let { eosTokenId = it }
            (meta["heads"] as? Number)?.toInt()?.let { numHeads = it }
            (meta["head_dim"] as? Number)?.toInt()?.let { headDim = it }
            (meta["encoder_seq"] as? Number)?.toInt()?.let { encoderSeqLen = it }
            (meta["max_new_tokens"] as? Number)?.toInt()?.let { modelMax ->
                effectiveMaxNewTokens = min(maxNewTokens, modelMax)
            }
        } catch (_: Throwable) {
            // Keep safe defaults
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

    private class ActiveBeam(
        val tokenIds: List<Int>,
        val lastTokenId: Int,
        val logProbSum: Double,
        val stepCount: Int,
        val repeatCount: Int,
        val pastK0: FloatArray,
        val pastV0: FloatArray,
        val pastK1: FloatArray,
        val pastV1: FloatArray,
    )

    private fun runInferenceLocked(
        env: OrtEnvironment,
        encoder: OrtSession,
        decoder: OrtSession,
        tokenizer: TexletAtomTokenizer,
        bitmap: Bitmap,
    ): MathRecognitionResult {
        val pixelValues = TexletImagePreprocessor.preprocess(bitmap)
        val pixelShape = longArrayOf(
            1L,
            1L,
            TexletImagePreprocessor.INPUT_SIZE.toLong(),
            TexletImagePreprocessor.INPUT_SIZE.toLong(),
        )

        val crossK0: FloatArray
        val crossV0: FloatArray
        val crossK1: FloatArray
        val crossV1: FloatArray
        val actualEncoderSeqLen: Int

        OnnxTensor.createTensor(env, FloatBuffer.wrap(pixelValues), pixelShape).use { pixelTensor ->
            encoder.run(mapOf(INPUT_PIXEL_VALUES to pixelTensor)).use { encOut ->
                val ck0Tensor = encOut.get(OUTPUT_CROSS_K0).orElseGet { encOut[0] } as OnnxTensor
                val cv0Tensor = encOut.get(OUTPUT_CROSS_V0).orElseGet { encOut[1] } as OnnxTensor
                val ck1Tensor = encOut.get(OUTPUT_CROSS_K1).orElseGet { encOut[2] } as OnnxTensor
                val cv1Tensor = encOut.get(OUTPUT_CROSS_V1).orElseGet { encOut[3] } as OnnxTensor

                val shape = ck0Tensor.info.shape
                actualEncoderSeqLen = if (shape.size >= 3) shape[2].toInt() else encoderSeqLen

                crossK0 = readFloatTensor(ck0Tensor)
                crossV0 = readFloatTensor(cv0Tensor)
                crossK1 = readFloatTensor(ck1Tensor)
                crossV1 = readFloatTensor(cv1Tensor)
            }
        }

        val effectiveBeamWidth = beamWidth.coerceIn(1, 6)
        val vocabSize = tokenizer.vocabSize
        val emptyKv = FloatArray(0)

        var activeBeams = listOf(
            ActiveBeam(
                tokenIds = listOf(bosTokenId),
                lastTokenId = bosTokenId,
                logProbSum = 0.0,
                stepCount = 0,
                repeatCount = 0,
                pastK0 = emptyKv,
                pastV0 = emptyKv,
                pastK1 = emptyKv,
                pastV1 = emptyKv,
            ),
        )
        val completed = ArrayList<MathBeamSearchUtils.RawBeamHypothesis>(effectiveBeamWidth * 2)

        for (step in 0 until effectiveMaxNewTokens) {
            if (activeBeams.isEmpty()) break

            val batchSize = activeBeams.size
            val pastLen = step
            val singleBeamPastSize = numHeads * pastLen * headDim
            val singleBeamPresentSize = numHeads * (pastLen + 1) * headDim

            val inputIdsArray = LongArray(batchSize) { i -> activeBeams[i].lastTokenId.toLong() }
            val batchPastK0 = concatBeamKv(activeBeams, singleBeamPastSize) { it.pastK0 }
            val batchPastV0 = concatBeamKv(activeBeams, singleBeamPastSize) { it.pastV0 }
            val batchPastK1 = concatBeamKv(activeBeams, singleBeamPastSize) { it.pastK1 }
            val batchPastV1 = concatBeamKv(activeBeams, singleBeamPastSize) { it.pastV1 }

            val batchCrossK0 = tileArray(crossK0, batchSize)
            val batchCrossV0 = tileArray(crossV0, batchSize)
            val batchCrossK1 = tileArray(crossK1, batchSize)
            val batchCrossV1 = tileArray(crossV1, batchSize)

            val inputIdsShape = longArrayOf(batchSize.toLong(), 1L)
            val pastShape = longArrayOf(batchSize.toLong(), numHeads.toLong(), pastLen.toLong(), headDim.toLong())
            val crossShape = longArrayOf(
                batchSize.toLong(),
                numHeads.toLong(),
                actualEncoderSeqLen.toLong(),
                headDim.toLong(),
            )

            val logitsArray: FloatArray
            val presentK0All: FloatArray
            val presentV0All: FloatArray
            val presentK1All: FloatArray
            val presentV1All: FloatArray

            val inputIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIdsArray), inputIdsShape)
            val pastK0Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchPastK0), pastShape)
            val pastV0Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchPastV0), pastShape)
            val pastK1Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchPastK1), pastShape)
            val pastV1Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchPastV1), pastShape)
            val crossK0Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchCrossK0), crossShape)
            val crossV0Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchCrossV0), crossShape)
            val crossK1Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchCrossK1), crossShape)
            val crossV1Tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(batchCrossV1), crossShape)

            try {
                val inputs = mapOf(
                    INPUT_IDS to inputIdsTensor,
                    INPUT_PAST_K0 to pastK0Tensor,
                    INPUT_PAST_V0 to pastV0Tensor,
                    INPUT_PAST_K1 to pastK1Tensor,
                    INPUT_PAST_V1 to pastV1Tensor,
                    OUTPUT_CROSS_K0 to crossK0Tensor,
                    OUTPUT_CROSS_V0 to crossV0Tensor,
                    OUTPUT_CROSS_K1 to crossK1Tensor,
                    OUTPUT_CROSS_V1 to crossV1Tensor,
                )
                decoder.run(inputs).use { decOut ->
                    val logitsTensor = decOut.get(OUTPUT_LOGITS).orElseGet { decOut[0] } as OnnxTensor
                    val pk0Tensor = decOut.get(OUTPUT_PRESENT_K0).orElseGet { decOut[1] } as OnnxTensor
                    val pv0Tensor = decOut.get(OUTPUT_PRESENT_V0).orElseGet { decOut[2] } as OnnxTensor
                    val pk1Tensor = decOut.get(OUTPUT_PRESENT_K1).orElseGet { decOut[3] } as OnnxTensor
                    val pv1Tensor = decOut.get(OUTPUT_PRESENT_V1).orElseGet { decOut[4] } as OnnxTensor

                    logitsArray = readFloatTensor(logitsTensor)
                    presentK0All = readFloatTensor(pk0Tensor)
                    presentV0All = readFloatTensor(pv0Tensor)
                    presentK1All = readFloatTensor(pk1Tensor)
                    presentV1All = readFloatTensor(pv1Tensor)
                }
            } finally {
                inputIdsTensor.close()
                pastK0Tensor.close()
                pastV0Tensor.close()
                pastK1Tensor.close()
                pastV1Tensor.close()
                crossK0Tensor.close()
                crossV0Tensor.close()
                crossK1Tensor.close()
                crossV1Tensor.close()
            }

            // Expand all beams and select top-K next active beams
            data class Expansion(
                val beamIndex: Int,
                val parent: ActiveBeam,
                val tokenId: Int,
                val newLogProbSum: Double,
                val newStepCount: Int,
                val sortScore: Double,
            )

            val expansions = ArrayList<Expansion>(batchSize * (effectiveBeamWidth + 1))
            val topKPerBeam = min(effectiveBeamWidth + 1, vocabSize)

            for (b in 0 until batchSize) {
                val parent = activeBeams[b]
                val topTokens = MathBeamSearchUtils.topKLogSoftmax(
                    logits = logitsArray,
                    offset = b * vocabSize,
                    vocabSize = vocabSize,
                    k = topKPerBeam,
                )
                for (scored in topTokens) {
                    val nextLogProbSum = parent.logProbSum + scored.logProb
                    val nextStepCount = parent.stepCount + 1
                    val score = MathBeamSearchUtils.RawBeamHypothesis(
                        tokenIds = emptyList(),
                        logProbSum = nextLogProbSum,
                        stepCount = nextStepCount,
                    ).normalizedScore()
                    expansions.add(
                        Expansion(
                            beamIndex = b,
                            parent = parent,
                            tokenId = scored.tokenId,
                            newLogProbSum = nextLogProbSum,
                            newStepCount = nextStepCount,
                            sortScore = score,
                        ),
                    )
                }
            }

            expansions.sortByDescending { it.sortScore }

            val nextActive = ArrayList<ActiveBeam>(effectiveBeamWidth)
            for (expItem in expansions) {
                if (expItem.tokenId == eosTokenId) {
                    completed.add(
                        MathBeamSearchUtils.RawBeamHypothesis(
                            tokenIds = expItem.parent.tokenIds,
                            logProbSum = expItem.newLogProbSum,
                            stepCount = expItem.newStepCount,
                        ),
                    )
                    continue
                }

                if (nextActive.size >= effectiveBeamWidth) continue

                val newRepeat = if (expItem.tokenId == expItem.parent.lastTokenId) {
                    expItem.parent.repeatCount + 1
                } else {
                    0
                }
                if (newRepeat >= MAX_CONSECUTIVE_TOKEN_REPEATS) {
                    completed.add(
                        MathBeamSearchUtils.RawBeamHypothesis(
                            tokenIds = expItem.parent.tokenIds,
                            logProbSum = expItem.newLogProbSum,
                            stepCount = expItem.newStepCount,
                        ),
                    )
                    continue
                }

                val bIdx = expItem.beamIndex
                val kvOffset = bIdx * singleBeamPresentSize
                val newTokens = ArrayList<Int>(expItem.parent.tokenIds.size + 1).apply {
                    addAll(expItem.parent.tokenIds)
                    add(expItem.tokenId)
                }
                nextActive.add(
                    ActiveBeam(
                        tokenIds = newTokens,
                        lastTokenId = expItem.tokenId,
                        logProbSum = expItem.newLogProbSum,
                        stepCount = expItem.newStepCount,
                        repeatCount = newRepeat,
                        pastK0 = presentK0All.copyOfRange(kvOffset, kvOffset + singleBeamPresentSize),
                        pastV0 = presentV0All.copyOfRange(kvOffset, kvOffset + singleBeamPresentSize),
                        pastK1 = presentK1All.copyOfRange(kvOffset, kvOffset + singleBeamPresentSize),
                        pastV1 = presentV1All.copyOfRange(kvOffset, kvOffset + singleBeamPresentSize),
                    ),
                )
            }

            activeBeams = nextActive

            // Early exit once we have enough completed beams and no active beam can plausibly beat
            // the worst top-K completed beam even with optimistic length normalization.
            if (completed.size >= effectiveBeamWidth && activeBeams.isNotEmpty()) {
                val sortedCompleted = completed.sortedByDescending { it.normalizedScore() }
                val thresholdScore = sortedCompleted[effectiveBeamWidth - 1].normalizedScore()
                val optimisticLen = maxOf(
                    activeBeams.maxOf { it.stepCount } + 16,
                    completed.maxOf { it.stepCount },
                ).coerceAtMost(effectiveMaxNewTokens)
                val bestPossibleActive = activeBeams.maxOf { beam ->
                    MathBeamSearchUtils.RawBeamHypothesis(
                        tokenIds = emptyList(),
                        logProbSum = beam.logProbSum,
                        stepCount = optimisticLen,
                    ).normalizedScore()
                }
                if (bestPossibleActive <= thresholdScore) {
                    break
                }
            }
        }

        // If decoding hit maxNewTokens without EOS, salvage remaining active beams
        if (completed.isEmpty()) {
            for (beam in activeBeams) {
                completed.add(
                    MathBeamSearchUtils.RawBeamHypothesis(
                        tokenIds = beam.tokenIds,
                        logProbSum = beam.logProbSum,
                        stepCount = beam.stepCount,
                    ),
                )
            }
        }

        val candidates = MathBeamSearchUtils.finalizeCandidates(
            hypotheses = completed,
            decodeTokens = { ids -> tokenizer.decode(ids, skipSpecialTokens = true) },
            postProcess = MathLatexPostProcessor::postProcess,
            isRenderable = { latex -> LatexDrawableRenderer.createDrawable(latex) != null },
            maxCandidates = maxCandidates,
        )

        val best = candidates.firstOrNull()
        return MathRecognitionResult(
            latex = best?.latex.orEmpty(),
            confidence = best?.confidence ?: 0f,
            usedMockFallback = false,
            candidates = candidates,
        )
    }

    private fun readFloatTensor(tensor: OnnxTensor): FloatArray {
        val buf = tensor.floatBuffer
        val arr = FloatArray(buf.remaining())
        buf.get(arr)
        return arr
    }

    private fun concatBeamKv(
        beams: List<ActiveBeam>,
        stride: Int,
        selector: (ActiveBeam) -> FloatArray,
    ): FloatArray {
        if (stride == 0) return FloatArray(0)
        val out = FloatArray(beams.size * stride)
        for (i in beams.indices) {
            System.arraycopy(selector(beams[i]), 0, out, i * stride, stride)
        }
        return out
    }

    private fun tileArray(single: FloatArray, repeatCount: Int): FloatArray {
        if (repeatCount == 1) return single
        val out = FloatArray(single.size * repeatCount)
        for (i in 0 until repeatCount) {
            System.arraycopy(single, 0, out, i * single.size, single.size)
        }
        return out
    }

    companion object {
        private const val TAG = "TexletOnnxRecognizer"

        const val DEFAULT_ASSET_DIR = "math_ocr_texlet"
        const val ENCODER_FILENAME = "encoder.onnx"
        const val DECODER_FILENAME = "decoder.onnx"
        const val TOKENIZER_META_FILENAME = "tokenizer_meta.json"
        const val ONNX_META_FILENAME = "onnx_meta.json"

        const val INPUT_PIXEL_VALUES = "pixel_values"
        const val INPUT_IDS = "input_ids"
        const val INPUT_PAST_K0 = "past_k_0"
        const val INPUT_PAST_V0 = "past_v_0"
        const val INPUT_PAST_K1 = "past_k_1"
        const val INPUT_PAST_V1 = "past_v_1"
        const val OUTPUT_CROSS_K0 = "cross_k_0"
        const val OUTPUT_CROSS_V0 = "cross_v_0"
        const val OUTPUT_CROSS_K1 = "cross_k_1"
        const val OUTPUT_CROSS_V1 = "cross_v_1"
        const val OUTPUT_LOGITS = "logits"
        const val OUTPUT_PRESENT_K0 = "present_k_0"
        const val OUTPUT_PRESENT_V0 = "present_v_0"
        const val OUTPUT_PRESENT_K1 = "present_k_1"
        const val OUTPUT_PRESENT_V1 = "present_v_1"

        const val DEFAULT_NUM_HEADS = 16
        const val DEFAULT_HEAD_DIM = 24
        const val DEFAULT_ENCODER_SEQ_LEN = 144
        const val DEFAULT_BEAM_WIDTH = 4
        const val DEFAULT_MAX_NEW_TOKENS = 256
        const val DEFAULT_MAX_CANDIDATES = 3
        private const val MAX_CONSECUTIVE_TOKEN_REPEATS = 16
    }
}
