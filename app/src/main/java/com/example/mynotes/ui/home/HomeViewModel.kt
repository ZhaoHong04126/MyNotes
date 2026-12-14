package com.example.mynotes.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

class HomeViewModel(
    private val repository: NotebookRepository,
) : ViewModel() {

    val notebooks: StateFlow<List<Notebook>> = repository.observeNotebooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val created = repository.createNotebook(
                title = title,
                coverColor = coverColor,
                defaultTemplate = defaultTemplate,
            )
            onCreated(created.id)
        }
    }

    fun renameNotebook(notebookId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameNotebook(notebookId, newTitle)
        }
    }

    fun deleteNotebook(notebookId: String) {
        viewModelScope.launch {
            repository.deleteNotebook(notebookId)
        }
    }

    companion object {
        fun provideFactory(repository: NotebookRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(repository) as T
            }
    }
}
