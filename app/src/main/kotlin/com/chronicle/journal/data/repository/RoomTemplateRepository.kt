package com.chronicle.journal.data.repository

import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.JournalTemplateEntity
import com.chronicle.journal.core.database.TemplateDao
import com.chronicle.journal.core.database.TemplateVersionEntity
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.TemplateRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomTemplateRepository(
    private val templateDao: TemplateDao,
    private val clockProvider: ClockProvider,
) : TemplateRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override fun observeTemplates(): Flow<List<JournalTemplate>> =
        templateDao.observeTemplates().map { list ->
            list.mapNotNull { entity ->
                val latest = templateDao.getLatestVersion(entity.id) ?: return@mapNotNull null
                entity.toDomain(latest, json)
            }
        }

    override suspend fun getTemplate(id: ChronicleId): JournalTemplate? {
        val entity = templateDao.getTemplateById(id.value) ?: return null
        val latest = templateDao.getLatestVersion(entity.id) ?: return null
        return entity.toDomain(latest, json)
    }

    override suspend fun createTemplate(
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Template name cannot be empty."))
        }
        val existingWithName = templateDao.getTemplateByName(cleanName)
        if (existingWithName != null) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("A template named '$cleanName' already exists."),
            )
        }

        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val templateId = ChronicleId.random().value
            val cleanPrompts = prompts.map { it.trim() }.filter { it.isNotEmpty() }
            val template = JournalTemplateEntity(
                id = templateId,
                name = cleanName,
                defaultEntryType = defaultEntryType.stableId,
                latestVersion = 1,
                createdAtUtc = now,
                updatedAtUtc = now,
            )
            val version = TemplateVersionEntity(
                id = ChronicleId.random().value,
                templateId = templateId,
                versionNumber = 1,
                markdownContent = markdownContent,
                promptsJson = json.encodeToString(cleanPrompts),
                createdAtUtc = now,
            )
            templateDao.saveTemplateWithVersion(template, version)
            RepoResult.Success(template.toDomain(version, json))
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun updateTemplate(
        id: ChronicleId,
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Template name cannot be empty."))
        }
        val existing = templateDao.getTemplateById(id.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Template no longer exists."))

        val duplicate = templateDao.getTemplateByName(cleanName)
        if (duplicate != null && duplicate.id != id.value) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Another template named '$cleanName' already exists."),
            )
        }

        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val nextVersionNumber = existing.latestVersion + 1
            val cleanPrompts = prompts.map { it.trim() }.filter { it.isNotEmpty() }
            val updated = existing.copy(
                name = cleanName,
                defaultEntryType = defaultEntryType.stableId,
                latestVersion = nextVersionNumber,
                updatedAtUtc = now,
            )
            val newVersion = TemplateVersionEntity(
                id = ChronicleId.random().value,
                templateId = existing.id,
                versionNumber = nextVersionNumber,
                markdownContent = markdownContent,
                promptsJson = json.encodeToString(cleanPrompts),
                createdAtUtc = now,
            )
            templateDao.saveTemplateWithVersion(updated, newVersion)
            RepoResult.Success(updated.toDomain(newVersion, json))
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteTemplate(id: ChronicleId): RepoResult<Unit> {
        return try {
            templateDao.deleteTemplate(id.value)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }
}

private fun JournalTemplateEntity.toDomain(
    version: TemplateVersionEntity,
    json: Json,
): JournalTemplate {
    val prompts = runCatching { json.decodeFromString<List<String>>(version.promptsJson) }
        .getOrDefault(emptyList())
    return JournalTemplate(
        id = ChronicleId(id),
        name = name,
        defaultEntryType = EntryType.fromStableId(defaultEntryType),
        latestVersion = latestVersion,
        markdownContent = version.markdownContent,
        prompts = prompts,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )
}
