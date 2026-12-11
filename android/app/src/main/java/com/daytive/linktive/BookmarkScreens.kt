package com.daytive.linktive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookmarkDetails(
    library: LibraryRepository,
    bookmark: Bookmark,
    space: Space?,
    collections: List<BookmarkCollection>,
    busy: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFavorite: () -> Unit,
    onCheckLink: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val writable = space?.writable == true
    var confirmDelete by rememberSaveable(bookmark.id) { mutableStateOf(false) }
    var articleOpen by rememberSaveable(bookmark.id) { mutableStateOf(false) }
    val openLink = { openBookmarkUri(bookmark.url, uriHandler, onMessage) }

    Column {
        TabRow(selectedTabIndex = if (articleOpen) 1 else 0) {
            Tab(selected = !articleOpen, onClick = { articleOpen = false }, text = { Text("세부정보") })
            Tab(selected = articleOpen, onClick = { articleOpen = true }, text = { Text("아카이빙 본문") })
        }
        if (articleOpen) {
            ArticleScreen(library, bookmark, writable)
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = ScreenPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                bookmarkInformation(
                    identity = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                            DomainMark(bookmark.domainLabel)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(bookmark.title.ifBlank { bookmark.domainLabel }, style = MaterialTheme.typography.headlineSmall)
                                Text(bookmark.url, Modifier.clickable(onClick = openLink).padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.primary)
                                val linkStatus = when (bookmark.linkStatus) {
                                    "ok" -> "정상 링크"
                                    "broken" -> "끊어진 링크"
                                    "blocked" -> "접근이 차단된 링크"
                                    else -> null
                                }
                                linkStatus?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                                if (writable) SecondaryButton(onCheckLink, enabled = !busy) { Text("링크 상태 확인") }
                            }
                            if (bookmark.favorite) Icon(Icons.Filled.Star, "즐겨찾기", Modifier.size(18.dp), tint = favoriteColor)
                        }
                    },
                    collection = { ValueBox(bookmark.collectionLabel(collections)) },
                    description = { ValueBox(bookmark.description.ifBlank { "설명이 없습니다." }) },
                    note = { ValueBox(bookmark.note.ifBlank { "메모가 없습니다." }, note = true) },
                    tags = {
                        if (bookmark.tagNames.isEmpty()) Text("태그가 없습니다.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            bookmark.tagNames.forEach { tag ->
                                Text("#$tag", Modifier.background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.extraSmall)
                                    .padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    },
                )
                item {
                    Section(emphasized = true) {
                        Text(when (bookmark.archiveStatus) {
                            "ready" -> "아카이빙 본문이 저장되었습니다."
                            "pending" -> "아카이빙 중입니다."
                            "failed" -> "아카이빙에 실패했습니다."
                            else -> "아직 아카이빙 본문이 없습니다."
                        }, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { articleOpen = true }) {
                            Text(if (bookmark.archiveStatus == "ready") "본문 읽기" else "클리핑 보기")
                        }
                    }
                }
                item {
                    Section(divided = true) {
                        BookmarkDates(bookmark)
                        space?.let { Text(if (writable) it.name else "${it.name} · 읽기 전용 소속",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            HorizontalDivider()
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = ScreenGutter, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (writable) {
                    val editable = !busy && bookmark.updatedAt.isNotBlank()
                    TextButton(onFavorite, enabled = editable) { Text(if (bookmark.favorite) "즐겨찾기 해제" else "즐겨찾기") }
                    TextButton(onEdit, enabled = editable) { Text("편집") }
                    TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                        Text("삭제", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("linktive", bookmark.url))
                    onMessage("링크를 복사했습니다.")
                }) { Text("주소 복사") }
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, bookmark.url)
                    context.startActivity(Intent.createChooser(intent, "링크 공유"))
                }) { Text("공유") }
                PrimaryButton(onClick = openLink) { Text("원본 링크 열기") }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDelete("북마크를 삭제할까요?", "서버에 저장된 북마크와 연결된 보관본이 삭제됩니다.",
            onCancel = { confirmDelete = false }, onConfirm = { confirmDelete = false; onDelete() })
    }
}

