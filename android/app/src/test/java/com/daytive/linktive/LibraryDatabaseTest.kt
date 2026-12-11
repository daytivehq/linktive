package com.daytive.linktive

import android.app.Application
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LibraryDatabaseTest {
    @Test fun connectionResetKeepsPendingLinksUntilTheUserChoosesANewDestination() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = database.library()
            dao.replaceSpaces(listOf(Space("old", "Old", "owner")))
            dao.replaceWorkspaceData("old", emptyList(), listOf(BookmarkCollection("folder", "Old folder", null, "old")), emptyList())
            val pending = PendingShare("req", "old", "https://example.org/", "Queued", 1, collectionId = "folder")
            dao.queue(pending)
            dao.resetConnectionData()
            dao.replaceSpaces(listOf(Space("new", "New", "owner")))
            dao.assignUnassigned("new")

            assertEquals(emptyList<BookmarkCollection>(), dao.observeCollections().first())
            assertEquals(listOf(pending.copy(spaceId = null, collectionId = null, issue = "choose_space")), dao.observePending().first())
            assertEquals(emptyList<PendingShare>(), dao.pendingBatch(10))

            dao.retarget("req", "new", "new-req")
            assertEquals(listOf(pending.copy(id = "new-req", spaceId = "new", collectionId = null)), dao.pendingBatch(10))
        } finally {
            database.close()
        }
    }

    @Test fun upgradesTheOriginalAppWithoutLosingPendingSharesOrCachedBookmarks() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "original-library.db"
        val oldDatabase = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        oldDatabase.use { database ->
            database.execSQL("CREATE TABLE spaces (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, role TEXT NOT NULL)")
            database.execSQL("""
                CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, spaceId TEXT NOT NULL, url TEXT NOT NULL,
                    title TEXT NOT NULL, tags TEXT NOT NULL, createdAt TEXT NOT NULL)
            """.trimIndent())
            database.execSQL("""
                CREATE TABLE pending_shares (id TEXT NOT NULL PRIMARY KEY, spaceId TEXT, url TEXT NOT NULL,
                    title TEXT NOT NULL, createdAt INTEGER NOT NULL, issue TEXT)
            """.trimIndent())
            database.execSQL("INSERT INTO spaces VALUES ('chosen', 'Mobile', 'owner')")
            database.execSQL("INSERT INTO bookmarks VALUES ('cached', 'chosen', 'https://example.org/', 'Cached', 'dev', '2026-11-26')")
            database.execSQL("INSERT INTO pending_shares VALUES ('request', 'chosen', 'https://example.org/new', 'New', 1, NULL)")
            database.version = 1
        }
        val database = Room.databaseBuilder(context, LibraryDatabase::class.java, name).build()
        try {
            val dao = database.library()
            assertEquals(listOf("dev"), dao.observeBookmarks().first().single().tagNames)
            assertEquals(PendingShare("request", "chosen", "https://example.org/new", "New", 1), dao.pendingBatch(30).single())
            assertEquals(emptyList<BookmarkCollection>(), dao.observeCollections().first())
            assertEquals(emptyList<SavedFilter>(), dao.observeSavedFilters().first())
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun browsingDataIsReplacedPerWorkspaceAndRemovedWhenAccessIsLost() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val database = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val personal = Space("personal", "Personal", "owner")
        val work = Space("work", "Work", "viewer")
        val collection = BookmarkCollection("personal-collection", "Android", null, personal.id)
        val shared = BookmarkCollection("work-collection", "Research", null, work.id)
        val saved = SavedFilter("work-filter", "Favorites", "is:favorite", work.id)
        try {
            val dao = database.library()
            dao.replaceSpaces(listOf(personal, work))
            dao.replaceWorkspaceData(personal.id, emptyList(), listOf(collection), emptyList())
            dao.replaceWorkspaceData(work.id, emptyList(), listOf(shared), listOf(saved))
            assertEquals(listOf(collection, shared), dao.observeCollections().first())
            assertEquals(listOf(saved), dao.observeSavedFilters().first())

            val renamed = collection.copy(name = "Development")
            dao.replaceWorkspaceData(personal.id, emptyList(), listOf(renamed), emptyList())
            assertEquals(listOf(renamed, shared), dao.observeCollections().first())
            dao.replaceSpaces(listOf(personal))
            assertEquals(listOf(renamed), dao.observeCollections().first())
            assertEquals(emptyList<SavedFilter>(), dao.observeSavedFilters().first())
        } finally {
            database.close()
        }
    }

    @Test fun keepsTheOfflineShareAndCacheUntilTheServerReturns() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "offline-queue-test.db"
        val space = Space("chosen", "Mobile", "owner")
        val cached = Bookmark("cache-id", space.id, "https://example.org/cached", "Cached", "dev", "2026-11-26")
        val pending = PendingShare("request-id", space.id, "https://example.org/share", "Shared", 1)

        suspend fun useLibrary(action: suspend (LibraryDao) -> Unit) {
            val database = Room.databaseBuilder(context, LibraryDatabase::class.java, databaseName).build()
            try {
                action(database.library())
            } finally {
                database.close()
            }
        }

        try {
            useLibrary { library ->
                library.replaceSpaces(listOf(space))
                library.putBookmarks(listOf(cached))
                library.queue(pending)
                library.queue(pending)
            }
            useLibrary { library ->
                assertEquals(listOf(pending), library.pendingBatch(30))
                assertEquals(listOf(cached), library.observeBookmarks().first())
                val saved = Bookmark("server-id", space.id, pending.url, pending.title, "", "2026-11-27")
                library.finishShare(pending.id, saved)
                assertEquals(emptyList<PendingShare>(), library.pendingBatch(30))
                assertEquals(listOf(saved, cached), library.observeBookmarks().first())
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
        Unit
    }
}
