package com.daytive.linktive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal const val UNCOLLECTED = "uncollected"

internal data class BrowseFilters(
    val spaceId: String? = null,
    val collectionId: String? = null,
    val tag: String? = null,
    val savedFilterId: String? = null,
    val favorites: Boolean = false,
) {
    companion object {
        val Saver = listSaver<BrowseFilters, String>(
            save = {
                listOf(it.spaceId.orEmpty(), it.collectionId.orEmpty(), it.tag.orEmpty(),
                    it.savedFilterId.orEmpty(), it.favorites.toString())
            },
            restore = { values ->
                val (space, collection, tag, filter, favorites) = values
                BrowseFilters(space.ifEmpty { null }, collection.ifEmpty { null }, tag.ifEmpty { null },
                    filter.ifEmpty { null }, favorites.toBoolean())
            },
        )
    }
}

internal fun filterBookmarks(
    bookmarks: List<Bookmark>,
    filters: BrowseFilters,
    spaceId: String?,
    collections: List<BookmarkCollection>,
    localQuery: String = "",
): List<Bookmark> {
    val collectionIds = filters.collectionId?.takeUnless { it == UNCOLLECTED }?.let { id ->
        val children = collections.groupBy(BookmarkCollection::parentId)
        val matches = mutableSetOf(id)
        val remaining = ArrayDeque(listOf(id))
        while (remaining.isNotEmpty()) {
            for (child in children[remaining.removeFirst()].orEmpty()) {
                if (matches.add(child.id)) remaining.add(child.id)
            }
        }
        matches
    }
    val terms = localQuery.split(Regex("\\s+")).filter(String::isNotBlank)
    return bookmarks.filter { item ->
        (spaceId == null || item.spaceId == spaceId) &&
            (collectionIds == null || item.collectionId in collectionIds) &&
            (filters.collectionId != UNCOLLECTED || item.collectionId == null) &&
            (filters.tag == null || item.tagNames.any { it.equals(filters.tag, ignoreCase = true) }) &&
            (!filters.favorites || item.favorite) &&
            terms.all { term ->
                listOf(item.title, item.url, item.tags, item.collectionName, item.description, item.note)
                    .any { it.contains(term, ignoreCase = true) }
            }
    }
}

private data class SearchResult(
    val bookmarks: List<Bookmark>? = null,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
)

@Composable
internal fun BrowsePage(
    library: LibraryRepository,
    spaces: List<Space>,
    bookmarks: List<Bookmark>,
    collections: List<BookmarkCollection>,
    savedFilters: List<SavedFilter>,
    savedFilter: SavedFilter?,
    browseSpace: String?,
    filters: BrowseFilters,
    onFilters: (BrowseFilters) -> Unit,
    preferences: LibraryPreferences,
    onOrder: (BookmarkOrder) -> Unit,
    query: String,
    state: LazyListState,
    isSearch: Boolean,
    serverUnavailable: Boolean,
    lastSync: Long,
    onOpen: (Bookmark) -> Unit,
    onDetails: (Bookmark) -> Unit,
) {
    val spaceIds = remember(spaces, browseSpace) { browseSpace?.let(::listOf) ?: spaces.map(Space::id) }
    val allCollections = remember(collections, bookmarks) {
        val inferred = bookmarks.mapNotNull {
            if (it.collectionId == null || it.collectionName.isBlank()) null
            else BookmarkCollection(it.collectionId, it.collectionName, null, it.spaceId)
        }
        (collections + inferred).distinctBy { it.spaceId to it.id }
    }
    val tagChoices = remember(bookmarks, browseSpace) {
        bookmarks.asSequence().filter { browseSpace == null || it.spaceId == browseSpace }
            .flatMap { it.tagNames.asSequence() }
            .distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER).toList()
    }
    val needsSearch = savedFilter != null || (query.isNotBlank() && spaceIds.isNotEmpty())
    var search by remember(query, spaceIds, savedFilter, serverUnavailable, lastSync) {
        mutableStateOf(SearchResult(loading = needsSearch && !serverUnavailable, unavailable = needsSearch && serverUnavailable))
    }
    LaunchedEffect(query, spaceIds, savedFilter, serverUnavailable, lastSync) {
        if (!needsSearch || serverUnavailable) return@LaunchedEffect
        try {
            if (query.isNotBlank()) delay(300)
            val results = if (savedFilter == null) {
                library.search(query, spaceIds)
            } else {
                val matchingFilter = library.search(savedFilter.query, spaceIds)
                if (query.isBlank() || matchingFilter.isEmpty()) matchingFilter else {
                    val ids = matchingFilter.map(Bookmark::id).toSet()
                    library.search(query, spaceIds).filter { it.id in ids }
                }
            }
            search = SearchResult(bookmarks = results)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            search = SearchResult(unavailable = true)
        }
    }
    val source = search.bookmarks ?: if (savedFilter == null) bookmarks else emptyList()
    val visible = remember(source, filters, browseSpace, query, search.bookmarks, allCollections, preferences.order, isSearch) {
        val matching = filterBookmarks(source, filters, browseSpace, allCollections, query.takeIf { search.bookmarks == null }.orEmpty())
        if (isSearch && query.isNotBlank()) matching else preferences.order.sort(matching)
    }
    BrowseControls(filters, onFilters, spaces, allCollections, tagChoices, savedFilters,
        order = preferences.order.takeUnless { isSearch }, onOrder = onOrder)
    BookmarkList(
        bookmarks = visible,
        spaces = spaces,
        showSpace = browseSpace == null,
        preferences = preferences,
        state = state,
        searching = search.loading,
        offline = query.isNotBlank() && (search.unavailable || spaceIds.isEmpty()),
        requiresServer = savedFilter != null && search.unavailable,
        hasCriteria = filters != BrowseFilters(),
        isSearch = isSearch,
        onOpen = onOpen,
        onDetails = onDetails,
    )
}