private fun LazyListScope.bookmarkInformation(
    identity: @Composable () -> Unit,
    collection: @Composable () -> Unit,
    description: @Composable () -> Unit,
    note: @Composable () -> Unit,
    tags: @Composable () -> Unit,
) {
    item("identity") { identity() }
    item("collection") { InformationField("컬렉션", collection) }
    item("description") { InformationField("설명", description) }
    item("note") { InformationField("메모", note) }
    item("tags") { InformationField("태그", tags) }
}

@Composable
private fun InformationField(label: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun ValueBox(value: String, note: Boolean = false) {
    Text(value, Modifier.fillMaxWidth()
        .background(if (note) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            MaterialTheme.shapes.small)
        .padding(12.dp), style = MaterialTheme.typography.bodyMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookmarkDates(bookmark: Bookmark) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((label, date) in listOf("추가일" to bookmark.createdAt, "수정일" to bookmark.updatedAt)) {
            if (date.isNotBlank()) Text("$label · ${date.take(10)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun Bookmark.collectionLabel(collections: List<BookmarkCollection>): String {
    val id = collectionId ?: return "미분류"
    return collectionName.ifBlank {
        collections.firstOrNull { it.id == id && it.spaceId == spaceId }?.name ?: "컬렉션 이름을 불러올 수 없습니다."
    }
}

@Composable
private fun ArticleScreen(library: LibraryRepository, bookmark: Bookmark, writable: Boolean) {
    var article by remember(bookmark.id) { mutableStateOf<BookmarkedArticle?>(null) }
    var paragraphs by remember(bookmark.id) { mutableStateOf(emptyList<String>()) }
    var error by remember(bookmark.id) { mutableStateOf<String?>(null) }
    var loading by remember(bookmark.id) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    suspend fun load(create: Boolean = false) {
        loading = true
        error = null
        try {
            val loaded = library.article(bookmark, create)
            paragraphs = if (loaded.status == "ready") withContext(Dispatchers.Default) {
                loaded.text.ifBlank {
                    HtmlCompat.fromHtml(loaded.html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
                }.lineSequence().filter(String::isNotBlank).toList()
            } else emptyList()
            article = loaded
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: ServerFailure) {
            if (failure.status == 404 && !create) article = null
            else error = actionMessage(failure)
        } catch (failure: Exception) {
            error = actionMessage(failure)
        } finally {
            loading = false
        }
    }

    LaunchedEffect(bookmark.id, bookmark.spaceId) { load() }
    val saved = article
    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!loading && error == null) {
            when (saved?.status) {
                "ready" -> {
                    item { Text(saved.title.ifBlank { bookmark.title }, style = MaterialTheme.typography.headlineSmall) }
                    if (paragraphs.isEmpty()) item { Text("표시할 텍스트가 없습니다.") }
                    items(paragraphs) { SelectionContainer { Text(it) } }
                }
                "pending" -> item { Text("아카이빙 중입니다.") }
                "failed" -> item { Text(saved.error ?: "아카이빙에 실패했습니다.") }
                else -> item { Text("아직 아카이빙 본문이 없습니다.") }
            }
        }
        if (!loading && (error != null || saved?.status == "pending")) {
            item { SecondaryButton(onClick = { scope.launch { load() } }) { Text("다시 불러오기") } }
        }
        if (!loading && error == null && writable && (saved == null || saved.status == "failed")) {
            item { PrimaryButton(onClick = { scope.launch { load(create = true) } }) { Text("아카이빙 시작") } }
        }
    }
}

@Composable
internal fun BookmarkEditor(
    library: LibraryRepository,
    spaces: List<Space>,
    cachedCollections: List<BookmarkCollection>,
    onSaved: () -> Unit,
    onBusy: (Boolean) -> Unit,
    onCancel: () -> Unit = {},
    defaultSpaceId: String? = null,
    bookmark: Bookmark? = null,
) {
    val scope = rememberCoroutineScope()
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    var url by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.url.orEmpty()) }
    var title by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.title.orEmpty()) }
    var description by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.description.orEmpty()) }
    var note by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.note.orEmpty()) }
    var tags by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.tagNames?.joinToString("\n").orEmpty()) }
    var pickedSpace by rememberSaveable { mutableStateOf<String?>(null) }
    var collectionId by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.collectionId) }
    var editVersion by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.updatedAt) }
    var remoteCollections by remember { mutableStateOf<Pair<String, List<BookmarkCollection>>?>(null) }
    var collectionError by remember { mutableStateOf(false) }
    var loadingCollections by remember { mutableStateOf(false) }
    var reloadCollections by remember { mutableStateOf(0) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var conflict by rememberSaveable { mutableStateOf(false) }
    val spaceId = bookmark?.spaceId ?: pickedSpace
        ?: spaces.firstOrNull { it.id == defaultSpaceId }?.id ?: spaces.firstOrNull()?.id
    val space = spaces.firstOrNull { it.id == spaceId }
    val collections = remoteCollections?.takeIf { it.first == spaceId }?.second
        ?: cachedCollections.filter { it.spaceId == spaceId }
    val collection = collections.firstOrNull { it.id == collectionId }

    LaunchedEffect(spaceId, reloadCollections) {
        collectionError = false
        loadingCollections = spaceId != null
        if (spaceId == null) return@LaunchedEffect
        try {
            remoteCollections = spaceId to library.collections(spaceId)
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            collectionError = true
        } finally {
            loadingCollections = false
        }
    }

    fun save() {
        if (busy) return
        val targetSpace = space ?: return
        val link = normalizeBookmarkInput(url)
        if (link == null) {
            error = "올바른 웹 주소를 입력해 주세요."
            return
        }
        busy = true
        onBusy(true)
        error = null
        scope.launch {
            try {
                if (bookmark == null) {
                    library.queue(SharedLink(link, ""), requestId, targetSpace.id, collectionId)
                } else {
                    val enteredTags = tags.lineSequence().map(String::trim).filter(String::isNotEmpty).distinct().toList()
                    val fields = JSONObject().put("title", title.trim()).put("description", description.trim())
                        .put("note", note.trim()).put("tags", JSONArray(enteredTags)).put("collection_id", collectionId ?: JSONObject.NULL)
                    if (url.trim() != bookmark.url) fields.put("url", link)
                    library.update(bookmark.copy(updatedAt = editVersion.orEmpty()), fields)
                }
                onSaved()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: BookmarkConflict) {
                conflict = true
                error = "다른 기기에서 변경한 내용이 있습니다. 최신 내용을 불러온 뒤 다시 편집해 주세요."
            } catch (failure: Exception) {
                error = actionMessage(failure)
            } finally {
                busy = false
                onBusy(false)
            }
        }
    }

    val urlField: @Composable () -> Unit = {
        LinkField(url, { url = it }, label = { Text("웹 주소") }, placeholder = { Text("https://example.com") },
            singleLine = true, enabled = !busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    }
    val collectionPicker: @Composable () -> Unit = {
        Section {
            val label = collection?.name ?: if (collectionId == null) "미분류" else
                bookmark?.takeIf { it.collectionId == collectionId }?.collectionLabel(cachedCollections) ?: "컬렉션 선택"
            ChoiceMenu(label, collectionChoices(collections), emptyLabel = "미분류", title = "컬렉션 선택",
                selectedId = collectionId, enabled = !busy && (!loadingCollections || collections.isNotEmpty())) { collectionId = it }
            if (loadingCollections) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (collectionError) {
                Text("저장된 컬렉션을 표시합니다. 서버 연결을 확인해 주세요.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { reloadCollections++ }, enabled = !busy) { Text("컬렉션 다시 불러오기") }
            }
        }
    }

    val saveButton: @Composable (Modifier) -> Unit = { modifier ->
        PrimaryButton(onClick = ::save, modifier = modifier, enabled = !busy && !conflict && space != null && url.isNotBlank()) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 2.dp)
            else Text(if (bookmark == null) "링크 저장" else "변경사항 저장")
        }
    }
    Column {
        LazyColumn(
            modifier = Modifier.weight(1f, fill = bookmark != null),
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (bookmark == null) {
                item { urlField() }
                item {
                    Section(divided = true) {
                        Text("저장 위치", style = MaterialTheme.typography.titleMedium)
                        ChoiceMenu(space?.name ?: "저장할 소속 없음", spaces.map { it.id to it.name }, enabled = !busy,
                            title = "저장할 소속 선택", selectedId = spaceId) { id ->
                            if (spaceId != id) {
                                pickedSpace = id
                                collectionId = null
                            }
                        }
                        collectionPicker()
                    }
                }
            } else {
                bookmarkInformation(
                    identity = {
                        Section {
                            LinkField(title, { title = it }, label = { Text("제목") }, enabled = !busy)
                            urlField()
                        }
                    },
                    collection = collectionPicker,
                    description = { LinkField(description, { description = it }, enabled = !busy, minLines = 2,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "설명" }) },
                    note = { LinkField(note, { note = it }, enabled = !busy, minLines = 2,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "메모" }) },
                    tags = { LinkField(tags, { tags = it }, enabled = !busy, minLines = 2,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "태그" },
                        supportingText = { Text("한 줄에 태그 하나씩 입력하세요.") }) },
                )
                item { BookmarkDates(bookmark) }
            }
            if (space == null) item { Text("이 소속에 저장할 권한이 없습니다.", color = MaterialTheme.colorScheme.error) }
            error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (conflict) item {
                SecondaryButton(onClick = {
                    val before = bookmark ?: return@SecondaryButton
                    busy = true
                    onBusy(true)
                    scope.launch {
                        try {
                            val latest = library.refreshBookmark(before.spaceId, before.id)
                            url = latest.url
                            title = latest.title
                            description = latest.description
                            note = latest.note
                            tags = latest.tagNames.joinToString("\n")
                            collectionId = latest.collectionId
                            editVersion = latest.updatedAt
                            conflict = false
                            error = null
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (failure: Exception) {
                            error = actionMessage(failure)
                        } finally {
                            busy = false
                            onBusy(false)
                        }
                    }
                }, enabled = !busy) { Text("작성 중인 변경을 버리고 최신 내용 불러오기") }
            }
            if (bookmark == null) item { saveButton(Modifier.fillMaxWidth()) }
        }
        if (bookmark != null) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = ScreenGutter, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel, enabled = !busy) { Text("취소") }
                saveButton(Modifier.weight(1f, fill = false))
            }
        }
    }
}

