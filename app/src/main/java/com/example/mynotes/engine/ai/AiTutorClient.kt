package com.example.mynotes.engine.ai

/**
 * Contract for requesting structured math proof feedback from either the FastAPI proxy backend
 * or the offline deterministic demo client.
 */
interface AiTutorClient {
    /**
     * `true` when this client serves local demo data rather than calling a live backend.
     */
    val isOfflineDemo: Boolean get() = false

    suspend fun requestFeedback(request: TutorRequest): Result<TutorResponse>
}