@Composable
internal fun SearchInput(
    query: String,
    onQuery: (String) -> Unit,
    requestFocus: Boolean,
    onFocusRequested: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focus.requestFocus()
            withFrameNanos { }
            keyboard?.show()
            onFocusRequested()
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
        label = { Text("검색어") },
        placeholder = { Text("제목, 주소, 태그 검색") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = {
                    onQuery("")
                    focus.requestFocus()
                    keyboard?.show()
                }) { Icon(Icons.Filled.Close, "검색어 지우기") }
            }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
    )
}

@Composable
internal fun BrowseControls(
    filters: BrowseFilters,
    onFilters: (BrowseFilters) -> Unit,
    spaces: List<Space>,
    collections: List<BookmarkCollection>,
    tags: List<String>,
    savedFilters: List<SavedFilter>,
    order: BookmarkOrder?,
    onOrder: (BookmarkOrder) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val space = spaces.firstOrNull { it.id == filters.spaceId }
    val savedFilter = savedFilters.firstOrNull { it.id == filters.savedFilterId }
    val chosenSpaceId = space?.id ?: savedFilter?.spaceId
    val choices = remember(collections, spaces, chosenSpaceId) {
        collections.groupBy(BookmarkCollection::spaceId).flatMap { (spaceId, entries) ->
            if (chosenSpaceId != null && chosenSpaceId != spaceId) return@flatMap emptyList()
            val prefix = if (chosenSpaceId == null && spaces.size > 1) {
                spaces.firstOrNull { it.id == spaceId }?.let { "${it.name} · " }.orEmpty()
            } else ""
            collectionChoices(entries).map { (id, path) -> id to (prefix + path) }
        }.sortedBy { it.second }
    }
    val collectionName = if (filters.collectionId == UNCOLLECTED) "미분류"
        else choices.firstOrNull { it.first == filters.collectionId }?.second
    val selected = listOfNotNull(space?.name, collectionName, filters.tag?.let { "#$it" }, savedFilter?.name,
        "즐겨찾기".takeIf { filters.favorites })
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { open = true }) {
                    Text(if (selected.isEmpty()) "필터" else "필터 (${selected.size})")
                }
            }
            if (order != null) {
                ChoiceMenu("정렬 · ${order.label}", BookmarkOrder.entries.map { it.name to it.label }) { value ->
                    BookmarkOrder.entries.firstOrNull { it.name == value }?.let(onOrder)
                }
            }
        }
        if (selected.isNotEmpty()) {
            Text(
                selected.joinToString(" · "),
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("북마크 필터") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("소속", style = MaterialTheme.typography.labelLarge)
                ChoiceMenu(space?.name ?: "전체 소속", spaces.map { it.id to it.name }, "전체 소속") {
                    if (it != filters.spaceId) onFilters(BrowseFilters(spaceId = it, favorites = filters.favorites))
                }
                Text("컬렉션", style = MaterialTheme.typography.labelLarge)
                ChoiceMenu(collectionName ?: "전체 컬렉션", listOf(UNCOLLECTED to "미분류") + choices, "전체 컬렉션") {
                    onFilters(filters.copy(collectionId = it))
                }
                Text("태그", style = MaterialTheme.typography.labelLarge)
                ChoiceMenu(filters.tag?.let { "#$it" } ?: "전체 태그", tags.map { it to "#$it" }, "전체 태그") {
                    onFilters(filters.copy(tag = it))
                }
                Text("저장 필터", style = MaterialTheme.typography.labelLarge)
                val filterChoices = savedFilters.filter { space == null || space.id == it.spaceId }.map { filter ->
                    val name = if (space == null && spaces.size > 1) {
                        listOfNotNull(spaces.firstOrNull { it.id == filter.spaceId }?.name, filter.name).joinToString(" · ")
                    } else filter.name
                    filter.id to name
                }
                ChoiceMenu(savedFilter?.name ?: "사용 안 함", filterChoices, "사용 안 함") { id ->
                    val next = savedFilters.firstOrNull { it.id == id }
                    val collectionId = filters.collectionId
                    val collectionInScope = next == null || collectionId == UNCOLLECTED ||
                        collections.any { it.id == collectionId && it.spaceId == next.spaceId }
                    onFilters(filters.copy(savedFilterId = id, collectionId = collectionId.takeIf { collectionInScope }))
                }
                FilterChip(selected = filters.favorites, onClick = { onFilters(filters.copy(favorites = !filters.favorites)) },
                    label = { Text("즐겨찾기") })
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("완료") } },
        dismissButton = {
            TextButton(enabled = filters != BrowseFilters(), onClick = { onFilters(BrowseFilters()) }) { Text("초기화") }
        },
    )
}

