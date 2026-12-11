package com.daytive.linktive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.RadioButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

private enum class Page(val title: String) {
    Library("linktive"),
    Search("북마크 검색"),
    Server("서버 및 동기화"),
    ServerConnection("서버 연결 설정"),
    Settings("설정"),
    Add("링크 추가"),
    Detail("북마크 세부정보"),
    Edit("북마크 편집"),
}

@Composable
fun LinktiveScreen(library: LibraryRepository, syncNow: () -> Unit) {
    val connection by library.connection.collectAsStateWithLifecycle()
    val spaces by library.spaces.collectAsStateWithLifecycle(initialValue = emptyList())
    val bookmarks by library.bookmarks.collectAsStateWithLifecycle(initialValue = emptyList())
    val collections by library.collections.collectAsStateWithLifecycle(initialValue = emptyList())
    val savedFilters by library.savedFilters.collectAsStateWithLifecycle(initialValue = emptyList())
    val pending by library.pending.collectAsStateWithLifecycle(initialValue = emptyList())
    val syncState by library.syncState.collectAsStateWithLifecycle()
    val lastSync by library.lastSync.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current
    val preferencesStore = remember(context) { LibraryPreferencesStore(context) }
    var preferences by remember(preferencesStore) { mutableStateOf(preferencesStore.load()) }
    val writable = spaces.filter(Space::writable)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val bookmarkList = rememberLazyListState()
    val searchList = rememberLazyListState()

    var page by rememberSaveable { mutableStateOf(Page.Library) }
    var detailParent by rememberSaveable { mutableStateOf(Page.Library) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSpaceId by rememberSaveable { mutableStateOf<String?>(null) }
    var openedResult by remember { mutableStateOf<Bookmark?>(null) }
    var loadingDetail by remember(selectedId, selectedSpaceId) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var searchFocus by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var homeFilters by rememberSaveable(stateSaver = BrowseFilters.Saver) { mutableStateOf(BrowseFilters()) }
    var homePicked by rememberSaveable { mutableStateOf(false) }
    var searchFilters by rememberSaveable(stateSaver = BrowseFilters.Saver) { mutableStateOf(BrowseFilters()) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val initialScope = BrowseFilters(spaceId = spaces.firstOrNull { it.id == preferences.startupSpaceId }?.id)
    val homeScope = if (homePicked) homeFilters else initialScope
    val filters = if (page == Page.Search) searchFilters else homeScope
    val allCollections = remember(collections, bookmarks) {
        val inferred = bookmarks.mapNotNull {
            if (it.collectionId == null || it.collectionName.isBlank()) null
            else BookmarkCollection(it.collectionId, it.collectionName, null, it.spaceId)
        }
        (collections + inferred).distinctBy { it.spaceId to it.id }
    }

    val selected = bookmarks.firstOrNull { it.id == selectedId && it.spaceId == selectedSpaceId }
        ?: openedResult?.takeIf { it.id == selectedId && it.spaceId == selectedSpaceId }
    val selectedSpace = spaces.firstOrNull { it.id == filters.spaceId }
    val savedFilter = savedFilters.firstOrNull {
        it.id == filters.savedFilterId && (selectedSpace == null || it.spaceId == selectedSpace.id)
    }
    val browseSpace = selectedSpace?.id ?: savedFilter?.spaceId
    val scopeLabel = when {
        filters.favorites -> "즐겨찾기"
        filters.brokenLinks -> "링크 점검"
        filters.collectionId == UNCOLLECTED -> "미분류"
        filters.collectionId != null -> allCollections.firstOrNull {
            it.id == filters.collectionId && (browseSpace == null || it.spaceId == browseSpace)
        }?.name
        filters.tag != null -> "#${filters.tag}"
        else -> savedFilter?.name ?: selectedSpace?.name
    }

    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun closeDetail() {
        page = detailParent
        selectedId = null
        selectedSpaceId = null
        openedResult = null
    }

    fun returnToParent() {
        if (busy && (page == Page.Edit || page == Page.Add)) return
        keyboard?.hide()
        when (page) {
            Page.Edit -> page = Page.Detail
            Page.Detail -> closeDetail()
            Page.ServerConnection -> page = Page.Server
            else -> page = Page.Library
        }
    }

    fun openDetails(bookmark: Bookmark) {
        keyboard?.hide()
        detailParent = page
        selectedId = bookmark.id
        selectedSpaceId = bookmark.spaceId
        openedResult = bookmark
        page = Page.Detail
    }

    fun updatePreferences(settings: LibraryPreferences) {
        preferencesStore.save(settings)
        preferences = settings
    }

    fun perform(onSuccess: () -> Unit = {}, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                onSuccess()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showMessage(actionMessage(error))
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(selectedId, selectedSpaceId) {
        val id = selectedId ?: return@LaunchedEffect
        val spaceId = selectedSpaceId ?: return@LaunchedEffect
        try {
            val latest = library.refreshBookmark(spaceId, id)
            if (selectedId == id && selectedSpaceId == spaceId) openedResult = latest
        } catch (error: CancellationException) {
            throw error
        } catch (error: ServerFailure) {
            if (error.status in listOf(403, 404) && selectedId == id && selectedSpaceId == spaceId) {
                closeDetail()
                showMessage(actionMessage(error))
            }
        } catch (_: Exception) {
            // Cached details remain available.
        } finally {
            if (selectedId == id && selectedSpaceId == spaceId) loadingDetail = false
        }
    }

    BackHandler(enabled = page != Page.Library) { returnToParent() }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    LinktiveTheme {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                LibraryNavigation(spaces, bookmarks, allCollections, savedFilters, homeScope) { chosen ->
                    homeFilters = chosen
                    homePicked = true
                    bookmarkList.requestScrollToItem(0)
                    scope.launch { drawer.close() }
                }
            },
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                snackbarHost = { SnackbarHost(snackbar) },
                floatingActionButton = {
                    if (page == Page.Library && connection != null && writable.isNotEmpty()) {
                        FloatingActionButton(
                            onClick = { page = Page.Add },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = MaterialTheme.shapes.large,
                        ) { Icon(Icons.Filled.Add, "링크 추가") }
                    }
                },
            ) { insets ->
                Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 760.dp).fillMaxSize().imePadding()) {
                        ScreenHeading(
                            page = page,
                            pending = pending.size,
                            onBack = ::returnToParent,
                            onBrowse = { scope.launch { drawer.open() } },
                            onServer = { page = Page.Server },
                            onSearch = {
                                query = ""
                                searchFilters = initialScope
                                searchFocus = true
                                searchList.requestScrollToItem(0)
                                page = Page.Search
                            },
                            onSettings = { page = Page.Settings },
                        )
                        when (page) {
                            Page.Library, Page.Search -> if (connection == null && page == Page.Library) {
                                Column(Modifier.verticalScroll(rememberScrollState()).padding(ScreenGutter)) {
                                    Section(emphasized = true) {
                                        Text("내 서버 연결하기", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("서버에 연결해 웹과 휴대폰에서 같은 북마크를 사용하세요.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        PrimaryButton(onClick = { page = Page.ServerConnection }) { Text("서버 연결") }
                                    }
                                }
                            } else {
                                val isSearch = page == Page.Search
                                if (isSearch) SearchInput(
                                    query, onQuery = {
                                        query = it
                                        searchList.requestScrollToItem(0)
                                    },
                                    requestFocus = searchFocus,
                                    onFocusRequested = { searchFocus = false },
                                )
                                BrowsePage(
                                    library = library,
                                    spaces = spaces,
                                    bookmarks = bookmarks,
                                    collections = allCollections,
                                    savedFilters = savedFilters,
                                    savedFilter = savedFilter,
                                    browseSpace = browseSpace,
                                    filters = filters,
                                    onFilters = {
                                        searchFilters = it
                                        searchList.requestScrollToItem(0)
                                    },
                                    preferences = preferences,
                                    onOrder = {
                                        updatePreferences(preferences.copy(order = it))
                                        bookmarkList.requestScrollToItem(0)
                                    },
                                    query = query.trim().takeIf { isSearch }.orEmpty(),
                                    state = if (isSearch) searchList else bookmarkList,
                                    isSearch = isSearch,
                                    scopeLabel = scopeLabel,
                                    serverUnavailable = syncState == SyncState.ServerUnavailable || syncState == SyncState.Reconnect,
                                    lastSync = lastSync,
                                    onOpen = { item ->
                                        if (preferences.opening == BookmarkOpening.Details) openDetails(item)
                                        else openBookmarkUri(item.url, uriHandler, ::showMessage)
                                    },
                                    onDetails = ::openDetails,
                                )
                            }
                            Page.Add -> BookmarkEditor(
                                library = library,
                                spaces = writable,
                                cachedCollections = allCollections,
                                defaultSpaceId = writable.firstOrNull { it.id == browseSpace }?.id ?: connection?.defaultSpaceId,
                                onSaved = {
                                    keyboard?.hide()
                                    page = Page.Server
                                    showMessage("기기에 저장했습니다. 서버와 연결되면 동기화합니다.")
                                },
                                onBusy = { busy = it },
                            )
                            Page.Edit, Page.Detail -> if (selected == null) {
                                Box(Modifier.padding(ScreenGutter)) {
                                    if (loadingDetail) {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            LinearProgressIndicator(Modifier.fillMaxWidth())
                                            Text("북마크를 불러오는 중", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    } else {
                                        EmptyMessage(Icons.Filled.Info, "북마크를 불러오지 못했습니다",
                                            "서버 연결을 확인하고 목록에서 다시 열어 주세요.")
                                    }
                                }
                            } else if (page == Page.Edit) {
                                BookmarkEditor(
                                    library = library,
                                    spaces = writable,
                                    cachedCollections = allCollections,
                                    bookmark = selected,
                                    onCancel = ::returnToParent,
                                    onSaved = {
                                        keyboard?.hide()
                                        page = Page.Detail
                                        showMessage("변경사항을 저장했습니다.")
                                    },
                                    onBusy = { busy = it },
                                )
                            } else {
                                BookmarkDetails(
                                    library = library,
                                    bookmark = selected,
                                    space = spaces.firstOrNull { it.id == selected.spaceId },
                                    collections = allCollections,
                                    busy = busy,
                                    onEdit = { page = Page.Edit },
                                    onDelete = {
                                        perform(onSuccess = {
                                            if (selectedId == selected.id && selectedSpaceId == selected.spaceId) closeDetail()
                                        }) { library.delete(selected) }
                                    },
                                    onCheckLink = { perform { library.checkLink(selected) } },
                                    onFavorite = { perform { library.update(selected, JSONObject().put("is_favorite", !selected.favorite)) } },
                                    onMessage = ::showMessage,
                                )
                            }
                            Page.Server -> {
                                val networkAvailable by library.networkAvailable.collectAsStateWithLifecycle(initialValue = true)
                                ServerScreen(
                                    connection = connection, entries = pending, spaces = spaces, syncState = syncState,
                                    lastSync = lastSync, networkAvailable = networkAvailable, syncNow = syncNow,
                                    onConnection = { page = Page.ServerConnection },
                                    onMove = { entry, target -> perform { library.changePendingSpace(entry.id, target.id) } },
                                    onRemove = { entry -> perform { library.dismissPending(entry.id) } },
                                    onClearCollection = { entry -> perform { library.saveWithoutCollection(entry.id) } },
                                )
                            }
                            Page.ServerConnection -> ServerConnectionScreen(
                                connection = connection,
                                spaces = writable,
                                onConnect = library::connect,
                                onSpace = { space -> perform { library.setDefaultSpace(space.id) } },
                                onReset = {
                                    perform(onSuccess = {
                                        homePicked = false
                                        homeFilters = BrowseFilters()
                                        searchFilters = BrowseFilters()
                                        updatePreferences(preferences.copy(startupSpaceId = null))
                                    }) { library.resetConnection() }
                                },
                                resetting = busy,
                            )
                            Page.Settings -> SettingsScreen(preferences, spaces, ::updatePreferences)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenHeading(
    page: Page,
    pending: Int,
    onBack: () -> Unit,
    onBrowse: () -> Unit,
    onServer: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(
            start = if (page == Page.Library) ScreenGutter else 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (page == Page.Library) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "북마크 탐색 열기", onClick = onBrowse),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(painterResource(R.drawable.linktive_icon), null, Modifier.size(24.dp))
                Text(page.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
            }
        } else {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(page.title, Modifier.weight(1f).padding(vertical = 4.dp), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold)
        }
        if (page == Page.Library) {
            IconButton(onClick = onServer) {
                BadgedBox(badge = {
                    if (pending > 0) Badge { Text(if (pending > 99) "99+" else pending.toString()) }
                }) { HeaderIcon(Icons.Filled.Refresh, "서버 및 동기화") }
            }
            IconButton(onClick = onSearch) { HeaderIcon(Icons.Filled.Search, "북마크 검색") }
            IconButton(onClick = onSettings) { HeaderIcon(Icons.Filled.Settings, "설정") }
        }
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, label: String) {
    Icon(icon, label, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun actionMessage(error: Exception): String = when (error) {
    is BookmarkConflict -> "다른 기기에서 변경했습니다. 최신 내용을 확인한 뒤 다시 편집해 주세요."
    is ServerFailure -> when (error.status) {
        400 -> "입력한 내용이나 컬렉션을 확인해 주세요."
        401 -> "설정에서 API 키를 다시 연결해 주세요."
        403 -> "이 소속에서 작업할 권한이 없습니다."
        404 -> "서버에서 이 항목을 찾을 수 없습니다."
        409 -> "이미 등록된 주소인지 확인해 주세요."
        else -> "서버에서 요청을 완료하지 못했습니다. 잠시 후 다시 시도해 주세요."
    }
    is IOException -> "서버에 연결할 수 없습니다. 네트워크를 확인해 주세요."
    is IllegalArgumentException -> error.message ?: "입력한 내용을 확인해 주세요."
    else -> "변경을 완료하지 못했습니다. 다시 시도해 주세요."
}

internal val Bookmark.domainLabel: String
    get() = url.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: url

@Composable
internal fun DomainMark(domain: String, modifier: Modifier = Modifier) {
    Surface(
        modifier.size(40.dp), shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(domain.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun EmptyMessage(icon: ImageVector, title: String, description: String? = null) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            description?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun ChoiceMenu(
    label: String,
    choices: List<Pair<String, String>>,
    emptyLabel: String? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    title: String = "항목 선택",
    selectedId: String? = choices.firstOrNull { it.second == label }?.first,
    onChoice: (String?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        val select: @Composable RowScope.() -> Unit = {
            Text(label, Modifier.weight(1f, fill = !compact), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(6.dp))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        val available = enabled && (choices.isNotEmpty() || emptyLabel != null)
        if (compact) {
            TextButton(onClick = { open = true }, enabled = available,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                select(this)
            }
        } else {
            SecondaryButton(onClick = { open = true }, enabled = available, modifier = Modifier.fillMaxWidth()) {
                select(this)
            }
        }
    }
    if (open) {
        val options: List<Pair<String?, String>> = listOfNotNull(emptyLabel?.let { null to it }) + choices
        ChoiceDialog(
            title = title,
            options = options,
            selectedId = selectedId,
            onDismiss = { open = false },
            onChoice = {
                open = false
                onChoice(it)
            },
        )
    }
}

@Composable
internal fun ChoiceDialog(
    title: String,
    options: List<Pair<String?, String>>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onChoice: (String?) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        BoxWithConstraints {
            val selection = options.indexOfFirst { it.first == selectedId }.coerceAtLeast(0)
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.fillMaxWidth().heightIn(max = minOf(maxHeight * 0.84f, 560.dp))) {
                    Text(title, Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.titleLarge)
                    HorizontalDivider()
                    LazyColumn(
                        Modifier.weight(1f, fill = false).selectableGroup(),
                        state = rememberLazyListState(initialFirstVisibleItemIndex = selection),
                    ) {
                        itemsIndexed(options) { index, (id, name) ->
                            val selected = id == selectedId
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .selectable(selected, role = Role.RadioButton, onClick = { onChoice(id) })
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                RadioButton(selected = selected, onClick = null)
                            }
                            if (index != options.lastIndex) HorizontalDivider()
                        }
                    }
                    HorizontalDivider()
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(horizontal = 8.dp)) {
                        Text("닫기")
                    }
                }
            }
        }
    }
}
