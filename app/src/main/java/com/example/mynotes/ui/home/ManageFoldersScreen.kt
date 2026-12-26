package com.example.mynotes.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.domain.model.Folder

private val CreateFolderGreen = Color(0xFF1F9D55)

/**
 * Samsung Notes-style full-screen **管理資料夾** page featuring:
 * - Centered rounded white card on soft One UI background
 * - Root `資料夾` row with tap menu (`建立子資料夾`)
 * - Indented nested folder tree with curved guide lines and per-row tap menu:
 *   `建立子資料夾` / `重新命名` / `刪除` / `變更資料夾色彩`
 * - Bottom `+ 建立資料夾` action row
 * - Multi-select batch delete mode toggled by `選擇`
 */
@Composable
fun ManageFoldersScreen(
    uiState: HomeUiState,
    onBack: () -> Unit,
    onCreateFolder: (name: String, color: Int, parentId: String?) -> Unit,
    onUpdateFolder: (folderId: String, newName: String, newColor: Int) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onDeleteFolders: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var rootMenuExpanded by remember { mutableStateOf(false) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var createParent by remember { mutableStateOf<Folder?>(null) }
    var renameTarget by remember { mutableStateOf<Folder?>(null) }
    var colorTarget by remember { mutableStateOf<Folder?>(null) }
    var deleteTarget by remember { mutableStateOf<Folder?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val allFolderIds = remember(uiState.allFolderTreeNodes) {
        uiState.allFolderTreeNodes.map { it.folder.id }.toSet()
    }
    // Drop any deleted IDs from selection automatically
    val activeSelectedIds = selectedIds.intersect(allFolderIds)

    BackHandler {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedIds = emptySet()
        } else {
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            // Top Bar matching Samsung Notes Manage Folders layout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = {
                        if (isSelectionMode) {
                            isSelectionMode = false
                            selectedIds = emptySet()
                        } else {
                            onBack()
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (isSelectionMode) {
                            Icons.Rounded.Close
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                        },
                        contentDescription = if (isSelectionMode) "取消選取" else "返回",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(28.dp),
                    )
                }

                Text(
                    text = if (isSelectionMode) {
                        if (activeSelectedIds.isEmpty()) "選取資料夾" else "已選取 ${activeSelectedIds.size} 項"
                    } else {
                        "管理資料夾"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )

                if (isSelectionMode) {
                    if (allFolderIds.isNotEmpty()) {
                        val allSelected = activeSelectedIds.size == allFolderIds.size
                        TextButton(
                            onClick = {
                                selectedIds = if (allSelected) emptySet() else allFolderIds
                            },
                        ) {
                            Text(
                                text = if (allSelected) "取消全選" else "全選",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    TextButton(
                        enabled = activeSelectedIds.isNotEmpty(),
                        onClick = { showBatchDeleteConfirm = true },
                    ) {
                        Text(
                            text = "刪除",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeSelectedIds.isNotEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            },
                        )
                    }
                } else if (allFolderIds.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            isSelectionMode = true
                            selectedIds = emptySet()
                        },
                    ) {
                        Text(
                            text = "選擇",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            }

            // Centered Scrollable Rounded White Management Card
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    ),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Root "資料夾" row
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isSelectionMode) {
                                        rootMenuExpanded = true
                                    }
                                    .padding(horizontal = 22.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "資料夾",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = uiState.allFoldersItemCount.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!isSelectionMode) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "資料夾選項",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = rootMenuExpanded,
                                onDismissRequest = { rootMenuExpanded = false },
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                DropdownMenuItem(
                                    text = { Text("建立子資料夾") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.CreateNewFolder,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        rootMenuExpanded = false
                                        createParent = null
                                        showCreateDialog = true
                                    },
                                )
                            }
                        }

                        // Divider separating root header from folders list
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        )

                        // Full Hierarchical Folder Rows
                        uiState.allFolderTreeNodes.forEachIndexed { index, node ->
                            val folder = node.folder
                            val isSelected = folder.id in activeSelectedIds
                            ManageFolderTreeRow(
                                node = node,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    selectedIds = if (isSelected) {
                                        activeSelectedIds - folder.id
                                    } else {
                                        activeSelectedIds + folder.id
                                    }
                                },
                                onCreateSubfolder = {
                                    createParent = folder
                                    showCreateDialog = true
                                },
                                onRename = { renameTarget = folder },
                                onChangeColor = { colorTarget = folder },
                                onDelete = { deleteTarget = folder },
                            )
                            if (index < uiState.allFolderTreeNodes.lastIndex) {
                                val nextNode = uiState.allFolderTreeNodes[index + 1]
                                // Only draw subtle divider when starting a new branch or sibling
                                if (nextNode.depth <= node.depth) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 24.dp, end = 20.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    )
                                }
                            }
                        }

                        if (uiState.allFolderTreeNodes.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            )
                        }

                        // Bottom "+ 建立資料夾" row matching Samsung Notes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isSelectionMode) {
                                    createParent = null
                                    showCreateDialog = true
                                }
                                .padding(horizontal = 22.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (isSelectionMode) {
                                    CreateFolderGreen.copy(alpha = 0.4f)
                                } else {
                                    CreateFolderGreen
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "建立資料夾",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelectionMode) {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // Create Folder / Subfolder Dialog
    if (showCreateDialog) {
        val parent = createParent
        ManageFolderCreateDialog(
            title = if (parent != null) "在「${parent.name}」建立子資料夾" else "建立資料夾",
            initialColor = parent?.color ?: FolderAccentColors.palette.first(),
            onDismiss = {
                showCreateDialog = false
                createParent = null
            },
            onConfirm = { name, color ->
                onCreateFolder(name, color, parent?.id)
                showCreateDialog = false
                createParent = null
            },
        )
    }

    // Rename Folder Dialog (keeps existing color)
    renameTarget?.let { folder ->
        ManageFolderRenameDialog(
            initialName = folder.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onUpdateFolder(folder.id, newName, folder.color)
                renameTarget = null
            },
        )
    }

    // Change Folder Color Dialog
    colorTarget?.let { folder ->
        ManageFolderColorDialog(
            folderName = folder.name,
            initialColor = folder.color,
            onDismiss = { colorTarget = null },
            onConfirm = { newColor ->
                onUpdateFolder(folder.id, folder.name, newColor)
                colorTarget = null
            },
        )
    }

    // Single Delete Confirmation
    deleteTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("刪除資料夾？") },
            text = {
                Text("刪除「${folder.name}」不會刪除裡面的筆記本；子資料夾會移至上一層，筆記本仍會保留在「所有筆記」中。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolder(folder.id)
                        deleteTarget = null
                    },
                ) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    // Batch Delete Confirmation
    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("刪除選取的資料夾？") },
            text = {
                Text("即將刪除 ${activeSelectedIds.size} 個資料夾。裡面的筆記本不會被刪除，仍會保留在「所有筆記」中。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolders(activeSelectedIds)
                        showBatchDeleteConfirm = false
                        isSelectionMode = false
                        selectedIds = emptySet()
                    },
                ) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun ManageFolderTreeRow(
    node: FolderTreeNode,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onCreateSubfolder: () -> Unit,
    onRename: () -> Unit,
    onChangeColor: () -> Unit,
    onDelete: () -> Unit,
) {
    val folder = node.folder
    var menuExpanded by remember { mutableStateOf(false) }

    val effectiveDepth = node.depth.coerceAtMost(4)
    val isNested = effectiveDepth > 0
    val firstGuideX = 48.dp
    val depthStep = 28.dp
    val contentStartDp = if (isNested) {
        firstGuideX + depthStep * (effectiveDepth - 1) + 14.dp
    } else {
        36.dp
    }
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (isSelectionMode) {
                    onToggleSelect()
                } else {
                    menuExpanded = true
                }
            }
            .drawBehind {
                val strokeWidthPx = 1.35.dp.toPx()
                val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val overhangPx = 1.dp.toPx()
                val centerY = size.height / 2f
                val cornerRadiusPx = 6.dp.toPx()

                // Continuous ancestor guide lines
                node.ancestorLines.forEachIndexed { ancestorIdx, drawLine ->
                    if (drawLine && ancestorIdx < 4) {
                        val x = (firstGuideX + depthStep * ancestorIdx).toPx()
                        drawLine(
                            color = guideColor,
                            start = Offset(x, -overhangPx),
                            end = Offset(x, size.height + overhangPx),
                            strokeWidth = strokeWidthPx,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Curved L-branch connecting parent icon down to this nested folder
                if (isNested) {
                    val parentLineX = (firstGuideX + depthStep * (effectiveDepth - 1)).toPx()
                    val branchEndX = parentLineX + 10.dp.toPx()
                    if (!node.isLastSibling) {
                        drawLine(
                            color = guideColor,
                            start = Offset(parentLineX, -overhangPx),
                            end = Offset(parentLineX, size.height + overhangPx),
                            strokeWidth = strokeWidthPx,
                            cap = StrokeCap.Round,
                        )
                    }
                    val path = Path().apply {
                        moveTo(parentLineX, -overhangPx)
                        lineTo(parentLineX, (centerY - cornerRadiusPx).coerceAtLeast(0f))
                        quadraticTo(
                            parentLineX,
                            centerY,
                            (parentLineX + cornerRadiusPx).coerceAtMost(branchEndX),
                            centerY,
                        )
                        lineTo(branchEndX, centerY)
                    }
                    drawPath(path = path, color = guideColor, style = stroke)
                }

                if (node.hasChildren && effectiveDepth < 4) {
                    val childLineX = (firstGuideX + depthStep * effectiveDepth).toPx()
                    drawLine(
                        color = guideColor,
                        start = Offset(childLineX, size.height - 8.dp.toPx()),
                        end = Offset(childLineX, size.height + overhangPx),
                        strokeWidth = strokeWidthPx,
                        cap = StrokeCap.Round,
                    )
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = contentStartDp,
                    end = 22.dp,
                    top = if (isNested) 13.dp else 15.dp,
                    bottom = if (isNested) 13.dp else 15.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Outlined.RadioButtonUnchecked
                    },
                    contentDescription = if (isSelected) "已選取" else "未選取",
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp),
                )
            }

            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = Color(folder.color),
                modifier = Modifier.size(if (isNested) 19.dp else 21.dp),
            )

            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = if (isNested) 14.5.sp else 15.5.sp,
                ),
                fontWeight = if (isNested) FontWeight.Normal else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Text(
                text = node.totalNotebookCount.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(26.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "資料夾選項",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        DropdownMenuItem(
                            text = { Text("建立子資料夾") },
                            leadingIcon = {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onCreateSubfolder()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("重新命名") },
                            leadingIcon = {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("刪除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("變更資料夾色彩") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Palette, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onChangeColor()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManageFolderCreateDialog(
    title: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (name: String, color: Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember(initialColor) { mutableIntStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("資料夾名稱") },
                    placeholder = { Text("例如：微積分、機率論、線性代數") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FolderColorSwatchRow(
                    selectedColor = selectedColor,
                    onSelectColor = { selectedColor = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), selectedColor) },
            ) {
                Text("建立")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun ManageFolderRenameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重新命名資料夾") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("資料夾名稱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim()) },
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun ManageFolderColorDialog(
    folderName: String,
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var selectedColor by remember(initialColor) { mutableIntStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("變更資料夾色彩") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "選擇「$folderName」的資料夾顏色",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                FolderColorSwatchRow(
                    selectedColor = selectedColor,
                    onSelectColor = { selectedColor = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedColor) }) {
                Text("套用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun FolderColorSwatchRow(
    selectedColor: Int,
    onSelectColor: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FolderAccentColors.palette.forEach { colorArgb ->
            val isSelected = selectedColor == colorArgb
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary),
                                CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelectColor(colorArgb) }
                    .padding(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(colorArgb)),
                )
            }
        }
    }
}
