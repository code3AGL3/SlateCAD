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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.EntityProperties
import com.s25cad.core.Layer
import com.s25cad.core.LineTypeKind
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
    activeColorOverride: UInt?,
    activeLineweightOverride: Float?,
    activeLinetypeOverride: LineTypeKind?,
    selectedProps: EntityProperties?,
    isLandscape: Boolean,
    cleanScreen: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    hasSelection: Boolean,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onOpenPlot: () -> Unit = {},
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onPickLayer: (UInt) -> Unit,
    onPickColor: (UInt?) -> Unit,
    onPickLineweight: (Float?) -> Unit,
    onPickLinetype: (LineTypeKind?) -> Unit,
    onOpenLayers: () -> Unit,
    onOpenProperties: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleCleanScreen: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                    onOpenPlot = onOpenPlot,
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
                    layers = layers,
                    activeLayerId = activeLayerId,
                    activeColorOverride = activeColorOverride,
                    activeLineweightOverride = activeLineweightOverride,
                    activeLinetypeOverride = activeLinetypeOverride,
                    selectedProps = selectedProps,
                    onPickLayer = onPickLayer,
                    onPickColor = onPickColor,
                    onPickLineweight = onPickLineweight,
                    onPickLinetype = onPickLinetype,
                    onOpenLayers = onOpenLayers,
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
                    onOpenPlot = onOpenPlot,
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
                    layers = layers,
                    activeLayerId = activeLayerId,
                    activeColorOverride = activeColorOverride,
                    activeLineweightOverride = activeLineweightOverride,
                    activeLinetypeOverride = activeLinetypeOverride,
                    selectedProps = selectedProps,
                    onPickLayer = onPickLayer,
                    onPickColor = onPickColor,
                    onPickLineweight = onPickLineweight,
                    onPickLinetype = onPickLinetype,
                    onOpenLayers = onOpenLayers,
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
    onOpenPlot: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onOpenProperties: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleCleanScreen: () -> Unit,
    onComingSoon: (String) -> Unit,
) {
    ToolbarCadIconBtn(AutoCadIcon.OPEN_FOLDER, "Open DXF / DWG", onClick = onOpen)
    ToolbarCadIconBtn(AutoCadIcon.SAVE_DISK, "Save As DXF", accent = CadColors.AccentCyan, onClick = onSaveDxf)
    ToolbarCadIconBtn(AutoCadIcon.SAVE_AS, "Export As DWG", onClick = onSaveDwg)
    ToolbarCadIconBtn(AutoCadIcon.PLOT_PRINT, "Page Setup / Plot (PLOT)", onClick = onOpenPlot)

    ToolbarDivider()

    ToolbarCadIconBtn(AutoCadIcon.UNDO, "Undo (U)", enabled = canUndo, onClick = onUndo)
    ToolbarCadIconBtn(AutoCadIcon.REDO, "Redo (REDO)", enabled = canRedo, onClick = onRedo)

    ToolbarDivider()

    ToolbarCadIconBtn(AutoCadIcon.ZOOM_EXTENTS, "Zoom Extents (ZE)", onClick = onZoomExtents)

    ToolbarDivider()

    ToolbarCadLabelBtn(
        icon = AutoCadIcon.DIM_LINEAR,
        label = "Lin",
        tooltip = "Linear Dimension (DLI)",
        active = activeTool == DraftingTool.DIM_LINEAR,
        onClick = { onSelectTool(DraftingTool.DIM_LINEAR) },
    )
    ToolbarCadLabelBtn(
        icon = AutoCadIcon.DIM_ALIGNED,
        label = "Aln",
        tooltip = "Aligned Dimension (DAL)",
        active = activeTool == DraftingTool.DIM_ALIGNED,
        onClick = { onSelectTool(DraftingTool.DIM_ALIGNED) },
    )
    ToolbarCadLabelBtn(
        icon = AutoCadIcon.DIM_ANGULAR,
        label = "Ang",
        tooltip = "Angular Dimension (DAN)",
        active = activeTool == DraftingTool.DIM_ANGULAR,
        onClick = { onSelectTool(DraftingTool.DIM_ANGULAR) },
    )

    ToolbarDivider()

    ToolbarCadIconBtn(
        icon = AutoCadIcon.MATCH_PROPERTIES,
        tooltip = "Match Properties (MA)",
        active = activeTool == DraftingTool.MATCH_PROPERTIES,
        onClick = { onSelectTool(DraftingTool.MATCH_PROPERTIES) },
    )
    ToolbarCadIconBtn(
        icon = AutoCadIcon.PROPERTIES,
        tooltip = "Properties",
        active = hasSelection,
        onClick = {
            if (hasSelection) onOpenProperties() else onComingSoon("Select an entity for Properties")
        },
    )
    ToolbarCadIconBtn(AutoCadIcon.SETTINGS, "Drafting Settings", onClick = onOpenSettings)
    ToolbarCadIconBtn(
        icon = if (cleanScreen) AutoCadIcon.RESTORE_SCREEN else AutoCadIcon.CLEAN_SCREEN,
        tooltip = if (cleanScreen) "Restore Menu Bar" else "Clean Screen",
        active = cleanScreen,
        onClick = onToggleCleanScreen,
    )
}

