package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.CategoryDao
import com.chronicle.journal.core.database.CategoryEntity
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.EntryTagCrossRef
import com.chronicle.journal.core.database.JournalEntryDao
import com.chronicle.journal.core.database.TagDao
import com.chronicle.journal.core.database.TagEntity
import com.chronicle.journal.domain.model.Category
import com.chronicle.journal.domain.model.CategoryWithCount
import com.chronicle.journal.domain.model.Tag
import com.chronicle.journal.domain.model.TagWithCount
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomOrganizationRepository(
    private val database: ChronicleDatabase,
    private val tagDao: TagDao,
    private val categoryDao: CategoryDao,
    private val entryDao: JournalEntryDao,
    private val clockProvider: ClockProvider,
) : OrganizationRepository {

    override fun observeTagsWithCounts(): Flow<List<TagWithCount>> =
        tagDao.observeAllWithCounts().map { rows ->
            rows.map { row ->
                TagWithCount(
                    tag = Tag(
                        id = ChronicleId(row.id),
                        name = row.name,
                        createdAtUtc = Instant.ofEpochMilli(row.createdAtUtc),
                    ),
                    entryCount = row.entryCount,
                )
            }
        }

    override fun observeTagsForEntry(entryId: ChronicleId): Flow<List<Tag>> =
        tagDao.observeTagsForEntry(entryId.value).map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun createTag(name: String): RepoResult<Tag> {
        val display = cleanDisplayLabel(name)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Tag name cannot be blank."))
        val normalized = normalizeLabel(display)

        val existing = tagDao.getByNormalizedName(normalized)
        if (existing != null) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Tag '${existing.name}' already exists."),
            )
        }

        return try {
            val entity = TagEntity(
                id = ChronicleId.random().value,
                name = display,
                normalizedName = normalized,
                createdAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            tagDao.insert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun renameTag(tagId: ChronicleId, newName: String): RepoResult<Tag> {
        val display = cleanDisplayLabel(newName)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Tag name cannot be blank."))
        val normalized = normalizeLabel(display)

        val existing = tagDao.getById(tagId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Tag no longer exists."))

        val duplicate = tagDao.getByNormalizedName(normalized)
        if (duplicate != null && duplicate.id != tagId.value) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Another tag named '${duplicate.name}' already exists."),
            )
        }

        return try {
            tagDao.rename(tagId.value, display, normalized)
            RepoResult.Success(
                Tag(
                    id = tagId,
                    name = display,
                    createdAtUtc = Instant.ofEpochMilli(existing.createdAtUtc),
                ),
            )
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteTag(tagId: ChronicleId): RepoResult<Unit> {
        return try {
            tagDao.deleteById(tagId.value)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setEntryTag(
        entryId: ChronicleId,
        tagId: ChronicleId,
        assigned: Boolean,
    ): RepoResult<Unit> {
        return try {
            if (assigned) {
                tagDao.addEntryTagRef(EntryTagCrossRef(entryId = entryId.value, tagId = tagId.value))
            } else {
                tagDao.removeEntryTagRef(entryId = entryId.value, tagId = tagId.value)
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override fun observeCategoriesWithCounts(): Flow<List<CategoryWithCount>> =
        categoryDao.observeAllWithCounts().map { rows ->
            rows.map { row ->
                CategoryWithCount(
                    category = Category(
                        id = ChronicleId(row.id),
                        name = row.name,
                        createdAtUtc = Instant.ofEpochMilli(row.createdAtUtc),
                    ),
                    entryCount = row.entryCount,
                )
            }
        }

    override suspend fun getCategory(categoryId: ChronicleId): Category? =
        categoryDao.getById(categoryId.value)?.toDomain()

    override suspend fun createCategory(name: String): RepoResult<Category> {
        val display = cleanDisplayLabel(name)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Category name cannot be blank."))
        val normalized = normalizeLabel(display)

        val existing = categoryDao.getByNormalizedName(normalized)
        if (existing != null) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Category '${existing.name}' already exists."),
            )
        }

        return try {
            val entity = CategoryEntity(
                id = ChronicleId.random().value,
                name = display,
                normalizedName = normalized,
                createdAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            categoryDao.insert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun renameCategory(categoryId: ChronicleId, newName: String): RepoResult<Category> {
        val display = cleanDisplayLabel(newName)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Category name cannot be blank."))
        val normalized = normalizeLabel(display)

        val existing = categoryDao.getById(categoryId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Category no longer exists."))

        val duplicate = categoryDao.getByNormalizedName(normalized)
        if (duplicate != null && duplicate.id != categoryId.value) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Another category named '${duplicate.name}' already exists."),
            )
        }

        return try {
            categoryDao.rename(categoryId.value, display, normalized)
            RepoResult.Success(
                Category(
                    id = categoryId,
                    name = display,
                    createdAtUtc = Instant.ofEpochMilli(existing.createdAtUtc),
                ),
            )
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteCategory(categoryId: ChronicleId): RepoResult<Unit> {
        return try {
            database.withTransaction {
                entryDao.clearCategoryFromEntries(categoryId.value)
                categoryDao.deleteById(categoryId.value)
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setEntryCategory(entryId: ChronicleId, categoryId: ChronicleId?): RepoResult<Unit> {
        return try {
            entryDao.updateCategory(entryId.value, categoryId?.value)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    companion object {
        fun cleanDisplayLabel(raw: String): String? {
            val collapsed = raw.trim().replace(Regex("\\s+"), " ")
            return collapsed.takeIf { it.isNotEmpty() }
        }

        fun normalizeLabel(display: String): String =
            display.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
    }
}

private fun TagEntity.toDomain(): Tag = Tag(
    id = ChronicleId(id),
    name = name,
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
)

private fun CategoryEntity.toDomain(): Category = Category(
    id = ChronicleId(id),
    name = name,
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
)
