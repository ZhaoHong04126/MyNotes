package com.example.mynotes.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.BuildConfig
import com.example.mynotes.data.local.BackupManifest
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.engine.elements.BuiltinElementPresets
import com.example.mynotes.ui.components.PageTemplatePickerDialog
import com.example.mynotes.ui.components.PageTemplatePreviewStrip
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private val FavoriteGoldColor = Color(0xFFE5A000)

/**
 * Samsung Notes (One UI Tablet)-inspired notebook shelf home screen featuring a collapsible
 * 248.dp neutral left navigation sidebar, open top header with search/sort/view toggle,
 * paper thumbnail grid & list modes, bottom-right compose FAB, folder tree, bookmarks, and trash.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenNotebook: (notebookId: String, initialPageIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpenElementDesigner: (collectionId: String?) -> Unit = {},
    suggestedBackupFileName: (() -> String)? = null,
    onExportBackup: (suspend (Uri) -> Result<BackupManifest>)? = null,
    onRestoreBackup: (suspend (Uri) -> Result<BackupManifest>)? = null,
    onRestartAfterRestore: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    @Suppress("SpellCheckingInspection")
    val snackbarHostState = remember { SnackbarHostState() }

    var showCreateNotebookDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Notebook?>(null) }
    var moveFolderTarget by remember { mutableStateOf<Notebook?>(null) }
    var permanentDeleteTarget by remember { mutableStateOf<Notebook?>(null) }
    var trashedActionTarget by remember { mutableStateOf<Notebook?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showManageFoldersScreen by remember { mutableStateOf(false) }
    var createSubfolderParent by remember { mutableStateOf<Folder?>(null) }
    var editFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<Folder?>(null) }
    var activeElementCollectionId by remember { mutableStateOf("__all__") }

    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreConfirmDialog by remember { mutableStateOf(false) }
    var isBackupBusy by remember { mutableStateOf(false) }
    var backupBusyMessage by remember { mutableStateOf("") }
    var isRestartingAfterRestore by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null || onExportBackup == null || isBackupBusy || isRestartingAfterRestore) return@rememberLauncherForActivityResult
        isBackupBusy = true
        backupBusyMessage = "正在建立本機備份…"
        scope.launch {
            val result = onExportBackup(uri)
            isBackupBusy = false
            backupBusyMessage = ""
            result.fold(
                onSuccess = {
                    showBackupDialog = false
                    snackbarHostState.showSnackbar("備份已完成匯出")
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("匯出失敗：${error.message ?: "未知錯誤"}")
                },
            )
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || onRestoreBackup == null || isBackupBusy || isRestartingAfterRestore) return@rememberLauncherForActivityResult
        isBackupBusy = true
        backupBusyMessage = "正在驗證並還原備份…"
        scope.launch {
            val result = onRestoreBackup(uri)
            isBackupBusy = false
            backupBusyMessage = ""
            result.fold(
                onSuccess = {
                    showRestoreConfirmDialog = false
                    isRestartingAfterRestore = true
                    launch {
                        snackbarHostState.showSnackbar("還原完成，即將重新載入")
                    }
                    delay(1200.milliseconds)
                    onRestartAfterRestore()
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("還原失敗：${error.message ?: "未知錯誤"}")
                },
            )
        }
    }

    val elementPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val targetCol = if (
                activeElementCollectionId == "__all__" ||
                activeElementCollectionId == com.example.mynotes.domain.model.ElementAsset.COLLECTION_SYSTEM
            ) {
                com.example.mynotes.domain.model.ElementAsset.COLLECTION_CUSTOM
            } else {
                activeElementCollectionId
            }
            viewModel.importElementImage(uri, collectionId = targetCol)
        }
    }

    if (showManageFoldersScreen) {
        ManageFoldersScreen(
            uiState = uiState,
            onBack = { showManageFoldersScreen = false },
            onCreateFolder = { name, color, parentId ->
                viewModel.createFolder(
                    name = name,
                    color = color,
                    parentId = parentId,
                    navigateToFolder = false,
                )
            },
            onUpdateFolder = { folderId, newName, newColor ->
                viewModel.renameFolder(folderId, newName, newColor)
            },
            onDeleteFolder = { folderId ->
                viewModel.deleteFolder(folderId)
            },
            onDeleteFolders = { folderIds ->
                viewModel.deleteFolders(folderIds)
            },
            modifier = modifier,
        )
        return
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Switch between floating rounded navigation card (expanded) and slim icon rail (collapsed)
        AnimatedContent(
            targetState = uiState.isSidebarOpen,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            label = "home_sidebar_mode",
        ) { isExpanded ->
            if (isExpanded) {
                HomeNavigationSidebar(
                    uiState = uiState,
                    onToggleSidebar = viewModel::toggleSidebar,
                    onSelectDestination = viewModel::selectDestination,
                    onToggleFolderExpanded = viewModel::toggleFolderExpanded,
                    onCreateFolderClick = {
                        createSubfolderParent = null
                        showCreateFolderDialog = true
                    },
                    onOpenManageFolders = { showManageFoldersScreen = true },
                    onCreateSubfolder = { parent ->
                        createSubfolderParent = parent
                        showCreateFolderDialog = true
                    },
                    onEditFolder = { editFolderTarget = it },
                    onDeleteFolder = { deleteFolderTarget = it },
                    onOpenBackupRestore = if (onExportBackup != null && onRestoreBackup != null) {
                        { showBackupDialog = true }
                    } else {
                        null
                    },
                )
            } else {
                HomeCollapsedNavRail(
                    uiState = uiState,
                    onExpandSidebar = viewModel::toggleSidebar,
                    onSelectDestination = viewModel::selectDestination,
                    onOpenBackupRestore = if (onExportBackup != null && onRestoreBackup != null) {
                        { showBackupDialog = true }
                    } else {
                        null
                    },
                )
            }
        }

        // Right-Hand Main Content Area
        val showNewNotebookAction = uiState.selectedDestination !is HomeNavDestination.Trash &&
            uiState.selectedDestination !is HomeNavDestination.BookmarkedPages &&
            uiState.selectedDestination !is HomeNavDestination.ElementsLibrary

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (showNewNotebookAction) {
                    FloatingActionButton(
                        onClick = { showCreateNotebookDialog = true },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = 4.dp,
                            pressedElevation = 6.dp,
                        ),
                        modifier = Modifier
                            .padding(end = 10.dp, bottom = 10.dp)
                            .size(58.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = "新增筆記本",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            },
            topBar = {
                HomeTopSearchSortBar(
                    uiState = uiState,
                    onSelectDestination = viewModel::selectDestination,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSelectSortOrder = viewModel::setSortOrder,
                    onToggleViewMode = viewModel::toggleViewMode,
                    onCreateSubfolderClick = {
                        createSubfolderParent = uiState.activeFolder
                        showCreateFolderDialog = true
                    },
                    onImportElementClick = {
                        elementPhotoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onDesignElementClick = {
                        val targetCol = if (
                            activeElementCollectionId == "__all__" ||
                            activeElementCollectionId == com.example.mynotes.domain.model.ElementAsset.COLLECTION_SYSTEM
                        ) {
                            com.example.mynotes.domain.model.ElementAsset.COLLECTION_CUSTOM
                        } else {
                            activeElementCollectionId
                        }
                        onOpenElementDesigner(targetCol)
                    },
                    onRequestEmptyTrash = { showEmptyTrashConfirm = true },
                )
            },
        ) { innerPadding ->
            when (uiState.selectedDestination) {
                HomeNavDestination.BookmarkedPages -> {
                    BookmarkedPagesContent(
                        bookmarkedPages = uiState.bookmarkedPages,
                        searchQuery = uiState.searchQuery,
                        onClearSearch = { viewModel.updateSearchQuery("") },
                        onOpenPage = { page ->
                            onOpenNotebook(page.notebookId, page.pageIndex)
                        },
                        onRemoveBookmark = { page ->
                            viewModel.removePageBookmark(page.pageId)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    )
                }

                HomeNavDestination.ElementsLibrary -> {
                    HomeElementsLibraryContent(
                        customElements = uiState.customElements,
                        elementCollections = uiState.elementCollections,
                        searchQuery = uiState.searchQuery,
                        activeCollectionId = activeElementCollectionId,
                        onActiveCollectionChange = { activeElementCollectionId = it },
                        onClearSearch = { viewModel.updateSearchQuery("") },
                        onImportImageClick = {
                            elementPhotoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onDesignElementClick = {
                            val targetCol = if (
                                activeElementCollectionId == "__all__" ||
                                activeElementCollectionId == com.example.mynotes.domain.model.ElementAsset.COLLECTION_SYSTEM
                            ) {
                                com.example.mynotes.domain.model.ElementAsset.COLLECTION_CUSTOM
                            } else {
                                activeElementCollectionId
                            }
                            onOpenElementDesigner(targetCol)
                        },
                        onCreateCollection = viewModel::createElementCollection,
                        onRenameCollection = viewModel::renameElementCollection,
                        onDeleteCollection = viewModel::deleteElementCollection,
                        onMoveAssetToCollection = viewModel::moveElementToCollection,
                        onRenameCustomAsset = viewModel::renameCustomElement,
                        onDeleteCustomAsset = viewModel::deleteCustomElement,
                        loadBitmap = viewModel::loadElementBitmap,
                        getCachedBitmap = viewModel::getCachedElementBitmap,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    )
                }

                else -> {
                    val isTrashView = uiState.selectedDestination is HomeNavDestination.Trash
                    val isAllFolders = uiState.selectedDestination is HomeNavDestination.AllFolders
                    val isFolderView = uiState.selectedDestination is HomeNavDestination.FolderView
                    val hasSubfolders = (isFolderView || isAllFolders) && uiState.currentSubfolders.isNotEmpty()
                    if (uiState.displayedNotebooks.isEmpty() && !hasSubfolders) {
                        HomeShelfEmptyState(
                            destination = uiState.selectedDestination,
                            activeFolderName = uiState.activeFolder?.name,
                            searchQuery = uiState.searchQuery,
                            onClearSearch = { viewModel.updateSearchQuery("") },
                            onCreateClick = { showCreateNotebookDialog = true },
                            onCreateSubfolderClick = when {
                                isAllFolders -> {
                                    {
                                        createSubfolderParent = null
                                        showCreateFolderDialog = true
                                    }
                                }
                                isFolderView -> uiState.activeFolder?.let { parent ->
                                    {
                                        createSubfolderParent = parent
                                        showCreateFolderDialog = true
                                    }
                                }
                                else -> null
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        )
                    } else if (uiState.viewMode == NotebookViewMode.LIST) {
                        val foldersById = uiState.foldersById
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 8.dp,
                                bottom = 104.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (hasSubfolders) {
                                item(key = "list_subfolders_header") {
                                    Text(
                                        text = "資料夾 (${uiState.currentSubfolders.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                    )
                                }
                                items(
                                    items = uiState.currentSubfolders,
                                    key = { "list_subfolder_${it.folder.id}" },
                                ) { subfolderNode ->
                                    SubfolderGridCard(
                                        node = subfolderNode,
                                        onOpen = {
                                            viewModel.selectDestination(
                                                HomeNavDestination.FolderView(subfolderNode.folder.id),
                                            )
                                        },
                                        onCreateSubfolder = {
                                            createSubfolderParent = subfolderNode.folder
                                            showCreateFolderDialog = true
                                        },
                                        onEdit = { editFolderTarget = subfolderNode.folder },
                                        onDelete = { deleteFolderTarget = subfolderNode.folder },
                                    )
                                }
                                if (uiState.displayedNotebooks.isNotEmpty()) {
                                    item(key = "list_notebooks_header") {
                                        Text(
                                            text = if (isAllFolders) {
                                                "未分類筆記 (${uiState.displayedNotebooks.size})"
                                            } else {
                                                "筆記 (${uiState.displayedNotebooks.size})"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                                        )
                                    }
                                }
                            }

                            items(items = uiState.displayedNotebooks, key = { "list_${it.id}" }) { notebook ->
                                val folder = if (!isFolderView && !isAllFolders) {
                                    notebook.folderId?.let { foldersById[it] }
                                } else {
                                    null
                                }
                                val thumbnailRevision = uiState.thumbnailRevisions[notebook.id] ?: 0L
                                NotebookListRow(
                                    notebook = notebook,
                                    folder = folder,
                                    thumbnailRevision = thumbnailRevision,
                                    getCachedThumbnail = viewModel::getCachedThumbnail,
                                    loadThumbnail = viewModel::loadThumbnail,
                                    isTrashView = isTrashView,
                                    onOpen = {
                                        if (isTrashView) {
                                            trashedActionTarget = notebook
                                        } else {
                                            onOpenNotebook(notebook.id, 0)
                                        }
                                    },
                                    onToggleFavorite = { viewModel.toggleFavorite(notebook) },
                                    onMoveToFolderRequest = { moveFolderTarget = notebook },
                                    onRenameRequest = { renameTarget = notebook },
                                    onMoveToTrashRequest = { viewModel.moveNotebookToTrash(notebook.id) },
                                    onRestoreRequest = { viewModel.restoreNotebookFromTrash(notebook.id) },
                                    onPermanentDeleteRequest = { permanentDeleteTarget = notebook },
                                )
                            }
                        }
                    } else {
                        val foldersById = uiState.foldersById
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 180.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 8.dp,
                                bottom = 104.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            // Compact Samsung Notes-style folder tiles strip for AllFolders & FolderView
                            if (hasSubfolders) {
                                item(
                                    key = "subfolders_strip",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        items(
                                            items = uiState.currentSubfolders,
                                            key = { "folder_tile_${it.folder.id}" },
                                        ) { subfolderNode ->
                                            FolderTileCard(
                                                node = subfolderNode,
                                                onOpen = {
                                                    viewModel.selectDestination(
                                                        HomeNavDestination.FolderView(subfolderNode.folder.id),
                                                    )
                                                },
                                                onCreateSubfolder = {
                                                    createSubfolderParent = subfolderNode.folder
                                                    showCreateFolderDialog = true
                                                },
                                                onEdit = { editFolderTarget = subfolderNode.folder },
                                                onDelete = { deleteFolderTarget = subfolderNode.folder },
                                            )
                                        }
                                    }
                                }
                                if (uiState.displayedNotebooks.isNotEmpty() && isAllFolders) {
                                    item(
                                        key = "notebooks_header",
                                        span = { GridItemSpan(maxLineSpan) },
                                    ) {
                                        Text(
                                            text = "未分類筆記 (${uiState.displayedNotebooks.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                            }

                            items(items = uiState.displayedNotebooks, key = { it.id }) { notebook ->
                                val folder = if (!isFolderView && !isAllFolders) {
                                    notebook.folderId?.let { foldersById[it] }
                                } else {
                                    null
                                }
                                val thumbnailRevision = uiState.thumbnailRevisions[notebook.id] ?: 0L
                                NotebookGridCard(
                                    notebook = notebook,
                                    folder = folder,
                                    thumbnailRevision = thumbnailRevision,
                                    getCachedThumbnail = viewModel::getCachedThumbnail,
                                    loadThumbnail = viewModel::loadThumbnail,
                                    isTrashView = isTrashView,
                                    onOpen = {
                                        if (isTrashView) {
                                            trashedActionTarget = notebook
                                        } else {
                                            onOpenNotebook(notebook.id, 0)
                                        }
                                    },
                                    onToggleFavorite = { viewModel.toggleFavorite(notebook) },
                                    onMoveToFolderRequest = { moveFolderTarget = notebook },
                                    onRenameRequest = { renameTarget = notebook },
                                    onMoveToTrashRequest = { viewModel.moveNotebookToTrash(notebook.id) },
                                    onRestoreRequest = { viewModel.restoreNotebookFromTrash(notebook.id) },
                                    onPermanentDeleteRequest = { permanentDeleteTarget = notebook },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateNotebookDialog) {
        CreateNotebookDialog(
            folderNodes = uiState.allFolderTreeNodes,
            initialFolderId = uiState.activeFolderId,
            onDismiss = { showCreateNotebookDialog = false },
            onConfirm = { title, coverColor, template, folderId ->
                showCreateNotebookDialog = false
                viewModel.createNotebook(
                    title = title,
                    coverColor = coverColor,
                    defaultTemplate = template,
                    folderId = folderId,
                    onCreated = { notebookId -> onOpenNotebook(notebookId, 0) },
                )
            },
        )
    }

    renameTarget?.let { target ->
        RenameNotebookDialog(
            initialTitle = target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                viewModel.renameNotebook(target.id, newTitle)
                renameTarget = null
            },
        )
    }

    moveFolderTarget?.let { target ->
        MoveToFolderDialog(
            notebook = target,
            folderNodes = uiState.allFolderTreeNodes,
            onDismiss = { moveFolderTarget = null },
            onSelectFolder = { folderId ->
                viewModel.moveNotebookToFolder(target.id, folderId)
                moveFolderTarget = null
            },
            onCreateNewFolder = {
                moveFolderTarget = null
                createSubfolderParent = null
                showCreateFolderDialog = true
            },
        )
    }

    trashedActionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { trashedActionTarget = null },
            title = { Text("已刪除的筆記本") },
            text = {
                Text("「${target.title}」目前位於最近刪除。請先還原後再開啟編輯，或選擇永久刪除。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.restoreNotebookFromTrash(target.id)
                        trashedActionTarget = null
                    },
                ) {
                    Text("還原筆記本")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            trashedActionTarget = null
                            permanentDeleteTarget = target
                        },
                    ) {
                        Text("永久刪除", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { trashedActionTarget = null }) {
                        Text("取消")
                    }
                }
            },
        )
    }

    permanentDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { permanentDeleteTarget = null },
            title = { Text("永久刪除筆記本？") },
            text = {
                Text(
                    "「${target.title}」及其全部 ${target.pageCount} 頁內容將從裝置永久移除，且無法復原。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNotebookPermanently(target.id)
                        permanentDeleteTarget = null
                    },
                ) {
                    Text("永久刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { permanentDeleteTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            title = { Text("清空垃圾桶？") },
            text = {
                Text("最近刪除中的 ${uiState.trashedCount} 本筆記本將被永久刪除，且無法復原。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.emptyTrash()
                        showEmptyTrashConfirm = false
                    },
                ) {
                    Text("全部永久刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showCreateFolderDialog) {
        val parent = createSubfolderParent
        FolderEditorDialog(
            dialogTitle = if (parent != null) "在「${parent.name}」新增子資料夾" else "新增資料夾",
            confirmLabel = "建立",
            initialName = "",
            initialColor = parent?.color ?: FolderAccentColors.palette.first(),
            onDismiss = {
                showCreateFolderDialog = false
                createSubfolderParent = null
            },
            onConfirm = { name, color ->
                viewModel.createFolder(name = name, color = color, parentId = parent?.id)
                showCreateFolderDialog = false
                createSubfolderParent = null
            },
        )
    }

    editFolderTarget?.let { folder ->
        FolderEditorDialog(
            dialogTitle = "編輯資料夾",
            confirmLabel = "儲存",
            initialName = folder.name,
            initialColor = folder.color,
            onDismiss = { editFolderTarget = null },
            onConfirm = { name, color ->
                viewModel.renameFolder(folder.id, name, color)
                editFolderTarget = null
            },
        )
    }

    deleteFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text("刪除資料夾？") },
            text = {
                Text("刪除「${folder.name}」資料夾不會刪除裡面的筆記本；若有子資料夾將移至上一層，筆記本仍會保留在「所有筆記」中。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFolder(folder.id)
                        deleteFolderTarget = null
                    },
                ) {
                    Text("刪除資料夾", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    if (showBackupDialog) {
        BackupRestoreDialog(
            isBusy = isBackupBusy || isRestartingAfterRestore,
            busyMessage = if (isRestartingAfterRestore) "還原完成，即將重新載入…" else backupBusyMessage,
            onDismiss = {
                if (!isBackupBusy && !isRestartingAfterRestore) {
                    showBackupDialog = false
                }
            },
            onExportClick = {
                val fileName = suggestedBackupFileName?.invoke() ?: "MyNotes_Backup.zip"
                exportBackupLauncher.launch(fileName)
            },
            onRestoreClick = {
                showRestoreConfirmDialog = true
            },
        )
    }

    if (showRestoreConfirmDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isBackupBusy && !isRestartingAfterRestore) {
                    showRestoreConfirmDialog = false
                }
            },
            title = { Text("確認還原備份？") },
            text = {
                Text("將覆蓋目前所有筆記、手寫筆跡、資料夾與自訂素材，且無法復原。確定要選擇備份檔還原嗎？")
            },
            confirmButton = {
                Button(
                    enabled = !isBackupBusy && !isRestartingAfterRestore,
                    onClick = {
                        showRestoreConfirmDialog = false
                        restoreBackupLauncher.launch(arrayOf("application/zip"))
                    },
                ) {
                    Text("確定選擇備份檔")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBackupBusy && !isRestartingAfterRestore,
                    onClick = { showRestoreConfirmDialog = false },
                ) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun BackupRestoreDialog(
    isBusy: Boolean,
    busyMessage: String,
    onDismiss: () -> Unit,
    onExportClick: () -> Unit,
    onRestoreClick: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.FolderZip,
                contentDescription = null,
            )
        },
        title = { Text("備份與還原") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            text = busyMessage.ifEmpty { "處理中…" },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    Text(
                        text = "將資料庫、所有手寫筆跡、公式與文字區塊、自訂素材及 PDF 匯出為單一離線 ZIP 檔案（不含可重建的縮圖快取）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onExportClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("匯出本機備份 (.zip)")
                    }
                    OutlinedButton(
                        onClick = onRestoreClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("從備份還原")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
            ) {
                Text("關閉")
            }
        },
    )
}

@Composable
private fun HomeNavigationSidebar(
    uiState: HomeUiState,
    onToggleSidebar: () -> Unit,
    onSelectDestination: (HomeNavDestination) -> Unit,
    onToggleFolderExpanded: (String) -> Unit,
    onCreateFolderClick: () -> Unit,
    onOpenManageFolders: () -> Unit,
    onCreateSubfolder: (Folder) -> Unit,
    onEditFolder: (Folder) -> Unit,
    onDeleteFolder: (Folder) -> Unit,
    onOpenBackupRestore: (() -> Unit)? = null,
) {
    // Floating rounded 4-corner card inset from status bar, left edge, and bottom bar
    Surface(
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 14.dp, top = 8.dp, end = 4.dp, bottom = 14.dp)
            .width(248.dp)
            .fillMaxHeight(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 2.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            // Card Header: Collapse Menu icon + MyNotes Brand
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onToggleSidebar,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "收合側邊欄",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = "MyNotes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Scrollable Primary Filters + Folders Section (Samsung Notes drawer order)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // 1. Primary Destinations
                item(key = "nav_all") {
                    val isSelected = uiState.selectedDestination is HomeNavDestination.AllNotebooks
                    SidebarNavItem(
                        label = "所有筆記",
                        icon = if (isSelected) Icons.Rounded.Description else Icons.Outlined.Description,
                        badgeCount = uiState.allActiveCount,
                        selected = isSelected,
                        onClick = { onSelectDestination(HomeNavDestination.AllNotebooks) },
                    )
                }
                item(key = "nav_favorites") {
                    val isSelected = uiState.selectedDestination is HomeNavDestination.Favorites
                    SidebarNavItem(
                        label = "已加星號",
                        icon = if (isSelected) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        iconTint = if (isSelected) {
                            FavoriteGoldColor
                        } else {
                            Color(0xFFD99A00)
                        },
                        badgeCount = uiState.favoriteCount,
                        selected = isSelected,
                        onClick = { onSelectDestination(HomeNavDestination.Favorites) },
                    )
                }
                item(key = "nav_bookmarks") {
                    val isSelected = uiState.selectedDestination is HomeNavDestination.BookmarkedPages
                    SidebarNavItem(
                        label = "書籤頁面",
                        icon = if (isSelected) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        badgeCount = uiState.bookmarkedPageCount,
                        selected = isSelected,
                        onClick = { onSelectDestination(HomeNavDestination.BookmarkedPages) },
                    )
                }
                item(key = "nav_elements_library") {
                    SidebarNavItem(
                        label = "素材庫",
                        icon = Icons.Outlined.Interests,
                        badgeCount = uiState.totalElementCount,
                        selected = uiState.selectedDestination is HomeNavDestination.ElementsLibrary,
                        onClick = { onSelectDestination(HomeNavDestination.ElementsLibrary) },
                    )
                }
                item(key = "nav_trash") {
                    val isSelected = uiState.selectedDestination is HomeNavDestination.Trash
                    SidebarNavItem(
                        label = "最近刪除",
                        icon = if (isSelected) Icons.Rounded.DeleteOutline else Icons.Outlined.DeleteOutline,
                        iconTint = if (isSelected) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        badgeCount = uiState.trashedCount,
                        selected = isSelected,
                        onClick = { onSelectDestination(HomeNavDestination.Trash) },
                    )
                }

                item(key = "divider_folders") {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    )
                }

                // 2. Clickable "資料夾" (All Folders) nav row matching Samsung Notes
                item(key = "folders_header") {
                    val isSelected = uiState.selectedDestination is HomeNavDestination.AllFolders
                    Surface(
                        onClick = { onSelectDestination(HomeNavDestination.AllFolders) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.Folder else Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "資料夾",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (uiState.allFoldersItemCount > 0) {
                                Text(
                                    text = uiState.allFoldersItemCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = onCreateFolderClick,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "新增資料夾",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                items(
                    items = uiState.sidebarFolderNodes,
                    key = { "folder_${it.folder.id}" },
                ) { node ->
                    val isSelected = (uiState.selectedDestination as? HomeNavDestination.FolderView)
                        ?.folderId == node.folder.id
                    SidebarFolderItem(
                        node = node,
                        selected = isSelected,
                        onClick = { onSelectDestination(HomeNavDestination.FolderView(node.folder.id)) },
                        onToggleExpand = { onToggleFolderExpanded(node.folder.id) },
                        onCreateSubfolder = { onCreateSubfolder(node.folder) },
                        onEdit = { onEditFolder(node.folder) },
                        onDelete = { onDeleteFolder(node.folder) },
                    )
                }

                item(key = "manage_folders_btn") {
                    Surface(
                        onClick = onOpenManageFolders,
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "管理資料夾",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 3. Bottom Utility Footer (Backup & Restore + subtle Version)
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            )
            if (onOpenBackupRestore != null) {
                SidebarNavItem(
                    label = "備份與還原",
                    icon = Icons.Rounded.FolderZip,
                    badgeCount = 0,
                    selected = false,
                    onClick = onOpenBackupRestore,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "離線手寫筆記",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    iconTint: Color = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    },
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badgeCount > 0) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SidebarFolderItem(
    node: FolderTreeNode,
    selected: Boolean,
    onClick: () -> Unit,
    onToggleExpand: () -> Unit,
    onCreateSubfolder: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val folder = node.folder
    var menuExpanded by remember { mutableStateOf(false) }

    val effectiveDepth = node.depth.coerceAtMost(4)
    val isNested = effectiveDepth > 0
    val firstGuideX = 35.5.dp
    val depthStep = 24.dp
    val pillStartDp = if (isNested) {
        firstGuideX + depthStep * (effectiveDepth - 1) + 11.dp
    } else {
        0.dp
    }

    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else if (isNested) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val strokeWidthPx = 1.35.dp.toPx()
                val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val overhangPx = 2.dp.toPx()
                val centerY = size.height / 2f
                val cornerRadiusPx = 6.dp.toPx()

                // Continuous vertical guide lines for ancestor levels that still have siblings below
                node.ancestorLines.forEachIndexed { ancestorIdx, drawLine ->
                    if (drawLine && ancestorIdx < 4) {
                        val x = (firstGuideX + depthStep * ancestorIdx).toPx()
                        drawLine(
                            color = guideColor,
                            start = Offset(x, -overhangPx),
                            end = Offset(x, size.height + overhangPx),
                            strokeWidth = strokeWidthPx,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Curved L-branch connecting immediate parent column to this nested folder pill
                if (isNested) {
                    val parentLineX = (firstGuideX + depthStep * (effectiveDepth - 1)).toPx()
                    val branchEndX = parentLineX + 9.dp.toPx()

                    if (!node.isLastSibling) {
                        drawLine(
                            color = guideColor,
                            start = Offset(parentLineX, -overhangPx),
                            end = Offset(parentLineX, size.height + overhangPx),
                            strokeWidth = strokeWidthPx,
                            cap = StrokeCap.Round,
                        )
                    }

                    val elbowPath = Path().apply {
                        moveTo(parentLineX, -overhangPx)
                        lineTo(parentLineX, (centerY - cornerRadiusPx).coerceAtLeast(0f))
                        quadraticTo(
                            parentLineX,
                            centerY,
                            (parentLineX + cornerRadiusPx).coerceAtMost(branchEndX),
                            centerY,
                        )
                        lineTo(branchEndX, centerY)
                    }
                    drawPath(
                        path = elbowPath,
                        color = guideColor,
                        style = stroke,
                    )
                }

                // Subtle stem emerging below an expanded parent folder icon
                if (node.hasChildren && node.isExpanded && effectiveDepth < 4) {
                    val childLineX = (firstGuideX + depthStep * effectiveDepth).toPx()
                    drawLine(
                        color = guideColor,
                        start = Offset(childLineX, size.height - 6.dp.toPx()),
                        end = Offset(childLineX, size.height + overhangPx),
                        strokeWidth = strokeWidthPx,
                        cap = StrokeCap.Round,
                    )
                }
            },
    ) {
        // Indent the rounded pill itself so selected child folders visually nest under their parent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = pillStartDp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                )
                .padding(
                    start = if (isNested) 6.dp else 6.dp,
                    end = 4.dp,
                    top = if (isNested) 5.dp else 6.dp,
                    bottom = if (isNested) 5.dp else 6.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isNested) 4.dp else 2.dp),
        ) {
            if (node.hasChildren) {
                Box(
                    modifier = Modifier
                        .size(if (isNested) 16.dp else 18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExpand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (node.isExpanded) {
                            Icons.Rounded.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                        },
                        contentDescription = if (node.isExpanded) "收合子資料夾" else "展開子資料夾",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(if (isNested) 14.dp else 16.dp),
                    )
                }
            } else if (!isNested) {
                // Keep all root folder icons aligned in one crisp vertical column
                Spacer(modifier = Modifier.width(18.dp))
            }

            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (isNested) Color(folder.color).copy(alpha = 0.88f) else Color(folder.color),
                modifier = Modifier.size(if (isNested) 16.dp else 19.dp),
            )
            Spacer(modifier = Modifier.width(if (isNested) 3.dp else 5.dp))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isNested) 13.5.sp else 14.5.sp,
                ),
                fontWeight = when {
                    selected -> FontWeight.SemiBold
                    !isNested && node.isExpanded -> FontWeight.Medium
                    else -> FontWeight.Normal
                },
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (node.totalNotebookCount > 0) {
                Text(
                    text = node.totalNotebookCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "資料夾選項",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("新增子資料夾") },
                        leadingIcon = {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onCreateSubfolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("編輯資料夾") },
                        leadingIcon = {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("刪除資料夾", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCollapsedNavRail(
    uiState: HomeUiState,
    onExpandSidebar: () -> Unit,
    onSelectDestination: (HomeNavDestination) -> Unit,
    onOpenBackupRestore: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(64.dp)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 24.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Expand sidebar menu icon aligned vertically with the expanded card's hamburger icon
        IconButton(
            onClick = onExpandSidebar,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "展開側邊欄",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Primary navigation icons
        val isAll = uiState.selectedDestination is HomeNavDestination.AllNotebooks
        CollapsedRailIconButton(
            icon = if (isAll) Icons.Rounded.Description else Icons.Outlined.Description,
            contentDescription = "所有筆記",
            selected = isAll,
            onClick = { onSelectDestination(HomeNavDestination.AllNotebooks) },
        )

        val isFav = uiState.selectedDestination is HomeNavDestination.Favorites
        CollapsedRailIconButton(
            icon = if (isFav) Icons.Rounded.Star else Icons.Outlined.StarOutline,
            contentDescription = "已加星號",
            selected = isFav,
            iconTint = if (isFav) FavoriteGoldColor else Color(0xFFD99A00),
            onClick = { onSelectDestination(HomeNavDestination.Favorites) },
        )

        val isBookmark = uiState.selectedDestination is HomeNavDestination.BookmarkedPages
        CollapsedRailIconButton(
            icon = if (isBookmark) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = "書籤頁面",
            selected = isBookmark,
            onClick = { onSelectDestination(HomeNavDestination.BookmarkedPages) },
        )

        val isElements = uiState.selectedDestination is HomeNavDestination.ElementsLibrary
        CollapsedRailIconButton(
            icon = Icons.Outlined.Interests,
            contentDescription = "素材庫",
            selected = isElements,
            onClick = { onSelectDestination(HomeNavDestination.ElementsLibrary) },
        )

        val isTrash = uiState.selectedDestination is HomeNavDestination.Trash
        CollapsedRailIconButton(
            icon = Icons.Outlined.DeleteOutline,
            contentDescription = "最近刪除",
            selected = isTrash,
            iconTint = if (isTrash) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            onClick = { onSelectDestination(HomeNavDestination.Trash) },
        )

        HorizontalDivider(
            modifier = Modifier
                .width(24.dp)
                .padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
        )

        // Folder icon navigates straight to All Folders view
        val isFolder = uiState.selectedDestination is HomeNavDestination.AllFolders ||
            uiState.selectedDestination is HomeNavDestination.FolderView
        CollapsedRailIconButton(
            icon = if (isFolder) Icons.Rounded.Folder else Icons.Outlined.Folder,
            contentDescription = "資料夾",
            selected = isFolder,
            onClick = { onSelectDestination(HomeNavDestination.AllFolders) },
        )

        Spacer(modifier = Modifier.weight(1f))

        if (onOpenBackupRestore != null) {
            CollapsedRailIconButton(
                icon = Icons.Rounded.FolderZip,
                contentDescription = "備份與還原",
                selected = false,
                onClick = onOpenBackupRestore,
            )
        }
    }
}

@Composable
private fun CollapsedRailIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconTint: Color = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    },
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)
        } else {
            Color.Transparent
        },
        modifier = Modifier.size(42.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun HomeTopSearchSortBar(
    uiState: HomeUiState,
    onSelectDestination: (HomeNavDestination) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOrder: (NotebookSortOrder) -> Unit,
    onToggleViewMode: () -> Unit,
    onCreateSubfolderClick: () -> Unit,
    onImportElementClick: () -> Unit,
    onDesignElementClick: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val searchFieldState = rememberTextFieldState(initialText = uiState.searchQuery)
    val latestQuery by rememberUpdatedState(uiState.searchQuery)
    val latestOnSearchQueryChange by rememberUpdatedState(onSearchQueryChange)

    LaunchedEffect(uiState.searchQuery) {
        if (searchFieldState.text.toString() != uiState.searchQuery) {
            searchFieldState.setTextAndPlaceCursorAtEnd(uiState.searchQuery)
        }
    }
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }
            .collect { text ->
                if (text != latestQuery) {
                    latestOnSearchQueryChange(text)
                }
            }
    }

    val sectionTitle = when (uiState.selectedDestination) {
        HomeNavDestination.AllNotebooks -> "所有筆記"
        HomeNavDestination.Favorites -> "已加星號"
        HomeNavDestination.BookmarkedPages -> "書籤頁面"
        HomeNavDestination.ElementsLibrary -> "素材庫"
        HomeNavDestination.AllFolders -> "資料夾"
        is HomeNavDestination.FolderView -> uiState.activeFolder?.name ?: "資料夾"
        HomeNavDestination.Trash -> "最近刪除"
    }

    val subtitleText = when (uiState.selectedDestination) {
        HomeNavDestination.BookmarkedPages -> "${uiState.bookmarkedPages.size} 個頁面"
        HomeNavDestination.ElementsLibrary -> "${uiState.customElements.size} 個自訂 • ${BuiltinElementPresets.all.size} 個內建 • ${uiState.elementCollections.size} 個分類"
        HomeNavDestination.AllFolders -> {
            val fCount = uiState.currentSubfolders.size
            val nCount = uiState.displayedNotebooks.size
            if (fCount == 0 && nCount == 0) {
                "尚無資料夾"
            } else {
                "$fCount 個資料夾 • $nCount 本筆記"
            }
        }
        HomeNavDestination.Trash -> "${uiState.displayedNotebooks.size} 本筆記本"
        else -> {
            if (uiState.displayedNotebooks.isEmpty() && uiState.searchQuery.isBlank()) {
                "尚無筆記"
            } else {
                "${uiState.displayedNotebooks.size} 本筆記"
            }
        }
    }

    val isNotebookShelf = uiState.selectedDestination !is HomeNavDestination.ElementsLibrary &&
        uiState.selectedDestination !is HomeNavDestination.BookmarkedPages

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (uiState.isSidebarOpen) 24.dp else 12.dp,
                    end = 20.dp,
                    top = 14.dp,
                    bottom = 14.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Bold One UI Section Title & subtle count
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sectionTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Borderless One UI Search Capsule
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 230.dp)
                    .height(40.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (uiState.searchQuery.isEmpty()) {
                            Text(
                                text = when (uiState.selectedDestination) {
                                    is HomeNavDestination.BookmarkedPages -> "搜尋書籤..."
                                    is HomeNavDestination.ElementsLibrary -> "搜尋素材..."
                                    else -> "搜尋筆記..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            state = searchFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除搜尋",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Sort Pill Button (hidden in Elements Library)
            if (uiState.selectedDestination !is HomeNavDestination.ElementsLibrary) {
                Box {
                    Surface(
                        onClick = { sortMenuExpanded = true },
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "排序方式",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = uiState.sortOrder.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        NotebookSortOrder.entries.forEach { order ->
                            val isCurrent = uiState.sortOrder == order
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.displayName,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                                trailingIcon = if (isCurrent) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    sortMenuExpanded = false
                                    onSelectSortOrder(order)
                                },
                            )
                        }
                    }
                }
            }

            // Grid / List View Mode Toggle (iconic Samsung Notes header control)
            if (isNotebookShelf) {
                Surface(
                    onClick = onToggleViewMode,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (uiState.viewMode == NotebookViewMode.GRID) {
                                Icons.AutoMirrored.Rounded.ViewList
                            } else {
                                Icons.Rounded.GridView
                            },
                            contentDescription = if (uiState.viewMode == NotebookViewMode.GRID) {
                                "切換清單檢視"
                            } else {
                                "切換格狀檢視"
                            },
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // "+ 新增資料夾" / "+ 子資料夾" compact action when viewing AllFolders or inside a folder
            if (uiState.selectedDestination is HomeNavDestination.AllFolders ||
                uiState.selectedDestination is HomeNavDestination.FolderView
            ) {
                val isAllFoldersDest = uiState.selectedDestination is HomeNavDestination.AllFolders
                Surface(
                    onClick = onCreateSubfolderClick,
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.height(40.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = if (isAllFoldersDest) "新增資料夾" else "新增子資料夾",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = if (isAllFoldersDest) "新增資料夾" else "子資料夾",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                    }
                }
            }

            // "設計素材" + "匯入圖片" Buttons when viewing Elements Library
            if (uiState.selectedDestination is HomeNavDestination.ElementsLibrary) {
                OutlinedButton(
                    onClick = onDesignElementClick,
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Draw,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "設計素材",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
                Button(
                    onClick = onImportElementClick,
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "匯入圖片",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }

            // Empty Trash Action (only visible in Trash view when non-empty)
            if (uiState.selectedDestination is HomeNavDestination.Trash && uiState.trashedCount > 0) {
                OutlinedButton(
                    onClick = onRequestEmptyTrash,
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("清空垃圾桶", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // Clickable Breadcrumb Trail when inside a nested subfolder (e.g. 微積分 > 多變量)
        if (uiState.folderBreadcrumbs.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                uiState.folderBreadcrumbs.forEachIndexed { index, crumb ->
                    val isLast = index == uiState.folderBreadcrumbs.lastIndex
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (!isLast) {
                                    Modifier.clickable {
                                        onSelectDestination(HomeNavDestination.FolderView(crumb.id))
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = Color(crumb.color),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = crumb.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderTileCard(
    node: FolderTreeNode,
    onOpen: () -> Unit,
    onCreateSubfolder: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val folder = node.folder
    val accent = Color(folder.color)
    var menuExpanded by remember { mutableStateOf(false) }

    // Samsung Notes-style compact layered folder tile
    Box(
        modifier = Modifier
            .width(120.dp)
            .height(106.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
    ) {
        // Back colored folder body
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = accent.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                ),
        )

        // Subtle inner white paper peek
        Box(
            modifier = Modifier
                .padding(start = 10.dp, end = 10.dp, top = 12.dp)
                .fillMaxSize()
                .background(
                    color = Color.White.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
                ),
        )

        // Front rounded folder flap (angled top-right cutout visual feel via clean stepped top bar)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(82.dp),
        ) {
            // Left tab shoulder
            Box(
                modifier = Modifier
                    .width(58.dp)
                    .height(10.dp)
                    .background(
                        color = accent.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                    ),
            )
            // Main frosted light pocket body
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(
                    topStart = 0.dp,
                    topEnd = 14.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 16.dp,
                ),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                border = BorderStroke(
                    width = 0.75.dp,
                    color = accent.copy(alpha = 0.22f),
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 9.dp),
                ) {
                    Text(
                        text = node.totalNotebookCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "資料夾選項",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("新增子資料夾") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onCreateSubfolder()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("編輯資料夾") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEdit()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("刪除資料夾", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(end = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubfolderGridCard(
    node: FolderTreeNode,
    onOpen: () -> Unit,
    onCreateSubfolder: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val folder = node.folder
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(folder.color).copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = Color(folder.color),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaParts = buildList {
                    if (node.directSubfolderCount > 0) {
                        add("${node.directSubfolderCount} 個子資料夾")
                    }
                    add("${node.totalNotebookCount} 本筆記")
                }
                Text(
                    text = metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "子資料夾選項",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("新增子資料夾") },
                        leadingIcon = {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onCreateSubfolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("編輯資料夾") },
                        leadingIcon = {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("刪除資料夾", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NotebookGridCard(
    notebook: Notebook,
    folder: Folder?,
    thumbnailRevision: Long,
    getCachedThumbnail: (String) -> Bitmap?,
    loadThumbnail: suspend (String) -> Bitmap?,
    isTrashView: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToFolderRequest: () -> Unit,
    onRenameRequest: () -> Unit,
    onMoveToTrashRequest: () -> Unit,
    onRestoreRequest: () -> Unit,
    onPermanentDeleteRequest: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverColor = Color(notebook.coverColor)

    val previewBitmap by produceState(
        initialValue = getCachedThumbnail(notebook.id),
        key1 = notebook.id,
        key2 = thumbnailRevision,
        key3 = notebook.updatedAt,
    ) {
        value = loadThumbnail(notebook.id)
    }

    // Samsung Notes style: rounded white thumbnail sheet with title & metadata cleanly underneath
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // White paper preview sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.76f),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 1.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Slim colored binding strip preserving notebook color identity
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(4.dp)
                            .background(if (isTrashView) coverColor.copy(alpha = 0.45f) else coverColor),
                    )

                    // White paper surface rendering Page 1 cached Bitmap
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color.White),
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "${notebook.title} 第一頁預覽",
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // Delicate inner depth gradient along spine edge
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(8.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.05f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                // Soft dim scrim for trashed notebooks
                if (isTrashView) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.12f)),
                    )
                }

                // Bottom-Start: Subtle folder tag pill when browsing outside the folder itself
                if (folder != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 8.dp, end = 10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.90f),
                        border = BorderStroke(0.5.dp, Color(0xFFDCDFE6)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(folder.color)),
                            )
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF2D313A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Top-End: Light frosted capsule for Favorite Star & overflow menu
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.88f),
                    border = BorderStroke(0.5.dp, Color(0xFFDCDFE6)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isTrashView) {
                            IconButton(
                                onClick = onToggleFavorite,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = if (notebook.isFavorite) {
                                        Icons.Rounded.Star
                                    } else {
                                        Icons.Rounded.StarOutline
                                    },
                                    contentDescription = if (notebook.isFavorite) "取消星號" else "加入星號",
                                    tint = if (notebook.isFavorite) {
                                        FavoriteGoldColor
                                    } else {
                                        Color(0xFF5C606B)
                                    },
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "筆記本選項",
                                    tint = Color(0xFF5C606B),
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            NotebookActionsMenu(
                                expanded = menuExpanded,
                                isTrashView = isTrashView,
                                onDismiss = { menuExpanded = false },
                                onMoveToFolderRequest = onMoveToFolderRequest,
                                onRenameRequest = onRenameRequest,
                                onMoveToTrashRequest = onMoveToTrashRequest,
                                onRestoreRequest = onRestoreRequest,
                                onPermanentDeleteRequest = onPermanentDeleteRequest,
                            )
                        }
                    }
                }
            }
        }

        // Title & Metadata cleanly below the thumbnail sheet (Samsung Notes style)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = notebook.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${formatTimestamp(notebook.updatedAt)} • ${notebook.pageCount} 頁",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun NotebookListRow(
    notebook: Notebook,
    folder: Folder?,
    thumbnailRevision: Long,
    getCachedThumbnail: (String) -> Bitmap?,
    loadThumbnail: suspend (String) -> Bitmap?,
    isTrashView: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToFolderRequest: () -> Unit,
    onRenameRequest: () -> Unit,
    onMoveToTrashRequest: () -> Unit,
    onRestoreRequest: () -> Unit,
    onPermanentDeleteRequest: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverColor = Color(notebook.coverColor)

    val previewBitmap by produceState(
        initialValue = getCachedThumbnail(notebook.id),
        key1 = notebook.id,
        key2 = thumbnailRevision,
        key3 = notebook.updatedAt,
    ) {
        value = loadThumbnail(notebook.id)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Mini rounded paper thumbnail
            Surface(
                modifier = Modifier.size(width = 46.dp, height = 60.dp),
                shape = RoundedCornerShape(8.dp),
                color = Color.White,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
                ),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(3.dp)
                            .background(if (isTrashView) coverColor.copy(alpha = 0.45f) else coverColor),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color.White),
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "${notebook.title} 縮圖",
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            // Title & metadata
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = notebook.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${formatTimestamp(notebook.updatedAt)} • ${notebook.pageCount} 頁",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (folder != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(folder.color)),
                            )
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Actions
            if (!isTrashView) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = if (notebook.isFavorite) {
                            Icons.Rounded.Star
                        } else {
                            Icons.Rounded.StarOutline
                        },
                        contentDescription = if (notebook.isFavorite) "取消星號" else "加入星號",
                        tint = if (notebook.isFavorite) {
                            FavoriteGoldColor
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "筆記本選項",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                NotebookActionsMenu(
                    expanded = menuExpanded,
                    isTrashView = isTrashView,
                    onDismiss = { menuExpanded = false },
                    onMoveToFolderRequest = onMoveToFolderRequest,
                    onRenameRequest = onRenameRequest,
                    onMoveToTrashRequest = onMoveToTrashRequest,
                    onRestoreRequest = onRestoreRequest,
                    onPermanentDeleteRequest = onPermanentDeleteRequest,
                )
            }
        }
    }
}

@Composable
private fun NotebookActionsMenu(
    expanded: Boolean,
    isTrashView: Boolean,
    onDismiss: () -> Unit,
    onMoveToFolderRequest: () -> Unit,
    onRenameRequest: () -> Unit,
    onMoveToTrashRequest: () -> Unit,
    onRestoreRequest: () -> Unit,
    onPermanentDeleteRequest: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        if (isTrashView) {
            DropdownMenuItem(
                text = { Text("還原筆記本") },
                leadingIcon = {
                    Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null)
                },
                onClick = {
                    onDismiss()
                    onRestoreRequest()
                },
            )
            DropdownMenuItem(
                text = { Text("永久刪除", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    onDismiss()
                    onPermanentDeleteRequest()
                },
            )
        } else {
            DropdownMenuItem(
                text = { Text("移動至資料夾") },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Rounded.DriveFileMove,
                        contentDescription = null,
                    )
                },
                onClick = {
                    onDismiss()
                    onMoveToFolderRequest()
                },
            )
            DropdownMenuItem(
                text = { Text("重新命名") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.DriveFileRenameOutline,
                        contentDescription = null,
                    )
                },
                onClick = {
                    onDismiss()
                    onRenameRequest()
                },
            )
            DropdownMenuItem(
                text = { Text("移至垃圾桶", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    onDismiss()
                    onMoveToTrashRequest()
                },
            )
        }
    }
}

@Composable
private fun BookmarkedPagesContent(
    bookmarkedPages: List<BookmarkedPageSummary>,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onOpenPage: (BookmarkedPageSummary) -> Unit,
    onRemoveBookmark: (BookmarkedPageSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (bookmarkedPages.isEmpty()) {
        Column(
            modifier = modifier.padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = if (searchQuery.isNotBlank()) "找不到符合的書籤頁面" else "尚無書籤頁面",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (searchQuery.isNotBlank()) {
                    "請嘗試其他關鍵字或清除搜尋條件。"
                } else {
                    "在編輯器左側頁面縮圖列點擊書籤圖示，即可於此快速跳轉重點頁面。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (searchQuery.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onClearSearch) {
                    Text("清除搜尋")
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 260.dp),
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items = bookmarkedPages, key = { it.pageId }) { item ->
                Surface(
                    onClick = { onOpenPage(item) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Notebook color accent badge with page number
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(item.notebookCoverColor),
                            modifier = Modifier.size(46.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "P${item.pageIndex + 1}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.notebookTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "第 ${item.pageIndex + 1} 頁 • ${item.templateType.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = formatTimestamp(item.updatedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        IconButton(onClick = { onRemoveBookmark(item) }) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkRemove,
                                contentDescription = "移除書籤",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShelfEmptyState(
    destination: HomeNavDestination,
    activeFolderName: String?,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onCreateClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCreateSubfolderClick: (() -> Unit)? = null,
) {
    if (searchQuery.isNotBlank()) {
        Column(
            modifier = modifier.padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "找不到「$searchQuery」相關筆記本",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = onClearSearch) {
                Text("清除搜尋")
            }
        }
        return
    }

    val [icon, title, subtitle, showCreateCta] = when (destination) {
        HomeNavDestination.AllNotebooks -> Quadruple(
            Icons.Outlined.Description,
            "尚無筆記本",
            "點擊右下角按鈕建立您的第一本離線手寫筆記。",
            true,
        )
        HomeNavDestination.Favorites -> Quadruple(
            Icons.Outlined.StarOutline,
            "尚無已加星號的筆記",
            "點擊筆記右上角的星號圖示，即可將常用筆記收藏於此。",
            false,
        )
        HomeNavDestination.AllFolders -> Quadruple(
            Icons.Outlined.Folder,
            "尚無資料夾",
            "建立資料夾來分類整理您的筆記本，未分類的筆記也會顯示於此。",
            true,
        )
        is HomeNavDestination.FolderView -> Quadruple(
            Icons.Rounded.Folder,
            "「${activeFolderName ?: "資料夾"}」尚無筆記",
            "在此資料夾建立新筆記，或將既有筆記移動至此處。",
            true,
        )
        HomeNavDestination.Trash -> Quadruple(
            Icons.Outlined.DeleteOutline,
            "最近刪除是空的",
            "移至垃圾桶的筆記本會暫存於此，可隨時還原或永久刪除。",
            false,
        )
        HomeNavDestination.BookmarkedPages -> Quadruple(
            Icons.Outlined.BookmarkBorder,
            "尚無書籤頁面",
            "",
            false,
        )
        HomeNavDestination.ElementsLibrary -> Quadruple(
            Icons.Outlined.Interests,
            "尚無自訂素材",
            "",
            false,
        )
    }

    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(68.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (showCreateCta) {
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (destination is HomeNavDestination.AllFolders && onCreateSubfolderClick != null) {
                    Button(
                        onClick = onCreateSubfolderClick,
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("新增資料夾")
                    }
                    OutlinedButton(
                        onClick = onCreateClick,
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("建立筆記")
                    }
                } else {
                    Button(
                        onClick = onCreateClick,
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (destination is HomeNavDestination.FolderView) {
                                "在此資料夾建立筆記"
                            } else {
                                "建立第一本筆記"
                            },
                        )
                    }
                    if (destination is HomeNavDestination.FolderView && onCreateSubfolderClick != null) {
                        OutlinedButton(
                            onClick = onCreateSubfolderClick,
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("新增子資料夾")
                        }
                    }
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

@Composable
private fun CreateNotebookDialog(
    folderNodes: List<FolderTreeNode>,
    initialFolderId: String?,
    onDismiss: () -> Unit,
    onConfirm: (title: String, coverColor: Int, template: PageTemplate, folderId: String?) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var selectedColor by remember { mutableIntStateOf(NotebookCoverColors.palette.first()) }
    var selectedTemplate by remember { mutableStateOf(PageTemplate.RULED) }
    var selectedFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }
    var showFullTemplateGallery by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("建立新筆記本") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("筆記本名稱") },
                    placeholder = { Text("例如：微積分筆記") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "頁面範本 (${selectedTemplate.displayName})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "檢視全部",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showFullTemplateGallery = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    PageTemplatePreviewStrip(
                        selectedTemplate = selectedTemplate,
                        onSelectTemplate = { selectedTemplate = it },
                    )
                }

                if (folderNodes.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "歸屬資料夾",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            FilterChip(
                                selected = selectedFolderId == null,
                                onClick = { selectedFolderId = null },
                                label = { Text("未分類") },
                            )
                            folderNodes.forEach { node ->
                                val prefix = if (node.depth > 0) "└ " else ""
                                FilterChip(
                                    selected = selectedFolderId == node.folder.id,
                                    onClick = { selectedFolderId = node.folder.id },
                                    label = {
                                        Text(
                                            text = "$prefix${node.folder.name}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "封面顏色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NotebookCoverColors.palette.forEach { colorArgb ->
                            val isSelected = selectedColor == colorArgb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary),
                                                CircleShape,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { selectedColor = colorArgb }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color(colorArgb)),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        title.trim().ifEmpty { "未命名筆記本" },
                        selectedColor,
                        selectedTemplate,
                        selectedFolderId,
                    )
                },
            ) {
                Text("建立")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )

    if (showFullTemplateGallery) {
        PageTemplatePickerDialog(
            selectedTemplate = selectedTemplate,
            onSelectTemplate = { selectedTemplate = it },
            onDismiss = { showFullTemplateGallery = false },
        )
    }
}

@Composable
private fun RenameNotebookDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重新命名筆記本") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("筆記本名稱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title.trim()) },
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun MoveToFolderDialog(
    notebook: Notebook,
    folderNodes: List<FolderTreeNode>,
    onDismiss: () -> Unit,
    onSelectFolder: (String?) -> Unit,
    onCreateNewFolder: () -> Unit,
) {
    var selectedFolderId by remember(notebook.id) { mutableStateOf(notebook.folderId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("移動「${notebook.title}」至資料夾") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedFolderId = null }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                    )
                    Icon(
                        imageVector = Icons.Rounded.FolderOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("未分類（不歸屬任何資料夾）")
                }

                folderNodes.forEach { node ->
                    val folder = node.folder
                    val indentDp = (node.depth.coerceAtMost(4) * 18).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedFolderId = folder.id }
                            .padding(start = 4.dp + indentDp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = selectedFolderId == folder.id,
                            onClick = { selectedFolderId = folder.id },
                        )
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = Color(folder.color),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = folder.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (folderNodes.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = onCreateNewFolder) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("尚無資料夾，立即建立")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelectFolder(selectedFolderId) }) {
                Text("套用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun FolderEditorDialog(
    dialogTitle: String,
    confirmLabel: String,
    initialName: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (name: String, color: Int) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var selectedColor by remember(initialColor) { mutableIntStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("資料夾名稱") },
                    placeholder = { Text("例如：微積分、機率論、線性代數") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "資料夾顏色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FolderAccentColors.palette.forEach { colorArgb ->
                            val isSelected = selectedColor == colorArgb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary),
                                                CircleShape,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { selectedColor = colorArgb }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color(colorArgb)),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), selectedColor) },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

private fun formatTimestamp(epochMs: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = epochMs }
    val pattern = when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> "HH:mm"
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) -> "M月d日"
        else -> "yyyy/M/d"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
}
