package com.example.mynotes.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderZip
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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private val FavoriteGoldColor = Color(0xFFFFD54F)

/**
 * GoodNotes / Samsung Notes-style tablet notebook shelf home screen featuring a collapsible
 * 220.dp Material 3 left navigation sidebar, top search & sort bar, folder categorization,
 * bookmarked pages view, and soft-delete trash management.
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
        val exporter = onExportBackup
        if (uri == null || exporter == null || isBackupBusy || isRestartingAfterRestore) return@rememberLauncherForActivityResult
        isBackupBusy = true
        backupBusyMessage = "正在建立本機備份…"
        scope.launch {
            val result = exporter(uri)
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
        val restorer = onRestoreBackup
        if (uri == null || restorer == null || isBackupBusy || isRestartingAfterRestore) return@rememberLauncherForActivityResult
        isBackupBusy = true
        backupBusyMessage = "正在驗證並還原備份…"
        scope.launch {
            val result = restorer(uri)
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

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Collapsible Left Navigation Sidebar (220.dp fixed width on tablet screens)
        AnimatedVisibility(
            visible = uiState.isSidebarOpen,
            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                HomeNavigationSidebar(
                    uiState = uiState,
                    onSelectDestination = viewModel::selectDestination,
                    onToggleFolderExpanded = viewModel::toggleFolderExpanded,
                    onCreateFolderClick = {
                        createSubfolderParent = null
                        showCreateFolderDialog = true
                    },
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
                VerticalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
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
            topBar = {
                HomeTopSearchSortBar(
                    uiState = uiState,
                    showNewNotebookAction = showNewNotebookAction,
                    onToggleSidebar = viewModel::toggleSidebar,
                    onSelectDestination = viewModel::selectDestination,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSelectSortOrder = viewModel::setSortOrder,
                    onCreateNotebookClick = { showCreateNotebookDialog = true },
                    onCreateSubfolderClick = {
                        uiState.activeFolder?.let { parent ->
                            createSubfolderParent = parent
                            showCreateFolderDialog = true
                        }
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
                    val isFolderView = uiState.selectedDestination is HomeNavDestination.FolderView
                    val hasSubfolders = isFolderView && uiState.currentSubfolders.isNotEmpty()
                    if (uiState.displayedNotebooks.isEmpty() && !hasSubfolders) {
                        HomeShelfEmptyState(
                            destination = uiState.selectedDestination,
                            activeFolderName = uiState.activeFolder?.name,
                            searchQuery = uiState.searchQuery,
                            onClearSearch = { viewModel.updateSearchQuery("") },
                            onCreateClick = { showCreateNotebookDialog = true },
                            onCreateSubfolderClick = uiState.activeFolder?.let { parent ->
                                {
                                    createSubfolderParent = parent
                                    showCreateFolderDialog = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        )
                    } else {
                        val foldersById = uiState.foldersById
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 200.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 12.dp,
                                bottom = 24.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            // Subfolders section inside a FolderView
                            if (hasSubfolders) {
                                item(
                                    key = "subfolders_header",
                                    span = { GridItemSpan(maxLineSpan) },
                                ) {
                                    Text(
                                        text = "子資料夾 (${uiState.currentSubfolders.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                items(
                                    items = uiState.currentSubfolders,
                                    key = { "subfolder_${it.folder.id}" },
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
                                    item(
                                        key = "notebooks_header",
                                        span = { GridItemSpan(maxLineSpan) },
                                    ) {
                                        Text(
                                            text = "筆記本 (${uiState.displayedNotebooks.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }
                            }

                            items(items = uiState.displayedNotebooks, key = { it.id }) { notebook ->
                                val folder = notebook.folderId?.let { foldersById[it] }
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
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("匯出本機備份 (.zip)")
                    }
                    OutlinedButton(
                        onClick = onRestoreClick,
                        enabled = !isBusy,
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
    onSelectDestination: (HomeNavDestination) -> Unit,
    onToggleFolderExpanded: (String) -> Unit,
    onCreateFolderClick: () -> Unit,
    onCreateSubfolder: (Folder) -> Unit,
    onEditFolder: (Folder) -> Unit,
    onDeleteFolder: (Folder) -> Unit,
    onOpenBackupRestore: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .width(220.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            // App Brand Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Book,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "MyNotes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "離線手寫筆記",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Scrollable Primary Filters + Folders Section
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // 1. Primary Filters
                item(key = "nav_all") {
                    SidebarNavItem(
                        label = "所有筆記",
                        icon = Icons.Rounded.Book,
                        badgeCount = uiState.allActiveCount,
                        selected = uiState.selectedDestination is HomeNavDestination.AllNotebooks,
                        onClick = { onSelectDestination(HomeNavDestination.AllNotebooks) },
                    )
                }
                item(key = "nav_favorites") {
                    SidebarNavItem(
                        label = "已加星號",
                        icon = Icons.Rounded.Star,
                        iconTint = if (uiState.selectedDestination is HomeNavDestination.Favorites) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            Color(0xFFD99A00)
                        },
                        badgeCount = uiState.favoriteCount,
                        selected = uiState.selectedDestination is HomeNavDestination.Favorites,
                        onClick = { onSelectDestination(HomeNavDestination.Favorites) },
                    )
                }
                item(key = "nav_bookmarks") {
                    SidebarNavItem(
                        label = "書籤頁面",
                        icon = Icons.Rounded.Bookmark,
                        badgeCount = uiState.bookmarkedPageCount,
                        selected = uiState.selectedDestination is HomeNavDestination.BookmarkedPages,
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

                item(key = "divider_folders") {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                }

                // 2. Folders / Categories Header
                item(key = "folders_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "資料夾分類",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(
                            onClick = onCreateFolderClick,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "新增資料夾",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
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

                item(key = "add_folder_btn") {
                    Surface(
                        onClick = onCreateFolderClick,
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "+ 新增資料夾",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 3. Bottom Utilities (Backup & Restore + Version Info + Trash)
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
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "版本",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )
            SidebarNavItem(
                label = "最近刪除",
                icon = Icons.Rounded.DeleteOutline,
                iconTint = if (uiState.selectedDestination is HomeNavDestination.Trash) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                badgeCount = uiState.trashedCount,
                selected = uiState.selectedDestination is HomeNavDestination.Trash,
                onClick = { onSelectDestination(HomeNavDestination.Trash) },
            )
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
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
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
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
    val indentDp = (node.depth.coerceAtMost(4) * 14).dp

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                )
                .padding(start = 4.dp + indentDp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (node.hasChildren) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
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
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(6.dp))
            }

            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = Color(folder.color),
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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
private fun HomeTopSearchSortBar(
    uiState: HomeUiState,
    showNewNotebookAction: Boolean,
    onToggleSidebar: () -> Unit,
    onSelectDestination: (HomeNavDestination) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOrder: (NotebookSortOrder) -> Unit,
    onCreateNotebookClick: () -> Unit,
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
        HomeNavDestination.BookmarkedPages -> "已標記書籤頁面"
        HomeNavDestination.ElementsLibrary -> "素材庫"
        is HomeNavDestination.FolderView -> uiState.activeFolder?.name ?: "資料夾"
        HomeNavDestination.Trash -> "最近刪除"
    }

    val subtitleText = when (uiState.selectedDestination) {
        HomeNavDestination.BookmarkedPages -> "${uiState.bookmarkedPages.size} 個書籤頁面"
        HomeNavDestination.ElementsLibrary -> "${uiState.customElements.size} 個自訂 • ${BuiltinElementPresets.all.size} 個系統提供 • ${uiState.elementCollections.size} 個分類"
        HomeNavDestination.Trash -> "${uiState.displayedNotebooks.size} 本已刪除筆記本"
        else -> {
            if (uiState.displayedNotebooks.isEmpty() && uiState.searchQuery.isBlank()) {
                "100% 離線手寫筆記"
            } else {
                "${uiState.displayedNotebooks.size} 本筆記本 • 100% 離線"
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Top-left Sidebar Collapse/Expand Menu Button
                IconButton(onClick = onToggleSidebar) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = if (uiState.isSidebarOpen) "收合側邊欄" else "展開側邊欄",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                // Current Section Title & Subtitle
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sectionTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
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

                // Compact Search Bar ("搜尋筆記本...")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier
                        .widthIn(min = 160.dp, max = 230.dp)
                        .height(40.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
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
                                        is HomeNavDestination.BookmarkedPages -> "搜尋書籤頁面..."
                                        is HomeNavDestination.ElementsLibrary -> "搜尋素材..."
                                        else -> "搜尋筆記本..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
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
                                modifier = Modifier.size(24.dp),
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

                // Sort Order Toggle (Last Modified / Name) - hidden in Elements Library
                if (uiState.selectedDestination !is HomeNavDestination.ElementsLibrary) {
                Box {
                    Surface(
                        onClick = { sortMenuExpanded = true },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "排序方式",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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

                // "+ 子資料夾" compact action when viewing inside a folder
                if (uiState.selectedDestination is HomeNavDestination.FolderView) {
                    OutlinedButton(
                        onClick = onCreateSubfolderClick,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = "新增子資料夾",
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "子資料夾",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }

                // "設計素材" + "匯入圖片" Buttons when viewing Elements Library
                if (uiState.selectedDestination is HomeNavDestination.ElementsLibrary) {
                    OutlinedButton(
                        onClick = onDesignElementClick,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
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
                        shape = RoundedCornerShape(20.dp),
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

                // Primary "+ 新增筆記本" Button aligned at top-right with search & sort controls
                if (showNewNotebookAction) {
                    Button(
                        onClick = onCreateNotebookClick,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "新增筆記本",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }

                // Empty Trash Action (only visible in Trash view when non-empty)
                if (uiState.selectedDestination is HomeNavDestination.Trash && uiState.trashedCount > 0) {
                    OutlinedButton(
                        onClick = onRequestEmptyTrash,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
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
                                .clip(RoundedCornerShape(6.dp))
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

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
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

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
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

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.78f)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuExpanded = true },
            ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // First-Page Content Preview Area (Page 1 template + ink strokes + LaTeX MathBlocks)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.65f)
                    .background(Color(0xFFF6F7F9)),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Subtle colored binding accent strip preserving notebook color identity
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(6.dp)
                            .background(if (isTrashView) coverColor.copy(alpha = 0.55f) else coverColor),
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

                        // Subtle inner depth shadow along the binding spine and top edge
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(10.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.08f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .background(
                                    Brush.verticalGradient(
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
                            .background(Color.Black.copy(alpha = 0.14f)),
                    )
                }

                // Bottom-Start: Folder Pill (when assigned to a folder)
                if (folder != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, bottom = 10.dp, end = 12.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0x991C1F26),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(folder.color)),
                            )
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.96f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Top-End: Translucent Scrim Pill keeping Favorite Star & Menu high-contrast over white paper
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.34f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isTrashView) {
                            IconButton(
                                onClick = onToggleFavorite,
                                modifier = Modifier.size(32.dp),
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
                                        Color.White.copy(alpha = 0.92f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "筆記本選項",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                if (isTrashView) {
                                    DropdownMenuItem(
                                        text = { Text("還原筆記本") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null)
                                        },
                                        onClick = {
                                            menuExpanded = false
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
                                            menuExpanded = false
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
                                            menuExpanded = false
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
                                            menuExpanded = false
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
                                            menuExpanded = false
                                            onMoveToTrashRequest()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hairline separator between white Page 1 preview and card metadata footer
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            )

            // Metadata footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.35f)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = notebook.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${notebook.pageCount} 頁",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = formatTimestamp(notebook.updatedAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = if (searchQuery.isNotBlank()) "找不到符合的書籤頁面" else "尚無已標記書籤頁面",
                style = MaterialTheme.typography.headlineSmall,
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items = bookmarkedPages, key = { it.pageId }) { item ->
                ElevatedCard(
                    onClick = { onOpenPage(item) },
                    shape = RoundedCornerShape(14.dp),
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
                            modifier = Modifier.size(48.dp),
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
            Icons.Rounded.Book,
            "No Notebooks Yet",
            "建立您的第一本離線筆記本，開始使用 S Pen 書寫。",
            true,
        )
        HomeNavDestination.Favorites -> Quadruple(
            Icons.Rounded.StarOutline,
            "尚無已加星號的筆記本",
            "點擊筆記本封面右上角的星號圖示，即可將常用筆記加入最愛。",
            false,
        )
        is HomeNavDestination.FolderView -> Quadruple(
            Icons.Rounded.Folder,
            "「${activeFolderName ?: "資料夾"}」尚無筆記本",
            "點擊下方按鈕直接在此資料夾建立新筆記本，或從既有筆記本移動進來。",
            true,
        )
        HomeNavDestination.Trash -> Quadruple(
            Icons.Rounded.DeleteOutline,
            "最近刪除是空的",
            "移至垃圾桶的筆記本會暫存於此，可隨時還原或永久刪除。",
            false,
        )
        HomeNavDestination.BookmarkedPages -> Quadruple(
            Icons.Rounded.Bookmark,
            "尚無已標記書籤頁面",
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
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showCreateCta) {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onCreateClick) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (destination is HomeNavDestination.FolderView) {
                            "在此資料夾建立筆記本"
                        } else {
                            "Create First Notebook"
                        },
                    )
                }
                if (destination is HomeNavDestination.FolderView && onCreateSubfolderClick != null) {
                    OutlinedButton(onClick = onCreateSubfolderClick) {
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
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMs))
}
