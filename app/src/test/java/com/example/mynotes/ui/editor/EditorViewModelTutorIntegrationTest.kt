package com.example.mynotes.ui.editor

import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModelStore
import com.example.mynotes.data.local.AiTutorSettings
import com.example.mynotes.data.local.InMemoryAiTutorSettingsStore
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.RichTextMathBlock
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ai.OfflineMockAiTutorClient
import com.example.mynotes.engine.ai.TutorInkLine
import com.example.mynotes.engine.ai.TutorMode
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ocr.MockMathRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTutorIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var testScope: TestScope
    private lateinit var fakeRepo: FakeNotebookRepository
    private lateinit var settingsStore: InMemoryAiTutorSettingsStore
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: EditorViewModel

    private val page1 = NotePage(
        id = "page-1",
        notebookId = "nb-1",
        pageIndex = 0,
        templateType = PageTemplate.BLANK,
        strokeFilePath = "page-1.ink",
        updatedAt = 1L,
    )

    private val line1Bounds = WorldBounds(100f, 120f, 420f, 170f)
    private val line2Bounds = WorldBounds(100f, 200f, 460f, 260f)
    private val line3Bounds = WorldBounds(100f, 290f, 380f, 340f)
    private val unionBounds = WorldBounds(100f, 120f, 460f, 340f)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        testScope = TestScope(testDispatcher)
        fakeRepo = FakeNotebookRepository(initialPage = page1)
        settingsStore = InMemoryAiTutorSettingsStore(
            AiTutorSettings(hasAcceptedPrivacyNotice = false, backendBaseUrl = ""),
        )
        val demoLines = listOf(
            TutorInkLine(lineId = 1, pageStrokeIndices = listOf(0, 1), strokes = emptyList(), worldBounds = line1Bounds),
            TutorInkLine(lineId = 2, pageStrokeIndices = listOf(2, 3), strokes = emptyList(), worldBounds = line2Bounds),
            TutorInkLine(lineId = 3, pageStrokeIndices = listOf(4), strokes = emptyList(), worldBounds = line3Bounds),
        )
        viewModel = EditorViewModel(
            notebookId = "nb-1",
            initialPageIndex = 0,
            repository = fakeRepo,
            mathRecognizer = MockMathRecognizer(),
            persistenceScope = testScope,
            aiTutorClient = OfflineMockAiTutorClient(simulatedDelayMs = 0L),
            aiTutorSettingsStore = settingsStore,
            tutorLineGrouper = { _, _ -> demoLines },
            tutorComputeDispatcher = testDispatcher,
        )
        viewModelStore = ViewModelStore().apply { put("editor", viewModel) }
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        testScope.runCurrent()
        Dispatchers.resetMain()
    }

    @Test
    fun requestAiTutor_promptsPrivacyNoticeFirstThenRunsOnAcceptance() = runTest(testDispatcher) {
        runCurrent()
        viewModel.seedSelectionForTesting(
            pageId = page1.id,
            selectedStrokeIndices = setOf(0, 1, 2, 3, 4),
            boundsLocal = unionBounds,
        )

        viewModel.requestAiTutor(TutorMode.CHECK_PROOF)
        assertEquals(TutorMode.CHECK_PROOF, viewModel.uiState.value.pendingTutorModeForPrivacy)
        assertNull(viewModel.uiState.value.tutorCardState)

        viewModel.acceptAiPrivacyNoticeAndRun()
        runCurrent()

        assertTrue(settingsStore.load().hasAcceptedPrivacyNotice)
        assertTrue(viewModel.uiState.value.hasAcceptedAiPrivacyNotice)
        assertNull(viewModel.uiState.value.pendingTutorModeForPrivacy)

        val card = viewModel.uiState.value.tutorCardState
        assertNotNull(card)
        assertFalse(card!!.isLoading)
        assertTrue(card.usedMockFallback)
        assertEquals("invalid", card.response?.overallVerdict)
        assertEquals(3, card.linesById.size)
    }

    @Test
    fun highlightTutorLine_setsBoundsAndClearsAfterDuration() = runTest(testDispatcher) {
        runCurrent()
        viewModel.seedSelectionForTesting(
            pageId = page1.id,
            selectedStrokeIndices = setOf(0, 1, 2, 3, 4),
            boundsLocal = unionBounds,
        )

        viewModel.runAiTutor(TutorMode.CHECK_PROOF)
        runCurrent()

        viewModel.highlightTutorLine(2)
        assertEquals(page1.id, viewModel.uiState.value.highlightedPageId)
        assertEquals(line2Bounds, viewModel.uiState.value.highlightedWorldBounds)

        advanceTimeBy(EditorViewModel.TUTOR_HIGHLIGHT_DURATION_MS + 50L)
        runCurrent()

        assertNull(viewModel.uiState.value.highlightedPageId)
        assertNull(viewModel.uiState.value.highlightedWorldBounds)
    }

    @Test
    fun keepTutorFeedbackOnPage_addsRichTextMathBlockAndSupportsUndo() = runTest(testDispatcher) {
        runCurrent()
        viewModel.seedSelectionForTesting(
            pageId = page1.id,
            selectedStrokeIndices = setOf(0, 1, 2, 3, 4),
            boundsLocal = unionBounds,
        )

        viewModel.runAiTutor(TutorMode.CHECK_PROOF)
        runCurrent()
        assertNotNull(viewModel.uiState.value.tutorCardState?.response)

        viewModel.keepTutorFeedbackOnPage()
        runCurrent()

        assertNull(viewModel.uiState.value.tutorCardState)
        val textBlocksAfterKeep = viewModel.uiState.value.textBlocksByPageId[page1.id].orEmpty()
        assertEquals(1, textBlocksAfterKeep.size)

        val richBlock = RichTextMathBlock.fromTextBlock(textBlocksAfterKeep.first())
        assertTrue(richBlock.hasInlineMath)
        assertTrue(richBlock.content.contains("[AI 證明批改]"))
        assertTrue(richBlock.content.contains("反例："))
        assertTrue(viewModel.uiState.value.canUndo)

        // Undo removes the pinned feedback block cleanly
        viewModel.undo()
        runCurrent()
        val textBlocksAfterUndo = viewModel.uiState.value.textBlocksByPageId[page1.id].orEmpty()
        assertTrue(textBlocksAfterUndo.isEmpty())
        assertTrue(viewModel.uiState.value.canRedo)

        advanceUntilIdle()
    }

    private class FakeNotebookRepository(initialPage: NotePage) : NotebookRepository {
        private val pagesFlow = MutableStateFlow(listOf(initialPage))
        private val notebook = Notebook(
            id = initialPage.notebookId,
            title = "Real Analysis",
            coverColor = 0xFF2B4C7E.toInt(),
            defaultTemplate = PageTemplate.BLANK,
            createdAt = 1L,
            updatedAt = 1L,
            pageCount = 1,
        )

        override fun observeNotebooks(): Flow<List<Notebook>> = emptyFlow()
        override fun observeFolders(): Flow<List<Folder>> = emptyFlow()
        override fun observeBookmarkedPages(): Flow<List<BookmarkedPageSummary>> = emptyFlow()
        override fun observePages(notebookId: String): Flow<List<NotePage>> = pagesFlow
        override suspend fun getFirstPage(notebookId: String): NotePage? = pagesFlow.value.firstOrNull()
        override suspend fun getNotebook(notebookId: String): Notebook = notebook
        override suspend fun createNotebook(title: String, coverColor: Int, defaultTemplate: PageTemplate, folderId: String?): Notebook = notebook
        override suspend fun renameNotebook(notebookId: String, newTitle: String) = Unit
        override suspend fun toggleNotebookFavorite(notebookId: String, isFavorite: Boolean) = Unit
        override suspend fun moveNotebookToFolder(notebookId: String, folderId: String?) = Unit
        override suspend fun moveNotebookToTrash(notebookId: String) = Unit
        override suspend fun restoreNotebookFromTrash(notebookId: String) = Unit
        override suspend fun emptyTrash() = Unit
        override suspend fun deleteNotebook(notebookId: String) = Unit
        override suspend fun createFolder(name: String, color: Int, parentId: String?): Folder = error("unused")
        override suspend fun renameFolder(folderId: String, newName: String, newColor: Int) = Unit
        override suspend fun deleteFolder(folderId: String) = Unit
        override suspend fun addPage(notebookId: String, template: PageTemplate?): NotePage = error("unused")
        override suspend fun insertPageAfter(notebookId: String, afterPageIndex: Int, template: PageTemplate?): NotePage = error("unused")
        override suspend fun deletePage(notebookId: String, pageId: String) = Unit
        override suspend fun deletePages(notebookId: String, pageIds: Set<String>) = Unit
        override suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>) = Unit
        override suspend fun updatePageTemplate(pageId: String, template: PageTemplate) = Unit
        override suspend fun togglePageBookmark(pageId: String, isBookmarked: Boolean) = Unit
        override suspend fun loadPageStrokes(page: NotePage): List<Stroke> = emptyList()
        override suspend fun savePageStrokes(page: NotePage, strokes: List<Stroke>) = Unit
        override suspend fun loadPageMathBlocks(page: NotePage): List<MathBlock> = emptyList()
        override suspend fun loadPageTextBlocks(page: NotePage): List<TextBlock> = emptyList()
        override suspend fun loadPageElementBlocks(page: NotePage): List<ElementBlock> = emptyList()
        override suspend fun savePageContent(
            page: NotePage,
            strokes: List<Stroke>,
            mathBlocks: List<MathBlock>,
            textBlocks: List<TextBlock>,
            elementBlocks: List<ElementBlock>,
        ) = Unit
    }
}
