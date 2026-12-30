package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.state.RadialAction
import com.s25cad.ui.theme.CadColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Quick radial menu spawned near the S Pen cursor when pressing `BUTTON_STYLUS_PRIMARY`.
 */
@Composable
fun RadialMenuOverlay(
    centerPx: Pair<Float, Float>,
    orthoEnabled: Boolean,
    osnapEnabled: Boolean,
    onSelect: (RadialAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { 86.dp.toPx() }
    val itemHalfPx = with(density) { 29.dp.toPx() }

    val actions = listOf(
        RadialAction.TOGGLE_ORTHO,
        RadialAction.TOGGLE_OSNAP,
        RadialAction.UNDO,
        RadialAction.CONFIRM,
        RadialAction.CANCEL,
        RadialAction.ZOOM_EXTENTS,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        // Center anchor dot
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (centerPx.first - with(density) { 12.dp.toPx() }).roundToInt(),
                        (centerPx.second - with(density) { 12.dp.toPx() }).roundToInt(),
                    )
                }
                .size(24.dp)
                .clip(CircleShape)
                .background(CadColors.AccentCyan.copy(alpha = 0.25f))
                .border(1.5.dp, CadColors.AccentCyan, CircleShape),
        )

        actions.forEachIndexed { idx, action ->
            val angle = -PI / 2.0 + idx * (2.0 * PI / actions.size)
            val ix = centerPx.first + radiusPx * cos(angle).toFloat() - itemHalfPx
            val iy = centerPx.second + radiusPx * sin(angle).toFloat() - itemHalfPx

            val highlighted = (action == RadialAction.TOGGLE_ORTHO && orthoEnabled) ||
                (action == RadialAction.TOGGLE_OSNAP && osnapEnabled)
            val accent = when {
                action == RadialAction.CANCEL -> CadColors.Danger
                action == RadialAction.TOGGLE_ORTHO && orthoEnabled -> CadColors.AccentAmber
                action == RadialAction.TOGGLE_OSNAP && osnapEnabled -> CadColors.SnapEndpoint
                else -> CadColors.AccentCyan
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(if (highlighted) accent.copy(alpha = 0.24f) else CadColors.SurfaceElevated.copy(alpha = 0.96f))
                    .border(1.5.dp, accent.copy(alpha = if (highlighted) 0.95f else 0.45f), CircleShape)
                    .clickable { onSelect(action) },
            ) {
                Text(
                    text = action.label,
                    color = if (highlighted) accent else CadColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
