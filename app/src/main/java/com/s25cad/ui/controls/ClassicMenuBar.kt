package com.s25cad.ui.controls

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.R
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors

private val ClassicMenuNames = listOf(
    "File", "Edit", "View", "Insert", "Format",
    "Tools", "Draw", "Dimension", "Modify", "Window", "Help",
)

private data class MenuAction(
    val label: String,
    val enabled: Boolean = true,
    val icon: AutoCadIcon? = null,
    val onClick: () -> Unit,
)

/**
 * AutoCAD 2007 Classic title bar & Menu Bar:
 * - Portrait: dedicated 34.dp title bar (`24.dp` logo + "SlateCAD — [DrawingName]") above `28.dp` menu bar.
 * - Landscape: hides dedicated title bar and docks a compact `18.dp` logo + `[DrawingName]` chip on the right side of the `28.dp` menu bar.
 */
@Composable
fun ClassicTitleAndMenuBar(
    documentName: String,
    dirty: Boolean,
    isLandscape: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    showGrid: Boolean,
    orthoEnabled: Boolean,
    osnapEnabled: Boolean,
    onNew: () -> Unit,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onOpenPlot: () -> Unit = {},
    onExportPdf: () -> Unit = {},
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleOrtho: () -> Unit,
    onToggleOsnap: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onOpenBlockDialog: (com.s25cad.state.BlockDialogTab) -> Unit = {},
    onAttachImage: () -> Unit = {},
    onOpenLayers: () -> Unit,
    onOpenTextStyles: () -> Unit = {},
    onOpenDimStyles: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenWhatsNew: () -> Unit = {},
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
    dismissMenuSignal: Int = 0,
    onMenuOpenChanged: (Boolean) -> Unit = {},
) {
    var expandedMenu by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(dismissMenuSignal) {
        if (dismissMenuSignal > 0 && expandedMenu != null) {
            expandedMenu = null
            onMenuOpenChanged(false)
        }
    }
    androidx.compose.runtime.LaunchedEffect(expandedMenu) {
        onMenuOpenChanged(expandedMenu != null)
    }
    val displayDoc = if (dirty) "$documentName*" else documentName
    val menuScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CadColors.SurfaceBar)
            .statusBarsPadding(),
    ) {
        if (!isLandscape) {
            // Portrait Window Title Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(CadColors.SurfaceChrome)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_logo),
                    contentDescription = "SlateCAD Logo",
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "SlateCAD — [$displayDoc]",
                    color = CadColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
        }

        // Classic AutoCAD 2007 Menu Bar (28.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(CadColors.SurfaceBar)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalEdgeFade(menuScroll, edgeColor = CadColors.SurfaceBar, fadeWidthDp = 14f)
                    .horizontalScroll(menuScroll),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ClassicMenuNames.forEach { menuName ->
                    Box {
                        Text(
                            text = menuName,
                            color = if (expandedMenu == menuName) CadColors.AccentCyan else CadColors.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable { expandedMenu = if (expandedMenu == menuName) null else menuName }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                        DropdownMenu(
                            expanded = expandedMenu == menuName,
                            onDismissRequest = { expandedMenu = null },
                            modifier = Modifier.background(CadColors.SurfaceElevated),
                        ) {
                            val items = buildMenuActions(
                                menuName = menuName,
                                canUndo = canUndo,
                                canRedo = canRedo,
                                showGrid = showGrid,
                                orthoEnabled = orthoEnabled,
                                osnapEnabled = osnapEnabled,
                                onNew = onNew,
                                onOpen = onOpen,
                                onSaveDxf = onSaveDxf,
                                onSaveDwg = onSaveDwg,
                                onOpenPlot = onOpenPlot,
                                onExportPdf = onExportPdf,
                                onUndo = onUndo,
                                onRedo = onRedo,
                                onZoomExtents = onZoomExtents,
                                onToggleGrid = onToggleGrid,
                                onToggleOrtho = onToggleOrtho,
                                onToggleOsnap = onToggleOsnap,
                                onSelectTool = onSelectTool,
                                onOpenBlockDialog = onOpenBlockDialog,
                                onAttachImage = onAttachImage,
                                onOpenLayers = onOpenLayers,
                                onOpenTextStyles = onOpenTextStyles,
                                onOpenDimStyles = onOpenDimStyles,
                                onOpenSettings = onOpenSettings,
                                onOpenWhatsNew = onOpenWhatsNew,
                                onComingSoon = onComingSoon,
                            )
                            items.forEach { action ->
                                DropdownMenuItem(
                                    leadingIcon = action.icon?.let { ic ->
                                        {
                                            AutoCadIconView(
                                                icon = ic,
                                                size = 16.dp,
                                                enabled = action.enabled,
                                            )
                                        }
                                    },
                                    text = {
                                        Text(
                                            action.label,
                                            fontSize = 12.5.sp,
                                            color = if (action.enabled) CadColors.TextPrimary else CadColors.TextSecondary,
                                        )
                                    },
                                    enabled = action.enabled,
                                    onClick = {
                                        expandedMenu = null
                                        action.onClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 180.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CadColors.SurfaceChrome)
                        .border(1.dp, CadColors.Hairline, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "SlateCAD Logo",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "[$displayDoc]",
                        color = CadColors.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
    }
}

private fun buildMenuActions(
    menuName: String,
    canUndo: Boolean,
    canRedo: Boolean,
    showGrid: Boolean,
    orthoEnabled: Boolean,
    osnapEnabled: Boolean,
    onNew: () -> Unit,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onOpenPlot: () -> Unit,
    onExportPdf: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomExtents: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleOrtho: () -> Unit,
    onToggleOsnap: () -> Unit,
    onSelectTool: (DraftingTool) -> Unit,
    onOpenBlockDialog: (com.s25cad.state.BlockDialogTab) -> Unit,
    onAttachImage: () -> Unit,
    onOpenLayers: () -> Unit,
    onOpenTextStyles: () -> Unit,
    onOpenDimStyles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onComingSoon: (String) -> Unit,
): List<MenuAction> = when (menuName) {
    "File" -> listOf(
        MenuAction("New Drawing", icon = AutoCadIcon.NEW_SHEET, onClick = onNew),
        MenuAction("Open DXF / DWG...", icon = AutoCadIcon.OPEN_FOLDER, onClick = onOpen),
        MenuAction("Save As DXF (Safe Fallback)", icon = AutoCadIcon.SAVE_DISK, onClick = onSaveDxf),
        MenuAction("Export As DWG...", icon = AutoCadIcon.SAVE_AS, onClick = onSaveDwg),
        MenuAction("Page Setup / Plot... (PLOT)", icon = AutoCadIcon.PLOT_PRINT, onClick = onOpenPlot),
        MenuAction("Export PDF...", icon = AutoCadIcon.PLOT_PRINT, onClick = onExportPdf),
    )
    "Edit" -> listOf(
        MenuAction("Undo", enabled = canUndo, icon = AutoCadIcon.UNDO, onClick = onUndo),
        MenuAction("Redo", enabled = canRedo, icon = AutoCadIcon.REDO, onClick = onRedo),
        MenuAction("Cut / Copy Clipboard", icon = AutoCadIcon.COPY, onClick = { onComingSoon("Clipboard") }),
    )
    "View" -> listOf(
        MenuAction("Zoom Extents", icon = AutoCadIcon.ZOOM_EXTENTS, onClick = onZoomExtents),
        MenuAction("Grid: ${if (showGrid) "ON" else "OFF"}", onClick = onToggleGrid),
        MenuAction("Named Views", icon = AutoCadIcon.ZOOM_WINDOW, onClick = { onComingSoon("Named Views") }),
    )
    "Insert" -> listOf(
        MenuAction("Block...", icon = AutoCadIcon.INSERT_BLOCK, onClick = { onOpenBlockDialog(com.s25cad.state.BlockDialogTab.INSERT) }),
        MenuAction("Raster Image Reference...", icon = AutoCadIcon.IMAGE_ATTACH, onClick = onAttachImage),
    )
    "Format" -> listOf(
        MenuAction("Layers...", icon = AutoCadIcon.LAYERS, onClick = onOpenLayers),
        MenuAction("Units & Drafting Settings...", icon = AutoCadIcon.SETTINGS, onClick = onOpenSettings),
    )
    "Tools" -> listOf(
        MenuAction("Ortho Mode: ${if (orthoEnabled) "ON" else "OFF"}", onClick = onToggleOrtho),
        MenuAction("Object Snap: ${if (osnapEnabled) "ON" else "OFF"}", onClick = onToggleOsnap),
        MenuAction("Drafting Settings...", icon = AutoCadIcon.SETTINGS, onClick = onOpenSettings),
        MenuAction("Inquiry / Measure", icon = AutoCadIcon.DIM_LINEAR, onClick = { onComingSoon("Inquiry / Measure") }),
    )
    "Draw" -> listOf(
        MenuAction("Line", icon = AutoCadIcon.LINE, onClick = { onSelectTool(DraftingTool.LINE) }),
        MenuAction("Construction Line (XL)", icon = AutoCadIcon.XLINE, onClick = { onSelectTool(DraftingTool.XLINE) }),
        MenuAction("Polyline", icon = AutoCadIcon.POLYLINE, onClick = { onSelectTool(DraftingTool.POLYLINE) }),
        MenuAction("Polygon (POL)", icon = AutoCadIcon.POLYGON, onClick = { onSelectTool(DraftingTool.POLYGON) }),
        MenuAction("Rectangle", icon = AutoCadIcon.RECT, onClick = { onSelectTool(DraftingTool.RECTANGLE) }),
        MenuAction("Arc (3-Point)", icon = AutoCadIcon.ARC, onClick = { onSelectTool(DraftingTool.ARC) }),
        MenuAction("Circle", icon = AutoCadIcon.CIRCLE, onClick = { onSelectTool(DraftingTool.CIRCLE) }),
        MenuAction("Revcloud", icon = AutoCadIcon.REVCLOUD, onClick = { onSelectTool(DraftingTool.REVCLOUD) }),
        MenuAction("Spline (SPL)", icon = AutoCadIcon.SPLINE, onClick = { onSelectTool(DraftingTool.SPLINE) }),
        MenuAction("Ellipse (EL)", icon = AutoCadIcon.ELLIPSE, onClick = { onSelectTool(DraftingTool.ELLIPSE) }),
        MenuAction("Block → Make... (B)", icon = AutoCadIcon.BLOCK, onClick = { onOpenBlockDialog(com.s25cad.state.BlockDialogTab.MAKE) }),
        MenuAction("Point (PO)", icon = AutoCadIcon.POINT, onClick = { onSelectTool(DraftingTool.POINT) }),
        MenuAction("Hatch (H)", icon = AutoCadIcon.HATCH, onClick = { onSelectTool(DraftingTool.HATCH) }),
        MenuAction("Text", icon = AutoCadIcon.TEXT, onClick = { onSelectTool(DraftingTool.TEXT) }),
    )
    "Dimension" -> listOf(
        MenuAction("Linear Dimension", icon = AutoCadIcon.DIM_LINEAR, onClick = { onSelectTool(DraftingTool.DIM_LINEAR) }),
        MenuAction("Aligned Dimension", icon = AutoCadIcon.DIM_ALIGNED, onClick = { onSelectTool(DraftingTool.DIM_ALIGNED) }),
        MenuAction("Angular (DAN)", icon = AutoCadIcon.DIM_ANGULAR, onClick = { onSelectTool(DraftingTool.DIM_ANGULAR) }),
        MenuAction("Leader (LE)", icon = AutoCadIcon.LEADER, onClick = { onSelectTool(DraftingTool.LEADER) }),
        MenuAction("Dimension Style... (D)", icon = AutoCadIcon.DIM_STYLE, onClick = onOpenDimStyles),
        MenuAction("Radius / Diameter", onClick = { onComingSoon("Radial Dimension") }),
    )
    "Modify" -> listOf(
        MenuAction("Select / Escape", icon = AutoCadIcon.SELECT, onClick = { onSelectTool(DraftingTool.SELECT) }),
        MenuAction("Match Properties (MA)", icon = AutoCadIcon.MATCH_PROPERTIES, onClick = { onSelectTool(DraftingTool.MATCH_PROPERTIES) }),
        MenuAction("Erase (E)", icon = AutoCadIcon.ERASE, onClick = { onSelectTool(DraftingTool.ERASE) }),
        MenuAction("Copy (CO)", icon = AutoCadIcon.COPY, onClick = { onSelectTool(DraftingTool.COPY) }),
        MenuAction("Mirror (MI)", icon = AutoCadIcon.MIRROR, onClick = { onSelectTool(DraftingTool.MIRROR) }),
        MenuAction("Offset (O)", icon = AutoCadIcon.OFFSET, onClick = { onSelectTool(DraftingTool.OFFSET) }),
        MenuAction("Array (AR)", icon = AutoCadIcon.ARRAY, onClick = { onSelectTool(DraftingTool.ARRAY) }),
        MenuAction("Move (M)", icon = AutoCadIcon.MOVE, onClick = { onSelectTool(DraftingTool.MOVE) }),
        MenuAction("Rotate (RO)", icon = AutoCadIcon.ROTATE, onClick = { onSelectTool(DraftingTool.ROTATE) }),
        MenuAction("Scale (SC)", icon = AutoCadIcon.SCALE, onClick = { onSelectTool(DraftingTool.SCALE) }),
        MenuAction("Stretch (S)", icon = AutoCadIcon.STRETCH, onClick = { onSelectTool(DraftingTool.STRETCH) }),
        MenuAction("Trim (TR)", icon = AutoCadIcon.TRIM, onClick = { onSelectTool(DraftingTool.TRIM) }),
        MenuAction("Extend (EX)", icon = AutoCadIcon.EXTEND, onClick = { onSelectTool(DraftingTool.EXTEND) }),
        MenuAction("Break (BR)", icon = AutoCadIcon.BREAK, onClick = { onSelectTool(DraftingTool.BREAK) }),
        MenuAction("Join (J)", icon = AutoCadIcon.JOIN, onClick = { onSelectTool(DraftingTool.JOIN) }),
        MenuAction("Chamfer (CHA)", icon = AutoCadIcon.CHAMFER, onClick = { onSelectTool(DraftingTool.CHAMFER) }),
        MenuAction("Fillet (F)", icon = AutoCadIcon.FILLET, onClick = { onSelectTool(DraftingTool.FILLET) }),
        MenuAction("Explode (X)", icon = AutoCadIcon.EXPLODE, onClick = { onSelectTool(DraftingTool.EXPLODE) }),
    )
    "Window" -> listOf(
        MenuAction("Tile / Cascade", onClick = { onComingSoon("Multi-Document Windows") }),
    )
    else -> listOf(
        MenuAction("What's New...", onClick = onOpenWhatsNew),
        MenuAction("SlateCAD 2D · Rust + Compose", onClick = { onComingSoon("About / Help") }),
    )
}
