package com.s25cad.ui.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class ClassicGlyph {
    // DRAW (14)
    LINE, XLINE, POLYLINE, POLYGON, RECT, ARC, CIRCLE,
    REVCLOUD, SPLINE, ELLIPSE, BLOCK, POINT, HATCH, TEXT,
    // MODIFY (17)
    SELECT, ERASE, COPY, MIRROR, OFFSET, ARRAY, MOVE,
    ROTATE, SCALE, STRETCH, TRIM, EXTEND, BREAK, JOIN,
    CHAMFER, FILLET, EXPLODE,
}

private data class RailItem(
    val glyph: ClassicGlyph,
    val label: String,
    val tool: DraftingTool? = null,
)

private val DrawRailItems = listOf(
    RailItem(ClassicGlyph.LINE, "Line", DraftingTool.LINE),
    RailItem(ClassicGlyph.XLINE, "Construction Line"),
    RailItem(ClassicGlyph.POLYLINE, "Polyline", DraftingTool.POLYLINE),
    RailItem(ClassicGlyph.POLYGON, "Polygon"),
    RailItem(ClassicGlyph.RECT, "Rectangle", DraftingTool.RECTANGLE),
    RailItem(ClassicGlyph.ARC, "Arc (3-Point)", DraftingTool.ARC),
    RailItem(ClassicGlyph.CIRCLE, "Circle", DraftingTool.CIRCLE),
    RailItem(ClassicGlyph.REVCLOUD, "Revcloud"),
    RailItem(ClassicGlyph.SPLINE, "Spline"),
    RailItem(ClassicGlyph.ELLIPSE, "Ellipse"),
    RailItem(ClassicGlyph.BLOCK, "Insert / Make Block"),
    RailItem(ClassicGlyph.POINT, "Point"),
    RailItem(ClassicGlyph.HATCH, "Hatch"),
    RailItem(ClassicGlyph.TEXT, "Text", DraftingTool.TEXT),
)

private val ModifyRailItems = listOf(
    RailItem(ClassicGlyph.SELECT, "Select / Escape", DraftingTool.SELECT),
    RailItem(ClassicGlyph.ERASE, "Erase", DraftingTool.ERASE),
    RailItem(ClassicGlyph.COPY, "Copy", DraftingTool.COPY),
    RailItem(ClassicGlyph.MIRROR, "Mirror", DraftingTool.MIRROR),
    RailItem(ClassicGlyph.OFFSET, "Offset", DraftingTool.OFFSET),
    RailItem(ClassicGlyph.ARRAY, "Array"),
    RailItem(ClassicGlyph.MOVE, "Move", DraftingTool.MOVE),
    RailItem(ClassicGlyph.ROTATE, "Rotate", DraftingTool.ROTATE),
    RailItem(ClassicGlyph.SCALE, "Scale"),
    RailItem(ClassicGlyph.STRETCH, "Stretch"),
    RailItem(ClassicGlyph.TRIM, "Trim", DraftingTool.TRIM),
    RailItem(ClassicGlyph.EXTEND, "Extend", DraftingTool.EXTEND),
    RailItem(ClassicGlyph.BREAK, "Break"),
    RailItem(ClassicGlyph.JOIN, "Join"),
    RailItem(ClassicGlyph.CHAMFER, "Chamfer"),
    RailItem(ClassicGlyph.FILLET, "Fillet", DraftingTool.FILLET),
    RailItem(ClassicGlyph.EXPLODE, "Explode"),
)

@Composable
fun ClassicDrawRail(
    activeTool: DraftingTool,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    ClassicVerticalRail(
        header = "DRW",
        items = DrawRailItems,
        activeTool = activeTool,
        onSelectTool = onSelectTool,
        onComingSoon = onComingSoon,
        borderEnd = true,
        modifier = modifier,
    )
}

@Composable
fun ClassicModifyRail(
    activeTool: DraftingTool,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    ClassicVerticalRail(
        header = "MOD",
        items = ModifyRailItems,
        activeTool = activeTool,
        onSelectTool = onSelectTool,
        onComingSoon = onComingSoon,
        borderEnd = false,
        modifier = modifier,
    )
}

