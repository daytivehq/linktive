package com.daytive.linktive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookmarkDetails(
    bookmark: Bookmark,
    space: Space?,
    busy: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFavorite: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val writable = space?.writable == true
    var confirmDelete by rememberSaveable(bookmark.id) { mutableStateOf(false) }

    LazyColumn(
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        item {
            Section {
                Text(bookmark.title.ifBlank { bookmark.domainLabel }, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    DomainMark(bookmark.domainLabel)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(bookmark.domainLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        Text(listOfNotNull(space?.name, bookmark.collectionName.ifBlank { "미분류" }).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (bookmark.favorite) {
                        Icon(Icons.Filled.Star, "즐겨찾기", Modifier.size(18.dp), tint = favoriteColor)
                    }
                }
                Text(bookmark.url, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                PrimaryButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openBookmarkUri(bookmark.url, uriHandler, onMessage) },
                ) {
                    Text("원본 링크 열기", Modifier.weight(1f, fill = false))
                    Spacer(Modifier.size(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("linktive", bookmark.url))
                            onMessage("링크를 복사했습니다.")
                        },
                    ) { Text("주소 복사") }
                    SecondaryButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, bookmark.url)
                            context.startActivity(Intent.createChooser(intent, "링크 공유"))
                        },
                    ) {
                        Text("공유")
                        Spacer(Modifier.size(8.dp))
                        Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                    }
                }
            }
        }
        if (bookmark.description.isNotBlank() || bookmark.note.isNotBlank() || bookmark.tags.isNotBlank()) {
            item {
                Section(divided = true) {
                    if (bookmark.description.isNotBlank()) DetailText("설명", bookmark.description)
                    if (bookmark.description.isNotBlank() && (bookmark.note.isNotBlank() || bookmark.tags.isNotBlank())) HorizontalDivider()
                    if (bookmark.note.isNotBlank()) DetailText("메모", bookmark.note)
                    if (bookmark.note.isNotBlank() && bookmark.tags.isNotBlank()) HorizontalDivider()
                    if (bookmark.tags.isNotBlank()) DetailText("태그", bookmark.tags)
                }
            }
        }
        if (writable) {
            item {
                Section(divided = true) {
                    SecondaryButton(
                        modifier = Modifier.fillMaxWidth(), enabled = !busy && bookmark.updatedAt.isNotBlank(),
                        onClick = onEdit,
                    ) {
                        Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("북마크 편집")
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(), enabled = !busy && bookmark.updatedAt.isNotBlank(),
                        onClick = onFavorite,
                    ) { Text(if (bookmark.favorite) "즐겨찾기에서 제거" else "즐겨찾기에 추가") }
                    if (bookmark.updatedAt.isBlank()) {
                        Text("서버와 동기화하면 편집할 수 있어요.", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TextButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { confirmDelete = true }) {
                        Text("북마크 삭제", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        } else if (space != null) {
            item {
                Section(divided = true) {
                    Text("읽기 전용 소속", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDelete("북마크를 삭제할까요?", "서버에 저장된 북마크와 연결된 보관본이 삭제됩니다.",
            onCancel = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
        )
    }
}

@Composable
private fun DetailText(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun BookmarkEditor(
    library: LibraryRepository,
    spaces: List<Space>,
    onSaved: () -> Unit,
    onBusy: (Boolean) -> Unit,
    defaultSpaceId: String? = null,
    bookmark: Bookmark? = null,
) {
    val scope = rememberCoroutineScope()
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    var url by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.url.orEmpty()) }
    var title by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.title.orEmpty()) }
    var tags by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.tagNames?.joinToString("\n").orEmpty()) }
    var pickedSpace by rememberSaveable(bookmark?.id) { mutableStateOf<String?>(null) }
    var collectionId by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.collectionId) }
    var editVersion by rememberSaveable(bookmark?.id) { mutableStateOf(bookmark?.updatedAt) }
    var collections by remember { mutableStateOf<List<BookmarkCollection>>(emptyList()) }
    var collectionError by remember { mutableStateOf(false) }
    var loadingCollections by remember { mutableStateOf(false) }
    var reloadCollections by remember { mutableStateOf(0) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var conflict by rememberSaveable { mutableStateOf(false) }
    val spaceId = bookmark?.spaceId ?: pickedSpace
        ?: spaces.firstOrNull { it.id == defaultSpaceId }?.id ?: spaces.firstOrNull()?.id
    val space = spaces.firstOrNull { it.id == spaceId }
    val collection = collections.firstOrNull { it.id == collectionId }

    LaunchedEffect(spaceId, reloadCollections) {
        collections = emptyList()
        collectionError = false
        loadingCollections = spaceId != null
        if (spaceId == null) return@LaunchedEffect
        try {
            collections = library.collections(spaceId)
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
        if (bookmark == null && link == null) {
            error = "올바른 웹 주소를 입력해 주세요."
            return
        }
        val enteredTags = tags.lineSequence().map(String::trim).filter(String::isNotEmpty).distinct().toList()
        busy = true
        onBusy(true)
        error = null
        scope.launch {
            try {
                if (bookmark == null) {
                    library.queue(SharedLink(requireNotNull(link), title.trim()), requestId, targetSpace.id, collectionId, enteredTags)
                } else {
                    val fields = JSONObject().put("title", title.trim())
                        .put("tags", JSONArray(enteredTags)).put("collection_id", collectionId ?: JSONObject.NULL)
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

    LazyColumn(
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        item {
            Section {
                if (bookmark == null) {
                    LinkField(
                        value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("웹 주소") }, placeholder = { Text("https://example.com") },
                        singleLine = true, enabled = !busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                }
                LinkField(
                    value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (bookmark == null) "제목 (선택)" else "제목") }, enabled = !busy,
                )
                LinkField(
                    value = tags, onValueChange = { tags = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("태그") }, supportingText = { Text("한 줄에 태그 하나씩 입력하세요.") },
                    enabled = !busy, minLines = 2,
                )
            }
        }
        item {
            Section(divided = true) {
                Text("저장 위치", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (bookmark == null) {
                    ChoiceMenu(
                        label = space?.name ?: "저장할 소속 없음", choices = spaces.map { it.id to it.name },
                        enabled = !busy,
                    ) { id ->
                        if (spaceId != id) {
                            pickedSpace = id
                            collectionId = null
                            collections = emptyList()
                        }
                    }
                } else if (space != null) {
                    Text(space.name, style = MaterialTheme.typography.bodyMedium)
                }
                val label = collection?.name ?: if (collectionId == null) "미분류" else
                    bookmark?.collectionName?.takeIf { it.isNotBlank() } ?: "컬렉션 선택"
                val choices = remember(collections) { collectionChoices(collections) }
                ChoiceMenu(label, choices, emptyLabel = "미분류", enabled = !busy && !loadingCollections) { collectionId = it }
                if (loadingCollections) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("컬렉션을 불러오는 중", style = MaterialTheme.typography.bodySmall)
                } else if (collectionError) {
                    Text("서버 연결이 필요합니다. 현재 저장 위치로 계속할 수 있어요.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { reloadCollections++ }, enabled = !busy) { Text("컬렉션 다시 불러오기") }
                }
            }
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
                        title = latest.title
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
        item {
            PrimaryButton(
                onClick = ::save, modifier = Modifier.fillMaxWidth(),
                enabled = !busy && !conflict && space != null && url.isNotBlank(),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 2.dp)
                } else {
                    Text(if (bookmark == null) "링크 저장" else "변경사항 저장")
                }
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
