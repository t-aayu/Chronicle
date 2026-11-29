package com.chronicle.journal

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation 3 type-safe route keys.
 * Sensitive journal content must never be embedded in route arguments.
 */
@Serializable data object HomeShellRoute : NavKey

@Serializable
data class EditorRoute(
    val entryId: String? = null,
    val draftId: String? = null,
    val templateId: String? = null,
    val entryTypeId: String? = null,
    val chapterId: String? = null,
    val preselectedDate: String? = null,
) : NavKey

@Serializable data class ReaderRoute(val entryId: String) : NavKey
@Serializable data class RevisionHistoryRoute(val entryId: String) : NavKey
@Serializable data class ChapterDetailRoute(val chapterId: String) : NavKey

@Serializable data object TemplatesRoute : NavKey
@Serializable data object FavoritesRoute : NavKey
@Serializable data object BookmarksRoute : NavKey
@Serializable data object TagsRoute : NavKey
@Serializable data object CategoriesRoute : NavKey
@Serializable data object CollectionsRoute : NavKey
@Serializable data class TagEntriesRoute(val tagId: String, val tagName: String) : NavKey
@Serializable data class CategoryEntriesRoute(val categoryId: String, val categoryName: String) : NavKey
@Serializable data class CollectionEntriesRoute(val collectionId: String, val collectionTitle: String) : NavKey
@Serializable data object ArchiveRoute : NavKey
@Serializable data object TrashRoute : NavKey
@Serializable data object ReflectionsRoute : NavKey
@Serializable data object LessonsRoute : NavKey
@Serializable data object DecisionsRoute : NavKey
@Serializable data class DecisionDetailRoute(val decisionId: String) : NavKey
@Serializable data object FutureLettersRoute : NavKey
@Serializable data object SearchRoute : NavKey
@Serializable data object StatisticsRoute : NavKey
@Serializable data object MilestonesRoute : NavKey
@Serializable data object BackupRestoreRoute : NavKey
@Serializable data object SettingsRoute : NavKey
