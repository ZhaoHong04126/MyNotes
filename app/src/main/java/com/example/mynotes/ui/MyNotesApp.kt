package com.example.mynotes.ui

import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.mynotes.MyNotesApplication
import com.example.mynotes.ui.editor.EditorScreen
import com.example.mynotes.ui.editor.EditorViewModel
import com.example.mynotes.ui.home.ElementDesignerScreen
import com.example.mynotes.ui.home.HomeScreen
import com.example.mynotes.ui.home.HomeViewModel

private object AppRoutes {
    const val HOME = "home"
    const val EDITOR = "editor/{notebookId}/{initialPageIndex}"
    const val ELEMENT_DESIGNER = "element_designer?collectionId={collectionId}"

    fun editor(notebookId: String, initialPageIndex: Int = 0): String =
        "editor/$notebookId/$initialPageIndex"

    fun elementDesigner(collectionId: String? = null): String =
        if (collectionId.isNullOrBlank()) {
            "element_designer"
        } else {
            "element_designer?collectionId=${android.net.Uri.encode(collectionId)}"
        }
}

/**
 * Root Compose navigation host wiring the notebook shelf [HomeScreen] and multipage [EditorScreen].
 */
@Composable
fun MyNotesApp() {
    val context = LocalContext.current
    val app = context.applicationContext as MyNotesApplication
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = AppRoutes.HOME,
        modifier = Modifier.fillMaxSize(),
    ) {
        composable(route = AppRoutes.HOME) {
            val homeViewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.provideFactory(
                    repository = app.notebookRepository,
                    thumbnailManager = app.thumbnailManager,
                    elementLibraryStorage = app.elementLibraryStorage,
                ),
            )
            HomeScreen(
                viewModel = homeViewModel,
                onOpenNotebook = { notebookId, initialPageIndex ->
                    navController.navigate(AppRoutes.editor(notebookId, initialPageIndex))
                },
                onOpenElementDesigner = { collectionId ->
                    navController.navigate(AppRoutes.elementDesigner(collectionId))
                },
                suggestedBackupFileName = { app.localBackupManager.suggestBackupFileName() },
                onExportBackup = { destinationUri ->
                    runCatching { app.localBackupManager.createBackup(app, destinationUri) }
                },
                onRestoreBackup = { sourceUri ->
                    runCatching { app.localBackupManager.restoreBackup(app, sourceUri) }
                },
                onRestartAfterRestore = { restartApplication(context) },
            )
        }

        composable(
            route = AppRoutes.ELEMENT_DESIGNER,
            arguments = listOf(
                navArgument("collectionId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getString("collectionId")
            ElementDesignerScreen(
                elementLibraryStorage = app.elementLibraryStorage,
                initialCollectionId = collectionId,
                onNavigateBack = {
                    navController.popBackStack()
                },
            )
        }

        composable(
            route = AppRoutes.EDITOR,
            arguments = listOf(
                navArgument("notebookId") { type = NavType.StringType },
                navArgument("initialPageIndex") {
                    type = NavType.IntType
                    defaultValue = 0
                },
            ),
        ) { backStackEntry ->
            val notebookId = backStackEntry.arguments?.getString("notebookId") ?: return@composable
            val initialPageIndex = backStackEntry.arguments?.getInt("initialPageIndex") ?: 0
            val editorViewModel: EditorViewModel = viewModel(
                factory = EditorViewModel.provideFactory(
                    notebookId = notebookId,
                    initialPageIndex = initialPageIndex,
                    repository = app.notebookRepository,
                    mathRecognizer = app.mathRecognizer,
                    textRecognizer = app.textRecognizer,
                    persistenceScope = app.applicationScope,
                    thumbnailManager = app.thumbnailManager,
                    elementLibraryStorage = app.elementLibraryStorage,
                    thicknessStore = app.strokeThicknessStore,
                    colorPaletteStore = app.colorPaletteStore,
                    eraserSettingsStore = app.eraserSettingsStore,
                    highlighterSettingsStore = app.highlighterSettingsStore,
                    penSettingsStore = app.penSettingsStore,
                    laserPointerSettingsStore = app.laserPointerSettingsStore,
                    aiTutorClient = app.aiTutorClient,
                    aiTutorSettingsStore = app.aiTutorSettingsStore,
                    onSaveAiTutorBackendUrl = app::updateAiTutorBackendUrl,
                ),
            )
            EditorScreen(
                viewModel = editorViewModel,
                onNavigateBack = {
                    editorViewModel.flushSaveImmediate()
                    navController.popBackStack()
                },
            )
        }
    }
}

private fun restartApplication(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: return
    val restartIntent = Intent.makeRestartActivityTask(launchIntent.component)
    context.startActivity(restartIntent)
    Process.killProcess(Process.myPid())
}
