package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.Layer
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors

/**
 * AutoCAD 2007 Classic top docked toolbars:
 * - Row 1: Standard & Annotate (Open, Save DXF, Export DWG | Undo, Redo | Zoom Extents | Linear/Aligned Dim | Properties & Settings)
 * - Row 2: Layer & Properties Control (Active layer selector + Color / Lineweight / Linetype ByLayer indicators)
 */
@Composable
fun ClassicToolbars(
    activeTool: DraftingTool,
    layers: List<Layer>,
    activeLayerId: UInt,
    canUndo: Boolean,
    canRedo: Boolean,
    hasSelection: Boolean,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onOpenLayers: () -> Unit,
    onOpenProperties: () -> Unit,
    onOpenSettings: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeLayer = layers.firstOrNull { it.id == activeLayerId } ?: layers.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CadColors.SurfaceDark),
    ) {
        // Toolbar Row 1: Standard & Annotate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolbarIconBtn(Icons.Default.FolderOpen, "Open", onClick = onOpen)
            ToolbarIconBtn(Icons.Default.Save, "Save DXF", tint = CadColors.AccentCyan, onClick = onSaveDxf)
            ToolbarIconBtn(Icons.Default.SaveAs, "DWG", onClick = onSaveDwg)

            ToolbarDivider()

            ToolbarIconBtn(Icons.AutoMirrored.Filled.Undo, "Undo", enabled = canUndo, onClick = onUndo)
            ToolbarIconBtn(Icons.AutoMirrored.Filled.Redo, "Redo", enabled = canRedo, onClick = onRedo)

            ToolbarDivider()

            ToolbarIconBtn(Icons.Default.FitScreen, "Extents", onClick = onZoomExtents)

            ToolbarDivider()

            ToolbarLabelBtn(
                icon = Icons.Default.Straighten,
                label = "Lin",
                active = activeTool == DraftingTool.DIM_LINEAR,
                onClick = { onSelectTool(DraftingTool.DIM_LINEAR) },
            )
            ToolbarLabelBtn(
                icon = Icons.Default.Straighten,
                label = "Aln",
                active = activeTool == DraftingTool.DIM_ALIGNED,
                onClick = { onSelectTool(DraftingTool.DIM_ALIGNED) },
            )

            ToolbarDivider()

            ToolbarIconBtn(
                Icons.Default.Tune,
                "Properties",
                active = hasSelection,
                onClick = {
                    if (hasSelection) onOpenProperties() else onComingSoon("Select an entity for Properties")
                },
            )
            ToolbarIconBtn(Icons.Default.Settings, "Settings", onClick = onOpenSettings)
        }

        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

        // Toolbar Row 2: Layer & Properties Control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .background(CadColors.SurfaceElevated.copy(alpha = 0.72f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Active Layer dropdown selector
            Row(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(CadColors.VoidBlack)
                    .border(1.dp, CadColors.Hairline, RoundedCornerShape(3.dp))
                    .clickable(onClick = onOpenLayers)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Layers,
                    contentDescription = "Layers",
                    tint = CadColors.AccentCyan,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color((activeLayer?.colorArgb ?: 0xFFEAEFF5u).toInt()))
                        .border(0.75.dp, CadColors.Hairline),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = activeLayer?.name ?: "0",
                    color = CadColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = CadColors.TextSecondary,
                    modifier = Modifier.size(15.dp),
                )
            }

            // Color control (ByLayer)
            PropertyControlChip(
                swatch = Color((activeLayer?.colorArgb ?: 0xFFEAEFF5u).toInt()),
                label = "ByLayer",
                onClick = { if (hasSelection) onOpenProperties() else onOpenLayers() },
            )

            // Lineweight control (ByLayer)
            PropertyControlChip(
                swatch = null,
                label = "LW ${"%.2f".format(activeLayer?.lineweightMm ?: 0.25f)}",
                onClick = { if (hasSelection) onOpenProperties() else onOpenLayers() },
            )

            // Linetype control (ByLayer placeholder)
            PropertyControlChip(
                swatch = null,
                label = "ByLayer ──",
                dimmed = true,
                onClick = { onComingSoon("Linetype manager") },
            )
        }

        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
    }
}

@Composable
private fun ToolbarIconBtn(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    active: Boolean = false,
    tint: Color = CadColors.TextPrimary,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(29.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) CadColors.AccentCyan.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) CadColors.AccentCyan else Color.Transparent,
                shape = RoundedCornerShape(3.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> CadColors.Hairline
                active -> CadColors.AccentCyan
                else -> tint
            },
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun ToolbarLabelBtn(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(27.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) CadColors.AccentCyan.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) CadColors.AccentCyan else Color.Transparent,
                shape = RoundedCornerShape(3.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CadColors.AccentCyan else CadColors.TextPrimary,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = label,
            color = if (active) CadColors.AccentCyan else CadColors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun ToolbarDivider() {
    VerticalDivider(
        modifier = Modifier
            .height(18.dp)
            .padding(horizontal = 2.dp),
        thickness = 1.dp,
        color = CadColors.Hairline,
    )
}

@Composable
private fun PropertyControlChip(
    swatch: Color?,
    label: String,
    dimmed: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(CadColors.VoidBlack)
            .border(1.dp, CadColors.Hairline, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(swatch)
                    .border(0.75.dp, CadColors.Hairline),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = label,
            color = if (dimmed) CadColors.TextSecondary.copy(alpha = 0.6f) else CadColors.TextPrimary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
        Icon(
            Icons.Default.ArrowDropDown,
            contentDescription = null,
            tint = CadColors.TextSecondary.copy(alpha = if (dimmed) 0.45f else 0.9f),
            modifier = Modifier.size(14.dp),
        )
    }
}
