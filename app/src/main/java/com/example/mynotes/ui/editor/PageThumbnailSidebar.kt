package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.ui.components.PageTemplatePreviewCard

private enum class SidebarTab {
    PAGES,
    TEMPLATES,
}

/**
 * Samsung Notes / GoodNotes-style collapsible 2-column page thumbnail sidebar.
 */
@Composable
fun PageThumbnailSidebar(
    pages: List<NotePage>,
    currentPageIndex: Int,
    currentTemplate: PageTemplate,
    thumbnailRevisions: Map<String, Long>,
    isSelectMode: Boolean,
    selectedPageIds: Set<String>,
    isBookmarkFilterActive: Boolean,
    onLoadThumbnail: suspend (NotePage) -> Bitmap?,
    onSelectPage: (pageIndex: Int) -> Unit,
    onSelectTemplate: (PageTemplate) -> Unit,
    onToggleSelectMode: () -> Unit,
    onTogglePageSelection: (pageId: String) -> Unit,
    onToggleBookmarkFilter: () -> Unit,
    onTogglePageBookmark: (pageId: String, currentlyBookmarked: Boolean) -> Unit,
    onAddPageAfterCurrent: () -> Unit,
    onDeleteSelectedPages: () -> Unit,
    onMoveSelectedPageUp: () -> Unit,
    onMoveSelectedPageDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    var activeTab by remember { mutableStateOf(SidebarTab.PAGES) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val displayedPages = remember(pages, isBookmarkFilterActive) {
        if (isBookmarkFilterActive) pages.filter { it.isBookmarked } else pages
    }

    // Keep the active page smoothly scrolled into view inside the sidebar
    LaunchedEffect(currentPageIndex, displayedPages.size, isBookmarkFilterActive) {
        val activePage = pages.getOrNull(currentPageIndex) ?: return@LaunchedEffect
        val displayIdx = displayedPages.indexOfFirst { it.id == activePage.id }
        if (displayIdx >= 0) {
            val visibleIndices = gridState.layoutInfo.visibleItemsInfo.map { it.index }
            if (displayIdx !in visibleIndices) {
                gridState.animateScrollToItem(displayIdx)
            }
        }
    }

    Row(
        modifier = modifier
            .width(256.dp)
            .fillMaxHeight()
            .background(Color(0xFFF3F4F7)),
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (activeTab == SidebarTab.TEMPLATES) {
                    // Template Gallery Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "範本",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = currentTemplate.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    HorizontalDivider(color = Color(0x18000000))

                    // 3-Column Visual A4 Template Gallery (Samsung Notes style)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 10.dp,
                            end = 10.dp,
                            top = 12.dp,
                            bottom = 76.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = PageTemplate.selectableTemplates,
                            key = { "tpl_${it.name}" },
                        ) { template ->
                            PageTemplatePreviewCard(
                                template = template,
                                selected = template == currentTemplate,
                                onClick = { onSelectTemplate(template) },
                            )
                        }
                    }
                } else {
                    // Sidebar Header: "32/63" on left; "選擇", Bookmark filter, Search/Jump on right
                    Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                            ),
                        ) {
                            append("${(currentPageIndex + 1).coerceAtMost(pages.size.coerceAtLeast(1))}")
                        }
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                            ),
                        ) {
                            append("/${pages.size.coerceAtLeast(1)}")
                        }
                    },
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isSelectMode) "完成" else "選擇",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelectMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleSelectMode)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )

                    IconButton(
                        onClick = onToggleBookmarkFilter,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (isBookmarkFilterActive) {
                                Icons.Rounded.Bookmark
                            } else {
                                Icons.Outlined.BookmarkBorder
                            },
                            contentDescription = "篩選書籤頁面",
                            tint = if (isBookmarkFilterActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    IconButton(
                        onClick = { showJumpDialog = true },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "跳至指定頁碼",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // Batch Select Action Strip
            if (isSelectMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "已選 ${selectedPageIds.size} 頁",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val singleSelected = selectedPageIds.size == 1 && !isBookmarkFilterActive
                            IconButton(
                                onClick = onMoveSelectedPageUp,
                                enabled = singleSelected,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "上移一頁",
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            IconButton(
                                onClick = onMoveSelectedPageDown,
                                enabled = singleSelected,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "下移一頁",
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            IconButton(
                                onClick = { showBatchDeleteConfirm = true },
                                enabled = selectedPageIds.isNotEmpty(),
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "刪除選取頁面",
                                    tint = if (selectedPageIds.isNotEmpty()) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0x18000000))

            if (displayedPages.isEmpty() && isBookmarkFilterActive) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "尚未加入任何書籤頁",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = displayedPages,
                        key = { it.id },
                    ) { page ->
                        val isActive = page.pageIndex == currentPageIndex
                        val isSelected = page.id in selectedPageIds
                        val revision = thumbnailRevisions[page.id] ?: 0L

                        PageThumbnailCard(
                            page = page,
                            revision = revision,
                            isActive = isActive,
                            isSelectMode = isSelectMode,
                            isSelected = isSelected,
                            onLoadThumbnail = onLoadThumbnail,
                            onClick = {
                                if (isSelectMode) {
                                    onTogglePageSelection(page.id)
                                } else {
                                    onSelectPage(page.pageIndex)
                                }
                            },
                            onToggleBookmark = {
                                onTogglePageBookmark(page.id, page.isBookmarked)
                            },
                        )
                    }

                    // "+ 新增頁面" button at the end of the grid
                    item(span = { GridItemSpan(2) }, key = "add_page_footer") {
                        OutlinedButton(
                            onClick = onAddPageAfterCurrent,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 72.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("新增頁面", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
                }
            }

            // Floating Bottom Segmented Pill Switcher ("頁面" | "範本") mirroring Samsung Notes
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White.copy(alpha = 0.96f),
                shadowElevation = 6.dp,
                border = BorderStroke(0.75.dp, Color(0x22000000)),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SidebarBottomTabChip(
                        label = "頁面",
                        icon = Icons.Outlined.Description,
                        selected = activeTab == SidebarTab.PAGES,
                        onClick = { activeTab = SidebarTab.PAGES },
                    )
                    SidebarBottomTabChip(
                        label = "範本",
                        icon = Icons.Rounded.GridView,
                        selected = activeTab == SidebarTab.TEMPLATES,
                        onClick = { activeTab = SidebarTab.TEMPLATES },
                    )
                }
            }
        }

        // Right vertical separator dividing sidebar from main canvas
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(Color(0x22000000)),
        )
    }

    if (showJumpDialog) {
        JumpToPageDialog(
            totalPages = pages.size,
            currentPageNumber = currentPageIndex + 1,
            onDismiss = { showJumpDialog = false },
            onJump = { targetNumber ->
                showJumpDialog = false
                onSelectPage((targetNumber - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
            },
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("刪除選取的頁面？") },
            text = { Text("確定要刪除這 ${selectedPageIds.size} 個頁面嗎？此操作無法透過單頁 Undo 還原。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchDeleteConfirm = false
                        onDeleteSelectedPages()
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
private fun PageThumbnailCard(
    page: NotePage,
    revision: Long,
    isActive: Boolean,
    isSelectMode: Boolean,
    isSelected: Boolean,
    onLoadThumbnail: suspend (NotePage) -> Bitmap?,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    var thumbnail by remember(page.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(page.id, page.updatedAt, page.templateType, revision) {
        thumbnail = onLoadThumbnail(page)
    }

    val borderStroke = when {
        isSelectMode && isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isActive -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, Color(0x22000000))
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DocumentLayout.PAGE_ASPECT_RATIO)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(6.dp),
            color = Color.White,
            shadowElevation = if (isActive) 3.dp else 1.dp,
            border = borderStroke,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val bmp = thumbnail
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page ${page.pageIndex + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Top-right Bookmark ribbon icon
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(bottomStart = 6.dp))
                        .clickable(onClick = onToggleBookmark)
                        .padding(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = if (page.isBookmarked) "移除書籤" else "加入書籤",
                        tint = if (page.isBookmarked) {
                            Color(0xFF1976D2)
                        } else {
                            Color(0x38000000)
                        },
                        modifier = Modifier.size(16.dp),
                    )
                }

                // Select-mode checkbox indicator in top-left
                if (isSelectMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0x66000000),
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "${page.pageIndex + 1}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun JumpToPageDialog(
    totalPages: Int,
    currentPageNumber: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    var input by remember { mutableStateOf(currentPageNumber.toString()) }
    val parsed = input.toIntOrNull()
    val isValid = parsed != null && parsed in 1..totalPages.coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳至頁碼") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { next -> input = next.filter { it.isDigit() } },
                label = { Text("頁碼 (1 – ${totalPages.coerceAtLeast(1)})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = isValid,
                onClick = { parsed?.let(onJump) },
            ) {
                Text("前往")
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
private fun SidebarBottomTabChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) Color(0xFFE6E8EE) else Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