internal fun normalizeBookmarkInput(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank() || trimmed.any(Char::isWhitespace)) return null
    val url = (if ("://" in trimmed) trimmed else "https://$trimmed").toHttpUrlOrNull() ?: return null
    return url.toString().takeIf { url.username.isEmpty() && url.password.isEmpty() }
}

internal fun openBookmarkUri(rawUrl: String, uriHandler: UriHandler, onMessage: (String) -> Unit) {
    try {
        val url = requireNotNull(rawUrl.toHttpUrlOrNull())
        uriHandler.openUri(url.toString())
    } catch (_: IllegalArgumentException) {
        onMessage("이 링크를 열 수 없습니다.")
    } catch (_: SecurityException) {
        onMessage("이 링크를 열 수 없습니다.")
    }
}

internal fun collectionChoices(collections: List<BookmarkCollection>): List<Pair<String, String>> {
    val byId = collections.associateBy(BookmarkCollection::id)
    return collections.map { item ->
        val path = mutableListOf(item.name)
        val seen = mutableSetOf(item.id)
        var parent = byId[item.parentId]
        while (parent != null && seen.add(parent.id)) {
            path.add(parent.name)
            parent = byId[parent.parentId]
        }
        item.id to path.asReversed().joinToString(" / ")
    }.sortedBy { it.second }
}
