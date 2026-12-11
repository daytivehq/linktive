package com.daytive.linktive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(
    preferences: LibraryPreferences,
    spaces: List<Space>,
    onPreferences: (LibraryPreferences) -> Unit,
) {
    LazyColumn(
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        item {
            Section {
                Text("접속 시 기본 소속", style = MaterialTheme.typography.titleMedium)
                val startup = spaces.firstOrNull { it.id == preferences.startupSpaceId }
                ChoiceMenu(startup?.name ?: "전체 소속", spaces.map { it.id to it.name }, "전체 소속",
                    title = "접속 시 기본 소속", selectedId = startup?.id) { id ->
                    onPreferences(preferences.copy(startupSpaceId = id))
                }
            }
        }
        item {
            Section(divided = true) {
                Text("북마크 클릭 시 기본 동작", style = MaterialTheme.typography.titleMedium)
                ChoiceMenu(preferences.opening.label, BookmarkOpening.entries.map { it.name to it.label },
                    title = "북마크 클릭 시 기본 동작", selectedId = preferences.opening.name) { name ->
                    BookmarkOpening.entries.firstOrNull { it.name == name }?.let { onPreferences(preferences.copy(opening = it)) }
                }
            }
        }
        item {
            Section(divided = true) {
                Text("목록에 표시할 항목", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                BookmarkField.entries.forEachIndexed { index, field ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val checked = field in preferences.fields
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch) { enabled ->
                            val fields = if (enabled) preferences.fields + field else preferences.fields - field
                            onPreferences(preferences.copy(fields = fields))
                        }.heightIn(min = 52.dp).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(field.label, Modifier.weight(1f).padding(end = 12.dp))
                        Switch(checked = checked, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ServerConnectionScreen(
    connection: Connection?,
    spaces: List<Space>,
    onConnect: suspend (String, String) -> Unit,
    onSpace: (Space) -> Unit,
    onReset: () -> Unit,
    resetting: Boolean,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        item { ConnectionForm(connection, onConnect, resetting, onResetClick = { confirmReset = true }) }
        if (connection != null) item {
            Section(divided = true) {
                val defaultSpace = spaces.firstOrNull { it.id == connection.defaultSpaceId }
                Text("공유 저장 기본 소속", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("다른 앱에서 linktive로 보낸 링크가 여기에 저장됩니다.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (spaces.isEmpty()) {
                    Text("북마크를 추가할 수 있는 소속이 없습니다.")
                } else {
                    ChoiceMenu(defaultSpace?.name ?: "소속 선택", spaces.map { it.id to it.name },
                        title = "공유 저장 기본 소속", selectedId = defaultSpace?.id, enabled = !resetting) { id ->
                        spaces.firstOrNull { it.id == id }?.let(onSpace)
                    }
                }
            }
        }
    }
    if (connection != null && confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("서버 연결을 초기화할까요?") },
            text = { Text("이 기기의 서버 연결 정보와 동기화된 캐시를 지웁니다. 저장 대기 링크는 보관되며, 새로 연결한 뒤 저장할 소속을 다시 선택할 수 있습니다.") },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onReset() }) { Text("연결 초기화", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun ConnectionForm(
    connection: Connection?,
    onConnect: suspend (String, String) -> Unit,
    resetting: Boolean,
    onResetClick: () -> Unit,
) {
    var url by rememberSaveable(connection?.serverUrl) { mutableStateOf(connection?.serverUrl.orEmpty()) }
    var key by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    val busy = connecting || resetting
    val scope = rememberCoroutineScope()

    LaunchedEffect(connection?.serverUrl) {
        if (connection == null) {
            key = ""
            message = null
            success = false
        }
    }

    Section {
        Text(if (connection == null) "서버 주소와 API 키" else "서버 연결",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("웹의 설정 → 계정 · API에서 이 기기용 API 키를 발급하세요.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinkField(
            value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("서버 주소") }, placeholder = { Text("https://linktive.example.com") },
            singleLine = true, enabled = connection == null && !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        LinkField(
            value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text(if (connection == null) "API 키" else "새 API 키") },
            placeholder = { Text("lkt_…") },
            singleLine = true, enabled = !busy, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        PrimaryButton(
            enabled = url.isNotBlank() && key.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                connecting = true
                message = null
                scope.launch {
                    try {
                        onConnect(url, key)
                        key = ""
                        success = true
                        message = "서버에 연결되었습니다."
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        success = false
                        message = if (error is ServerFailure && error.status == 401) {
                            "API 키를 확인해 주세요."
                        } else {
                            actionMessage(error)
                        }
                    } finally {
                        connecting = false
                    }
                }
            },
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 2.dp)
            else Text(if (connection == null) "연결 확인 및 저장" else "API 키 갱신")
        }
        if (connection != null) SecondaryButton(onResetClick, enabled = !busy) {
            Text("서버 연결 초기화", color = MaterialTheme.colorScheme.error)
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium,
            color = if (success) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServerScreen(
    connection: Connection?,
    entries: List<PendingShare>,
    spaces: List<Space>,
    syncState: SyncState,
    lastSync: Long,
    networkAvailable: Boolean,
    syncNow: () -> Unit,
    onConnection: () -> Unit,
    onMove: (PendingShare, Space) -> Unit,
    onRemove: (PendingShare) -> Unit,
    onClearCollection: (PendingShare) -> Unit,
) {
    val writable = spaces.filter(Space::writable)
    var moveId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        item(key = "sync") {
            val status = when {
                connection == null -> "서버 연결이 필요합니다"
                !networkAvailable -> "네트워크 연결을 기다리는 중"
                syncState == SyncState.Syncing -> "서버와 동기화 중"
                syncState == SyncState.Synced -> "동기화 완료"
                syncState == SyncState.ServerUnavailable -> "서버에 연결할 수 없습니다"
                syncState == SyncState.Reconnect -> "API 키를 다시 연결해 주세요"
                else -> "서버 상태 확인 전"
            }
            Section(emphasized = true) {
                val warning = syncState == SyncState.ServerUnavailable || syncState == SyncState.Reconnect
                val statusColor = if (warning && networkAvailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(when {
                        !networkAvailable || warning || connection == null -> Icons.Filled.Info
                        syncState == SyncState.Synced -> Icons.Filled.CheckCircle
                        else -> Icons.Filled.Refresh
                    }, null, Modifier.size(20.dp), tint = statusColor)
                    Text(status, style = MaterialTheme.typography.titleMedium, color = statusColor)
                }
                if (networkAvailable && syncState == SyncState.Syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (connection != null) {
                    Text(connection.serverUrl, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (lastSync > 0) {
                    val timestamp = remember(lastSync) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync)) }
                    Text("마지막 동기화 · $timestamp", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (connection != null) {
                        PrimaryButton(syncNow, enabled = networkAvailable && syncState != SyncState.Syncing && syncState != SyncState.Reconnect) {
                            Text("지금 동기화")
                        }
                    }
                    TextButton(onClick = onConnection) {
                        Text(if (connection != null) "연결 설정" else "서버 연결")
                    }
                }
            }
        }
        item(key = "queue-heading") {
            Text("저장 대기 · ${entries.size}개", style = MaterialTheme.typography.titleLarge)
        }
        if (entries.isEmpty()) item(key = "empty") {
            EmptyMessage(Icons.Filled.CheckCircle, "저장 대기 중인 링크가 없습니다",
                "공유하거나 추가한 링크는 서버에 저장될 때까지 여기에 표시됩니다.")
        }
        items(entries, key = { it.id }) { entry ->
            val destination = spaces.firstOrNull { it.id == entry.spaceId }?.name
            Section(divided = true) {
                Text(entry.title.ifBlank { entry.url }, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                val status = when (entry.issue) {
                    "choose_default", "choose_space" -> "확인 필요 · 저장할 소속을 선택하세요."
                    "choose_collection" -> "확인 필요 · 컬렉션을 다시 확인해 주세요."
                    "duplicate" -> "확인 필요 · 이 소속에 같은 주소가 이미 있습니다."
                    "rejected" -> "확인 필요 · 서버가 저장 요청을 거절했습니다."
                    else -> listOfNotNull(destination, "기기에 저장됨").joinToString(" · ")
                }
                Text(status,
                    color = if (entry.issue == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge)
                if (entry.issue == "choose_collection") {
                    TextButton(onClick = { onClearCollection(entry) }) { Text("미분류로 저장") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entry.issue != "rejected" && writable.any { it.id != entry.spaceId }) {
                        TextButton(onClick = { moveId = entry.id }) { Text("소속 변경") }
                    }
                    TextButton(onClick = { removeId = entry.id }) { Text("대기 취소") }
                }
            }
        }
    }
    entries.firstOrNull { it.id == moveId }?.let { entry ->
        ChoiceDialog(
            title = "저장할 소속 선택",
            options = writable.filter { it.id != entry.spaceId }.map { it.id to it.name },
            selectedId = null,
            onDismiss = { moveId = null },
            onChoice = { id ->
                writable.firstOrNull { it.id == id }?.let { onMove(entry, it) }
                moveId = null
            },
        )
    }
    entries.firstOrNull { it.id == removeId }?.let { entry ->
        ConfirmDelete("저장 대기를 취소할까요?", entry.title.ifBlank { entry.url },
            onCancel = { removeId = null }, onConfirm = { removeId = null; onRemove(entry) })
    }
}

@Composable
internal fun ConfirmDelete(title: String, message: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("삭제", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("돌아가기") } },
    )
}
