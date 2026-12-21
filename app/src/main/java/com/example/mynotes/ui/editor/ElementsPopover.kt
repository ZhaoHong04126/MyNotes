package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementAssetType
import com.example.mynotes.domain.model.ElementCollection
import com.example.mynotes.domain.model.ElementCollectionTree
import com.example.mynotes.engine.elements.BuiltinElementPresets

private data class ElementCollectionTab(
    val id: String,
    val label: String,
    val isUserCreated: Boolean = false,
)

private val BUILTIN_ELEMENT_TABS = listOf(
    ElementCollectionTab(ElementAsset.COLLECTION_RECENTS, "最近"),
    ElementCollectionTab(ElementAsset.COLLECTION_SYSTEM, "系統提供"),
    ElementCollectionTab(ElementAsset.COLLECTION_CUSTOM, "自訂"),
)

/**
 * Toolbar button + floating GoodNotes-style **Elements (素材)** popover placed directly beside
 * the Shape tool button. Lets users browse `最近`, `便條`, `自訂`, and any user-created custom
 * collections, insert elements with one tap, import local images via `PickVisualMedia`, and
 * create new custom categories right inside the popover.
 */
@Composable
fun ElementsToolButton(
    isPopoverOpen: Boolean,
    recentAssets: List<ElementAsset>,
    customAssets: List<ElementAsset>,
    elementCollections: List<ElementCollection>,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onInsertAsset: (ElementAsset) -> Unit,
    onImportImageUri: (Uri, String) -> Unit,
    onCreateCollection: (String, String?) -> Unit,
    onDeleteCustomAsset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTabId by remember {
        mutableStateOf(
            if (recentAssets.isNotEmpty()) ElementAsset.COLLECTION_RECENTS else ElementAsset.COLLECTION_SYSTEM,
        )
    }
    var selectedSystemSub by remember { mutableStateOf<String?>(null) }
    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var createCategoryParentId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isPopoverOpen, elementCollections) {
        if (isPopoverOpen) {
            val validIds = BUILTIN_ELEMENT_TABS.map { it.id }.toSet() + elementCollections.map { it.id }
            if (selectedTabId !in validIds) {
                selectedTabId = ElementAsset.COLLECTION_SYSTEM
            } else if (selectedTabId == ElementAsset.COLLECTION_RECENTS && recentAssets.isEmpty()) {
                selectedTabId = ElementAsset.COLLECTION_SYSTEM
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val targetCol = if (
                selectedTabId == ElementAsset.COLLECTION_RECENTS ||
                selectedTabId == ElementAsset.COLLECTION_SYSTEM
            ) {
                ElementAsset.COLLECTION_CUSTOM
            } else {
                selectedTabId
            }
            selectedTabId = targetCol
            onImportImageUri(uri, targetCol)
        }
    }

    val containerColor = if (isPopoverOpen) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (isPopoverOpen) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = modifier) {
        ToolbarHoverTooltip(
            label = "素材 (便條與貼紙)",
            hoverEnabled = !isPopoverOpen,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(containerColor)
                    .clickable {
                        if (isPopoverOpen) {
                            onDismissPopover()
                        } else {
                            onOpenPopover()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Interests,
                    contentDescription = "素材",
                    tint = contentColor,
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-92).dp, y = 8.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            ElementsPopoverContent(
                selectedTabId = selectedTabId,
                selectedSystemSub = selectedSystemSub,
                onSelectTab = {
                    selectedTabId = it
                    if (it != ElementAsset.COLLECTION_SYSTEM) {
                        selectedSystemSub = null
                    }
                },
                onSelectSystemSub = { selectedSystemSub = it },
                recentAssets = recentAssets,
                customAssets = customAssets,
                elementCollections = elementCollections,
                loadBitmap = loadBitmap,
                getCachedBitmap = getCachedBitmap,
                onInsertAsset = { asset ->
                    onInsertAsset(asset)
                    onDismissPopover()
                },
                onRequestAddCustomImage = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onRequestCreateCollection = { parentId ->
                    createCategoryParentId = parentId
                    showCreateCategoryDialog = true
                },
                onDeleteCustomAsset = onDeleteCustomAsset,
            )
        }
    }

    if (showCreateCategoryDialog) {
        var draft by remember { mutableStateOf("") }
        val parentName = createCategoryParentId?.let { pid ->
            elementCollections.firstOrNull { it.id == pid }?.name
        }
        AlertDialog(
            onDismissRequest = {
                showCreateCategoryDialog = false
                createCategoryParentId = null
            },
            title = {
                Text(if (parentName != null) "新增子分類（於「$parentName」內）" else "新增素材分類")
            },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(if (parentName != null) "子分類名稱" else "分類名稱") },
                    placeholder = { Text(if (parentName != null) "例如：向量、公式、貼圖" else "例如：物理圖表、化學式、印章") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateCollection(draft, createCategoryParentId)
                        showCreateCategoryDialog = false
                        createCategoryParentId = null
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Text("新增")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateCategoryDialog = false
                        createCategoryParentId = null
                    },
                ) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun ElementsPopoverContent(
    selectedTabId: String,
    selectedSystemSub: String?,
    onSelectTab: (String) -> Unit,
    onSelectSystemSub: (String?) -> Unit,
    recentAssets: List<ElementAsset>,
    customAssets: List<ElementAsset>,
    elementCollections: List<ElementCollection>,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    onInsertAsset: (ElementAsset) -> Unit,
    onRequestAddCustomImage: () -> Unit,
    onRequestCreateCollection: (parentId: String?) -> Unit,
    onDeleteCustomAsset: (String) -> Unit,
) {
    val rootCollections = remember(elementCollections) {
        ElementCollectionTree.rootCollections(elementCollections)
    }
    val allTabs = remember(rootCollections) {
        BUILTIN_ELEMENT_TABS + rootCollections.map {
            ElementCollectionTab(id = it.id, label = it.name, isUserCreated = true)
        }
    }
    val customCollectionIds = remember(elementCollections) {
        elementCollections.map { it.id }.toSet()
    }
    val activeBreadcrumbs = remember(elementCollections, selectedTabId) {
        if (selectedTabId in customCollectionIds) {
            ElementCollectionTree.breadcrumbs(elementCollections, selectedTabId)
        } else {
            emptyList()
        }
    }
    val activeRootTabId = activeBreadcrumbs.firstOrNull()?.id ?: selectedTabId
    val childCollections = remember(elementCollections, selectedTabId) {
        if (selectedTabId in customCollectionIds) {
            ElementCollectionTree.childrenOf(elementCollections, selectedTabId)
        } else {
            emptyList()
        }
    }
    val systemSubs = remember {
        BuiltinElementPresets.systemAssets.mapNotNull { it.subCollection }.distinct()
    }
    val isUserCollectionTab = selectedTabId in customCollectionIds
    val showAddTile = selectedTabId == ElementAsset.COLLECTION_CUSTOM || isUserCollectionTab

    val displayedAssets = remember(selectedTabId, selectedSystemSub, recentAssets, customAssets, customCollectionIds, elementCollections) {
        when (selectedTabId) {
            ElementAsset.COLLECTION_RECENTS -> recentAssets
            ElementAsset.COLLECTION_SYSTEM -> {
                if (selectedSystemSub == null) {
                    BuiltinElementPresets.systemAssets
                } else {
                    BuiltinElementPresets.systemAssets.filter { it.subCollection == selectedSystemSub }
                }
            }
            ElementAsset.COLLECTION_CUSTOM -> customAssets.filter {
                it.collectionId == ElementAsset.COLLECTION_CUSTOM || it.collectionId !in customCollectionIds
            }
            else -> {
                val includedIds = ElementCollectionTree.descendantIdsIncludingSelf(elementCollections, selectedTabId)
                customAssets.filter { it.collectionId in includedIds }
            }
        }
    }

    Column(
        modifier = Modifier
            .width(344.dp)
            .padding(top = 10.dp, bottom = 12.dp),
    ) {
        // Header row: title + quick "+" import button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "素材 Elements",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                onClick = onRequestAddCustomImage,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新增圖片素材",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "匯入圖片",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Horizontal scrollable collection tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            allTabs.forEach { tab ->
                val isSelected = activeRootTabId == tab.id
                Surface(
                    onClick = { onSelectTab(tab.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Compact "+ 分類" tab button
            Surface(
                onClick = { onRequestCreateCollection(null) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新增分類",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "分類",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }

        // Compact second-row subcategory strip for "系統提供" or active user category
        if (selectedTabId == ElementAsset.COLLECTION_SYSTEM && systemSubs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { onSelectSystemSub(null) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selectedSystemSub == null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                ) {
                    Text(
                        text = "全部",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selectedSystemSub == null) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
                systemSubs.forEach { sub ->
                    val isSubSelected = selectedSystemSub == sub
                    Surface(
                        onClick = { onSelectSystemSub(sub) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSubSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSubSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        } else if (isUserCollectionTab) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activeBreadcrumbs.size > 1) {
                    activeBreadcrumbs.dropLast(1).forEach { ancestor ->
                        Surface(
                            onClick = { onSelectTab(ancestor.id) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Text(
                                text = "‹ ${ancestor.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                childCollections.forEach { child ->
                    Surface(
                        onClick = { onSelectTab(child.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ) {
                        Text(
                            text = child.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
                Surface(
                    onClick = { onRequestCreateCollection(selectedTabId) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = "+ 子分類",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(10.dp))

        // 4-Column Asset Grid (or friendly empty state for Recents)
        if (displayedAssets.isEmpty() && !showAddTile) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "尚未插入任何素材\n可先從「系統提供」或「自訂」點選插入",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp,
                )
            }
        } else {
            val gridEntries: List<ElementAsset?> = if (showAddTile) {
                displayedAssets + null // trailing null renders the "+" Add tile
            } else {
                displayedAssets
            }
            val rows = remember(gridEntries) { gridEntries.chunked(4) }

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 264.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { asset ->
                            if (asset != null) {
                                ElementAssetGridTile(
                                    asset = asset,
                                    showDeleteBadge = showAddTile &&
                                        asset.type == ElementAssetType.IMAGE_FILE,
                                    loadBitmap = loadBitmap,
                                    getCachedBitmap = getCachedBitmap,
                                    onClick = { onInsertAsset(asset) },
                                    onDelete = { onDeleteCustomAsset(asset.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Surface(
                                    onClick = onRequestAddCustomImage,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "新增自訂素材",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "新增",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                        // Pad incomplete final row so tiles keep uniform 4-column width
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElementAssetGridTile(
    asset: ElementAsset,
    showDeleteBadge: Boolean,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF6F7F9))
            .border(0.75.dp, Color(0x18000000), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                ElementAssetPreviewGraphic(
                    presetKey = asset.presetKey,
                    filePath = asset.filePath,
                    contentDescription = asset.name,
                    loadBitmap = loadBitmap,
                    getCachedBitmap = getCachedBitmap,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = asset.name,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (showDeleteBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8000000))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "刪除自訂素材",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

/**
 * Shared vector/bitmap graphic renderer used in both the Elements popover grid tiles and
 * placed canvas elements. All disk bitmap decoding runs off the main thread via [loadBitmap].
 */
@Composable
internal fun ElementAssetPreviewGraphic(
    presetKey: String?,
    filePath: String?,
    contentDescription: String,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    if (!presetKey.isNullOrEmpty()) {
        Canvas(modifier = modifier) {
            drawIntoCanvas { canvas ->
                BuiltinElementPresets.drawPreset(
                    canvas = canvas.nativeCanvas,
                    presetKey = presetKey,
                    width = size.width,
                    height = size.height,
                )
            }
        }
    } else if (!filePath.isNullOrEmpty()) {
        var bitmap by remember(filePath) { mutableStateOf(getCachedBitmap(filePath)) }
        LaunchedEffect(filePath) {
            if (bitmap == null || bitmap?.isRecycled == true) {
                bitmap = loadBitmap(filePath)
            }
        }
        val activeBitmap = bitmap
        if (activeBitmap != null && !activeBitmap.isRecycled) {
            Image(
                bitmap = activeBitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = modifier,
            )
        }
    }
}
