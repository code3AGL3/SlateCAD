package com.s25cad.ui.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    val alias: String? = null,
    val tool: DraftingTool? = null,
) {
    val tooltipText: String
        get() = if (tool != null) {
            if (alias != null) "$label ($alias)" else label
        } else {
            "$label — Coming soon"
        }
}

private val DrawRailItems = listOf(
    RailItem(ClassicGlyph.LINE, "Line", "L", DraftingTool.LINE),
    RailItem(ClassicGlyph.XLINE, "Construction Line", "XL", DraftingTool.XLINE),
    RailItem(ClassicGlyph.POLYLINE, "Polyline", "PL", DraftingTool.POLYLINE),
    RailItem(ClassicGlyph.POLYGON, "Polygon", "POL", DraftingTool.POLYGON),
    RailItem(ClassicGlyph.RECT, "Rectangle", "REC", DraftingTool.RECTANGLE),
    RailItem(ClassicGlyph.ARC, "Arc (3-Point)", "A", DraftingTool.ARC),
    RailItem(ClassicGlyph.CIRCLE, "Circle", "C", DraftingTool.CIRCLE),
    RailItem(ClassicGlyph.REVCLOUD, "Revcloud", "REVCLOUD", DraftingTool.REVCLOUD),
    RailItem(ClassicGlyph.SPLINE, "Spline", "SPL", DraftingTool.SPLINE),
    RailItem(ClassicGlyph.ELLIPSE, "Ellipse", "EL", DraftingTool.ELLIPSE),
    RailItem(ClassicGlyph.BLOCK, "Make / Insert Block", "B / I", DraftingTool.BLOCK_INSERT),
    RailItem(ClassicGlyph.POINT, "Point", "PO", DraftingTool.POINT),
    RailItem(ClassicGlyph.HATCH, "Hatch", "H", DraftingTool.HATCH),
    RailItem(ClassicGlyph.TEXT, "Text", "T", DraftingTool.TEXT),
)

private val ModifyRailItems = listOf(
    RailItem(ClassicGlyph.SELECT, "Select / Escape", "ESC", DraftingTool.SELECT),
    RailItem(ClassicGlyph.ERASE, "Erase", "E", DraftingTool.ERASE),
    RailItem(ClassicGlyph.COPY, "Copy", "CO", DraftingTool.COPY),
    RailItem(ClassicGlyph.MIRROR, "Mirror", "MI", DraftingTool.MIRROR),
    RailItem(ClassicGlyph.OFFSET, "Offset", "O", DraftingTool.OFFSET),
    RailItem(ClassicGlyph.ARRAY, "Array", "AR", DraftingTool.ARRAY),
    RailItem(ClassicGlyph.MOVE, "Move", "M", DraftingTool.MOVE),
    RailItem(ClassicGlyph.ROTATE, "Rotate", "RO", DraftingTool.ROTATE),
    RailItem(ClassicGlyph.SCALE, "Scale", "SC", DraftingTool.SCALE),
    RailItem(ClassicGlyph.STRETCH, "Stretch", "S", DraftingTool.STRETCH),
    RailItem(ClassicGlyph.TRIM, "Trim", "TR", DraftingTool.TRIM),
    RailItem(ClassicGlyph.EXTEND, "Extend", "EX", DraftingTool.EXTEND),
    RailItem(ClassicGlyph.BREAK, "Break", "BR", DraftingTool.BREAK),
    RailItem(ClassicGlyph.JOIN, "Join", "J", DraftingTool.JOIN),
    RailItem(ClassicGlyph.CHAMFER, "Chamfer", "CHA", DraftingTool.CHAMFER),
    RailItem(ClassicGlyph.FILLET, "Fillet", "F", DraftingTool.FILLET),
    RailItem(ClassicGlyph.EXPLODE, "Explode", "X", DraftingTool.EXPLODE),
)

@Composable
fun ClassicDrawRail(
    activeTool: DraftingTool,
    isLandscape: Boolean,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxHeight()) {
        ClassicVerticalRail(
            header = "DRW",
            items = DrawRailItems,
            activeTool = activeTool,
            twoColumns = isLandscape,
            tooltipPlacement = TooltipPlacement.RIGHT,
            onSelectTool = onSelectTool,
            onComingSoon = onComingSoon,
        )
        VerticalDivider(thickness = 1.dp, color = CadColors.Hairline)
    }
}

@Composable
fun ClassicModifyRail(
    activeTool: DraftingTool,
    isLandscape: Boolean,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxHeight()) {
        VerticalDivider(thickness = 1.dp, color = CadColors.Hairline)
        ClassicVerticalRail(
            header = "MOD",
            items = ModifyRailItems,
            activeTool = activeTool,
            twoColumns = isLandscape,
            tooltipPlacement = TooltipPlacement.LEFT,
            onSelectTool = onSelectTool,
            onComingSoon = onComingSoon,
        )
    }
}

@Composable
private fun ClassicVerticalRail(
    header: String,
    items: List<RailItem>,
    activeTool: DraftingTool,
    twoColumns: Boolean,
    tooltipPlacement: TooltipPlacement,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
) {
    val railWidth = if (twoColumns) 72.dp else 38.dp
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(CadColors.SurfaceChrome),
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
                letterSpacing = 0.7.sp,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .thinVerticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 3.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (twoColumns) {
                items.chunked(2).forEach { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RailIconCell(pair[0], activeTool, tooltipPlacement, onSelectTool, onComingSoon)
                        if (pair.size > 1) {
                            RailIconCell(pair[1], activeTool, tooltipPlacement, onSelectTool, onComingSoon)
                        } else {
                            Spacer(Modifier.size(32.dp))
                        }
                    }
                }
            } else {
                items.forEach { item ->
                    RailIconCell(item, activeTool, tooltipPlacement, onSelectTool, onComingSoon)
                }
            }
        }
    }
}

@Composable
private fun RailIconCell(
    item: RailItem,
    activeTool: DraftingTool,
    tooltipPlacement: TooltipPlacement,
    onSelectTool: (DraftingTool) -> Unit,
    onComingSoon: (String) -> Unit,
) {
    val isWired = item.tool != null
    val isActive = item.tool != null && item.tool == activeTool
    val strokeColor = when {
        isActive -> CadColors.AccentCyan
        isWired -> CadColors.TextPrimary
        else -> CadColors.TextSecondary
    }

    HoverableToolButton(
        tooltip = item.tooltipText,
        placement = tooltipPlacement,
        active = isActive,
        dimmed = !isWired,
        onClick = {
            if (item.tool != null) onSelectTool(item.tool) else onComingSoon(item.label)
        },
        modifier = Modifier.size(32.dp),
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

private fun DrawScope.drawClassicGlyph(glyph: ClassicGlyph, color: Color) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.75f, cap = StrokeCap.Round)
    val thin = Stroke(width = 1.25f, cap = StrokeCap.Round)
    val dash = Stroke(width = 1.3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2.5f)))
    val accent = CadColors.AccentCyan

    when (glyph) {
        ClassicGlyph.LINE -> {
            drawLine(color, Offset(2f, h - 2f), Offset(w - 2f, 2f), 1.85f, StrokeCap.Round)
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
            drawCircle(color.copy(alpha = 0.7f), 4.5f, Offset(7f, 7f), style = thin)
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
