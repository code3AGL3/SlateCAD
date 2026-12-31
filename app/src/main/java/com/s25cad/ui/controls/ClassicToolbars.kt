package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInFull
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
 * - Portrait: 2 compact rows (Row 1 Standard/Annotate + Row 2 Layers/Properties).
 * - Landscape: merged into **one single `36.dp` horizontally scrollable toolbar** with Clean Screen toggle.
 */
@Composable
fun ClassicToolbars(
    activeTool: DraftingTool,
    layers: List<Layer>,
    activeLayerId: UInt,
    isLandscape: Boolean,
    cleanScreen: Boolean,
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
    onToggleCleanScreen: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeLayer = layers.firstOrNull { it.id == activeLayerId } ?: layers.firstOrNull()

    val rootMod = modifier
        .fillMaxWidth()
        .background(CadColors.SurfaceChrome)
        .let { if (cleanScreen) it.statusBarsPadding() else it }

    Column(modifier = rootMod) {
        if (isLandscape) {
            val mergedScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .horizontalEdgeFade(mergedScroll, edgeColor = CadColors.SurfaceChrome, fadeWidthDp = 16f)
                    .horizontalScroll(mergedScroll)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                StandardAndAnnotateButtons(
                    activeTool = activeTool,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    hasSelection = hasSelection,
                    cleanScreen = cleanScreen,
                    onOpen = onOpen,
                    onSaveDxf = onSaveDxf,
                    onSaveDwg = onSaveDwg,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onZoomExtents = onZoomExtents,
                    onSelectTool = onSelectTool,
                    onOpenProperties = onOpenProperties,
                    onOpenSettings = onOpenSettings,
                    onToggleCleanScreen = onToggleCleanScreen,
                    onComingSoon = onComingSoon,
                )

                ToolbarDivider()

                LayerAndPropertiesControls(
                    activeLayer = activeLayer,
                    hasSelection = hasSelection,
                    onOpenLayers = onOpenLayers,
                    onOpenProperties = onOpenProperties,
                    onComingSoon = onComingSoon,
                )
            }
        } else {
            // Portrait Row 1: Standard & Annotate
            val row1Scroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .horizontalEdgeFade(row1Scroll, edgeColor = CadColors.SurfaceChrome, fadeWidthDp = 14f)
                    .horizontalScroll(row1Scroll)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                StandardAndAnnotateButtons(
                    activeTool = activeTool,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    hasSelection = hasSelection,
                    cleanScreen = cleanScreen,
                    onOpen = onOpen,
                    onSaveDxf = onSaveDxf,
                    onSaveDwg = onSaveDwg,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onZoomExtents = onZoomExtents,
                    onSelectTool = onSelectTool,
                    onOpenProperties = onOpenProperties,
                    onOpenSettings = onOpenSettings,
                    onToggleCleanScreen = onToggleCleanScreen,
                    onComingSoon = onComingSoon,
                )
            }

            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

            // Portrait Row 2: Layer & Properties Control
            val row2Scroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(CadColors.SurfaceBar.copy(alpha = 0.72f))
                    .horizontalEdgeFade(row2Scroll, edgeColor = CadColors.SurfaceBar, fadeWidthDp = 14f)
                    .horizontalScroll(row2Scroll)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LayerAndPropertiesControls(
                    activeLayer = activeLayer,
                    hasSelection = hasSelection,
                    onOpenLayers = onOpenLayers,
                    onOpenProperties = onOpenProperties,
                    onComingSoon = onComingSoon,
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
    }
}

