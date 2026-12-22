package com.example.mynotes.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementCollection
import com.example.mynotes.domain.model.ElementCollectionTree
import com.example.mynotes.engine.elements.BuiltinElementPresets
import com.example.mynotes.ui.editor.ElementAssetPreviewGraphic

private const val FILTER_ALL = "__all__"

/**
 * Full-page **素材庫 (Elements Library)** management view inside [HomeScreen], featuring:
 * - Read-only **系統提供** category with built-in subcategories (e.g., `便條`)
 * - `自訂` + **user-created nested categories & subcategories** (`+ 新增分類`, `+ 新增子分類`)
 * - Clickable breadcrumbs when drilled into a subcategory
 * - Rename & delete custom categories/subcategories (children reparented & assets preserved safely)
 * - Import PNG/JPG images directly into the active category or subcategory
 * - Move custom assets across the full category tree, rename, and delete
 */
@Composable
fun HomeElementsLibraryContent(
    customElements: List<ElementAsset>,
    elementCollections: List<ElementCollection>,
    searchQuery: String,
    activeCollectionId: String,
    onActiveCollectionChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onImportImageClick: () -> Unit,
    onDesignElementClick: () -> Unit = {},
    onCreateCollection: (name: String, parentId: String?) -> Unit,
    onRenameCollection: (collectionId: String, newName: String) -> Unit,
    onDeleteCollection: (collectionId: String) -> Unit,
    onMoveAssetToCollection: (assetId: String, targetCollectionId: String) -> Unit,
    onRenameCustomAsset: (assetId: String, newName: String) -> Unit,
    onDeleteCustomAsset: (assetId: String) -> Unit,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    var activeSystemSub by remember { mutableStateOf<String?>(null) }
    var createCategoryParent by remember { mutableStateOf<ElementCollection?>(null) }
    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var renameCategoryTarget by remember { mutableStateOf<ElementCollection?>(null) }
    var deleteCategoryTarget by remember { mutableStateOf<ElementCollection?>(null) }

    var renameAssetTarget by remember { mutableStateOf<ElementAsset?>(null) }
    var moveAssetTarget by remember { mutableStateOf<ElementAsset?>(null) }
    var deleteAssetTarget by remember { mutableStateOf<ElementAsset?>(null) }

    // If the currently selected custom category was deleted, fall back cleanly to "全部"
    LaunchedEffect(elementCollections, activeCollectionId) {
        val isBuiltin = activeCollectionId == FILTER_ALL ||
            activeCollectionId == ElementAsset.COLLECTION_SYSTEM ||
            activeCollectionId == ElementAsset.COLLECTION_CUSTOM
        if (!isBuiltin && elementCollections.none { it.id == activeCollectionId }) {
            onActiveCollectionChange(FILTER_ALL)
        }
        if (activeCollectionId != ElementAsset.COLLECTION_SYSTEM) {
            activeSystemSub = null
        }
    }

    val collectionsById = remember(elementCollections) {
        elementCollections.associateBy { it.id }
    }
    val rootCollections = remember(elementCollections) {
        ElementCollectionTree.rootCollections(elementCollections)
    }
    val breadcrumbs = remember(elementCollections, activeCollectionId) {
        if (activeCollectionId in collectionsById) {
            ElementCollectionTree.breadcrumbs(elementCollections, activeCollectionId)
        } else {
            emptyList()
        }
    }
    val activeRootCollectionId = breadcrumbs.firstOrNull()?.id
    val activeCustomCollection = collectionsById[activeCollectionId]
    val childCollections = remember(elementCollections, activeCollectionId) {
        if (activeCustomCollection != null) {
            ElementCollectionTree.childrenOf(elementCollections, activeCollectionId)
        } else {
            emptyList()
        }
    }
    val systemSubCategories = remember {
        BuiltinElementPresets.systemAssets.mapNotNull { it.subCollection }.distinct()
    }

    val allAssets = remember(customElements) {
        BuiltinElementPresets.systemAssets + customElements
    }

    fun labelForCollection(collectionId: String, subCollection: String? = null): String = when (collectionId) {
        ElementAsset.COLLECTION_SYSTEM -> subCollection?.let { "系統提供 · $it" } ?: "系統提供"
        ElementAsset.COLLECTION_CUSTOM -> "自訂"
        ElementAsset.COLLECTION_RECENTS -> "最近"
        else -> collectionsById[collectionId]?.name ?: "自訂"
    }

    fun recursiveCountFor(colId: String): Int {
        val ids = ElementCollectionTree.descendantIdsIncludingSelf(elementCollections, colId)
        return customElements.count { it.collectionId in ids }
    }

    val filteredAssets = remember(allAssets, activeCollectionId, activeSystemSub, searchQuery, collectionsById, elementCollections) {
        val byCollection = when (activeCollectionId) {
            FILTER_ALL -> allAssets
            ElementAsset.COLLECTION_SYSTEM -> {
                if (activeSystemSub == null) {
                    BuiltinElementPresets.systemAssets
                } else {
                    BuiltinElementPresets.systemAssets.filter { it.subCollection == activeSystemSub }
                }
            }
            ElementAsset.COLLECTION_CUSTOM -> customElements.filter {
                it.collectionId == ElementAsset.COLLECTION_CUSTOM || it.collectionId !in collectionsById
            }
            else -> {
                val includedIds = ElementCollectionTree.descendantIdsIncludingSelf(elementCollections, activeCollectionId)
                customElements.filter { it.collectionId in includedIds }
            }
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            byCollection
        } else {
            byCollection.filter { asset ->
                asset.name.contains(q, ignoreCase = true) ||
                    labelForCollection(asset.collectionId, asset.subCollection).contains(q, ignoreCase = true)
            }
        }
    }

    val systemCount = BuiltinElementPresets.systemAssets.size
    val defaultCustomCount = remember(customElements, collectionsById) {
        customElements.count {
            it.collectionId == ElementAsset.COLLECTION_CUSTOM || it.collectionId !in collectionsById
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Row 1: Top-level category filter chips + "+ 新增分類" button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = activeCollectionId == FILTER_ALL,
                onClick = { onActiveCollectionChange(FILTER_ALL) },
                label = { Text("全部 (${allAssets.size})", maxLines = 1) },
            )
            FilterChip(
                selected = activeCollectionId == ElementAsset.COLLECTION_SYSTEM,
                onClick = { onActiveCollectionChange(ElementAsset.COLLECTION_SYSTEM) },
                label = { Text("系統提供 ($systemCount)", maxLines = 1) },
            )
            FilterChip(
                selected = activeCollectionId == ElementAsset.COLLECTION_CUSTOM,
                onClick = { onActiveCollectionChange(ElementAsset.COLLECTION_CUSTOM) },
                label = { Text("自訂 ($defaultCustomCount)", maxLines = 1) },
            )

            rootCollections.forEach { col ->
                val count = recursiveCountFor(col.id)
                val isSelected = activeRootCollectionId == col.id
                CategoryChipWithMenu(
                    label = "${col.name} ($count)",
                    selected = isSelected,
                    onClick = { onActiveCollectionChange(col.id) },
                    onAddSubcategory = {
                        createCategoryParent = col
                        showCreateCategoryDialog = true
                    },
                    onRename = { renameCategoryTarget = col },
                    onDelete = { deleteCategoryTarget = col },
                )
            }

            AssistChip(
                onClick = {
                    createCategoryParent = null
                    showCreateCategoryDialog = true
                },
                label = { Text("新增分類", maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                },
            )
        }

        // Row 2 (Breadcrumbs when nested inside subcategories)
        if (breadcrumbs.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                breadcrumbs.forEachIndexed { idx, col ->
                    val isLast = idx == breadcrumbs.lastIndex
                    if (idx > 0) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = col.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isLast) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isLast) { onActiveCollectionChange(col.id) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }

        // Row 2/3: Subcategory filter bar for "系統提供" or active user category
        if (activeCollectionId == ElementAsset.COLLECTION_SYSTEM && systemSubCategories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SubdirectoryArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
                FilterChip(
                    selected = activeSystemSub == null,
                    onClick = { activeSystemSub = null },
                    label = { Text("全部 ($systemCount)", maxLines = 1) },
                )
                systemSubCategories.forEach { sub ->
                    val count = BuiltinElementPresets.systemAssets.count { it.subCollection == sub }
                    FilterChip(
                        selected = activeSystemSub == sub,
                        onClick = { activeSystemSub = sub },
                        label = { Text("$sub ($count)", maxLines = 1) },
                    )
                }
            }
        } else if (activeCustomCollection != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SubdirectoryArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
                childCollections.forEach { child ->
                    val count = recursiveCountFor(child.id)
                    CategoryChipWithMenu(
                        label = "${child.name} ($count)",
                        selected = activeCollectionId == child.id,
                        onClick = { onActiveCollectionChange(child.id) },
                        onAddSubcategory = {
                            createCategoryParent = child
                            showCreateCategoryDialog = true
                        },
                        onRename = { renameCategoryTarget = child },
                        onDelete = { deleteCategoryTarget = child },
                    )
                }
                AssistChip(
                    onClick = {
                        createCategoryParent = activeCustomCollection
                        showCreateCategoryDialog = true
                    },
                    label = { Text("新增子分類", maxLines = 1) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }

        if (filteredAssets.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (activeCustomCollection != null) {
                                Icons.Outlined.CreateNewFolder
                            } else {
                                Icons.Outlined.Interests
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = when {
                        searchQuery.isNotBlank() -> "找不到符合「$searchQuery」的素材"
                        activeCustomCollection != null -> "「${activeCustomCollection.name}」分類尚無素材"
                        else -> "尚無自訂素材"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        "試試其他關鍵字或清除搜尋條件。"
                    } else {
                        "可匯入本地圖片，或在筆記內使用套索工具將手繪內容「存為素材」，再整理到此分類。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(18.dp))
                if (searchQuery.isNotBlank()) {
                    TextButton(onClick = onClearSearch) {
                        Text("清除搜尋")
                    }
                } else if (activeCollectionId != ElementAsset.COLLECTION_SYSTEM) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onDesignElementClick,
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Draw,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("設計素材畫板")
                        }
                        Button(
                            onClick = onImportImageClick,
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (activeCustomCollection != null) {
                                    "匯入到「${activeCustomCollection.name}」"
                                } else {
                                    "匯入圖片素材"
                                },
                            )
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(items = filteredAssets, key = { it.id }) { asset ->
                    val isCustom = asset.collectionId != ElementAsset.COLLECTION_SYSTEM
                    HomeElementCard(
                        asset = asset,
                        collectionLabel = labelForCollection(asset.collectionId, asset.subCollection),
                        isCustom = isCustom,
                        loadBitmap = loadBitmap,
                        getCachedBitmap = getCachedBitmap,
                        onMoveClick = { moveAssetTarget = asset },
                        onRenameClick = { renameAssetTarget = asset },
                        onDeleteClick = { deleteAssetTarget = asset },
                    )
                }
            }
        }
    }

    // --- Dialogs: Create / Rename / Delete Category or Subcategory ---
    if (showCreateCategoryDialog) {
        var draft by remember { mutableStateOf("") }
        val parent = createCategoryParent
        AlertDialog(
            onDismissRequest = {
                showCreateCategoryDialog = false
                createCategoryParent = null
            },
            title = {
                Text(if (parent != null) "新增子分類（於「${parent.name}」內）" else "新增素材分類")
            },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(if (parent != null) "子分類名稱" else "分類名稱") },
                    placeholder = { Text(if (parent != null) "例如：向量、公式、貼圖" else "例如：物理圖表、化學式、印章") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateCollection(draft, parent?.id)
                        showCreateCategoryDialog = false
                        createCategoryParent = null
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
                        createCategoryParent = null
                    },
                ) {
                    Text("取消")
                }
            },
        )
    }

    renameCategoryTarget?.let { col ->
        var draft by remember(col.id) { mutableStateOf(col.name) }
        AlertDialog(
            onDismissRequest = { renameCategoryTarget = null },
            title = { Text("重新命名分類") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("分類名稱") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameCollection(col.id, draft)
                        renameCategoryTarget = null
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameCategoryTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    deleteCategoryTarget?.let { col ->
        AlertDialog(
            onDismissRequest = { deleteCategoryTarget = null },
            title = { Text("刪除「${col.name}」分類？") },
            text = {
                Text("此分類內的子分類與自訂素材不會被刪除，會自動上移一層或移回「自訂」。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCollection(col.id)
                        deleteCategoryTarget = null
                    },
                ) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCategoryTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    // --- Dialogs: Move (Indented Category Tree) / Rename / Delete Asset ---
    moveAssetTarget?.let { asset ->
        val treeNodes = remember(elementCollections) {
            ElementCollectionTree.flattenedTree(elementCollections)
        }
        val destinations = remember(treeNodes) {
            buildList {
                add(Triple(ElementAsset.COLLECTION_CUSTOM, "自訂", 0))
                treeNodes.forEach { node ->
                    add(Triple(node.collection.id, node.collection.name, node.depth))
                }
            }
        }
        var selectedDest by remember(asset.id) {
            mutableStateOf(
                if (destinations.any { it.first == asset.collectionId }) {
                    asset.collectionId
                } else {
                    ElementAsset.COLLECTION_CUSTOM
                },
            )
        }
        AlertDialog(
            onDismissRequest = { moveAssetTarget = null },
            title = { Text("移動素材到分類") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    destinations.forEach { (id, label, depth) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedDest = id }
                                .padding(start = (depth * 18).dp, top = 4.dp, bottom = 4.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedDest == id,
                                onClick = { selectedDest = id },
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
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(text = label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onMoveAssetToCollection(asset.id, selectedDest)
                        moveAssetTarget = null
                    },
                ) {
                    Text("移動")
                }
            },
            dismissButton = {
                TextButton(onClick = { moveAssetTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    renameAssetTarget?.let { target ->
        var draft by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameAssetTarget = null },
            title = { Text("重新命名素材") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("素材名稱") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameCustomAsset(target.id, draft)
                        renameAssetTarget = null
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameAssetTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    deleteAssetTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteAssetTarget = null },
            title = { Text("刪除自訂素材？") },
            text = {
                Text("確定要從素材庫中刪除「${target.name}」嗎？此操作無法復原（已插入筆記頁面的素材會保留）。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCustomAsset(target.id)
                        deleteAssetTarget = null
                    },
                ) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteAssetTarget = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun CategoryChipWithMenu(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onAddSubcategory: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        trailingIcon = if (selected) {
            {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(20.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "分類選項",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("新增子分類") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CreateNewFolder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onAddSubcategory()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("重新命名分類") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DriveFileRenameOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("刪除分類", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun HomeElementCard(
    asset: ElementAsset,
    collectionLabel: String,
    isCustom: Boolean,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    onMoveClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.18f)
                    .background(Color(0xFFF6F7F9))
                    .padding(14.dp),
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

                // Collection pill in top-left
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isCustom) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color(0xE6FFFFFF)
                    },
                    border = if (isCustom) null else BorderStroke(0.5.dp, Color(0x1F000000)),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Text(
                        text = collectionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCustom) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                // Overflow menu for custom assets (Move / Rename / Delete)
                if (isCustom) {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0xCCFFFFFF)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "素材選項",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("移動到分類") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.DriveFileMove,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMoveClick()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("重新命名") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DriveFileRenameOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRenameClick()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("刪除", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteClick()
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = asset.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
