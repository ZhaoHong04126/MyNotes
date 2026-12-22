package com.example.mynotes.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.engine.ink.PageTemplateRenderer.drawPageTemplate

/**
 * Samsung Notes-inspired 3-column visual A4 paper template gallery dialog displaying miniature
 * live vector previews for all 12 selectable templates.
 */
@Composable
fun PageTemplatePickerDialog(
    selectedTemplate: PageTemplate,
    onSelectTemplate: (PageTemplate) -> Unit,
    onDismiss: () -> Unit,
    title: String = "選擇頁面範本",
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 320.dp, max = 420.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "關閉",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(
                        items = PageTemplate.selectableTemplates,
                        key = { it.name },
                    ) { template ->
                        PageTemplatePreviewCard(
                            template = template,
                            selected = template == selectedTemplate,
                            onClick = {
                                onSelectTemplate(template)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact horizontal strip of miniature A4 paper template previews for inline selectors
 * such as `CreateNotebookDialog`.
 */
@Composable
fun PageTemplatePreviewStrip(
    selectedTemplate: PageTemplate,
    onSelectTemplate: (PageTemplate) -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 74.dp,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
    ) {
        items(
            items = PageTemplate.selectableTemplates,
            key = { it.name },
        ) { template ->
            PageTemplatePreviewCard(
                template = template,
                selected = template == selectedTemplate,
                onClick = { onSelectTemplate(template) },
                modifier = Modifier.width(cardWidth),
            )
        }
    }
}

/**
 * Single miniature A4 sheet preview card matching Samsung Notes' crisp white paper card with
 * dark selection border and centered label underneath.
 */
@Composable
fun PageTemplatePreviewCard(
    template: PageTemplate,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.71f),
            shape = RoundedCornerShape(8.dp),
            color = Color.White,
            shadowElevation = if (selected) 3.dp else 1.dp,
            border = if (selected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface)
            } else {
                BorderStroke(0.75.dp, Color(0xFFD5D9E0))
            },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                clipRect {
                    drawPageTemplate(
                        template = template,
                        topLeft = Offset.Zero,
                        pageWidthPx = size.width,
                        pageHeightPx = size.height,
                        isMiniaturePreview = true,
                    )
                }
            }
        }

        Text(
            text = template.displayName,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