@Composable
private fun StandardAndAnnotateButtons(
    activeTool: DraftingTool,
    canUndo: Boolean,
    canRedo: Boolean,
    hasSelection: Boolean,
    cleanScreen: Boolean,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onOpenProperties: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleCleanScreen: () -> Unit,
    onComingSoon: (String) -> Unit,
) {
    ToolbarIconBtn(Icons.Default.FolderOpen, "Open DXF / DWG", onClick = onOpen)
    ToolbarIconBtn(Icons.Default.Save, "Save As DXF", tint = CadColors.AccentCyan, onClick = onSaveDxf)
    ToolbarIconBtn(Icons.Default.SaveAs, "Export As DWG", onClick = onSaveDwg)

    ToolbarDivider()

    ToolbarIconBtn(Icons.AutoMirrored.Filled.Undo, "Undo (U)", enabled = canUndo, onClick = onUndo)
    ToolbarIconBtn(Icons.AutoMirrored.Filled.Redo, "Redo (REDO)", enabled = canRedo, onClick = onRedo)

    ToolbarDivider()

    ToolbarIconBtn(Icons.Default.FitScreen, "Zoom Extents (ZE)", onClick = onZoomExtents)

    ToolbarDivider()

    ToolbarLabelBtn(
        icon = Icons.Default.Straighten,
        label = "Lin",
        tooltip = "Linear Dimension (DLI)",
        active = activeTool == DraftingTool.DIM_LINEAR,
        onClick = { onSelectTool(DraftingTool.DIM_LINEAR) },
    )
    ToolbarLabelBtn(
        icon = Icons.Default.Straighten,
        label = "Aln",
        tooltip = "Aligned Dimension (DAL)",
        active = activeTool == DraftingTool.DIM_ALIGNED,
        onClick = { onSelectTool(DraftingTool.DIM_ALIGNED) },
    )

    ToolbarDivider()

    ToolbarIconBtn(
        icon = Icons.Default.Tune,
        tooltip = "Properties",
        active = hasSelection,
        onClick = {
            if (hasSelection) onOpenProperties() else onComingSoon("Select an entity for Properties")
        },
    )
    ToolbarIconBtn(Icons.Default.Settings, "Drafting Settings", onClick = onOpenSettings)
    ToolbarIconBtn(
        icon = if (cleanScreen) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
        tooltip = if (cleanScreen) "Restore Menu Bar" else "Clean Screen",
        active = cleanScreen,
        onClick = onToggleCleanScreen,
    )
}

@Composable
private fun LayerAndPropertiesControls(
    activeLayer: Layer?,
    hasSelection: Boolean,
    onOpenLayers: () -> Unit,
    onOpenProperties: () -> Unit,
    onComingSoon: (String) -> Unit,
) {
    // Active Layer dropdown selector
    HoverableToolButton(
        tooltip = "Layers Manager (LA)",
        placement = TooltipPlacement.BELOW,
        onClick = onOpenLayers,
        modifier = Modifier
            .height(24.dp)
            .background(CadColors.VoidBlack)
            .border(1.dp, CadColors.Hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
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
                    .background(Color((activeLayer?.colorArgb ?: 0xFFE8F0F8u).toInt()))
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
    }

    // Color control (ByLayer)
    PropertyControlChip(
        swatch = Color((activeLayer?.colorArgb ?: 0xFFE8F0F8u).toInt()),
        label = "ByLayer",
        tooltip = "Color (ByLayer)",
        onClick = { if (hasSelection) onOpenProperties() else onOpenLayers() },
    )

    // Lineweight control (ByLayer)
    PropertyControlChip(
        swatch = null,
        label = "LW ${"%.2f".format(activeLayer?.lineweightMm ?: 0.25f)}",
        tooltip = "Lineweight (ByLayer)",
        onClick = { if (hasSelection) onOpenProperties() else onOpenLayers() },
    )

    // Linetype control (ByLayer synced to active layer)
    PropertyControlChip(
        swatch = null,
        label = activeLayer?.linetype?.let { "${it.previewGlyph()} ${it.displayName()}" } ?: "──── Continuous",
        tooltip = "Linetype (ByLayer)",
        dimmed = false,
        onClick = onOpenLayers,
    )
}

@Composable
private fun ToolbarIconBtn(
    icon: ImageVector,
    tooltip: String,
    enabled: Boolean = true,
    active: Boolean = false,
    tint: Color = CadColors.TextPrimary,
    onClick: () -> Unit,
) {
    HoverableToolButton(
        tooltip = tooltip,
        placement = TooltipPlacement.BELOW,
        enabled = enabled,
        active = active,
        onClick = onClick,
        modifier = Modifier.size(29.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tooltip,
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
    tooltip: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    HoverableToolButton(
        tooltip = tooltip,
        placement = TooltipPlacement.BELOW,
        active = active,
        onClick = onClick,
        modifier = Modifier.height(27.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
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
    tooltip: String,
    dimmed: Boolean = false,
    onClick: () -> Unit,
) {
    HoverableToolButton(
        tooltip = tooltip,
        placement = TooltipPlacement.BELOW,
        dimmed = dimmed,
        onClick = onClick,
        modifier = Modifier
            .height(24.dp)
            .background(CadColors.VoidBlack)
            .border(1.dp, CadColors.Hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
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
                color = CadColors.TextPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = CadColors.TextSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
