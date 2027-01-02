package com.s25cad.ui.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom vector iconography modeled on AutoCAD 2024 dark-theme geometric conventions.
 * Drawn on a crisp normalized 24x24 optical grid so strokes stay sharp at every size/DPI.
 */
enum class AutoCadIcon {
    // Draw rail
    LINE, XLINE, POLYLINE, POLYGON, RECT, ARC, CIRCLE,
    REVCLOUD, SPLINE, ELLIPSE, BLOCK, INSERT_BLOCK, POINT, HATCH, TEXT,

    // Modify rail
    SELECT, ERASE, COPY, MIRROR, OFFSET, ARRAY, MOVE,
    ROTATE, SCALE, STRETCH, TRIM, EXTEND, BREAK, JOIN,
    CHAMFER, FILLET, EXPLODE, MATCH_PROPERTIES,

    // File / Edit / View
    NEW_SHEET, OPEN_FOLDER, SAVE_DISK, SAVE_AS, PLOT_PRINT,
    UNDO, REDO, ZOOM_EXTENTS, ZOOM_WINDOW,

    // Dimensions & Annotations
    DIM_LINEAR, DIM_ALIGNED, DIM_ANGULAR, LEADER, DIM_STYLE,

    // Managers & Chrome
    LAYERS, PROPERTIES, SETTINGS, CLEAN_SCREEN, RESTORE_SCREEN,
    IMAGE_ATTACH,
}

object AutoCadIconPalette {
    val Primary = Color(0xFFE2E8F0)
    val Active = Color(0xFFFFFFFF)
    val Secondary = Color(0xFF7A8B9C)
    val Cyan = Color(0xFF28B8F6)
    val DimmedPrimary = Color(0xFF94A3B8)
    val EraserTip = Color(0xFFF472B6)
}

@Composable
fun AutoCadIconView(
    icon: AutoCadIcon,
    contentDescription: String? = null,
    size: Dp = 20.dp,
    active: Boolean = false,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    primaryColor: Color = when {
        !enabled -> AutoCadIconPalette.Secondary.copy(alpha = 0.42f)
        active -> AutoCadIconPalette.Active
        dimmed -> AutoCadIconPalette.DimmedPrimary
        else -> AutoCadIconPalette.Primary
    },
    secondaryColor: Color = when {
        !enabled -> AutoCadIconPalette.Secondary.copy(alpha = 0.30f)
        dimmed -> AutoCadIconPalette.Secondary.copy(alpha = 0.65f)
        else -> AutoCadIconPalette.Secondary
    },
    accentColor: Color = when {
        !enabled -> AutoCadIconPalette.Secondary.copy(alpha = 0.35f)
        else -> AutoCadIconPalette.Cyan
    },
    modifier: Modifier = Modifier,
) {
    val semMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Canvas(modifier = semMod.size(size)) {
        val s = this.size.minDimension / 24f
        val ox = (this.size.width - 24f * s) * 0.5f
        val oy = (this.size.height - 24f * s) * 0.5f
        withTransform({
            translate(ox, oy)
            scale(s, s, Offset.Zero)
        }) {
            drawAutoCadIcon(icon, primaryColor, secondaryColor, accentColor)
        }
    }
}

