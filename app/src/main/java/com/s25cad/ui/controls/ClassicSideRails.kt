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

private data class RailItem(
    val icon: AutoCadIcon,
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
    RailItem(AutoCadIcon.LINE, "Line", "L", DraftingTool.LINE),
    RailItem(AutoCadIcon.XLINE, "Construction Line", "XL", DraftingTool.XLINE),
    RailItem(AutoCadIcon.POLYLINE, "Polyline", "PL", DraftingTool.POLYLINE),
    RailItem(AutoCadIcon.POLYGON, "Polygon", "POL", DraftingTool.POLYGON),
    RailItem(AutoCadIcon.RECT, "Rectangle", "REC", DraftingTool.RECTANGLE),
    RailItem(AutoCadIcon.ARC, "Arc (3-Point)", "A", DraftingTool.ARC),
    RailItem(AutoCadIcon.CIRCLE, "Circle", "C", DraftingTool.CIRCLE),
    RailItem(AutoCadIcon.REVCLOUD, "Revcloud", "REVCLOUD", DraftingTool.REVCLOUD),
    RailItem(AutoCadIcon.SPLINE, "Spline", "SPL", DraftingTool.SPLINE),
    RailItem(AutoCadIcon.ELLIPSE, "Ellipse", "EL", DraftingTool.ELLIPSE),
    RailItem(AutoCadIcon.BLOCK, "Make / Insert Block", "B / I", DraftingTool.BLOCK_INSERT),
    RailItem(AutoCadIcon.POINT, "Point", "PO", DraftingTool.POINT),
    RailItem(AutoCadIcon.HATCH, "Hatch", "H", DraftingTool.HATCH),
    RailItem(AutoCadIcon.TEXT, "Text", "T", DraftingTool.TEXT),
)

private val ModifyRailItems = listOf(
    RailItem(AutoCadIcon.SELECT, "Select / Escape", "ESC", DraftingTool.SELECT),
    RailItem(AutoCadIcon.ERASE, "Erase", "E", DraftingTool.ERASE),
    RailItem(AutoCadIcon.COPY, "Copy", "CO", DraftingTool.COPY),
    RailItem(AutoCadIcon.MIRROR, "Mirror", "MI", DraftingTool.MIRROR),
    RailItem(AutoCadIcon.OFFSET, "Offset", "O", DraftingTool.OFFSET),
    RailItem(AutoCadIcon.ARRAY, "Array", "AR", DraftingTool.ARRAY),
    RailItem(AutoCadIcon.MOVE, "Move", "M", DraftingTool.MOVE),
    RailItem(AutoCadIcon.ROTATE, "Rotate", "RO", DraftingTool.ROTATE),
    RailItem(AutoCadIcon.SCALE, "Scale", "SC", DraftingTool.SCALE),
    RailItem(AutoCadIcon.STRETCH, "Stretch", "S", DraftingTool.STRETCH),
    RailItem(AutoCadIcon.TRIM, "Trim", "TR", DraftingTool.TRIM),
    RailItem(AutoCadIcon.EXTEND, "Extend", "EX", DraftingTool.EXTEND),
    RailItem(AutoCadIcon.BREAK, "Break", "BR", DraftingTool.BREAK),
    RailItem(AutoCadIcon.JOIN, "Join", "J", DraftingTool.JOIN),
    RailItem(AutoCadIcon.CHAMFER, "Chamfer", "CHA", DraftingTool.CHAMFER),
    RailItem(AutoCadIcon.FILLET, "Fillet", "F", DraftingTool.FILLET),
    RailItem(AutoCadIcon.EXPLODE, "Explode", "X", DraftingTool.EXPLODE),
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
        AutoCadIconView(
            icon = item.icon,
            contentDescription = item.tooltipText,
            size = 21.dp,
            active = isActive,
            dimmed = !isWired,
            primaryColor = strokeColor,
            accentColor = CadColors.AccentCyan,
        )
    }
}
