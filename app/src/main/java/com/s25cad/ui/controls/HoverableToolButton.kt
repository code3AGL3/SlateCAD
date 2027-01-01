package com.s25cad.ui.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.s25cad.ui.theme.CadColors

enum class TooltipPlacement {
    RIGHT,
    LEFT,
    BELOW,
    ABOVE,
}

private class OffsetTooltipPositionProvider(
    private val placement: TooltipPlacement,
    private val gapPx: Int,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val rawX: Int
        val rawY: Int
        when (placement) {
            TooltipPlacement.RIGHT -> {
                rawX = anchorBounds.right + gapPx
                rawY = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
            }
            TooltipPlacement.LEFT -> {
                rawX = anchorBounds.left - popupContentSize.width - gapPx
                rawY = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
            }
            TooltipPlacement.BELOW -> {
                rawX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
                rawY = anchorBounds.bottom + gapPx
            }
            TooltipPlacement.ABOVE -> {
                rawX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
                rawY = anchorBounds.top - popupContentSize.height - gapPx
            }
        }
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        return IntOffset(
            x = rawX.coerceIn(marginPx, maxX),
            y = rawY.coerceIn(marginPx, maxY),
        )
    }
}

/**
 * Reusable Android-compatible stylus-hoverable toolbar/rail button.
 * Combines `Modifier.hoverable(interactionSource)` + `pointerInput` Enter/Exit events
 * to brighten the button on S Pen hover and show a non-focusable floating tooltip pill
 * offset safely outside the rail/bar so the nib never covers it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HoverableToolButton(
    tooltip: String,
    placement: TooltipPlacement,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    dimmed: Boolean = false,
    cornerRadiusDp: Int = 3,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.(isHovered: Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val interactionHovered by interactionSource.collectIsHoveredAsState()
    var pointerHovered by remember { mutableStateOf(false) }
    val isHovered = interactionHovered || pointerHovered

    val density = LocalDensity.current
    val gapPx = with(density) { 10.dp.roundToPx() }
    val marginPx = with(density) { 6.dp.roundToPx() }
    val positionProvider = remember(placement, gapPx, marginPx) {
        OffsetTooltipPositionProvider(placement, gapPx, marginPx)
    }
    val shape = remember(cornerRadiusDp) { RoundedCornerShape(cornerRadiusDp.dp) }

    val bgColor = when {
        active -> CadColors.AccentCyan.copy(alpha = 0.24f)
        isHovered -> CadColors.HoverBg
        else -> Color.Transparent
    }
    val borderColor = when {
        active -> CadColors.AccentCyan
        isHovered -> CadColors.HoverBorder
        else -> Color.Transparent
    }
    val borderWidth = if (active || isHovered) 1.dp else 0.dp

    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            enabled = enabled,
            onClick = {
                pointerHovered = false
                onClick()
            },
            onLongClick = {
                pointerHovered = false
                onLongClick()
            },
        )
    } else {
        Modifier.clickable(enabled = enabled) {
            pointerHovered = false
            onClick()
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .alpha(if (dimmed) 0.35f else 1f)
            .hoverable(interactionSource = interactionSource, enabled = true)
            .pointerInput(tooltip) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> pointerHovered = true
                            PointerEventType.Exit,
                            PointerEventType.Press,
                            PointerEventType.Release -> pointerHovered = false
                            else -> Unit
                        }
                    }
                }
            }
            .then(clickModifier),
    ) {
        content(isHovered)

        if (isHovered && tooltip.isNotEmpty()) {
            Popup(
                popupPositionProvider = positionProvider,
                properties = PopupProperties(focusable = false, clippingEnabled = true),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xF01B2531))
                        .border(1.dp, CadColors.HoverBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = tooltip,
                        color = CadColors.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Subtle thin vertical scrollbar overlay for scrollable side rails. */
fun Modifier.thinVerticalScrollbar(
    scrollState: ScrollState,
    trackColor: Color = CadColors.AccentCyan.copy(alpha = 0.55f),
): Modifier = drawWithContent {
    drawContent()
    if (scrollState.maxValue > 0 && size.height > 0f) {
        val visibleFraction = (size.height / (size.height + scrollState.maxValue)).coerceIn(0.12f, 1f)
        val thumbHeight = size.height * visibleFraction
        val scrollFraction = scrollState.value.toFloat() / scrollState.maxValue.toFloat()
        val thumbTop = (size.height - thumbHeight) * scrollFraction
        val barWidth = 2.dp.toPx()
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(size.width - barWidth - 1.dp.toPx(), thumbTop),
            size = Size(barWidth, thumbHeight),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
        )
    }
}

/** Subtle edge-fade overlay on horizontally scrollable bars indicating overflow content. */
fun Modifier.horizontalEdgeFade(
    scrollState: ScrollState,
    edgeColor: Color = CadColors.SurfaceChrome,
    fadeWidthDp: Float = 16f,
): Modifier = drawWithContent {
    drawContent()
    val fadePx = fadeWidthDp.dp.toPx().coerceAtMost(size.width * 0.25f)
    if (scrollState.value > 0) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(edgeColor, Color.Transparent),
                startX = 0f,
                endX = fadePx,
            ),
            topLeft = Offset.Zero,
            size = Size(fadePx, size.height),
        )
    }
    if (scrollState.value < scrollState.maxValue) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, edgeColor),
                startX = size.width - fadePx,
                endX = size.width,
            ),
            topLeft = Offset(size.width - fadePx, 0f),
            size = Size(fadePx, size.height),
        )
    }
}