@Composable
internal fun BookmarkList(
    bookmarks: List<Bookmark>,
    spaces: List<Space>,
    showSpace: Boolean,
    preferences: LibraryPreferences,
    state: LazyListState,
    searching: Boolean,
    offline: Boolean,
    requiresServer: Boolean,
    hasCriteria: Boolean,
    isSearch: Boolean,
    onOpen: (Bookmark) -> Unit,
    onDetails: (Bookmark) -> Unit,
) {
    val spaceNames = remember(spaces) { spaces.associate { it.id to it.name } }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (isSearch) 20.dp else 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "heading") {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(if (isSearch) "검색 결과" else "저장한 링크", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                if (!requiresServer) {
                    Text(if (offline) "기기 검색 · ${bookmarks.size}개" else "${bookmarks.size}개",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (!searching && bookmarks.isEmpty()) item(key = "empty") {
            when {
                requiresServer -> EmptyMessage(Icons.Filled.Info, "저장 필터를 불러올 수 없습니다",
                    "서버 연결을 확인하거나 다른 필터를 선택해 주세요.")
                isSearch || hasCriteria -> EmptyMessage(Icons.Filled.Search, "조건에 맞는 북마크가 없습니다",
                    "검색어나 필터를 바꿔 보세요.")
                else -> EmptyMessage(Icons.AutoMirrored.Filled.List, "저장된 링크가 없습니다",
                    "링크를 추가하거나 다른 앱에서 linktive로 공유해 보세요.")
            }
        }
        items(bookmarks, key = { "bookmark-${it.id}" }) { bookmark ->
            BookmarkCard(
                bookmark = bookmark,
                spaceName = spaceNames[bookmark.spaceId].takeIf { showSpace },
                preferences = preferences,
                onOpen = { onOpen(bookmark) },
                onDetails = { onDetails(bookmark) },
            )
        }
    }
}

@Composable
private fun BookmarkCard(
    bookmark: Bookmark,
    spaceName: String?,
    preferences: LibraryPreferences,
    onOpen: () -> Unit,
    onDetails: () -> Unit,
) {
    val fields = preferences.fields
    Card(
        onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(19.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, top = 14.dp, end = 8.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DomainMark(bookmark.domainLabel)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(bookmark.title.ifBlank { bookmark.domainLabel }, Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (bookmark.favorite) {
                        Icon(Icons.Filled.Star, "즐겨찾기", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                val collection = bookmark.collectionName.takeIf { BookmarkField.Collection in fields && it.isNotBlank() }
                BookmarkMetadata(listOfNotNull(bookmark.domainLabel, spaceName, collection).joinToString(" · "), maxLines = 1)
                if (BookmarkField.Description in fields && bookmark.description.isNotBlank()) BookmarkMetadata(bookmark.description)
                if (BookmarkField.Tags in fields && bookmark.tags.isNotBlank()) {
                    Text(bookmark.tags, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (BookmarkField.Note in fields && bookmark.note.isNotBlank()) BookmarkMetadata("메모 · ${bookmark.note}")
            }
            if (preferences.opening == BookmarkOpening.Website) {
                IconButton(onClick = onDetails) { Icon(Icons.Filled.Info, "북마크 상세 열기", tint = MaterialTheme.colorScheme.primary) }
            } else {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(end = 6.dp).size(18.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun BookmarkMetadata(value: String, maxLines: Int = 2) {
    Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
