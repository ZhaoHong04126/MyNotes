package com.example.mynotes.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.ElementLibraryStorage
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookThumbnailManager
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementCollection
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.engine.elements.BuiltinElementPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Curated notebook cover colors for the notebook shelf grid.
 */
object NotebookCoverColors {
    val palette: List<Int> = listOf(
        0xFF2B4C7E.toInt(), // Ink Indigo
        0xFF2E6F5E.toInt(), // Forest Teal
        0xFF9E3A3A.toInt(), // Crimson Leather
        0xFFB87B28.toInt(), // Warm Amber
        0xFF5A4E7C.toInt(), // Slate Plum
        0xFF3A4454.toInt(), // Charcoal Navy
    )
}

/**
 * Curated folder accent colors for sidebar subject categories.
 */
object FolderAccentColors {
    val palette: List<Int> = listOf(
        0xFF3B82F6.toInt(), // Royal Blue
        0xFF10B981.toInt(), // Emerald
        0xFFF59E0B.toInt(), // Amber
        0xFFEF4444.toInt(), // Coral Red
        0xFF8B5CF6.toInt(), // Violet
        0xFF06B6D4.toInt(), // Cyan
    )
}

sealed interface HomeNavDestination {
    data object AllNotebooks : HomeNavDestination
    data object Favorites : HomeNavDestination
    data object BookmarkedPages : HomeNavDestination
    data object ElementsLibrary : HomeNavDestination
    data object AllFolders : HomeNavDestination
    data class FolderView(val folderId: String) : HomeNavDestination
    data object Trash : HomeNavDestination
}

enum class NotebookSortOrder(val displayName: String) {
    LAST_MODIFIED("最近修改"),
    NAME("名稱"),
}

enum class NotebookViewMode(val displayName: String) {
    GRID("格狀檢視"),
    LIST("清單檢視"),
}

/**
 * Flattened node representing a visible folder in the hierarchical sidebar tree or folder picker.
 */
data class FolderTreeNode(
    val folder: Folder,
    val depth: Int,
    val hasChildren: Boolean,
    val isExpanded: Boolean,
    val totalNotebookCount: Int,
    val directSubfolderCount: Int,
    val isLastSibling: Boolean = true,
    val ancestorLines: List<Boolean> = emptyList(),
)

data class HomeUiState(
    val selectedDestination: HomeNavDestination = HomeNavDestination.AllNotebooks,
    val isSidebarOpen: Boolean = true,
    val searchQuery: String = "",
    val sortOrder: NotebookSortOrder = NotebookSortOrder.LAST_MODIFIED,
    val viewMode: NotebookViewMode = NotebookViewMode.GRID,
    val folders: List<Folder> = emptyList(),
    val sidebarFolderNodes: List<FolderTreeNode> = emptyList(),
    val allFolderTreeNodes: List<FolderTreeNode> = emptyList(),
    val currentSubfolders: List<FolderTreeNode> = emptyList(),
    val folderBreadcrumbs: List<Folder> = emptyList(),
    val displayedNotebooks: List<Notebook> = emptyList(),
    val bookmarkedPages: List<BookmarkedPageSummary> = emptyList(),
    val customElements: List<ElementAsset> = emptyList(),
    val elementCollections: List<ElementCollection> = emptyList(),
    val totalElementCount: Int = BuiltinElementPresets.all.size,
    val thumbnailRevisions: Map<String, Long> = emptyMap(),
    val allActiveCount: Int = 0,
    val favoriteCount: Int = 0,
    val bookmarkedPageCount: Int = 0,
    val trashedCount: Int = 0,
    val rootFolderCount: Int = 0,
    val uncategorizedCount: Int = 0,
) {
    val activeFolder: Folder?
        get() = (selectedDestination as? HomeNavDestination.FolderView)?.let { target ->
            folders.firstOrNull { it.id == target.folderId }
        }

    val activeFolderId: String?
        get() = activeFolder?.id

    val allFoldersItemCount: Int
        get() = rootFolderCount + uncategorizedCount

    val foldersById: Map<String, Folder>
        get() = folders.associateBy { it.id }
}

private data class HomeFilterControls(
    val destination: HomeNavDestination = HomeNavDestination.AllNotebooks,
    val isSidebarOpen: Boolean = true,
    val searchQuery: String = "",
    val sortOrder: NotebookSortOrder = NotebookSortOrder.LAST_MODIFIED,
    val viewMode: NotebookViewMode = NotebookViewMode.GRID,
    val expandedFolderIds: Set<String> = emptySet(),
)

