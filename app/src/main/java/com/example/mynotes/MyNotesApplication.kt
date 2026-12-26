package com.example.mynotes

import android.app.Application
import com.example.mynotes.data.local.AiTutorSettingsStore
import com.example.mynotes.data.local.AppDatabase
import com.example.mynotes.data.local.ElementBlockFileStorage
import com.example.mynotes.data.local.ElementBlockFileStore
import com.example.mynotes.data.local.ElementLibraryStorage
import com.example.mynotes.data.local.EraserSettingsStore
import com.example.mynotes.data.local.HighlighterSettingsStore
import com.example.mynotes.data.local.InkColorPaletteStore
import com.example.mynotes.data.local.InkFileStorage
import com.example.mynotes.data.local.LaserPointerSettingsStore
import com.example.mynotes.data.local.LocalBackupManager
import com.example.mynotes.data.local.MathBlockFileStorage
import com.example.mynotes.data.local.MathBlockFileStore
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookThumbnailManager
import com.example.mynotes.data.local.PenSettingsStore
import com.example.mynotes.data.local.SharedPreferencesAiTutorSettingsStore
import com.example.mynotes.data.local.SharedPreferencesEraserSettingsStore
import com.example.mynotes.data.local.SharedPreferencesHighlighterSettingsStore
import com.example.mynotes.data.local.SharedPreferencesInkColorPaletteStore
import com.example.mynotes.data.local.SharedPreferencesLaserPointerSettingsStore
import com.example.mynotes.data.local.SharedPreferencesPenSettingsStore
import com.example.mynotes.data.local.SharedPreferencesStrokeThicknessStore
import com.example.mynotes.data.local.StrokeFileStore
import com.example.mynotes.data.local.StrokeThicknessStore
import com.example.mynotes.data.local.TextBlockFileStorage
import com.example.mynotes.data.local.TextBlockFileStore
import com.example.mynotes.data.repository.NotebookRepositoryImpl
import com.example.mynotes.engine.ai.AiTutorClient
import com.example.mynotes.engine.ai.HttpAiTutorClient
import com.example.mynotes.engine.ocr.DigitalInkTextRecognizer
import com.example.mynotes.engine.ocr.HandwrittenTextRecognizer
import com.example.mynotes.engine.ocr.OnnxMathRecognizer
import com.example.mynotes.engine.ocr.Pix2TextOnnxMathRecognizer
import com.example.mynotes.engine.ocr.TexletOnnxMathRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application entry point hosting app-wide offline singletons:
 * - Room database (`AppDatabase`)
 * - Atomic `androidx.ink.storage` binary stroke store (`InkFileStorage`)
 * - Atomic MathBlock JSON sidecar store (`MathBlockFileStorage`)
 * - Offline Pix2Text MFR 1.5 ONNX recognizer (`Pix2TextOnnxMathRecognizer`)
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

    val mathBlockFileStore: MathBlockFileStore by lazy {
        MathBlockFileStorage(this)
    }

    val textBlockFileStore: TextBlockFileStore by lazy {
        TextBlockFileStorage(this)
    }

    val elementBlockFileStore: ElementBlockFileStore by lazy {
        ElementBlockFileStorage(this)
    }

    val elementLibraryStorage: ElementLibraryStorage by lazy {
        ElementLibraryStorage(this)
    }

    val notebookRepository: NotebookRepository by lazy {
        NotebookRepositoryImpl(
            database = database,
            strokeFileStore = strokeFileStore,
            mathBlockFileStore = mathBlockFileStore,
            textBlockFileStore = textBlockFileStore,
            elementBlockFileStore = elementBlockFileStore,
        )
    }

    val mathRecognizer: OnnxMathRecognizer by lazy {
        TexletOnnxMathRecognizer(
            context = this,
            fallbackRecognizer = Pix2TextOnnxMathRecognizer(context = this),
        )
    }

    val textRecognizer: HandwrittenTextRecognizer by lazy {
        DigitalInkTextRecognizer()
    }

    val thumbnailManager: NotebookThumbnailManager by lazy {
        NotebookThumbnailManager(
            context = this,
            backgroundScope = applicationScope,
            elementBitmapLoader = elementLibraryStorage::loadBitmapBlockingForBackground,
        )
    }

    val localBackupManager: LocalBackupManager by lazy {
        LocalBackupManager(
            context = this,
            databaseProvider = { database },
        )
    }

    val strokeThicknessStore: StrokeThicknessStore by lazy {
        SharedPreferencesStrokeThicknessStore(this)
    }

    val colorPaletteStore: InkColorPaletteStore by lazy {
        SharedPreferencesInkColorPaletteStore(this)
    }

    val eraserSettingsStore: EraserSettingsStore by lazy {
        SharedPreferencesEraserSettingsStore(this)
    }

    val highlighterSettingsStore: HighlighterSettingsStore by lazy {
        SharedPreferencesHighlighterSettingsStore(this)
    }

    val penSettingsStore: PenSettingsStore by lazy {
        SharedPreferencesPenSettingsStore(this)
    }

    val laserPointerSettingsStore: LaserPointerSettingsStore by lazy {
        SharedPreferencesLaserPointerSettingsStore(this)
    }

    val aiTutorSettingsStore: AiTutorSettingsStore by lazy {
        SharedPreferencesAiTutorSettingsStore(this)
    }

    @Volatile
    private var currentAiTutorClient: AiTutorClient? = null

    /**
     * Live opt-in AI Tutor client.
     * Automatically degrades to `OfflineMockAiTutorClient` when no backend URL is configured,
     * with zero API keys bundled in the APK.
     */
    val aiTutorClient: AiTutorClient
        get() = currentAiTutorClient ?: synchronized(this) {
            currentAiTutorClient ?: HttpAiTutorClient.createOrOfflineFallback(
                configuredBaseUrl = aiTutorSettingsStore.load().backendBaseUrl,
            ).also { currentAiTutorClient = it }
        }

    /**
     * Persists [rawUrl] and hot-swaps [aiTutorClient] immediately without restarting the app.
     */
    fun updateAiTutorBackendUrl(rawUrl: String): AiTutorClient {
        val clean = rawUrl.trim().trimEnd('/')
        val current = aiTutorSettingsStore.load()
        aiTutorSettingsStore.save(current.copy(backendBaseUrl = clean))
        return HttpAiTutorClient.createOrOfflineFallback(clean).also { updated ->
            synchronized(this) {
                currentAiTutorClient = updated
            }
        }
    }
}
