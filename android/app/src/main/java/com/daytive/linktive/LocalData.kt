package com.daytive.linktive

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

@Entity(tableName = "spaces")
data class Space(@PrimaryKey val id: String, val name: String, val role: String) {
    val writable get() = role == "owner" || role == "editor"
}

@Entity(tableName = "bookmarks")
data class Bookmark(
    @PrimaryKey val id: String,
    val spaceId: String,
    val url: String,
    val title: String,
    val tags: String,
    val createdAt: String,
    val collectionId: String? = null,
    @ColumnInfo(defaultValue = "''") val collectionName: String = "",
    @ColumnInfo(defaultValue = "''") val description: String = "",
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "''") val updatedAt: String = "",
    val tagsJson: String? = null,
    @ColumnInfo(defaultValue = "'unknown'") val linkStatus: String = "unknown",
    @ColumnInfo(defaultValue = "''") val archiveStatus: String = "",
) {
    val tagNames: List<String>
        get() = tagsJson?.let(::decodeTags) ?: tags.split(" · ").filter(String::isNotBlank)
}

@Entity(tableName = "bookmark_collections", primaryKeys = ["spaceId", "id"])
data class BookmarkCollection(val id: String, val name: String, val parentId: String?, val spaceId: String)

@Entity(tableName = "saved_filters", primaryKeys = ["spaceId", "id"])
data class SavedFilter(val id: String, val name: String, val query: String, val spaceId: String)

fun decodeTags(value: String): List<String> {
    val array = JSONArray(value)
    return List(array.length()) { array.getString(it) }
}

@Entity(tableName = "pending_shares")
data class PendingShare(
    @PrimaryKey val id: String,
    val spaceId: String?,
    val url: String,
    val title: String,
    val createdAt: Long,
    val issue: String? = null,
    val collectionId: String? = null,
    val tagsJson: String? = null,
)

@Dao
abstract class LibraryDao {
    @Query("SELECT * FROM spaces ORDER BY name COLLATE NOCASE, id")
    abstract fun observeSpaces(): Flow<List<Space>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC, id")
    abstract fun observeBookmarks(): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmark_collections ORDER BY name COLLATE NOCASE, id")
    abstract fun observeCollections(): Flow<List<BookmarkCollection>>

    @Query("SELECT * FROM saved_filters ORDER BY name COLLATE NOCASE, id")
    abstract fun observeSavedFilters(): Flow<List<SavedFilter>>

    @Query("SELECT * FROM pending_shares ORDER BY createdAt, id")
    abstract fun observePending(): Flow<List<PendingShare>>

    @Query("SELECT * FROM pending_shares WHERE issue IS NULL ORDER BY createdAt, id LIMIT :limit")
    abstract suspend fun pendingBatch(limit: Int): List<PendingShare>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun queue(share: PendingShare)

    @Query("UPDATE pending_shares SET spaceId = :spaceId, issue = NULL WHERE spaceId IS NULL AND (issue IS NULL OR issue = 'choose_default')")
    abstract suspend fun assignUnassigned(spaceId: String)

    @Query("UPDATE pending_shares SET spaceId = NULL, collectionId = NULL, issue = 'choose_space'")
    abstract suspend fun holdPendingForNewConnection()

    @Transaction
    open suspend fun resetConnectionData() {
        holdPendingForNewConnection()
        replaceSpaces(emptyList())
    }

    @Query("""
        SELECT name FROM bookmark_collections WHERE spaceId = :spaceId AND id = :collectionId
        UNION ALL
        SELECT collectionName FROM bookmarks WHERE spaceId = :spaceId AND collectionId = :collectionId AND collectionName <> ''
        LIMIT 1
    """)
    abstract suspend fun collectionName(spaceId: String, collectionId: String): String?

    @Query("SELECT * FROM bookmarks WHERE spaceId = :spaceId AND id = :id")
    abstract suspend fun findBookmark(spaceId: String, id: String): Bookmark?

    @Query("""
        UPDATE pending_shares SET id = :requestId, spaceId = :spaceId, issue = NULL,
            collectionId = CASE WHEN spaceId = :spaceId THEN collectionId ELSE NULL END
        WHERE id = :id
    """)
    abstract suspend fun retarget(id: String, spaceId: String, requestId: String)

    @Query("UPDATE pending_shares SET id = :requestId, collectionId = NULL, issue = NULL WHERE id = :id AND issue = 'choose_collection'")
    abstract suspend fun clearPendingCollection(id: String, requestId: String)

    @Query("UPDATE pending_shares SET issue = :issue WHERE id = :id")
    abstract suspend fun flag(id: String, issue: String)

    @Query("DELETE FROM pending_shares WHERE id = :id")
    abstract suspend fun removePending(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putBookmarks(bookmarks: List<Bookmark>)

    @Query("DELETE FROM bookmarks WHERE id = :id AND spaceId = :spaceId")
    abstract suspend fun removeBookmark(spaceId: String, id: String)

    @Transaction
    open suspend fun finishShare(id: String, bookmark: Bookmark) {
        putBookmarks(listOf(bookmark))
        removePending(id)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putSpaces(spaces: List<Space>)

    @Query("DELETE FROM spaces")
    abstract suspend fun clearSpaces()

    @Query("DELETE FROM bookmarks WHERE NOT EXISTS (SELECT 1 FROM spaces WHERE spaces.id = bookmarks.spaceId)")
    abstract suspend fun clearInaccessibleBookmarks()

    @Query("DELETE FROM bookmark_collections WHERE spaceId NOT IN (SELECT id FROM spaces)")
    abstract suspend fun clearInaccessibleCollections()

    @Query("DELETE FROM saved_filters WHERE spaceId NOT IN (SELECT id FROM spaces)")
    abstract suspend fun clearInaccessibleFilters()

    @Transaction
    open suspend fun replaceSpaces(spaces: List<Space>) {
        clearSpaces()
        putSpaces(spaces)
        clearInaccessibleBookmarks()
        clearInaccessibleCollections()
        clearInaccessibleFilters()
    }

    @Query("DELETE FROM bookmarks WHERE spaceId = :spaceId")
    abstract suspend fun clearBookmarks(spaceId: String)

    @Query("DELETE FROM bookmark_collections WHERE spaceId = :spaceId")
    abstract suspend fun clearCollections(spaceId: String)

    @Query("DELETE FROM saved_filters WHERE spaceId = :spaceId")
    abstract suspend fun clearFilters(spaceId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putCollections(collections: List<BookmarkCollection>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putFilters(filters: List<SavedFilter>)

    @Transaction
    open suspend fun replaceWorkspaceData(
        spaceId: String,
        bookmarks: List<Bookmark>,
        collections: List<BookmarkCollection>,
        filters: List<SavedFilter>,
    ) {
        clearBookmarks(spaceId)
        clearCollections(spaceId)
        clearFilters(spaceId)
        putBookmarks(bookmarks)
        putCollections(collections)
        putFilters(filters)
    }
}

@Database(
    entities = [Space::class, Bookmark::class, PendingShare::class, BookmarkCollection::class, SavedFilter::class],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
}
