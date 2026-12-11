package com.daytive.linktive

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkBrowseTest {
    @Test fun detailUsesTheCollectionIdWhenAnOlderServerOmitsTheName() {
        val folder = BookmarkCollection("folder", "Reference", null, "personal")
        val bookmark = bookmark("sample").copy(collectionId = folder.id)
        assertEquals("Reference", bookmark.collectionLabel(listOf(folder)))
        assertEquals("컬렉션 이름을 불러올 수 없습니다.", bookmark.collectionLabel(emptyList()))
        assertEquals("미분류", bookmark.copy(collectionId = null).collectionLabel(listOf(folder)))
    }

    @Test fun parentCollectionIncludesNestedBookmarksAndCombinesWithTagAndFavorite() {
        val root = BookmarkCollection("root", "Reference", null, "personal")
        val child = BookmarkCollection("child", "Development", root.id, root.spaceId)
        val grandchild = BookmarkCollection("grandchild", "Android", child.id, root.spaceId)
        val match = bookmark("match").copy(collectionId = grandchild.id, favorite = true, tags = "Android")
        val differentTag = match.copy(id = "similar", tags = "Android Apps")
        val notFavorite = match.copy(id = "not-favorite", favorite = false)
        val differentSpace = match.copy(id = "outside", spaceId = "work")
        val uncollected = match.copy(id = "uncollected", collectionId = null)
        val bookmarks = listOf(match, differentTag, notFavorite, differentSpace, uncollected)
        val collections = listOf(root, child, grandchild)

        assertEquals(
            listOf(match),
            filterBookmarks(bookmarks, BrowseFilters(collectionId = root.id, tag = "android", favorites = true),
                root.spaceId, collections),
        )
        assertEquals(
            listOf(uncollected),
            filterBookmarks(bookmarks, BrowseFilters(collectionId = UNCOLLECTED), root.spaceId, collections),
        )
    }

    @Test fun sortHandlesLegacyDatesAndSubsecondTimestamps() {
        val legacy = bookmark("legacy", "2026-11-27").copy(title = "Zebra")
        val earlier = bookmark("earlier", "2026-11-27T10:00:00.002Z").copy(title = "apple")
        val later = bookmark("later", "2026-11-27T10:00:00.01Z").copy(title = "Banana")
        val bookmarks = listOf(earlier, legacy, later)

        assertEquals(listOf(later, earlier, legacy), BookmarkOrder.Newest.sort(bookmarks))
        assertEquals(listOf(legacy, earlier, later), BookmarkOrder.Oldest.sort(bookmarks))
        assertEquals(listOf(earlier, later, legacy), BookmarkOrder.Title.sort(bookmarks))
    }

    private fun bookmark(id: String, createdAt: String = "2026-11-27T00:00:00Z") =
        Bookmark(id, "personal", "https://example.org/$id", id, "", createdAt)
}
