package com.example.mynotes

import android.app.Application
import com.example.mynotes.data.local.AppDatabase
import com.example.mynotes.data.local.InkFileStorage
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.StrokeFileStore
import com.example.mynotes.data.repository.NotebookRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application entry point hosting app-wide offline persistence singletons
 * (Room database, atomic `androidx.ink.storage` binary file store, and repository).
 */
class MyNotesApplication : Application() {
    val applicationScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(this)
    }

    val strokeFileStore: StrokeFileStore by lazy {
        InkFileStorage(this)
    }

    val notebookRepository: NotebookRepository by lazy {
        NotebookRepositoryImpl(
            database = database,
            strokeFileStore = strokeFileStore,
        )
    }
}
