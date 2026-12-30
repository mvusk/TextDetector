package com.textsnap.ocr.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.textsnap.ocr.data.DetectedBlock
import com.textsnap.ocr.data.ScanResult

@Composable
fun AnnotatedImageCard(
    scanResult: ScanResult,
    showHighlights: Boolean,
    selectedBlockId: Int?,
    onToggleHighlights: () -> Unit,
    onRotateClick: () -> Unit,
    onBlockTapped: (DetectedBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val bitmapAspect = scanResult.imageWidth.toFloat() / scanResult.imageHeight.coerceAtLeast(1).toFloat()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 1.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 300.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(bitmapAspect, matchHeightConstraintsFirst = maxWidth / maxHeight > bitmapAspect)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.06f))
                ) {
                    Image(
                        bitmap = scanResult.bitmap.asImageBitmap(),
                        contentDescription = "Scanned photo",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (showHighlights && scanResult.blocks.isNotEmpty()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(scanResult.blocks, scanResult.imageWidth, scanResult.imageHeight) {
                                    detectTapGestures { tapOffset ->
                                        val scaleX = size.width.toFloat() / scanResult.imageWidth.coerceAtLeast(1)
                                        val scaleY = size.height.toFloat() / scanResult.imageHeight.coerceAtLeast(1)
                                        val hit = scanResult.blocks.firstOrNull { block ->
                                            val box = block.boundingBox ?: return@firstOrNull false
                                            val left = box.left * scaleX
                                            val top = box.top * scaleY
                                            val right = box.right * scaleX
                                            val bottom = box.bottom * scaleY
                                            tapOffset.x in left..right && tapOffset.y in top..bottom
                                        }
                                        if (hit != null) {
                                            onBlockTapped(hit)
                                        }
                                    }
                                }
                        ) {
                            val scaleX = size.width / scanResult.imageWidth.coerceAtLeast(1)
                            val scaleY = size.height / scanResult.imageHeight.coerceAtLeast(1)

                            scanResult.blocks.forEach { block ->
                                val rect = block.boundingBox ?: return@forEach
                                val isSelected = block.id == selectedBlockId
                                val topLeft = Offset(rect.left * scaleX, rect.top * scaleY)
                                val rectSize = Size(
                                    (rect.width() * scaleX).coerceAtLeast(4f),
                                    (rect.height() * scaleY).coerceAtLeast(4f)
                                )
                                drawRoundRect(
                                    color = primaryColor.copy(alpha = if (isSelected) 0.36f else 0.16f),
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = CornerRadius(6f, 6f)
                                )
                                drawRoundRect(
                                    color = if (isSelected) primaryColor else primaryColor.copy(alpha = 0.85f),
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = CornerRadius(6f, 6f),
                                    style = Stroke(width = if (isSelected) 3.5f else 2f)
                                )
                            }
                        }
                    }
                }
            }

            // Floating overlay controls
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onToggleHighlights,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    )
                ) {
                    Icon(
                        imageVector = if (showHighlights) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        contentDescription = if (showHighlights) "Hide text highlights" else "Show text highlights",
                        modifier = Modifier.size(20.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = onRotateClick,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RotateRight,
                        contentDescription = "Rotate photo 90 degrees and re-scan",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showHighlights && scanResult.blocks.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                ) {
                    Text(
                        text = "Tap any box to copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
