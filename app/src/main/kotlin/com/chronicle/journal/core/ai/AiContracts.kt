package com.chronicle.journal.core.ai

import com.chronicle.journal.core.common.ChronicleId

/**
 * Phase 7 AI architecture contracts.
 * AI is strictly disabled by default; no models or inference implementations exist in Phase 0.
 */
enum class SummaryScope {
    ENTRY,
    WEEK,
    MONTH,
    CHAPTER,
    YEAR,
    LESSONS,
}

data class AiCapability(
    val isSupportedOnDevice: Boolean,
    val supportsOffline: Boolean,
    val modelVersion: String?,
    val unavailableReason: String? = null,
)

interface AiProvider {
    val providerId: String
    suspend fun detectCapability(): AiCapability
}

interface SummaryProvider : AiProvider {
    suspend fun summarize(
        scope: SummaryScope,
        permittedText: String,
        sourceRevisionIds: List<ChronicleId>,
    ): Result<String>
}

interface ReflectionPromptProvider : AiProvider {
    suspend fun generatePrompts(
        permittedContext: String,
        count: Int,
    ): Result<List<String>>
}

interface EmbeddingProvider : AiProvider {
    suspend fun embed(text: String): Result<FloatArray>
}

interface SemanticSearchEngine {
    suspend fun search(query: String, limit: Int): List<ChronicleId>
    suspend fun removeEntry(entryId: ChronicleId)
}

interface ModelManager {
    suspend fun isModelInstalled(modelId: String): Boolean
    suspend fun deleteModel(modelId: String): Boolean
}

interface AiPrivacyPolicy {
    fun isAiEnabled(): Boolean
    fun canProcessEntry(isLocked: Boolean, isTrashed: Boolean, isConfidential: Boolean): Boolean
}
