package com.example.mynotes.engine.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Response payload returned by the FastAPI proxy's `GET /health` endpoint.
 */
@Serializable
data class AiTutorHealthResult(
    val status: String = "",
    val provider: String = "unconfigured",
    @SerialName("base_url")
    val baseUrl: String = "",
    @SerialName("api_key_configured")
    val apiKeyConfigured: Boolean = false,
    @SerialName("model_check_configured")
    val modelCheckConfigured: Boolean = false,
    @SerialName("model_fast_configured")
    val modelFastConfigured: Boolean = false,
) {
    val isFullyReady: Boolean
        get() = status.equals("ok", ignoreCase = true) &&
            apiKeyConfigured &&
            (modelCheckConfigured || modelFastConfigured)
}

/**
 * OkHttp-based client calling the standalone FastAPI proxy endpoint `POST {baseUrl}/v1/tutor/check`.
 *
 * No LLM API keys are ever passed from or stored in the Android app.
 */
class HttpAiTutorClient(
    baseUrl: String,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : AiTutorClient {

    private val endpointUrl: String = "${baseUrl.trim().trimEnd('/')}$TUTOR_CHECK_PATH"

    override val isOfflineDemo: Boolean = false

    override suspend fun requestFeedback(request: TutorRequest): Result<TutorResponse> {
        val payloadJson = try {
            AiTutorJson.codec.encodeToString(TutorRequest.serializer(), request)
        } catch (se: SerializationException) {
            return Result.failure(IllegalArgumentException("無法序列化請求資料：${se.message}", se))
        }

        val httpRequest = Request.Builder()
            .url(endpointUrl)
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()

        return try {
            executeCall(httpRequest)
        } catch (ce: CancellationException) {
            throw ce
        } catch (te: SocketTimeoutException) {
            Result.failure(IOException("連線 AI 助教後端逾時，請稍後再試。", te))
        } catch (ioe: IOException) {
            Result.failure(IOException("無法連線至 AI 助教後端（${ioe.message ?: "網路錯誤"}）。", ioe))
        } catch (se: SerializationException) {
            Result.failure(IllegalStateException("後端回傳格式無法解析：${se.message}", se))
        }
    }

    private suspend fun executeCall(request: Request): Result<TutorResponse> =
        suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(request)
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isCancelled) return
                        val message = if (e is SocketTimeoutException) {
                            "連線 AI 助教後端逾時，請稍後再試。"
                        } else {
                            "無法連線至 AI 助教後端（${e.message ?: "網路錯誤"}）。"
                        }
                        continuation.resume(Result.failure(IOException(message, e)))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { res ->
                            val bodyString = try {
                                res.body.string()
                            } catch (ioe: IOException) {
                                if (!continuation.isCancelled) {
                                    continuation.resume(
                                        Result.failure(IOException("讀取後端回應失敗：${ioe.message}", ioe)),
                                    )
                                }
                                return
                            }

                            if (!res.isSuccessful) {
                                val snippet = bodyString.trim().take(180)
                                val err = if (snippet.isNotEmpty()) {
                                    "後端服務回傳錯誤（HTTP ${res.code}）：$snippet"
                                } else {
                                    "後端服務回傳錯誤（HTTP ${res.code}）"
                                }
                                if (!continuation.isCancelled) {
                                    continuation.resume(Result.failure(IOException(err)))
                                }
                                return
                            }

                            if (bodyString.isBlank()) {
                                if (!continuation.isCancelled) {
                                    continuation.resume(
                                        Result.failure(IllegalStateException("後端回傳空白內容。")),
                                    )
                                }
                                return
                            }

                            val parsed = try {
                                AiTutorJson.codec.decodeFromString(TutorResponse.serializer(), bodyString)
                            } catch (se: SerializationException) {
                                if (!continuation.isCancelled) {
                                    continuation.resume(
                                        Result.failure(
                                            IllegalStateException("後端 JSON 格式無法解析：${se.message}", se),
                                        ),
                                    )
                                }
                                return
                            }

                            if (!continuation.isCancelled) {
                                continuation.resume(Result.success(parsed))
                            }
                        }
                    }
                },
            )
        }

    companion object {
        const val TUTOR_CHECK_PATH = "/v1/tutor/check"
        const val HEALTH_PATH = "/health"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        private fun healthHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()

        /**
         * Probes `GET {baseUrl}/health` to verify backend reachability and API key readiness.
         */
        suspend fun checkHealth(
            baseUrl: String,
            httpClient: OkHttpClient = healthHttpClient(),
        ): Result<AiTutorHealthResult> {
            val trimmed = baseUrl.trim().trimEnd('/')
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                return Result.failure(
                    IllegalArgumentException("網址必須以 http:// 或 https:// 開頭（例如 http://10.0.2.2:8000）。"),
                )
            }
            val request = Request.Builder()
                .url("$trimmed$HEALTH_PATH")
                .get()
                .header("Accept", "application/json")
                .build()

            return suspendCancellableCoroutine { continuation ->
                val call = httpClient.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(
                    object : Callback {
                        override fun onFailure(call: Call, e: IOException) {
                            if (continuation.isCancelled) return
                            val msg = if (e is SocketTimeoutException) {
                                "連線逾時，請確認後端已啟動且位址正確。"
                            } else {
                                "無法連線至 $trimmed（${e.message ?: "網路錯誤"}）。"
                            }
                            continuation.resume(Result.failure(IOException(msg, e)))
                        }

                        override fun onResponse(call: Call, response: Response) {
                            response.use { res ->
                                val bodyString = try {
                                    res.body.string()
                                } catch (ioe: IOException) {
                                    if (!continuation.isCancelled) {
                                        continuation.resume(
                                            Result.failure(IOException("讀取回應失敗：${ioe.message}", ioe)),
                                        )
                                    }
                                    return
                                }
                                if (!res.isSuccessful) {
                                    if (!continuation.isCancelled) {
                                        continuation.resume(
                                            Result.failure(IOException("伺服器回傳 HTTP ${res.code}")),
                                        )
                                    }
                                    return
                                }
                                val parsed = try {
                                    AiTutorJson.codec.decodeFromString(
                                        AiTutorHealthResult.serializer(),
                                        bodyString,
                                    )
                                } catch (se: SerializationException) {
                                    if (!continuation.isCancelled) {
                                        continuation.resume(
                                            Result.failure(IllegalStateException("回應格式無法解析：${se.message}", se)),
                                        )
                                    }
                                    return
                                }
                                if (!continuation.isCancelled) {
                                    continuation.resume(Result.success(parsed))
                                }
                            }
                        }
                    },
                )
            }
        }

        /**
         * Returns a live [HttpAiTutorClient] if [configuredBaseUrl] is a valid `http://` or
         * `https://` URL, otherwise safely falls back to [OfflineMockAiTutorClient].
         */
        fun createOrOfflineFallback(configuredBaseUrl: String?): AiTutorClient {
            val trimmed = configuredBaseUrl?.trim().orEmpty()
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                HttpAiTutorClient(baseUrl = trimmed)
            } else {
                OfflineMockAiTutorClient()
            }
        }
    }
}