private fun DrawScope.drawAutoCadIcon(
    icon: AutoCadIcon,
    p: Color,
    sec: Color,
    cy: Color,
) {
    val st = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val stBold = Stroke(width = 1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val stThin = Stroke(width = 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val dash = Stroke(
        width = 1.25f,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.4f, 2.0f)),
    )
    val dotR = 1.65f

    fun dot(x: Float, y: Float, r: Float = dotR, c: Color = cy) {
        drawCircle(c, r, Offset(x, y))
    }

    fun arrowHead(tip: Offset, from: Offset, len: Float = 3.2f, halfW: Float = 1.8f, c: Color = cy) {
        val dx = tip.x - from.x
        val dy = tip.y - from.y
        val d = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-4f)
        val ux = dx / d
        val uy = dy / d
        val nx = -uy
        val ny = ux
        val path = Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(tip.x - ux * len + nx * halfW, tip.y - uy * len + ny * halfW)
            lineTo(tip.x - ux * len - nx * halfW, tip.y - uy * len - ny * halfW)
            close()
        }
        drawPath(path, c, style = Fill)
    }

    fun openArrow(tip: Offset, from: Offset, len: Float = 3.1f, halfW: Float = 1.9f, c: Color = cy, w: Float = 1.4f) {
        val dx = tip.x - from.x
        val dy = tip.y - from.y
        val d = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-4f)
        val ux = dx / d
        val uy = dy / d
        val nx = -uy
        val ny = ux
        drawLine(c, tip, Offset(tip.x - ux * len + nx * halfW, tip.y - uy * len + ny * halfW), w, StrokeCap.Round)
        drawLine(c, tip, Offset(tip.x - ux * len - nx * halfW, tip.y - uy * len - ny * halfW), w, StrokeCap.Round)
    }

    when (icon) {
        // ── DRAW RAIL ──────────────────────────────────────────────
        AutoCadIcon.LINE -> {
            drawLine(p, Offset(4f, 20f), Offset(20f, 4f), 1.75f, StrokeCap.Round)
            dot(4f, 20f, 1.9f)
            dot(20f, 4f, 1.9f)
        }
        AutoCadIcon.XLINE -> {
            drawLine(p, Offset(4.5f, 19.5f), Offset(19.5f, 4.5f), 1.55f, StrokeCap.Round)
            arrowHead(Offset(21.5f, 2.5f), Offset(16f, 8f), 3.6f, 1.9f, cy)
            arrowHead(Offset(2.5f, 21.5f), Offset(8f, 16f), 3.6f, 1.9f, cy)
            dot(12f, 12f, 1.35f, sec)
        }
        AutoCadIcon.POLYLINE -> {
            val path = Path().apply {
                moveTo(3.5f, 18.5f)
                lineTo(8.5f, 7f)
                quadraticTo(13.5f, 3.5f, 16.5f, 10.5f)
                lineTo(20.5f, 16.5f)
            }
            drawPath(path, p, style = st)
            dot(3.5f, 18.5f, 1.55f)
            dot(8.5f, 7f, 1.55f)
            dot(16.5f, 10.5f, 1.55f)
            dot(20.5f, 16.5f, 1.55f)
        }
        AutoCadIcon.POLYGON -> {
            val path = Path()
            val cx = 12f
            val cy0 = 12.6f
            val r = 8.4f
            for (i in 0 until 5) {
                val a = -PI / 2.0 + i * 2.0 * PI / 5.0
                val px = cx + r * cos(a).toFloat()
                val py = cy0 + r * sin(a).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, p, style = st)
            drawLine(sec, Offset(cx, cy0), Offset(cx, cy0 - r), 1.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            dot(cx, cy0, 1.6f)
            dot(cx, cy0 - r, 1.35f)
        }
        AutoCadIcon.RECT -> {
            drawRect(p, Offset(3.5f, 5.5f), Size(17f, 13f), style = st)
            dot(3.5f, 18.5f, 1.8f)
            dot(20.5f, 5.5f, 1.8f)
        }
        AutoCadIcon.ARC -> {
            val path = Path().apply {
                moveTo(3.5f, 17f)
                quadraticTo(11.5f, 1.5f, 20.5f, 15.5f)
            }
            drawPath(path, p, style = st)
            dot(3.5f, 17f, 1.6f)
            dot(11.7f, 8.9f, 1.65f)
            dot(20.5f, 15.5f, 1.6f)
        }
        AutoCadIcon.CIRCLE -> {
            drawCircle(p, 8.2f, Offset(12f, 12f), style = st)
            drawLine(sec, Offset(12f, 12f), Offset(18.5f, 7.2f), 1.2f, StrokeCap.Round)
            dot(12f, 12f, 1.65f)
            dot(18.5f, 7.2f, 1.45f)
        }
        AutoCadIcon.REVCLOUD -> {
            val path = Path().apply {
                moveTo(5.5f, 16.5f)
                cubicTo(1.5f, 15.5f, 2f, 9.5f, 6f, 9.5f)
                cubicTo(6.5f, 4.5f, 13f, 3.5f, 15f, 7.5f)
                cubicTo(20f, 5.5f, 22.5f, 11f, 19.5f, 14.5f)
                cubicTo(21.5f, 18.5f, 16.5f, 20.5f, 13f, 18.5f)
                cubicTo(9.5f, 21f, 4.5f, 19.5f, 5.5f, 16.5f)
                close()
            }
            drawPath(path, p, style = st)
        }
        AutoCadIcon.SPLINE -> {
            drawLine(sec, Offset(3.5f, 18.5f), Offset(8.5f, 3.8f), 1.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            drawLine(sec, Offset(15.5f, 20.2f), Offset(20.5f, 5.5f), 1.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            val path = Path().apply {
                moveTo(3.5f, 18.5f)
                cubicTo(7.5f, 4f, 16.5f, 20f, 20.5f, 5.5f)
            }
            drawPath(path, p, style = stBold)
            dot(3.5f, 18.5f, 1.6f)
            dot(12f, 12f, 1.65f)
            dot(20.5f, 5.5f, 1.6f)
        }
        AutoCadIcon.ELLIPSE -> {
            withTransform({ rotate(-16f, Offset(12f, 12f)) }) {
                drawLine(sec, Offset(3f, 12f), Offset(21f, 12f), 1.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 1.8f)))
                drawLine(sec, Offset(12f, 6.2f), Offset(12f, 17.8f), 1.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 1.8f)))
                drawOval(p, Offset(2.8f, 6.5f), Size(18.4f, 11f), style = st)
                dot(12f, 12f, 1.6f)
            }
        }
        AutoCadIcon.BLOCK -> {
            drawRect(sec, Offset(3.8f, 9f), Size(11f, 11f), style = st)
            drawCircle(p, 5.8f, Offset(14.5f, 9.5f), style = st)
            dot(9.3f, 14.5f, 1.8f)
        }
        AutoCadIcon.INSERT_BLOCK -> {
            drawRect(p, Offset(4f, 10.5f), Size(9.5f, 9.5f), style = st)
            drawCircle(sec, 4.4f, Offset(15.2f, 14.5f), style = stThin)
            drawLine(cy, Offset(12f, 2.5f), Offset(12f, 9f), 1.6f, StrokeCap.Round)
            arrowHead(Offset(12f, 10.5f), Offset(12f, 4f), 3.3f, 2.1f, cy)
            dot(4f, 20f, 1.45f)
        }
        AutoCadIcon.POINT -> {
            drawLine(p, Offset(12f, 3f), Offset(12f, 8.2f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(12f, 15.8f), Offset(12f, 21f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(3f, 12f), Offset(8.2f, 12f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(15.8f, 12f), Offset(21f, 12f), 1.6f, StrokeCap.Round)
            drawCircle(p, 3.6f, Offset(12f, 12f), style = stThin)
            dot(12f, 12f, 1.65f)
        }
        AutoCadIcon.HATCH -> {
            drawRect(p, Offset(3.5f, 3.5f), Size(17f, 17f), style = st)
            drawLine(sec, Offset(3.8f, 9.2f), Offset(9.2f, 3.8f), 1.25f)
            drawLine(cy, Offset(3.8f, 14.8f), Offset(14.8f, 3.8f), 1.3f)
            drawLine(sec, Offset(3.8f, 20.2f), Offset(20.2f, 3.8f), 1.25f)
            drawLine(cy, Offset(9.2f, 20.2f), Offset(20.2f, 9.2f), 1.3f)
            drawLine(sec, Offset(14.8f, 20.2f), Offset(20.2f, 14.8f), 1.25f)
        }
        AutoCadIcon.TEXT -> {
            val aPath = Path().apply {
                moveTo(5.2f, 18.8f)
                lineTo(11.6f, 4.2f)
                lineTo(18f, 18.8f)
            }
            drawPath(aPath, p, style = stBold)
            drawLine(p, Offset(7.8f, 13.6f), Offset(15.4f, 13.6f), 1.65f, StrokeCap.Round)
            drawLine(sec, Offset(4f, 20.8f), Offset(19.5f, 20.8f), 1.25f, StrokeCap.Round)
            dot(19.4f, 5.2f, 1.65f)
        }

        // ── MODIFY RAIL ────────────────────────────────────────────
        AutoCadIcon.SELECT -> {
            val ptr = Path().apply {
                moveTo(6f, 3f)
                lineTo(6f, 18.5f)
                lineTo(10.3f, 14.6f)
                lineTo(13.8f, 20.5f)
                lineTo(16f, 19.2f)
                lineTo(12.6f, 13.4f)
                lineTo(18f, 13.1f)
                close()
            }
            drawPath(ptr, p, style = st)
            dot(6f, 3f, 1.3f)
        }
        AutoCadIcon.ERASE -> {
            withTransform({ rotate(-36f, Offset(12f, 12f)) }) {
                drawRoundRect(p, Offset(4f, 7.5f), Size(16f, 8.2f), CornerRadius(1.2f, 1.2f), style = st)
                drawLine(cy, Offset(10f, 7.8f), Offset(10f, 15.4f), 1.4f)
                drawRoundRect(
                    AutoCadIconPalette.EraserTip.copy(alpha = 0.28f),
                    Offset(4.6f, 8.1f),
                    Size(5.2f, 7f),
                    CornerRadius(0.8f, 0.8f),
                    style = Fill,
                )
            }
            drawLine(sec, Offset(10f, 20.2f), Offset(20.5f, 20.2f), 1.4f, StrokeCap.Round)
        }
        AutoCadIcon.COPY -> {
            drawCircle(sec, 5.0f, Offset(8.2f, 8.5f), style = stThin)
            drawCircle(p, 5.2f, Offset(15.6f, 15.4f), style = stBold)
            drawLine(cy, Offset(11.8f, 11.4f), Offset(14.5f, 14.1f), 1.35f, StrokeCap.Round)
            openArrow(Offset(15.1f, 14.7f), Offset(10.5f, 10.1f), 2.8f, 1.6f, cy, 1.35f)
        }
        AutoCadIcon.MIRROR -> {
            drawLine(cy, Offset(12f, 2.5f), Offset(12f, 21.5f), 1.35f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f, 2f)))
            val left = Path().apply {
                moveTo(3f, 18.5f)
                lineTo(9.4f, 5.5f)
                lineTo(9.4f, 18.5f)
                close()
            }
            val right = Path().apply {
                moveTo(21f, 18.5f)
                lineTo(14.6f, 5.5f)
                lineTo(14.6f, 18.5f)
                close()
            }
            drawPath(left, p, style = st)
            drawPath(right, sec, style = stThin)
        }
        AutoCadIcon.OFFSET -> {
            val outer = Path().apply {
                moveTo(4f, 19f)
                lineTo(4f, 10.5f)
                quadraticTo(4f, 4f, 10.5f, 4f)
                lineTo(20f, 4f)
            }
            val inner = Path().apply {
                moveTo(9.5f, 19.5f)
                lineTo(9.5f, 13.5f)
                quadraticTo(9.5f, 9.5f, 13.5f, 9.5f)
                lineTo(20f, 9.5f)
            }
            drawPath(outer, p, style = st)
            drawPath(inner, sec, style = st)
            drawLine(cy, Offset(7f, 14.5f), Offset(13.2f, 14.5f), 1.3f)
            arrowHead(Offset(14.8f, 14.5f), Offset(10f, 14.5f), 2.7f, 1.5f, cy)
            drawLine(cy, Offset(14.5f, 4.5f), Offset(14.5f, 9f), 1.25f)
        }
        AutoCadIcon.ARRAY -> {
            drawRect(cy, Offset(4f, 4f), Size(6.4f, 6.4f), style = stBold)
            drawRect(p, Offset(13.6f, 4f), Size(6.4f, 6.4f), style = st)
            drawRect(p, Offset(4f, 13.6f), Size(6.4f, 6.4f), style = st)
            drawRect(sec, Offset(13.6f, 13.6f), Size(6.4f, 6.4f), style = st)
        }
        AutoCadIcon.MOVE -> {
            drawLine(p, Offset(4.5f, 12f), Offset(19.5f, 12f), 1.55f, StrokeCap.Round)
            drawLine(p, Offset(12f, 4.5f), Offset(12f, 19.5f), 1.55f, StrokeCap.Round)
            arrowHead(Offset(12f, 2f), Offset(12f, 7f), 3.3f, 2.0f, cy)
            arrowHead(Offset(12f, 22f), Offset(12f, 17f), 3.3f, 2.0f, cy)
            arrowHead(Offset(2f, 12f), Offset(7f, 12f), 3.3f, 2.0f, cy)
            arrowHead(Offset(22f, 12f), Offset(17f, 12f), 3.3f, 2.0f, cy)
            dot(12f, 12f, 1.85f)
        }
        AutoCadIcon.ROTATE -> {
            drawArc(
                color = p,
                startAngle = 195f,
                sweepAngle = 265f,
                useCenter = false,
                topLeft = Offset(4f, 4f),
                size = Size(16f, 16f),
                style = st,
            )
            arrowHead(Offset(19.5f, 10.6f), Offset(17.5f, 6.0f), 3.8f, 2.2f, cy)
            dot(12f, 12f, 1.85f)
        }
        AutoCadIcon.SCALE -> {
            drawRect(p, Offset(3.5f, 3.5f), Size(17f, 17f), style = st)
            drawRect(sec, Offset(3.5f, 12.5f), Size(8f, 8f), style = dash)
            drawLine(cy, Offset(11.5f, 12.5f), Offset(18.5f, 5.5f), 1.45f, StrokeCap.Round)
            arrowHead(Offset(19.8f, 4.2f), Offset(14f, 10f), 3.4f, 1.9f, cy)
            dot(3.5f, 20.5f, 1.6f)
        }
        AutoCadIcon.STRETCH -> {
            drawLine(p, Offset(3.5f, 6.5f), Offset(19f, 6.5f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 17.5f), Offset(19f, 17.5f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 6.5f), Offset(3.5f, 17.5f), 1.6f, StrokeCap.Round)
            drawLine(sec, Offset(11.5f, 6.5f), Offset(11.5f, 17.5f), 1.25f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.2f, 1.8f)))
            drawLine(p, Offset(19f, 6.5f), Offset(19f, 17.5f), 1.7f, StrokeCap.Round)
            drawLine(cy, Offset(11.8f, 12f), Offset(16.8f, 12f), 1.5f, StrokeCap.Round)
            arrowHead(Offset(18.5f, 12f), Offset(13.5f, 12f), 3.0f, 1.8f, cy)
        }
        AutoCadIcon.TRIM -> {
            drawLine(p, Offset(15.5f, 3f), Offset(15.5f, 21f), 1.75f, StrokeCap.Round)
            drawLine(p, Offset(3f, 16.5f), Offset(15.5f, 10.5f), 1.7f, StrokeCap.Round)
            drawLine(sec, Offset(15.8f, 10.3f), Offset(21.5f, 7.6f), 1.25f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 1.8f)))
            // Stylized scissor / cut wedge cue near cutting edge
            drawLine(cy, Offset(9.5f, 6f), Offset(14.5f, 9.8f), 1.35f, StrokeCap.Round)
            drawLine(cy, Offset(11.2f, 4.2f), Offset(14.5f, 9.8f), 1.35f, StrokeCap.Round)
            dot(15.5f, 10.5f, 1.45f)
        }
        AutoCadIcon.EXTEND -> {
            drawLine(p, Offset(19f, 3.5f), Offset(19f, 20.5f), 1.75f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 12f), Offset(10.5f, 12f), 1.75f, StrokeCap.Round)
            drawLine(cy, Offset(10.8f, 12f), Offset(16.4f, 12f), 1.45f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 1.8f)))
            arrowHead(Offset(18.4f, 12f), Offset(13.5f, 12f), 3.2f, 1.9f, cy)
        }
        AutoCadIcon.BREAK -> {
            drawLine(p, Offset(3f, 12f), Offset(9.2f, 12f), 1.75f, StrokeCap.Round)
            drawLine(p, Offset(14.8f, 12f), Offset(21f, 12f), 1.75f, StrokeCap.Round)
            drawLine(sec, Offset(9.2f, 8.6f), Offset(9.2f, 15.4f), 1.35f, StrokeCap.Round)
            drawLine(sec, Offset(14.8f, 8.6f), Offset(14.8f, 15.4f), 1.35f, StrokeCap.Round)
            dot(12f, 12f, 1.4f)
        }
        AutoCadIcon.JOIN -> {
            drawLine(p, Offset(2.8f, 12f), Offset(8.5f, 12f), 1.75f, StrokeCap.Round)
            drawLine(p, Offset(15.5f, 12f), Offset(21.2f, 12f), 1.75f, StrokeCap.Round)
            openArrow(Offset(10.2f, 12f), Offset(5.5f, 12f), 2.8f, 1.9f, cy, 1.5f)
            openArrow(Offset(13.8f, 12f), Offset(18.5f, 12f), 2.8f, 1.9f, cy, 1.5f)
            dot(12f, 12f, 1.45f)
        }
        AutoCadIcon.CHAMFER -> {
            drawLine(p, Offset(4f, 20f), Offset(4f, 10.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(10.5f, 4f), Offset(20f, 4f), 1.7f, StrokeCap.Round)
            drawLine(sec, Offset(4f, 10.5f), Offset(4f, 4f), 1.15f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            drawLine(sec, Offset(4f, 4f), Offset(10.5f, 4f), 1.15f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            drawLine(cy, Offset(4f, 10.5f), Offset(10.5f, 4f), 1.9f, StrokeCap.Round)
            dot(4f, 10.5f, 1.35f)
            dot(10.5f, 4f, 1.35f)
        }
        AutoCadIcon.FILLET -> {
            drawLine(p, Offset(4f, 20f), Offset(4f, 12f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(12f, 4f), Offset(20f, 4f), 1.7f, StrokeCap.Round)
            drawLine(sec, Offset(4f, 12f), Offset(4f, 4f), 1.15f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            drawLine(sec, Offset(4f, 4f), Offset(12f, 4f), 1.15f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.8f, 1.8f)))
            drawArc(cy, 180f, 90f, false, Offset(4f, 4f), Size(16f, 16f), style = Stroke(2.0f, cap = StrokeCap.Round))
        }
        AutoCadIcon.EXPLODE -> {
            // Left wireframe face
            val left = Path().apply {
                moveTo(4f, 10.5f); lineTo(10.2f, 13.8f); lineTo(10.2f, 20.5f); lineTo(4f, 17.2f); close()
            }
            drawPath(left, sec, style = stThin)
            // Burst top face
            val top = Path().apply {
                moveTo(5.8f, 7.2f); lineTo(12f, 3.6f); lineTo(18.2f, 7.2f); lineTo(12f, 10.6f); close()
            }
            drawPath(top, p, style = st)
            // Burst right face
            val right = Path().apply {
                moveTo(13.8f, 12.6f); lineTo(20.2f, 9f); lineTo(20.2f, 16.2f); lineTo(13.8f, 19.8f); close()
            }
            drawPath(right, p, style = st)
            drawLine(cy, Offset(12f, 6.2f), Offset(12f, 3f), 1.25f)
            drawLine(cy, Offset(18.2f, 12.2f), Offset(21.4f, 10.6f), 1.25f)
        }
        AutoCadIcon.MATCH_PROPERTIES -> {
            withTransform({ rotate(-36f, Offset(12f, 12f)) }) {
                drawRoundRect(p, Offset(2.5f, 10.6f), Size(10.2f, 2.8f), CornerRadius(1.2f, 1.2f), style = stThin)
                drawRect(p, Offset(12.8f, 8.8f), Size(2.4f, 6.4f), style = stThin)
                val bristles = Path().apply {
                    moveTo(15.2f, 8.6f)
                    lineTo(20.8f, 8.0f)
                    lineTo(21.8f, 12f)
                    lineTo(20.8f, 16.0f)
                    lineTo(15.2f, 15.4f)
                    close()
                }
                drawPath(bristles, cy.copy(alpha = 0.35f), style = Fill)
                drawPath(bristles, cy, style = st)
            }
            dot(18.8f, 18.8f, 1.45f)
        }

        // ── FILE / EDIT / VIEW ─────────────────────────────────────
        AutoCadIcon.NEW_SHEET -> {
            val doc = Path().apply {
                moveTo(5.5f, 3.2f); lineTo(14.5f, 3.2f); lineTo(18.8f, 7.5f)
                lineTo(18.8f, 20.8f); lineTo(5.5f, 20.8f); close()
            }
            drawPath(doc, p, style = st)
            val fold = Path().apply { moveTo(14.5f, 3.2f); lineTo(14.5f, 7.5f); lineTo(18.8f, 7.5f) }
            drawPath(fold, sec, style = stThin)
            drawLine(cy, Offset(12f, 11.2f), Offset(12f, 16.8f), 1.5f, StrokeCap.Round)
            drawLine(cy, Offset(9.2f, 14f), Offset(14.8f, 14f), 1.5f, StrokeCap.Round)
        }
        AutoCadIcon.OPEN_FOLDER -> {
            val back = Path().apply {
                moveTo(3f, 6.5f); lineTo(9.2f, 6.5f); lineTo(11f, 8.8f); lineTo(20f, 8.8f); lineTo(20f, 11f)
            }
            drawPath(back, sec, style = st)
            val front = Path().apply {
                moveTo(3f, 19f); lineTo(3f, 6.5f)
                moveTo(3f, 19f); lineTo(5.2f, 11.5f); lineTo(21.4f, 11.5f); lineTo(19f, 19f); close()
            }
            drawPath(front, p, style = st)
        }
        AutoCadIcon.SAVE_DISK -> {
            drawRoundRect(p, Offset(3.5f, 3.5f), Size(17f, 17f), CornerRadius(1.5f, 1.5f), style = st)
            drawRect(sec, Offset(7.2f, 3.8f), Size(8.5f, 5.2f), style = stThin)
            drawRect(cy, Offset(6.5f, 13.5f), Size(11f, 6.8f), style = stThin)
            drawLine(cy, Offset(13.2f, 5.2f), Offset(13.2f, 7.4f), 1.4f)
        }
        AutoCadIcon.SAVE_AS -> {
            drawRoundRect(p, Offset(3f, 3.5f), Size(15.5f, 15.5f), CornerRadius(1.4f, 1.4f), style = st)
            drawRect(sec, Offset(6.2f, 3.8f), Size(7.2f, 4.6f), style = stThin)
            // Tiny pencil badge in bottom-right
            val pen = Path().apply {
                moveTo(13.2f, 20.6f); lineTo(14f, 17.8f); lineTo(19.6f, 12.2f); lineTo(21.4f, 14f); lineTo(15.8f, 19.6f); close()
            }
            drawPath(pen, cy.copy(alpha = 0.25f), style = Fill)
            drawPath(pen, cy, style = stThin)
        }
        AutoCadIcon.PLOT_PRINT -> {
            drawRect(sec, Offset(6.5f, 3.2f), Size(11f, 5.2f), style = stThin)
            drawRoundRect(p, Offset(3.2f, 8.4f), Size(17.6f, 8.2f), CornerRadius(1.5f, 1.5f), style = st)
            drawRect(p, Offset(6.5f, 13.5f), Size(11f, 7.2f), style = st)
            drawLine(cy, Offset(8.8f, 16.5f), Offset(15.2f, 16.5f), 1.25f)
            dot(17.8f, 11.2f, 1.0f)
        }
        AutoCadIcon.UNDO -> {
            val path = Path().apply {
                moveTo(5.2f, 10.5f)
                lineTo(13.5f, 10.5f)
                cubicTo(19.5f, 10.5f, 19.5f, 18.8f, 13f, 18.8f)
                lineTo(8.5f, 18.8f)
            }
            drawPath(path, p, style = stBold)
            openArrow(Offset(4.2f, 10.5f), Offset(9.5f, 10.5f), 4.0f, 3.3f, cy, 1.85f)
        }
        AutoCadIcon.REDO -> {
            val path = Path().apply {
                moveTo(18.8f, 10.5f)
                lineTo(10.5f, 10.5f)
                cubicTo(4.5f, 10.5f, 4.5f, 18.8f, 11f, 18.8f)
                lineTo(15.5f, 18.8f)
            }
            drawPath(path, p, style = stBold)
            openArrow(Offset(19.8f, 10.5f), Offset(14.5f, 10.5f), 4.0f, 3.3f, cy, 1.85f)
        }
        AutoCadIcon.ZOOM_EXTENTS -> {
            // 4 corner bracket frame
            val b = 5.2f
            drawLine(p, Offset(3f, 3f), Offset(3f + b, 3f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3f, 3f), Offset(3f, 3f + b), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(21f, 3f), Offset(21f - b, 3f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(21f, 3f), Offset(21f, 3f + b), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3f, 21f), Offset(3f + b, 21f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3f, 21f), Offset(3f, 21f - b), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(21f, 21f), Offset(21f - b, 21f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(21f, 21f), Offset(21f, 21f - b), 1.7f, StrokeCap.Round)
            drawCircle(cy, 3.6f, Offset(11.3f, 11.3f), style = stThin)
            drawLine(cy, Offset(14f, 14f), Offset(17.2f, 17.2f), 1.6f, StrokeCap.Round)
        }
        AutoCadIcon.ZOOM_WINDOW -> {
            drawRect(sec, Offset(3f, 3f), Size(14.5f, 14.5f), style = dash)
            drawCircle(p, 4.2f, Offset(11.8f, 11.8f), style = st)
            drawLine(cy, Offset(15f, 15f), Offset(20.5f, 20.5f), 1.85f, StrokeCap.Round)
        }

        // ── DIMENSIONS & ANNOTATIONS ───────────────────────────────
        AutoCadIcon.DIM_LINEAR -> {
            drawLine(sec, Offset(4f, 19.5f), Offset(4f, 5.5f), 1.4f, StrokeCap.Round)
            drawLine(sec, Offset(20f, 19.5f), Offset(20f, 5.5f), 1.4f, StrokeCap.Round)
            drawLine(p, Offset(4.8f, 9.2f), Offset(19.2f, 9.2f), 1.55f)
            arrowHead(Offset(4.2f, 9.2f), Offset(9.5f, 9.2f), 3.3f, 1.8f, cy)
            arrowHead(Offset(19.8f, 9.2f), Offset(14.5f, 9.2f), 3.3f, 1.8f, cy)
            drawLine(cy, Offset(9.5f, 6.2f), Offset(14.5f, 6.2f), 1.4f, StrokeCap.Round)
        }
        AutoCadIcon.DIM_ALIGNED -> {
            withTransform({ rotate(-36f, Offset(12f, 12f)) }) {
                drawLine(sec, Offset(4f, 18.5f), Offset(4f, 6.5f), 1.4f, StrokeCap.Round)
                drawLine(sec, Offset(20f, 18.5f), Offset(20f, 6.5f), 1.4f, StrokeCap.Round)
                drawLine(p, Offset(4.8f, 10f), Offset(19.2f, 10f), 1.55f)
                arrowHead(Offset(4.2f, 10f), Offset(9.5f, 10f), 3.3f, 1.8f, cy)
                arrowHead(Offset(19.8f, 10f), Offset(14.5f, 10f), 3.3f, 1.8f, cy)
            }
        }
        AutoCadIcon.DIM_ANGULAR -> {
            drawLine(p, Offset(4f, 19f), Offset(20.5f, 19f), 1.55f, StrokeCap.Round)
            drawLine(p, Offset(4f, 19f), Offset(16.2f, 5.2f), 1.55f, StrokeCap.Round)
            drawArc(cy, -46f, 44f, false, Offset(-7.5f, 7.5f), Size(23f, 23f), style = stThin)
            dot(15.2f, 18.6f, 1.15f)
            dot(11.6f, 10.6f, 1.15f)
        }
        AutoCadIcon.LEADER -> {
            drawLine(p, Offset(4.5f, 18.5f), Offset(11.2f, 8.2f), 1.6f, StrokeCap.Round)
            drawLine(p, Offset(11.2f, 8.2f), Offset(20.8f, 8.2f), 1.6f, StrokeCap.Round)
            arrowHead(Offset(3.5f, 20f), Offset(8.5f, 12.2f), 4.0f, 2.0f, cy)
            drawLine(cy, Offset(12.8f, 5.4f), Offset(20f, 5.4f), 1.45f, StrokeCap.Round)
        }
        AutoCadIcon.DIM_STYLE -> {
            drawLine(sec, Offset(3.5f, 11f), Offset(3.5f, 4f), 1.35f)
            drawLine(sec, Offset(16.5f, 11f), Offset(16.5f, 4f), 1.35f)
            drawLine(p, Offset(3.5f, 6.8f), Offset(16.5f, 6.8f), 1.45f)
            arrowHead(Offset(3.5f, 6.8f), Offset(8f, 6.8f), 2.8f, 1.5f, cy)
            arrowHead(Offset(16.5f, 6.8f), Offset(12f, 6.8f), 2.8f, 1.5f, cy)
            // Compact slider bars underneath
            drawLine(p, Offset(4f, 14.2f), Offset(20f, 14.2f), 1.35f, StrokeCap.Round)
            dot(9.5f, 14.2f, 1.9f)
            drawLine(p, Offset(4f, 19.2f), Offset(20f, 19.2f), 1.35f, StrokeCap.Round)
            dot(15.2f, 19.2f, 1.9f)
        }

        // ── MANAGERS & CHROME ──────────────────────────────────────
        AutoCadIcon.LAYERS -> {
            fun sheet(dy: Float, strokeCol: Color, fillCol: Color? = null) {
                val lp = Path().apply {
                    moveTo(12f, 3.5f + dy)
                    lineTo(20.5f, 7.2f + dy)
                    lineTo(12f, 10.9f + dy)
                    lineTo(3.5f, 7.2f + dy)
                    close()
                }
                if (fillCol != null) drawPath(lp, fillCol, style = Fill)
                drawPath(lp, strokeCol, style = stThin)
            }
            sheet(9.2f, sec)
            sheet(4.6f, p)
            sheet(0f, cy, cy.copy(alpha = 0.22f))
        }
        AutoCadIcon.PROPERTIES -> {
            drawRoundRect(p, Offset(3.5f, 4f), Size(17f, 16f), CornerRadius(1.5f, 1.5f), style = st)
            drawRect(cy, Offset(6f, 7f), Size(3.6f, 3.6f), style = Fill)
            drawLine(p, Offset(11.4f, 8.8f), Offset(18f, 8.8f), 1.4f, StrokeCap.Round)
            drawLine(sec, Offset(6f, 13f), Offset(18f, 13f), 1.3f, StrokeCap.Round)
            drawLine(sec, Offset(6f, 16.5f), Offset(15f, 16.5f), 1.3f, StrokeCap.Round)
        }
        AutoCadIcon.SETTINGS -> {
            val cx = 12f
            val cy0 = 12f
            for (i in 0 until 8) {
                val a = i * PI / 4.0
                val x1 = cx + 6.4f * cos(a).toFloat()
                val y1 = cy0 + 6.4f * sin(a).toFloat()
                val x2 = cx + 9.2f * cos(a).toFloat()
                val y2 = cy0 + 9.2f * sin(a).toFloat()
                drawLine(p, Offset(x1, y1), Offset(x2, y2), 2.1f, StrokeCap.Round)
            }
            drawCircle(p, 5.8f, Offset(cx, cy0), style = st)
            drawCircle(cy, 2.6f, Offset(cx, cy0), style = stThin)
        }
        AutoCadIcon.CLEAN_SCREEN -> {
            val b = 5f
            drawLine(p, Offset(3.5f, 8.5f), Offset(3.5f, 3.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 3.5f), Offset(8.5f, 3.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(20.5f, 8.5f), Offset(20.5f, 3.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(20.5f, 3.5f), Offset(15.5f, 3.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 15.5f), Offset(3.5f, 20.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(3.5f, 20.5f), Offset(8.5f, 20.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(20.5f, 15.5f), Offset(20.5f, 20.5f), 1.7f, StrokeCap.Round)
            drawLine(p, Offset(20.5f, 20.5f), Offset(15.5f, 20.5f), 1.7f, StrokeCap.Round)
            dot(12f, 12f, b * 0.25f)
        }
        AutoCadIcon.RESTORE_SCREEN -> {
            drawLine(cy, Offset(4f, 9f), Offset(9f, 9f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(9f, 9f), Offset(9f, 4f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(20f, 9f), Offset(15f, 9f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(15f, 9f), Offset(15f, 4f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(4f, 15f), Offset(9f, 15f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(9f, 15f), Offset(9f, 20f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(20f, 15f), Offset(15f, 15f), 1.65f, StrokeCap.Round)
            drawLine(cy, Offset(15f, 15f), Offset(15f, 20f), 1.65f, StrokeCap.Round)
        }
        AutoCadIcon.IMAGE_ATTACH -> {
            drawRect(p, Offset(3f, 4.5f), Size(18f, 15f), style = st)
            val mtn = Path().apply {
                moveTo(4f, 17.5f)
                lineTo(9.2f, 11.4f)
                lineTo(13f, 15.2f)
                lineTo(16.2f, 12.2f)
                lineTo(20f, 17.5f)
                close()
            }
            drawPath(mtn, sec.copy(alpha = 0.45f), style = Fill)
            drawPath(mtn, p, style = stThin)
            dot(16.2f, 8.2f, 1.8f, cy)
            dot(3f, 19.5f, 1.45f, cy)
        }
    }
}