class HomeViewModel(
    private val repository: NotebookRepository,
    private val thumbnailManager: NotebookThumbnailManager,
    private val elementLibraryStorage: ElementLibraryStorage? = null,
) : ViewModel() {

    private val controls = MutableStateFlow(HomeFilterControls())
    @Volatile
    private var latestTrashedIds: List<String> = emptyList()

    init {
        if (elementLibraryStorage != null) {
            viewModelScope.launch {
                elementLibraryStorage.ensureLoaded()
            }
        }
    }

    private val customElementsFlow: StateFlow<List<ElementAsset>> =
        elementLibraryStorage?.customAssets ?: MutableStateFlow(emptyList())

    private val customCollectionsFlow: StateFlow<List<ElementCollection>> =
        elementLibraryStorage?.customCollections ?: MutableStateFlow(emptyList())

    private val elementStateFlow = combine(
        customElementsFlow,
        customCollectionsFlow,
        ::Pair,
    )

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeNotebooks(),
        repository.observeFolders(),
        repository.observeBookmarkedPages(),
        combine(controls, thumbnailManager.thumbnailRevisions, elementStateFlow, ::Triple),
    ) { allNotebooks, folders, allBookmarkedPages, [filter, thumbRevisions, elementsPair] ->
        val [customElements, elementCollections] = elementsPair
        val foldersById = folders.associateBy { it.id }
        val validDestination = when (val dest = filter.destination) {
            is HomeNavDestination.FolderView -> {
                if (dest.folderId in foldersById) dest else HomeNavDestination.AllNotebooks
            }
            else -> dest
        }

        val childrenByParent = folders.groupBy { folder ->
            // Treat orphaned parentId as root safely
            folder.parentId?.takeIf { it in foldersById && it != folder.id }
        }

        // Precompute recursive notebook counts (direct + all descendants) with cycle guard
        val recursiveCountCache = HashMap<String, Int>(folders.size)
        fun computeTotalCount(folderId: String, visiting: MutableSet<String>): Int {
            recursiveCountCache[folderId]?.let { return it }
            if (!visiting.add(folderId)) return 0
            val selfCount = foldersById[folderId]?.notebookCount ?: 0
            val childSum = childrenByParent[folderId].orEmpty().sumOf { child ->
                computeTotalCount(child.id, visiting)
            }
            visiting.remove(folderId)
            val total = selfCount + childSum
            recursiveCountCache[folderId] = total
            return total
        }
        folders.forEach { computeTotalCount(it.id, HashSet()) }

        // Build full expanded tree (for ManageFolders / MoveToFolder / CreateNotebook pickers)
        val allTreeNodes = ArrayList<FolderTreeNode>(folders.size)
        fun appendAll(
            parentId: String?,
            depth: Int,
            visited: MutableSet<String>,
            ancestorLines: List<Boolean>,
        ) {
            val children = childrenByParent[parentId].orEmpty()
            children.forEachIndexed { index, folder ->
                if (!visited.add(folder.id)) return@forEachIndexed
                val grandChildren = childrenByParent[folder.id].orEmpty()
                val isLast = index == children.lastIndex
                allTreeNodes.add(
                    FolderTreeNode(
                        folder = folder,
                        depth = depth,
                        hasChildren = grandChildren.isNotEmpty(),
                        isExpanded = true,
                        totalNotebookCount = recursiveCountCache[folder.id] ?: folder.notebookCount,
                        directSubfolderCount = grandChildren.size,
                        isLastSibling = isLast,
                        ancestorLines = ancestorLines,
                    ),
                )
                val nextAncestors = if (depth == 0) {
                    emptyList()
                } else {
                    ancestorLines + !isLast
                }
                appendAll(folder.id, depth + 1, visited, nextAncestors)
            }
        }
        appendAll(null, 0, HashSet(), emptyList())

        // Build sidebar tree respecting expand/collapse state with guide-line topology
        val sidebarTreeNodes = ArrayList<FolderTreeNode>(folders.size)
        fun appendVisible(
            parentId: String?,
            depth: Int,
            visited: MutableSet<String>,
            ancestorLines: List<Boolean>,
        ) {
            val children = childrenByParent[parentId].orEmpty()
            children.forEachIndexed { index, folder ->
                if (!visited.add(folder.id)) return@forEachIndexed
                val grandChildren = childrenByParent[folder.id].orEmpty()
                val isExpanded = folder.id in filter.expandedFolderIds
                val isLast = index == children.lastIndex
                sidebarTreeNodes.add(
                    FolderTreeNode(
                        folder = folder,
                        depth = depth,
                        hasChildren = grandChildren.isNotEmpty(),
                        isExpanded = isExpanded,
                        totalNotebookCount = recursiveCountCache[folder.id] ?: folder.notebookCount,
                        directSubfolderCount = grandChildren.size,
                        isLastSibling = isLast,
                        ancestorLines = ancestorLines,
                    ),
                )
                if (grandChildren.isNotEmpty() && isExpanded) {
                    val nextAncestors = if (depth == 0) {
                        emptyList()
                    } else {
                        ancestorLines + !isLast
                    }
                    appendVisible(folder.id, depth + 1, visited, nextAncestors)
                }
            }
        }
        appendVisible(null, 0, HashSet(), emptyList())

        val query = filter.searchQuery.trim()

        val rootFolders = childrenByParent[null].orEmpty()

        // Current folder's direct subfolders (or root folders when viewing AllFolders) & breadcrumb trail
        val currentFolderId = (validDestination as? HomeNavDestination.FolderView)?.folderId
        val rawSubfolders = when (validDestination) {
            HomeNavDestination.AllFolders -> rootFolders
            is HomeNavDestination.FolderView -> childrenByParent[validDestination.folderId].orEmpty()
            else -> emptyList()
        }
        val filteredSubfolders = if (query.isEmpty()) {
            rawSubfolders
        } else {
            rawSubfolders.filter { it.name.contains(query, ignoreCase = true) }
        }
        val sortedSubfolders = when (filter.sortOrder) {
            NotebookSortOrder.LAST_MODIFIED -> filteredSubfolders.sortedByDescending { it.createdAt }
            NotebookSortOrder.NAME -> filteredSubfolders.sortedBy { it.name.lowercase(Locale.getDefault()) }
        }.map { child ->
            val grandChildren = childrenByParent[child.id].orEmpty()
            FolderTreeNode(
                folder = child,
                depth = 0,
                hasChildren = grandChildren.isNotEmpty(),
                isExpanded = child.id in filter.expandedFolderIds,
                totalNotebookCount = recursiveCountCache[child.id] ?: child.notebookCount,
                directSubfolderCount = grandChildren.size,
            )
        }

        val breadcrumbs = buildBreadcrumbs(currentFolderId, foldersById)

        val activeNotebooks = allNotebooks.filter { !it.isTrashed }
        val trashedNotebooks = allNotebooks.filter { it.isTrashed }
        latestTrashedIds = trashedNotebooks.map { it.id }
        val favoriteNotebooks = activeNotebooks.filter { it.isFavorite }
        val uncategorizedNotebooks = activeNotebooks.filter { it.folderId == null }

        val destinationNotebooks = when (validDestination) {
            HomeNavDestination.AllNotebooks -> activeNotebooks
            HomeNavDestination.Favorites -> favoriteNotebooks
            HomeNavDestination.AllFolders -> uncategorizedNotebooks
            is HomeNavDestination.FolderView -> activeNotebooks.filter { it.folderId == validDestination.folderId }
            HomeNavDestination.Trash -> trashedNotebooks
            HomeNavDestination.BookmarkedPages,
            HomeNavDestination.ElementsLibrary -> emptyList()
        }

        val searchedNotebooks = if (query.isEmpty()) {
            destinationNotebooks
        } else {
            destinationNotebooks.filter { it.title.contains(query, ignoreCase = true) }
        }

        val sortedNotebooks = when (filter.sortOrder) {
            NotebookSortOrder.LAST_MODIFIED -> searchedNotebooks.sortedByDescending { it.updatedAt }
            NotebookSortOrder.NAME -> searchedNotebooks.sortedBy { it.title.lowercase(Locale.getDefault()) }
        }

        val filteredBookmarkedPages = if (query.isEmpty()) {
            allBookmarkedPages
        } else {
            allBookmarkedPages.filter { page ->
                page.notebookTitle.contains(query, ignoreCase = true) ||
                    "第 ${page.pageIndex + 1} 頁".contains(query, ignoreCase = true)
            }
        }
        val sortedBookmarkedPages = when (filter.sortOrder) {
            NotebookSortOrder.LAST_MODIFIED -> filteredBookmarkedPages.sortedByDescending { it.updatedAt }
            NotebookSortOrder.NAME -> filteredBookmarkedPages.sortedWith(
                compareBy<BookmarkedPageSummary> { it.notebookTitle.lowercase(Locale.getDefault()) }
                    .thenBy { it.pageIndex },
            )
        }

        HomeUiState(
            selectedDestination = validDestination,
            isSidebarOpen = filter.isSidebarOpen,
            searchQuery = filter.searchQuery,
            sortOrder = filter.sortOrder,
            viewMode = filter.viewMode,
            folders = folders,
            sidebarFolderNodes = sidebarTreeNodes,
            allFolderTreeNodes = allTreeNodes,
            currentSubfolders = sortedSubfolders,
            folderBreadcrumbs = breadcrumbs,
            displayedNotebooks = sortedNotebooks,
            bookmarkedPages = sortedBookmarkedPages,
            customElements = customElements,
            elementCollections = elementCollections,
            totalElementCount = BuiltinElementPresets.all.size + customElements.size,
            thumbnailRevisions = thumbRevisions,
            allActiveCount = activeNotebooks.size,
            favoriteCount = favoriteNotebooks.size,
            bookmarkedPageCount = allBookmarkedPages.size,
            trashedCount = trashedNotebooks.size,
            rootFolderCount = rootFolders.size,
            uncategorizedCount = uncategorizedNotebooks.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun selectDestination(destination: HomeNavDestination) {
        val current = controls.value
        val updatedExpanded = if (destination is HomeNavDestination.FolderView) {
            // Auto-expand ancestor chain so the selected subfolder is visible in the sidebar tree
            val foldersById = uiState.value.foldersById
            val ancestors = buildBreadcrumbs(destination.folderId, foldersById)
                .dropLast(1)
                .map { it.id }
            current.expandedFolderIds + ancestors
        } else {
            current.expandedFolderIds
        }
        controls.value = current.copy(
            destination = destination,
            expandedFolderIds = updatedExpanded,
        )
    }

    fun toggleFolderExpanded(folderId: String) {
        val current = controls.value
        val next = if (folderId in current.expandedFolderIds) {
            current.expandedFolderIds - folderId
        } else {
            current.expandedFolderIds + folderId
        }
        controls.value = current.copy(expandedFolderIds = next)
    }

    fun toggleSidebar() {
        controls.value = controls.value.copy(isSidebarOpen = !controls.value.isSidebarOpen)
    }

    fun updateSearchQuery(query: String) {
        controls.value = controls.value.copy(searchQuery = query)
    }

    fun setSortOrder(order: NotebookSortOrder) {
        controls.value = controls.value.copy(sortOrder = order)
    }

    fun toggleViewMode() {
        val current = controls.value
        val next = when (current.viewMode) {
            NotebookViewMode.GRID -> NotebookViewMode.LIST
            NotebookViewMode.LIST -> NotebookViewMode.GRID
        }
        controls.value = current.copy(viewMode = next)
    }

    /**
     * Synchronous in-memory cache lookup so returning to the shelf shows the updated Page 1 preview
     * on frame 0 without flicker.
     */
    fun getCachedThumbnail(notebookId: String): Bitmap? =
        thumbnailManager.getCachedInMemory(notebookId)

    /**
     * Loads the cached PNG from disk or lazily generates Page 1's preview strictly off the main thread.
     */
    suspend fun loadThumbnail(notebookId: String): Bitmap? =
        thumbnailManager.loadOrGenerateThumbnail(notebookId, repository)

    fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
        folderId: String? = uiState.value.activeFolderId,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val created = repository.createNotebook(
                title = title,
                coverColor = coverColor,
                defaultTemplate = defaultTemplate,
                folderId = folderId,
            )
            thumbnailManager.scheduleRefreshFromRepository(created.id, repository)
            onCreated(created.id)
        }
    }

    fun renameNotebook(notebookId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameNotebook(notebookId, newTitle)
        }
    }

    fun toggleFavorite(notebook: Notebook) {
        viewModelScope.launch {
            repository.toggleNotebookFavorite(notebook.id, !notebook.isFavorite)
        }
    }

    fun moveNotebookToFolder(notebookId: String, folderId: String?) {
        viewModelScope.launch {
            repository.moveNotebookToFolder(notebookId, folderId)
        }
    }

    fun moveNotebookToTrash(notebookId: String) {
        viewModelScope.launch {
            repository.moveNotebookToTrash(notebookId)
        }
    }

    fun restoreNotebookFromTrash(notebookId: String) {
        viewModelScope.launch {
            repository.restoreNotebookFromTrash(notebookId)
        }
    }

    fun deleteNotebookPermanently(notebookId: String) {
        viewModelScope.launch {
            repository.deleteNotebook(notebookId)
            thumbnailManager.deleteThumbnail(notebookId)
        }
    }

    fun emptyTrash() {
        val trashedIds = latestTrashedIds
        viewModelScope.launch {
            repository.emptyTrash()
            trashedIds.forEach { thumbnailManager.deleteThumbnail(it) }
        }
    }

    fun removePageBookmark(pageId: String) {
        viewModelScope.launch {
            repository.togglePageBookmark(pageId, isBookmarked = false)
        }
    }

    fun createFolder(
        name: String,
        color: Int,
        parentId: String? = null,
        navigateToFolder: Boolean = true,
    ) {
        viewModelScope.launch {
            val folder = repository.createFolder(name = name, color = color, parentId = parentId)
            val current = controls.value
            val nextExpanded = if (parentId != null) {
                val ancestors = buildBreadcrumbs(parentId, uiState.value.foldersById).map { it.id }
                current.expandedFolderIds + ancestors + parentId
            } else {
                current.expandedFolderIds
            }
            controls.value = current.copy(
                destination = if (navigateToFolder) {
                    HomeNavDestination.FolderView(folder.id)
                } else {
                    current.destination
                },
                expandedFolderIds = nextExpanded,
            )
        }
    }

    fun renameFolder(folderId: String, newName: String, newColor: Int) {
        viewModelScope.launch {
            repository.renameFolder(folderId, newName, newColor)
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            val current = controls.value
            val deletedFolder = uiState.value.foldersById[folderId]
            val nextDest = if (current.destination is HomeNavDestination.FolderView &&
                current.destination.folderId == folderId
            ) {
                deletedFolder?.parentId?.let { HomeNavDestination.FolderView(it) }
                    ?: HomeNavDestination.AllNotebooks
            } else {
                current.destination
            }
            controls.value = current.copy(
                destination = nextDest,
                expandedFolderIds = current.expandedFolderIds - folderId,
            )
            repository.deleteFolder(folderId)
        }
    }

    fun deleteFolders(folderIds: Set<String>) {
        if (folderIds.isEmpty()) return
        viewModelScope.launch {
            val current = controls.value
            val nextDest = if (current.destination is HomeNavDestination.FolderView &&
                current.destination.folderId in folderIds
            ) {
                HomeNavDestination.AllFolders
            } else {
                current.destination
            }
            controls.value = current.copy(
                destination = nextDest,
                expandedFolderIds = current.expandedFolderIds - folderIds,
            )
            // Delete deepest folders first so child reparenting stays clean
            val foldersById = uiState.value.foldersById
            val depthOrdered = uiState.value.allFolderTreeNodes
                .filter { it.folder.id in folderIds }
                .sortedByDescending { it.depth }
                .map { it.folder.id }
            val remaining = folderIds - depthOrdered.toSet()
            for (id in depthOrdered + remaining) {
                if (id in foldersById) {
                    repository.deleteFolder(id)
                }
            }
        }
    }

    private fun buildBreadcrumbs(
        folderId: String?,
        foldersById: Map<String, Folder>,
    ): List<Folder> {
        if (folderId == null) return emptyList()
        val chain = ArrayList<Folder>()
        val seen = HashSet<String>()
        var cursor: String? = folderId
        while (cursor != null && seen.add(cursor)) {
            val folder = foldersById[cursor] ?: break
            chain.add(folder)
            cursor = folder.parentId
        }
        return chain.asReversed()
    }

    // --- Elements Library Management ---

    fun getCachedElementBitmap(filePath: String?): Bitmap? =
        elementLibraryStorage?.getCachedBitmap(filePath)

    suspend fun loadElementBitmap(filePath: String?): Bitmap? =
        elementLibraryStorage?.loadBitmap(filePath)

    fun importElementImage(
        uri: Uri,
        collectionId: String = ElementAsset.COLLECTION_CUSTOM,
    ) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.importImageFromUri(uri, collectionId = collectionId)
        }
    }

    fun createElementCollection(name: String, parentId: String? = null) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.createCollection(name, parentId = parentId)
        }
    }

    fun renameElementCollection(collectionId: String, newName: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.renameCollection(collectionId, newName)
        }
    }

    fun deleteElementCollection(collectionId: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.deleteCollection(collectionId)
        }
    }

    fun moveElementToCollection(assetId: String, targetCollectionId: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.moveAssetToCollection(assetId, targetCollectionId)
        }
    }

    fun renameCustomElement(assetId: String, newName: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.renameCustomAsset(assetId, newName)
        }
    }

    fun deleteCustomElement(assetId: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.deleteCustomAsset(assetId)
        }
    }

    companion object {
        fun provideFactory(
            repository: NotebookRepository,
            thumbnailManager: NotebookThumbnailManager,
            elementLibraryStorage: ElementLibraryStorage? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(
                        repository = repository,
                        thumbnailManager = thumbnailManager,
                        elementLibraryStorage = elementLibraryStorage,
                    ) as T
            }
    }
}