@Composable
private fun ClassicVerticalRail(
    header: String,
    items: List<RailItem>,
    activeTool: DraftingTool,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
    borderEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(38.dp)
            .fillMaxHeight()
            .background(CadColors.SurfaceDark)
            .border(width = 0.75.dp, color = CadColors.Hairline),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Grip header strip like AutoCAD 2007 docked toolbar handle
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(CadColors.SurfaceElevated)
                .padding(vertical = 3.dp),
        ) {
            Text(
                text = header,
                color = CadColors.TextSecondary,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEach { item ->
                val isWired = item.tool != null
                val isActive = item.tool != null && item.tool == activeTool
                val strokeColor = when {
                    isActive -> CadColors.AccentCyan
                    isWired -> CadColors.TextPrimary
                    else -> CadColors.TextSecondary
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            when {
                                isActive -> CadColors.AccentCyan.copy(alpha = 0.24f)
                                else -> Color.Transparent
                            },
                        )
                        .border(
                            width = if (isActive) 1.dp else 0.dp,
                            color = if (isActive) CadColors.AccentCyan else Color.Transparent,
                            shape = RoundedCornerShape(3.dp),
                        )
                        .alpha(if (isWired) 1f else 0.40f)
                        .clickable {
                            if (item.tool != null) onSelectTool(item.tool) else onComingSoon(item.label)
                        },
                ) {
                    if (item.glyph == ClassicGlyph.TEXT) {
                        Text(
                            text = "A",
                            color = strokeColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Canvas(modifier = Modifier.size(20.dp)) {
                            drawClassicGlyph(item.glyph, strokeColor)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawClassicGlyph(glyph: ClassicGlyph, color: Color) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.7f, cap = StrokeCap.Round)
    val thin = Stroke(width = 1.2f, cap = StrokeCap.Round)
    val dash = Stroke(width = 1.3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2.5f)))
    val accent = Color(0xFF38BDF8)

    when (glyph) {
        ClassicGlyph.LINE -> {
            drawLine(color, Offset(2f, h - 2f), Offset(w - 2f, 2f), 1.8f, StrokeCap.Round)
            drawCircle(accent, 1.8f, Offset(2f, h - 2f))
            drawCircle(accent, 1.8f, Offset(w - 2f, 2f))
        }
        ClassicGlyph.XLINE -> {
            drawLine(color, Offset(1f, h - 3f), Offset(w - 1f, 3f), 1.4f, StrokeCap.Round)
            drawCircle(color, 1.5f, Offset(w * 0.5f, h * 0.5f))
        }
        ClassicGlyph.POLYLINE -> {
            val p = Path().apply {
                moveTo(2f, h - 3f)
                lineTo(w * 0.42f, 4f)
                lineTo(w * 0.72f, h * 0.65f)
                lineTo(w - 2f, 5f)
            }
            drawPath(p, color, style = stroke)
        }
        ClassicGlyph.POLYGON -> {
            val p = Path()
            val cx = w / 2f; val cy = h / 2f; val r = w * 0.42f
            for (i in 0 until 6) {
                val a = i * PI / 3.0 - PI / 6.0
                val px = cx + r * cos(a).toFloat()
                val py = cy + r * sin(a).toFloat()
                if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
            }
            p.close()
            drawPath(p, color, style = stroke)
        }
        ClassicGlyph.RECT -> {
            drawRect(color, Offset(2.5f, 4f), Size(w - 5f, h - 8f), style = stroke)
            drawCircle(accent, 1.6f, Offset(2.5f, h - 4f))
            drawCircle(accent, 1.6f, Offset(w - 2.5f, 4f))
        }
        ClassicGlyph.ARC -> {
            drawArc(
                color = color,
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(2f, 5f),
                size = Size(w - 4f, h - 4f),
                style = stroke,
            )
            drawCircle(accent, 1.5f, Offset(w * 0.5f, 5f))
        }
        ClassicGlyph.CIRCLE -> {
            drawCircle(color, w * 0.39f, Offset(w / 2f, h / 2f), style = stroke)
            drawCircle(accent, 1.6f, Offset(w / 2f, h / 2f))
        }
        ClassicGlyph.REVCLOUD -> {
            val p = Path().apply {
                moveTo(4f, h * 0.65f)
                quadraticTo(1f, h * 0.35f, 6f, h * 0.32f)
                quadraticTo(9f, 1f, w * 0.6f, h * 0.30f)
                quadraticTo(w - 1f, h * 0.30f, w - 3f, h * 0.62f)
                quadraticTo(w - 1f, h - 2f, w * 0.55f, h - 3f)
                quadraticTo(5f, h - 1f, 4f, h * 0.65f)
            }
            drawPath(p, color, style = thin)
        }
        ClassicGlyph.SPLINE -> {
            val p = Path().apply {
                moveTo(2f, h - 4f)
                cubicTo(w * 0.25f, 1f, w * 0.72f, h - 1f, w - 2f, 4f)
            }
            drawPath(p, color, style = stroke)
        }
        ClassicGlyph.ELLIPSE -> {
            drawOval(color, Offset(1.5f, 5f), Size(w - 3f, h - 10f), style = stroke)
        }
        ClassicGlyph.BLOCK -> {
            drawRect(color, Offset(3f, 3f), Size(w - 6f, h - 6f), style = thin)
            drawCircle(color, 3f, Offset(w / 2f, h / 2f), style = thin)
        }
        ClassicGlyph.POINT -> {
            drawLine(color, Offset(w / 2f, 3f), Offset(w / 2f, h - 3f), 1.5f)
            drawLine(color, Offset(3f, h / 2f), Offset(w - 3f, h / 2f), 1.5f)
            drawCircle(accent, 2.1f, Offset(w / 2f, h / 2f))
        }
        ClassicGlyph.HATCH -> {
            drawRect(color, Offset(2.5f, 2.5f), Size(w - 5f, h - 5f), style = thin)
            drawLine(color, Offset(3f, h * 0.45f), Offset(w * 0.45f, 3f), 1.1f)
            drawLine(color, Offset(3f, h - 3f), Offset(w - 3f, 3f), 1.1f)
            drawLine(color, Offset(w * 0.55f, h - 3f), Offset(w - 3f, h * 0.55f), 1.1f)
        }
        ClassicGlyph.TEXT -> Unit

        // MODIFY
        ClassicGlyph.SELECT -> {
            val p = Path().apply {
                moveTo(5f, 2f)
                lineTo(5f, h - 4f)
                lineTo(9.5f, h - 8.5f)
                lineTo(15f, h - 7f)
                close()
            }
            drawPath(p, color, style = stroke)
        }
        ClassicGlyph.ERASE -> {
            val p = Path().apply {
                moveTo(3f, h - 5f)
                lineTo(11f, 3f)
                lineTo(w - 2f, 8f)
                lineTo(10f, h - 2f)
                close()
            }
            drawPath(p, Color(0xFFF87171), style = stroke)
            drawLine(color, Offset(6f, h - 2f), Offset(w - 2f, h - 2f), 1.3f)
        }
        ClassicGlyph.COPY -> {
            drawCircle(color.copy(alpha = 0.65f), 4.5f, Offset(7f, 7f), style = thin)
            drawCircle(accent, 4.5f, Offset(w - 7f, h - 7f), style = stroke)
        }
        ClassicGlyph.MIRROR -> {
            drawLine(accent, Offset(w / 2f, 2f), Offset(w / 2f, h - 2f), 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f)))
            val l = Path().apply { moveTo(2.5f, h - 4f); lineTo(7.5f, 4f); lineTo(7.5f, h - 4f); close() }
            val r = Path().apply { moveTo(w - 2.5f, h - 4f); lineTo(w - 7.5f, 4f); lineTo(w - 7.5f, h - 4f); close() }
            drawPath(l, color, style = thin)
            drawPath(r, accent, style = thin)
        }
        ClassicGlyph.OFFSET -> {
            drawArc(color, 180f, 95f, false, Offset(3f, 6f), Size(w - 4f, h - 4f), style = stroke)
            drawArc(accent, 180f, 95f, false, Offset(7f, 10f), Size(w - 6f, h - 6f), style = thin)
        }
        ClassicGlyph.ARRAY -> {
            for (ry in 0..1) for (rx in 0..1) {
                drawRect(color, Offset(3f + rx * 8f, 3f + ry * 8f), Size(5.5f, 5.5f), style = thin)
            }
        }
        ClassicGlyph.MOVE -> {
            val c = Offset(w / 2f, h / 2f)
            drawLine(color, Offset(2f, c.y), Offset(w - 2f, c.y), 1.5f)
            drawLine(color, Offset(c.x, 2f), Offset(c.x, h - 2f), 1.5f)
            drawCircle(accent, 2.2f, c)
        }
        ClassicGlyph.ROTATE -> {
            drawArc(color, 210f, 250f, false, Offset(3f, 3f), Size(w - 6f, h - 6f), style = stroke)
            drawLine(accent, Offset(w - 5f, 3f), Offset(w - 3f, 7f), 1.5f)
            drawLine(accent, Offset(w - 8f, 6f), Offset(w - 3f, 7f), 1.5f)
        }
        ClassicGlyph.SCALE -> {
            drawRect(color.copy(alpha = 0.65f), Offset(2.5f, h - 9f), Size(6.5f, 6.5f), style = thin)
            drawRect(color, Offset(2.5f, 2.5f), Size(w - 5f, h - 5f), style = dash)
        }
        ClassicGlyph.STRETCH -> {
            drawRect(color, Offset(2.5f, 5f), Size(w * 0.55f, h - 10f), style = thin)
            drawLine(accent, Offset(w * 0.55f + 2.5f, h / 2f), Offset(w - 2f, h / 2f), 1.5f)
        }
        ClassicGlyph.TRIM -> {
            drawLine(color, Offset(2f, h * 0.62f), Offset(w * 0.6f, h * 0.62f), 1.7f)
            drawLine(accent, Offset(w * 0.62f, 2f), Offset(w * 0.62f, h - 2f), 1.5f)
            drawLine(color.copy(alpha = 0.35f), Offset(w * 0.64f, h * 0.62f), Offset(w - 2f, h * 0.62f), 1.3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 2f)))
        }
        ClassicGlyph.EXTEND -> {
            drawLine(color, Offset(2f, h * 0.55f), Offset(w * 0.52f, h * 0.55f), 1.7f)
            drawLine(accent, Offset(w * 0.52f, h * 0.55f), Offset(w * 0.80f, h * 0.55f), 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f, 2f)))
            drawLine(color, Offset(w * 0.82f, 2f), Offset(w * 0.82f, h - 2f), 1.7f)
        }
        ClassicGlyph.BREAK -> {
            drawLine(color, Offset(2f, h / 2f), Offset(w * 0.36f, h / 2f), 1.7f)
            drawLine(color, Offset(w * 0.64f, h / 2f), Offset(w - 2f, h / 2f), 1.7f)
        }
        ClassicGlyph.JOIN -> {
            drawLine(color, Offset(2f, h / 2f), Offset(w * 0.45f, h / 2f), 1.7f)
            drawLine(accent, Offset(w * 0.55f, h / 2f), Offset(w - 2f, h / 2f), 1.7f)
            drawCircle(accent, 1.5f, Offset(w / 2f, h / 2f))
        }
        ClassicGlyph.CHAMFER -> {
            val p = Path().apply { moveTo(3f, h - 3f); lineTo(3f, 8f); lineTo(8f, 3f); lineTo(w - 3f, 3f) }
            drawPath(p, color, style = stroke)
        }
        ClassicGlyph.FILLET -> {
            val p = Path().apply {
                moveTo(3f, h - 3f)
                lineTo(3f, 10f)
                quadraticTo(3f, 3f, 10f, 3f)
                lineTo(w - 3f, 3f)
            }
            drawPath(p, color, style = stroke)
            drawArc(accent, 180f, 90f, false, Offset(3f, 3f), Size(14f, 14f), style = Stroke(2.0f))
        }
        ClassicGlyph.EXPLODE -> {
            drawRect(color, Offset(3f, 3f), Size(w - 6f, h - 6f), style = dash)
            drawLine(accent, Offset(w / 2f, h / 2f), Offset(w - 2f, 2f), 1.5f)
        }
    }
}
