package com.example.mynotes.ui.home

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookThumbnailManager
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Curated notebook cover colors for the notebookshelf grid.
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
    data class FolderView(val folderId: String) : HomeNavDestination
    data object Trash : HomeNavDestination
}

enum class NotebookSortOrder(val displayName: String) {
    LAST_MODIFIED("最近修改"),
    NAME("名稱"),
}

data class HomeUiState(
    val selectedDestination: HomeNavDestination = HomeNavDestination.AllNotebooks,
    val isSidebarOpen: Boolean = true,
    val searchQuery: String = "",
    val sortOrder: NotebookSortOrder = NotebookSortOrder.LAST_MODIFIED,
    val folders: List<Folder> = emptyList(),
    val displayedNotebooks: List<Notebook> = emptyList(),
    val bookmarkedPages: List<BookmarkedPageSummary> = emptyList(),
    val thumbnailRevisions: Map<String, Long> = emptyMap(),
    val allActiveCount: Int = 0,
    val favoriteCount: Int = 0,
    val bookmarkedPageCount: Int = 0,
    val trashedCount: Int = 0,
) {
    val activeFolder: Folder?
        get() = (selectedDestination as? HomeNavDestination.FolderView)?.let { target ->
            folders.firstOrNull { it.id == target.folderId }
        }

    val activeFolderId: String?
        get() = activeFolder?.id

    val foldersById: Map<String, Folder>
        get() = folders.associateBy { it.id }
}

private data class HomeFilterControls(
    val destination: HomeNavDestination = HomeNavDestination.AllNotebooks,
    val isSidebarOpen: Boolean = true,
    val searchQuery: String = "",
    val sortOrder: NotebookSortOrder = NotebookSortOrder.LAST_MODIFIED,
)

class HomeViewModel(
    private val repository: NotebookRepository,
    private val thumbnailManager: NotebookThumbnailManager,
) : ViewModel() {

    private val controls = MutableStateFlow(HomeFilterControls())
    @Volatile
    private var latestTrashedIds: List<String> = emptyList()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeNotebooks(),
        repository.observeFolders(),
        repository.observeBookmarkedPages(),
        controls,
        thumbnailManager.thumbnailRevisions,
    ) { allNotebooks, folders, allBookmarkedPages, filter, thumbRevisions ->
        val validDestination = when (val dest = filter.destination) {
            is HomeNavDestination.FolderView -> {
                if (folders.any { it.id == dest.folderId }) dest else HomeNavDestination.AllNotebooks
            }
            else -> dest
        }

        val activeNotebooks = allNotebooks.filter { !it.isTrashed }
        val trashedNotebooks = allNotebooks.filter { it.isTrashed }
        latestTrashedIds = trashedNotebooks.map { it.id }
        val favoriteNotebooks = activeNotebooks.filter { it.isFavorite }

        val destinationNotebooks = when (validDestination) {
            HomeNavDestination.AllNotebooks -> activeNotebooks
            HomeNavDestination.Favorites -> favoriteNotebooks
            is HomeNavDestination.FolderView -> activeNotebooks.filter { it.folderId == validDestination.folderId }
            HomeNavDestination.Trash -> trashedNotebooks
            HomeNavDestination.BookmarkedPages -> emptyList()
        }

        val query = filter.searchQuery.trim()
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
            folders = folders,
            displayedNotebooks = sortedNotebooks,
            bookmarkedPages = sortedBookmarkedPages,
            thumbnailRevisions = thumbRevisions,
            allActiveCount = activeNotebooks.size,
            favoriteCount = favoriteNotebooks.size,
            bookmarkedPageCount = allBookmarkedPages.size,
            trashedCount = trashedNotebooks.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun selectDestination(destination: HomeNavDestination) {
        controls.value = controls.value.copy(destination = destination)
    }

    fun toggleSidebar() {
        controls.value = controls.value.copy(isSidebarOpen = !controls.value.isSidebarOpen)
    }

    fun updateSearchQuery(query: String) {
        controls.value = controls.value.copy(searchQuery = query)
    }

    fun toggleSortOrder() {
        val next = when (controls.value.sortOrder) {
            NotebookSortOrder.LAST_MODIFIED -> NotebookSortOrder.NAME
            NotebookSortOrder.NAME -> NotebookSortOrder.LAST_MODIFIED
        }
        controls.value = controls.value.copy(sortOrder = next)
    }

    fun setSortOrder(order: NotebookSortOrder) {
        controls.value = controls.value.copy(sortOrder = order)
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

    fun createFolder(name: String, color: Int) {
        viewModelScope.launch {
            val folder = repository.createFolder(name, color)
            controls.value = controls.value.copy(
                destination = HomeNavDestination.FolderView(folder.id),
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
            val current = controls.value.destination
            if (current is HomeNavDestination.FolderView && current.folderId == folderId) {
                controls.value = controls.value.copy(destination = HomeNavDestination.AllNotebooks)
            }
            repository.deleteFolder(folderId)
        }
    }

    companion object {
        fun provideFactory(
            repository: NotebookRepository,
            thumbnailManager: NotebookThumbnailManager,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(
                        repository = repository,
                        thumbnailManager = thumbnailManager,
                    ) as T
            }
    }
}
