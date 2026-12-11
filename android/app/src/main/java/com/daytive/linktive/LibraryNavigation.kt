package com.daytive.linktive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun LibraryNavigation(
    spaces: List<Space>,
    bookmarks: List<Bookmark>,
    collections: List<BookmarkCollection>,
    savedFilters: List<SavedFilter>,
    current: BrowseFilters,
    onChoice: (BrowseFilters) -> Unit,
) {
    val collectionPaths = remember(collections, spaces) {
        collections.groupBy(BookmarkCollection::spaceId).flatMap { (spaceId, entries) ->
            val spaceName = spaces.firstOrNull { it.id == spaceId }?.name
            collectionChoices(entries).map { (id, path) ->
                Triple(spaceId, id, if (spaces.size > 1 && spaceName != null) "$spaceName · $path" else path)
            }
        }
    }
    val tags = remember(bookmarks) {
        bookmarks.flatMap { bookmark -> bookmark.tagNames.distinctBy(String::lowercase) }
            .groupBy(String::lowercase).values.sortedBy { it.first().lowercase() }
    }
    val bookmarkCounts = remember(bookmarks) { bookmarks.groupingBy { it.spaceId to it.collectionId }.eachCount() }
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
            item {
                Text("북마크 탐색", Modifier.padding(horizontal = 12.dp, vertical = 12.dp), style = MaterialTheme.typography.titleLarge)
                NavigationEntry("모든 북마크", BrowseFilters(), current, onChoice, bookmarks.size)
                NavigationEntry("즐겨찾기", BrowseFilters(favorites = true), current, onChoice, bookmarks.count { it.favorite })
                NavigationEntry("미분류", BrowseFilters(collectionId = UNCOLLECTED), current, onChoice, bookmarks.count { it.collectionId == null })
                NavigationEntry("링크 점검", BrowseFilters(brokenLinks = true), current, onChoice,
                    bookmarks.count { it.linkStatus in listOf("broken", "blocked") })
            }
            if (spaces.isNotEmpty()) {
                item { NavigationHeading("소속") }
                items(spaces, key = { "space-${it.id}" }) {
                    NavigationEntry(it.name, BrowseFilters(spaceId = it.id), current, onChoice)
                }
            }
            item { NavigationHeading("컬렉션", if (collectionPaths.isEmpty()) "컬렉션이 없습니다." else null) }
            items(collectionPaths, key = { (space, id) -> "collection-$space-$id" }) { (space, id, label) ->
                NavigationEntry(label, BrowseFilters(spaceId = space, collectionId = id), current, onChoice, bookmarkCounts[space to id] ?: 0)
            }
            item { NavigationHeading("저장 필터", if (savedFilters.isEmpty()) "저장 필터가 없습니다." else null) }
            items(savedFilters, key = { "filter-${it.spaceId}-${it.id}" }) { filter ->
                val workspace = spaces.firstOrNull { it.id == filter.spaceId }?.name?.takeIf { spaces.size > 1 }
                val title = listOfNotNull(workspace, filter.name).joinToString(" · ")
                NavigationEntry(title, BrowseFilters(spaceId = filter.spaceId, savedFilterId = filter.id), current, onChoice)
            }
            item { NavigationHeading("태그", if (tags.isEmpty()) "태그가 없습니다." else null) }
            items(tags, key = { "tag-${it.first().lowercase()}" }) { occurrences ->
                NavigationEntry("#${occurrences.first()}", BrowseFilters(tag = occurrences.first()), current, onChoice, occurrences.size)
            }
        }
    }
}

@Composable
private fun NavigationHeading(title: String, empty: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(top = 10.dp))
        Text(title, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium)
        empty?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun NavigationEntry(label: String, filters: BrowseFilters, current: BrowseFilters,
                            onChoice: (BrowseFilters) -> Unit, count: Int? = null) {
    NavigationDrawerItem(
        label = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.weight(1f))
                count?.let { Text(it.toString(), style = MaterialTheme.typography.bodySmall) }
            }
        },
        selected = filters == current,
        onClick = { onChoice(filters) },
    )
}