@Composable
private fun LayerAndPropertiesControls(
    layers: List<Layer>,
    activeLayerId: UInt,
    activeColorOverride: UInt?,
    activeLineweightOverride: Float?,
    activeLinetypeOverride: LineTypeKind?,
    selectedProps: EntityProperties?,
    onPickLayer: (UInt) -> Unit,
    onPickColor: (UInt?) -> Unit,
    onPickLineweight: (Float?) -> Unit,
    onPickLinetype: (LineTypeKind?) -> Unit,
    onOpenLayers: () -> Unit,
) {
    var showLayerMenu by remember { mutableStateOf(false) }
    var showColorMenu by remember { mutableStateOf(false) }
    var showLwMenu by remember { mutableStateOf(false) }
    var showLtMenu by remember { mutableStateOf(false) }

    val targetLayerId = selectedProps?.layerId ?: activeLayerId
    val displayLayer = layers.firstOrNull { it.id == targetLayerId } ?: layers.firstOrNull()
    val effColorOverride = if (selectedProps != null) selectedProps.colorOverride else activeColorOverride
    val effLwOverride = if (selectedProps != null) selectedProps.lineweightOverride else activeLineweightOverride
    val effLtOverride = if (selectedProps != null) selectedProps.linetypeOverride else activeLinetypeOverride

    val displayColorArgb = effColorOverride ?: displayLayer?.colorArgb ?: 0xFFE8F0F8u
    val colorLabel = if (effColorOverride == null) {
        "ByLayer"
    } else {
        AcadLayerSwatches.firstOrNull { it.second == effColorOverride }?.first ?: "Custom"
    }
    val lwLabel = if (effLwOverride == null) {
        "LW ${"%.2f".format(displayLayer?.lineweightMm ?: 0.25f)}"
    } else {
        "LW ${"%.2f".format(effLwOverride)}*"
    }
    val ltEffective = effLtOverride ?: displayLayer?.linetype ?: LineTypeKind.CONTINUOUS
    val ltLabel = if (effLtOverride == null) {
        ltEffective.displayName()
    } else {
        "${ltEffective.displayName()}*"
    }

    // 1. Layer Dropdown
    Box {
        HoverableToolButton(
            tooltip = if (selectedProps != null) "Move Selection to Layer" else "Active Layer",
            placement = TooltipPlacement.BELOW,
            onClick = { showLayerMenu = true },
            modifier = Modifier
                .height(24.dp)
                .background(CadColors.VoidBlack)
                .border(1.dp, CadColors.Hairline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AutoCadIconView(
                    icon = AutoCadIcon.LAYERS,
                    contentDescription = "Layers",
                    size = 15.dp,
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color((displayLayer?.colorArgb ?: 0xFFE8F0F8u).toInt()))
                        .border(0.75.dp, CadColors.Hairline),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = displayLayer?.name ?: "0",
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
        DropdownMenu(
            expanded = showLayerMenu,
            onDismissRequest = { showLayerMenu = false },
            containerColor = CadColors.SurfaceElevated,
        ) {
            layers.forEach { layer ->
                val isCurrent = layer.id == targetLayerId
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(layer.colorArgb.toInt()))
                                    .border(0.75.dp, CadColors.Hairline),
                            )
                            Text(
                                text = layer.name,
                                color = if (isCurrent) CadColors.AccentCyan else CadColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!layer.visible) {
                                Icon(
                                    Icons.Default.VisibilityOff,
                                    contentDescription = "Hidden",
                                    tint = CadColors.TextSecondary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            if (layer.locked) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Locked",
                                    tint = CadColors.AccentAmber,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            if (isCurrent) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Active",
                                    tint = CadColors.AccentCyan,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    },
                    onClick = {
                        showLayerMenu = false
                        onPickLayer(layer.id)
                    },
                )
            }
            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Layer Properties Manager (LA)...",
                        color = CadColors.AccentCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                onClick = {
                    showLayerMenu = false
                    onOpenLayers()
                },
            )
        }
    }

    // 2. Color Dropdown
    Box {
        PropertyControlChip(
            swatch = Color(displayColorArgb.toInt()),
            label = colorLabel,
            tooltip = if (selectedProps != null) "Selection Color" else "Active Color",
            onClick = { showColorMenu = true },
        )
        DropdownMenu(
            expanded = showColorMenu,
            onDismissRequest = { showColorMenu = false },
            containerColor = CadColors.SurfaceElevated,
        ) {
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .background(Color((displayLayer?.colorArgb ?: 0xFFE8F0F8u).toInt()))
                                .border(0.75.dp, CadColors.Hairline),
                        )
                        Text(
                            "ByLayer",
                            color = if (effColorOverride == null) CadColors.AccentCyan else CadColors.TextPrimary,
                            fontSize = 12.sp,
                        )
                        if (effColorOverride == null) {
                            Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                        }
                    }
                },
                onClick = {
                    showColorMenu = false
                    onPickColor(null)
                },
            )
            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
            AcadLayerSwatches.forEach { (name, argb) ->
                val isCurrent = effColorOverride == argb
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .background(Color(argb.toInt()))
                                    .border(0.75.dp, CadColors.Hairline),
                            )
                            Text(
                                name,
                                color = if (isCurrent) CadColors.AccentCyan else CadColors.TextPrimary,
                                fontSize = 12.sp,
                            )
                            if (isCurrent) {
                                Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                            }
                        }
                    },
                    onClick = {
                        showColorMenu = false
                        onPickColor(argb)
                    },
                )
            }
        }
    }

    // 3. Lineweight Dropdown
    Box {
        PropertyControlChip(
            swatch = null,
            label = lwLabel,
            tooltip = if (selectedProps != null) "Selection Lineweight" else "Active Lineweight",
            onClick = { showLwMenu = true },
        )
        DropdownMenu(
            expanded = showLwMenu,
            onDismissRequest = { showLwMenu = false },
            containerColor = CadColors.SurfaceElevated,
        ) {
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "ByLayer (${"%.2f".format(displayLayer?.lineweightMm ?: 0.25f)} mm)",
                            color = if (effLwOverride == null) CadColors.AccentCyan else CadColors.TextPrimary,
                            fontSize = 12.sp,
                        )
                        if (effLwOverride == null) {
                            Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                        }
                    }
                },
                onClick = {
                    showLwMenu = false
                    onPickLineweight(null)
                },
            )
            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
            StandardLineweightsMm.forEach { lw ->
                val isCurrent = effLwOverride != null && kotlin.math.abs(effLwOverride - lw) < 0.005f
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "${"%.2f".format(lw)} mm",
                                color = if (isCurrent) CadColors.AccentCyan else CadColors.TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            if (isCurrent) {
                                Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                            }
                        }
                    },
                    onClick = {
                        showLwMenu = false
                        onPickLineweight(lw)
                    },
                )
            }
        }
    }

    // 4. Linetype Dropdown
    Box {
        PropertyControlChip(
            swatch = null,
            label = "${ltEffective.previewGlyph()} $ltLabel",
            tooltip = if (selectedProps != null) "Selection Linetype" else "Active Linetype",
            dimmed = false,
            onClick = { showLtMenu = true },
        )
        DropdownMenu(
            expanded = showLtMenu,
            onDismissRequest = { showLtMenu = false },
            containerColor = CadColors.SurfaceElevated,
        ) {
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "ByLayer (${(displayLayer?.linetype ?: LineTypeKind.CONTINUOUS).displayName()})",
                            color = if (effLtOverride == null) CadColors.AccentCyan else CadColors.TextPrimary,
                            fontSize = 12.sp,
                        )
                        if (effLtOverride == null) {
                            Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                        }
                    }
                },
                onClick = {
                    showLtMenu = false
                    onPickLinetype(null)
                },
            )
            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
            LineTypeKind.entries.forEach { lt ->
                val isCurrent = effLtOverride == lt
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "${lt.previewGlyph()}  ${lt.displayName()}",
                                color = if (isCurrent) CadColors.AccentCyan else CadColors.TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            if (isCurrent) {
                                Icon(Icons.Default.Check, null, tint = CadColors.AccentCyan, modifier = Modifier.size(14.dp))
                            }
                        }
                    },
                    onClick = {
                        showLtMenu = false
                        onPickLinetype(lt)
                    },
                )
            }
        }
    }
}

@Composable
private fun ToolbarCadIconBtn(
    icon: AutoCadIcon,
    tooltip: String,
    enabled: Boolean = true,
    active: Boolean = false,
    accent: Color = AutoCadIconPalette.Cyan,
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
        AutoCadIconView(
            icon = icon,
            contentDescription = tooltip,
            size = 18.dp,
            active = active,
            enabled = enabled,
            primaryColor = when {
                !enabled -> AutoCadIconPalette.Secondary.copy(alpha = 0.35f)
                active -> CadColors.AccentCyan
                else -> AutoCadIconPalette.Primary
            },
            accentColor = when {
                !enabled -> AutoCadIconPalette.Secondary.copy(alpha = 0.30f)
                active -> CadColors.AccentCyan
                else -> accent
            },
        )
    }
}

@Composable
private fun ToolbarCadLabelBtn(
    icon: AutoCadIcon,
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
            AutoCadIconView(
                icon = icon,
                contentDescription = tooltip,
                size = 15.dp,
                active = active,
                primaryColor = if (active) CadColors.AccentCyan else AutoCadIconPalette.Primary,
                accentColor = if (active) CadColors.AccentCyan else AutoCadIconPalette.Cyan,
            )
            Spacer(Modifier.width(3.dp))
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
