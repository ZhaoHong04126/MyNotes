package com.example.mynotes.ui.home

import android.content.Context
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withMatrix
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.data.local.ElementLibraryStorage
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementCollectionTree
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSettings
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.UndoRedoManager
import com.example.mynotes.engine.ocr.StrokeBitmapRenderer
import com.example.mynotes.ui.editor.EraserToolIcon
import com.example.mynotes.ui.editor.HighlighterToolIcon
import com.example.mynotes.ui.editor.PenToolIcon
import com.example.mynotes.ui.editor.SamsungNotesColorPickerContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DESIGNER_PEN_SIZES = listOf(4f, 8f, 15f)
private val DESIGNER_HIGHLIGHTER_SIZES = listOf(18f, 28f, 40f)

/**
 * Full-screen offline **Custom Element Design Studio (自主設計素材庫空間畫板)** powered by
 * Jetpack Ink (`InProgressStrokesView` + `CanvasStrokeRenderer`) with strict S Pen palm rejection
 * and `BUTTON_STYLUS_PRIMARY` hold-to-erase support.
 *
 * Users draw on a transparent checkerboard artboard (with optional non-exported guide grid) and
 * save the tightly cropped transparent PNG straight into `自訂` or any user category/subcategory.
 */
@Composable
fun ElementDesignerScreen(
    elementLibraryStorage: ElementLibraryStorage,
    initialCollectionId: String?,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val collections by elementLibraryStorage.customCollections.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        elementLibraryStorage.ensureLoaded()
    }

    val history = remember { UndoRedoManager<List<Stroke>>(emptyList()) }
    var strokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }

    var selectedTool by remember { mutableStateOf(ToolType.PEN) }
    var isTempEraser by remember { mutableStateOf(false) }
    var showGuideGrid by remember { mutableStateOf(true) }

    var paletteColors by remember { mutableStateOf(InkColorPalette.DEFAULT_COLORS) }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var selectedSizeIndex by remember { mutableIntStateOf(1) }
    var showColorPicker by remember { mutableStateOf(false) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    var preEraseSnapshot by remember { mutableStateOf<List<Stroke>?>(null) }

    val effectiveTool = if (isTempEraser) ToolType.ERASER else selectedTool
    val activeColorArgb = paletteColors.getOrElse(selectedColorIndex) { InkColorPalette.BLACK_ARGB }
    val activeBrush = remember(selectedTool, activeColorArgb, selectedSizeIndex) {
        when (selectedTool) {
            ToolType.HIGHLIGHTER -> InkToolManager.createBrush(
                toolType = ToolType.HIGHLIGHTER,
                colorArgb = activeColorArgb,
                sizePx = DESIGNER_HIGHLIGHTER_SIZES[selectedSizeIndex],
                highlighterAlpha = 0.42f,
            )
            else -> InkToolManager.createBrush(
                toolType = ToolType.PEN,
                colorArgb = activeColorArgb,
                sizePx = DESIGNER_PEN_SIZES[selectedSizeIndex],
                penStyle = PenStyle.FOUNTAIN,
            )
        }
    }

    fun syncHistoryFlags() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    fun handleBackPress() {
        if (strokes.isNotEmpty() && !isSaving) {
            showDiscardConfirm = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler(enabled = !isSaving) {
        handleBackPress()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFEEF0F4)),
    ) {
        // Top Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = ::handleBackPress, enabled = !isSaving) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "設計素材畫板",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isTempEraser) "S Pen 側鍵橡皮擦" else "透明背景 • S Pen 手繪",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isTempEraser) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                // Toggle non-exported guide grid
                IconButton(
                    onClick = { showGuideGrid = !showGuideGrid },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (showGuideGrid) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = "參考格線",
                        tint = if (showGuideGrid) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = {
                        history.undo()?.let { prev ->
                            strokes = prev
                            syncHistoryFlags()
                        }
                    },
                    enabled = canUndo && !isSaving,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "復原",
                    )
                }

                IconButton(
                    onClick = {
                        history.redo()?.let { next ->
                            strokes = next
                            syncHistoryFlags()
                        }
                    },
                    enabled = canRedo && !isSaving,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "重做",
                    )
                }

                IconButton(
                    onClick = {
                        if (strokes.isNotEmpty()) {
                            strokes = history.commit(emptyList())
                            syncHistoryFlags()
                        }
                    },
                    enabled = strokes.isNotEmpty() && !isSaving,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "清除畫板",
                        tint = if (strokes.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Button(
                    onClick = { showSaveDialog = true },
                    enabled = strokes.isNotEmpty() && !isSaving,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp),
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("儲存素材", maxLines = 1)
                    }
                }
            }
        }

        HorizontalDivider(color = Color(0x1F000000))

        // Compact Tool Toolbar (Pen / Highlighter / Eraser | Color Swatches | 3 Thickness Slots)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DesignerToolChip(
                    selected = effectiveTool == ToolType.PEN,
                    onClick = { selectedTool = ToolType.PEN },
                ) { tint ->
                    PenToolIcon(style = PenStyle.FOUNTAIN, tint = tint, modifier = Modifier.size(22.dp))
                }
                DesignerToolChip(
                    selected = effectiveTool == ToolType.HIGHLIGHTER,
                    onClick = { selectedTool = ToolType.HIGHLIGHTER },
                ) { tint ->
                    HighlighterToolIcon(tint = tint, modifier = Modifier.size(22.dp))
                }
                DesignerToolChip(
                    selected = effectiveTool == ToolType.ERASER,
                    isErrorHighlight = isTempEraser,
                    onClick = { selectedTool = ToolType.ERASER },
                ) { tint ->
                    EraserToolIcon(tint = tint, modifier = Modifier.size(22.dp))
                }

                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                )

                paletteColors.forEachIndexed { idx, argb ->
                    val isSelected = idx == selectedColorIndex && selectedTool != ToolType.ERASER
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable {
                                selectedColorIndex = idx
                                if (selectedTool == ToolType.ERASER) {
                                    selectedTool = ToolType.PEN
                                }
                            }
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color(InkColorPalette.toOpaqueArgb(argb)))
                                .border(0.75.dp, Color.Black.copy(alpha = 0.18f), CircleShape),
                        )
                    }
                }

                // Add custom color button
                Box {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { showColorPicker = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "自訂顏色",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = showColorPicker,
                        onDismissRequest = { showColorPicker = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = Color.White,
                        shadowElevation = 12.dp,
                    ) {
                        SamsungNotesColorPickerContent(
                            title = "選擇顏色",
                            initialColorArgb = activeColorArgb,
                            onCancel = { showColorPicker = false },
                            onConfirm = { chosen ->
                                val opaque = InkColorPalette.toOpaqueArgb(chosen)
                                val existingIdx = paletteColors.indexOf(opaque)
                                if (existingIdx >= 0) {
                                    selectedColorIndex = existingIdx
                                } else {
                                    paletteColors = paletteColors + opaque
                                    selectedColorIndex = paletteColors.lastIndex
                                }
                                if (selectedTool == ToolType.ERASER) {
                                    selectedTool = ToolType.PEN
                                }
                                showColorPicker = false
                            },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                )

                val dotSizes = listOf(6.dp, 10.dp, 15.dp)
                for (sizeIdx in 0..2) {
                    val isSelected = sizeIdx == selectedSizeIndex && selectedTool != ToolType.ERASER
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable {
                                selectedSizeIndex = sizeIdx
                                if (selectedTool == ToolType.ERASER) {
                                    selectedTool = ToolType.PEN
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(dotSizes[sizeIdx])
                                .clip(CircleShape)
                                .background(Color(InkColorPalette.toOpaqueArgb(activeColorArgb))),
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = Color(0x18000000))

        // Centered Transparent Checkerboard Design Artboard
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val boardSide = minOf(maxWidth, maxHeight).coerceAtLeast(220.dp)
            Surface(
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, Color(0x26000000)),
                color = Color.White,
                modifier = Modifier
                    .size(boardSide)
                    .aspectRatio(1f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                ) {
                    // Non-exported transparency checkerboard + optional guide grid
                    TransparentCheckerboardBackground(
                        showGuideGrid = showGuideGrid,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Jetpack Ink Drawing Surface (strict S Pen palm rejection + hold-to-erase)
                    DesignerInkCanvas(
                        strokes = strokes,
                        activeTool = selectedTool,
                        activeBrush = activeBrush,
                        onStrokesFinished = { newlyFinished ->
                            if (newlyFinished.isNotEmpty()) {
                                strokes = history.commit(history.currentState + newlyFinished)
                                syncHistoryFlags()
                            }
                        },
                        onEraseStarted = {
                            preEraseSnapshot = history.currentState
                        },
                        onEraseSegment = { sx, sy, ex, ey ->
                            val current = history.currentState
                            val remaining = InkEraserEngine.eraseSegment(
                                strokes = current,
                                startX = sx,
                                startY = sy,
                                endX = ex,
                                endY = ey,
                                settings = EraserSettings(
                                    mode = EraserMode.WHOLE_STROKE,
                                    sizePreset = EraserSizePreset.MEDIUM,
                                ),
                                radiusOverrideWorld = 24f,
                            )
                            if (remaining !== current) {
                                history.updateTransient(remaining)
                                strokes = remaining
                            }
                        },
                        onEraseEnded = {
                            val snap = preEraseSnapshot
                            preEraseSnapshot = null
                            if (snap != null) {
                                strokes = history.commitFromSnapshot(snap, history.currentState)
                                syncHistoryFlags()
                            }
                        },
                        onTempEraserChanged = { isTempEraser = it },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (strokes.isEmpty()) {
                        Text(
                            text = "使用 S Pen 自由繪製素材\n儲存時將自動去背並裁切留白",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0x661E293B),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        val treeNodes = remember(collections) {
            ElementCollectionTree.flattenedTree(collections)
        }
        val destinations = remember(treeNodes) {
            buildList {
                add(Triple(ElementAsset.COLLECTION_CUSTOM, "自訂", 0))
                treeNodes.forEach { node ->
                    add(Triple(node.collection.id, node.collection.name, node.depth))
                }
            }
        }
        var nameDraft by remember { mutableStateOf("自主設計素材") }
        var selectedCollectionId by remember(destinations, initialCollectionId) {
            mutableStateOf(
                if (initialCollectionId != null && destinations.any { it.first == initialCollectionId }) {
                    initialCollectionId
                } else {
                    ElementAsset.COLLECTION_CUSTOM
                },
            )
        }

        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("儲存設計素材") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        label = { Text("素材名稱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "儲存分類",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        destinations.forEach { [id, label, depth] ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedCollectionId = id }
                                    .padding(start = (depth * 18).dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedCollectionId == id,
                                    onClick = { selectedCollectionId = id },
                                )
                                if (depth > 0) {
                                    Icon(
                                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                } else {
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveDialog = false
                        isSaving = true
                        val snapshotStrokes = strokes.toList()
                        val finalName = nameDraft.trim().ifEmpty { "自主設計素材" }
                        scope.launch {
                            val bmp = withContext(Dispatchers.Default) {
                                StrokeBitmapRenderer.renderToTransparentStickerBitmap(
                                    selectedStrokes = snapshotStrokes,
                                    maxOutputDimPx = 768,
                                    paddingPx = 24f,
                                )
                            }
                            if (bmp != null) {
                                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                val saved = elementLibraryStorage.saveBitmapAsCustomElement(
                                    bitmap = bmp,
                                    displayName = finalName,
                                    preferredAspectRatio = aspect,
                                    collectionId = selectedCollectionId,
                                )
                                if (saved != null) {
                                    isSaving = false
                                    onNavigateBack()
                                    return@launch
                                } else {
                                    bmp.recycle()
                                }
                            }
                            isSaving = false
                        }
                    },
                    enabled = nameDraft.isNotBlank() && !isSaving,
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("捨棄尚未儲存的設計？") },
            text = { Text("離開畫板後，目前繪製的內容將會遺失。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onNavigateBack()
                    },
                ) {
                    Text("離開", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("繼續繪製")
                }
            },
        )
    }
}

@Composable
private fun DesignerToolChip(
    selected: Boolean,
    isErrorHighlight: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val bg = when {
        isErrorHighlight -> MaterialTheme.colorScheme.errorContainer
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val tint = when {
        isErrorHighlight -> MaterialTheme.colorScheme.onErrorContainer
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(tint)
    }
}

@Composable
private fun TransparentCheckerboardBackground(
    showGuideGrid: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cellPx = 18.dp.toPx()
        val light = Color(0xFFFFFFFF)
        val gray = Color(0xFFECEFF3)
        val cols = (size.width / cellPx).toInt() + 1
        val rows = (size.height / cellPx).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else gray,
                    topLeft = Offset(c * cellPx, r * cellPx),
                    size = Size(cellPx, cellPx),
                )
            }
        }
        if (showGuideGrid) {
            val midX = size.width * 0.5f
            val midY = size.height * 0.5f
            val guideColor = Color(0x283B82F6)
            drawLine(guideColor, Offset(midX, 0f), Offset(midX, size.height), strokeWidth = 1.5f)
            drawLine(guideColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.5f)
            drawRect(
                color = Color(0x183B82F6),
                topLeft = Offset(size.width * 0.1f, size.height * 0.1f),
                size = Size(size.width * 0.8f, size.height * 0.8f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.25f),
            )
        }
    }
}

@Composable
private fun DesignerInkCanvas(
    strokes: List<Stroke>,
    activeTool: ToolType,
    activeBrush: Brush,
    onStrokesFinished: (List<Stroke>) -> Unit,
    onEraseStarted: () -> Unit,
    onEraseSegment: (Float, Float, Float, Float) -> Unit,
    onEraseEnded: () -> Unit,
    onTempEraserChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnEraseStart by rememberUpdatedState(onEraseStarted)
    val latestOnEraseSeg by rememberUpdatedState(onEraseSegment)
    val latestOnEraseEnd by rememberUpdatedState(onEraseEnded)
    val latestOnTempEraser by rememberUpdatedState(onTempEraserChanged)

    AndroidView(
        modifier = modifier,
        factory = { context ->
            DesignerInkHostView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                onStrokesFinishedCb = { latestOnFinished(it) }
                onEraseStartedCb = { latestOnEraseStart() }
                onEraseSegmentCb = { sx, sy, ex, ey -> latestOnEraseSeg(sx, sy, ex, ey) }
                onEraseEndedCb = { latestOnEraseEnd() }
                onTempEraserCb = { latestOnTempEraser(it) }
            }
        },
        update = { host ->
            host.updateState(strokes, activeTool, activeBrush)
        },
    )
}

private class DesignerDryStrokesView(context: Context) : View(context) {
    private val renderer = CanvasStrokeRenderer.create()
    private val identity = Matrix()
    private var committed: List<Stroke> = emptyList()
    private var pending: List<Stroke> = emptyList()

    fun setStrokes(strokes: List<Stroke>) {
        committed = strokes
        pending = emptyList()
        invalidate()
    }

    fun addPending(strokes: List<Stroke>) {
        pending = pending + strokes
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        canvas.withMatrix(identity) {
            committed.forEach { renderer.draw(this, it, identity) }
            pending.forEach { renderer.draw(this, it, identity) }
        }
    }
}

private class DesignerInkHostView(context: Context) : FrameLayout(context) {
    private val dryView = DesignerDryStrokesView(context)
    private val wetView = InProgressStrokesView(context)
    private val identity = Matrix()

    private var activeTool: ToolType = ToolType.PEN
    private var activeBrush: Brush = InkToolManager.createBrush(
        toolType = ToolType.PEN,
        colorArgb = InkColorPalette.BLACK_ARGB,
        sizePx = 8f,
    )
    private var activeStrokeId: InProgressStrokeId? = null
    private var isErasing = false
    private var lastEraseX = 0f
    private var lastEraseY = 0f

    var onStrokesFinishedCb: ((List<Stroke>) -> Unit)? = null
    var onEraseStartedCb: (() -> Unit)? = null
    var onEraseSegmentCb: ((Float, Float, Float, Float) -> Unit)? = null
    var onEraseEndedCb: (() -> Unit)? = null
    var onTempEraserCb: ((Boolean) -> Unit)? = null

    private val listener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            val finished = strokes.values.toList()
            dryView.addPending(finished)
            wetView.removeFinishedStrokes(strokes.keys)
            onStrokesFinishedCb?.invoke(finished)
        }
    }

    init {
        addView(dryView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(wetView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        wetView.motionEventToViewTransform = identity
        wetView.addFinishedStrokesListener(listener)
        wetView.eagerInit()
    }

    fun updateState(strokes: List<Stroke>, tool: ToolType, brush: Brush) {
        activeTool = tool
        activeBrush = brush
        dryView.setStrokes(strokes)
    }

    override fun onDetachedFromWindow() {
        wetView.removeFinishedStrokesListener(listener)
        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val toolType = event.getToolType(event.actionIndex)
        val isStylusOrEraser = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
            toolType == MotionEvent.TOOL_TYPE_ERASER
        if (!isStylusOrEraser) return false

        val buttonErase = (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val useEraser = toolType == MotionEvent.TOOL_TYPE_ERASER ||
            buttonErase ||
            activeTool == ToolType.ERASER

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (useEraser) {
                    isErasing = true
                    onTempEraserCb?.invoke(activeTool != ToolType.ERASER)
                    lastEraseX = event.x
                    lastEraseY = event.y
                    onEraseStartedCb?.invoke()
                    onEraseSegmentCb?.invoke(event.x, event.y, event.x, event.y)
                } else {
                    isErasing = false
                    activeStrokeId = wetView.startStroke(
                        event = event,
                        pointerId = event.getPointerId(event.actionIndex),
                        brush = activeBrush,
                    )
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isErasing) {
                    for (h in 0 until event.historySize) {
                        val hx = event.getHistoricalX(h)
                        val hy = event.getHistoricalY(h)
                        onEraseSegmentCb?.invoke(lastEraseX, lastEraseY, hx, hy)
                        lastEraseX = hx
                        lastEraseY = hy
                    }
                    onEraseSegmentCb?.invoke(lastEraseX, lastEraseY, event.x, event.y)
                    lastEraseX = event.x
                    lastEraseY = event.y
                } else {
                    activeStrokeId?.let { id ->
                        wetView.addToStroke(
                            event = event,
                            pointerId = event.getPointerId(event.actionIndex),
                            strokeId = id,
                        )
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isErasing) {
                    onEraseSegmentCb?.invoke(lastEraseX, lastEraseY, event.x, event.y)
                    onEraseEndedCb?.invoke()
                    onTempEraserCb?.invoke(false)
                    isErasing = false
                } else {
                    activeStrokeId?.let { id ->
                        wetView.finishStroke(
                            event = event,
                            pointerId = event.getPointerId(event.actionIndex),
                            strokeId = id,
                        )
                    }
                    activeStrokeId = null
                }
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isErasing) {
                    onEraseEndedCb?.invoke()
                    onTempEraserCb?.invoke(false)
                    isErasing = false
                } else {
                    activeStrokeId?.let { id ->
                        wetView.cancelStroke(id, event)
                    }
                    activeStrokeId = null
                }
                return true
            }
        }
        return false
    }
}
