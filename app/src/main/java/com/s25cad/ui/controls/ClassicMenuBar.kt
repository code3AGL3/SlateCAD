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
                                onOpenLayers = onOpenLayers,
                                onOpenTextStyles = onOpenTextStyles,
                                onOpenDimStyles = onOpenDimStyles,
                                onOpenSettings = onOpenSettings,
                                onOpenWhatsNew = onOpenWhatsNew,
                                onComingSoon = onComingSoon,
                            )
                            items.forEach { action ->
                                DropdownMenuItem(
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
    onOpenLayers: () -> Unit,
    onOpenTextStyles: () -> Unit,
    onOpenDimStyles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onComingSoon: (String) -> Unit,
): List<MenuAction> = when (menuName) {
    "File" -> listOf(
        MenuAction("New Drawing", onClick = onNew),
        MenuAction("Open DXF / DWG...", onClick = onOpen),
        MenuAction("Save As DXF (Safe Fallback)", onClick = onSaveDxf),
        MenuAction("Export As DWG...", onClick = onSaveDwg),
        MenuAction("Page Setup / Plot... (PLOT)", onClick = onOpenPlot),
        MenuAction("Export PDF...", onClick = onExportPdf),
    )
    "Edit" -> listOf(
        MenuAction("Undo", enabled = canUndo, onClick = onUndo),
        MenuAction("Redo", enabled = canRedo, onClick = onRedo),
        MenuAction("Cut / Copy Clipboard", onClick = { onComingSoon("Clipboard") }),
    )
    "View" -> listOf(
        MenuAction("Zoom Extents", onClick = onZoomExtents),
        MenuAction("Grid: ${if (showGrid) "ON" else "OFF"}", onClick = onToggleGrid),
        MenuAction("Named Views", onClick = { onComingSoon("Named Views") }),
    )
    "Insert" -> listOf(
        MenuAction("Block...", onClick = { onOpenBlockDialog(com.s25cad.state.BlockDialogTab.INSERT) }),
        MenuAction("Xref / Image", onClick = { onComingSoon("External Reference") }),
    )
    "Format" -> listOf(
        MenuAction("Layers...", onClick = onOpenLayers),
        MenuAction("Units & Drafting Settings...", onClick = onOpenSettings),
    )
    "Tools" -> listOf(
        MenuAction("Ortho Mode: ${if (orthoEnabled) "ON" else "OFF"}", onClick = onToggleOrtho),
        MenuAction("Object Snap: ${if (osnapEnabled) "ON" else "OFF"}", onClick = onToggleOsnap),
        MenuAction("Drafting Settings...", onClick = onOpenSettings),
        MenuAction("Inquiry / Measure", onClick = { onComingSoon("Inquiry / Measure") }),
    )
    "Draw" -> listOf(
        MenuAction("Line", onClick = { onSelectTool(DraftingTool.LINE) }),
        MenuAction("Construction Line (XL)", onClick = { onSelectTool(DraftingTool.XLINE) }),
        MenuAction("Polyline", onClick = { onSelectTool(DraftingTool.POLYLINE) }),
        MenuAction("Polygon (POL)", onClick = { onSelectTool(DraftingTool.POLYGON) }),
        MenuAction("Rectangle", onClick = { onSelectTool(DraftingTool.RECTANGLE) }),
        MenuAction("Arc (3-Point)", onClick = { onSelectTool(DraftingTool.ARC) }),
        MenuAction("Circle", onClick = { onSelectTool(DraftingTool.CIRCLE) }),
        MenuAction("Revcloud", onClick = { onSelectTool(DraftingTool.REVCLOUD) }),
        MenuAction("Spline (SPL)", onClick = { onSelectTool(DraftingTool.SPLINE) }),
        MenuAction("Ellipse (EL)", onClick = { onSelectTool(DraftingTool.ELLIPSE) }),
        MenuAction("Block → Make... (B)", onClick = { onOpenBlockDialog(com.s25cad.state.BlockDialogTab.MAKE) }),
        MenuAction("Point (PO)", onClick = { onSelectTool(DraftingTool.POINT) }),
        MenuAction("Hatch (H)", onClick = { onSelectTool(DraftingTool.HATCH) }),
        MenuAction("Text", onClick = { onSelectTool(DraftingTool.TEXT) }),
    )
    "Dimension" -> listOf(
        MenuAction("Linear Dimension", onClick = { onSelectTool(DraftingTool.DIM_LINEAR) }),
        MenuAction("Aligned Dimension", onClick = { onSelectTool(DraftingTool.DIM_ALIGNED) }),
        MenuAction("Angular (DAN)", onClick = { onSelectTool(DraftingTool.DIM_ANGULAR) }),
        MenuAction("Leader (LE)", onClick = { onSelectTool(DraftingTool.LEADER) }),
        MenuAction("Dimension Style... (D)", onClick = onOpenDimStyles),
        MenuAction("Radius / Diameter", onClick = { onComingSoon("Radial Dimension") }),
    )
    "Modify" -> listOf(
        MenuAction("Select / Escape", onClick = { onSelectTool(DraftingTool.SELECT) }),
        MenuAction("Match Properties (MA)", onClick = { onSelectTool(DraftingTool.MATCH_PROPERTIES) }),
        MenuAction("Erase (E)", onClick = { onSelectTool(DraftingTool.ERASE) }),
        MenuAction("Copy (CO)", onClick = { onSelectTool(DraftingTool.COPY) }),
        MenuAction("Mirror (MI)", onClick = { onSelectTool(DraftingTool.MIRROR) }),
        MenuAction("Offset (O)", onClick = { onSelectTool(DraftingTool.OFFSET) }),
        MenuAction("Array (AR)", onClick = { onSelectTool(DraftingTool.ARRAY) }),
        MenuAction("Move (M)", onClick = { onSelectTool(DraftingTool.MOVE) }),
        MenuAction("Rotate (RO)", onClick = { onSelectTool(DraftingTool.ROTATE) }),
        MenuAction("Scale (SC)", onClick = { onSelectTool(DraftingTool.SCALE) }),
        MenuAction("Stretch (S)", onClick = { onSelectTool(DraftingTool.STRETCH) }),
        MenuAction("Trim (TR)", onClick = { onSelectTool(DraftingTool.TRIM) }),
        MenuAction("Extend (EX)", onClick = { onSelectTool(DraftingTool.EXTEND) }),
        MenuAction("Break (BR)", onClick = { onSelectTool(DraftingTool.BREAK) }),
        MenuAction("Join (J)", onClick = { onSelectTool(DraftingTool.JOIN) }),
        MenuAction("Chamfer (CHA)", onClick = { onSelectTool(DraftingTool.CHAMFER) }),
        MenuAction("Fillet (F)", onClick = { onSelectTool(DraftingTool.FILLET) }),
        MenuAction("Explode (X)", onClick = { onSelectTool(DraftingTool.EXPLODE) }),
    )
    "Window" -> listOf(
        MenuAction("Tile / Cascade", onClick = { onComingSoon("Multi-Document Windows") }),
    )
    else -> listOf(
        MenuAction("What's New...", onClick = onOpenWhatsNew),
        MenuAction("SlateCAD 2D · Rust + Compose", onClick = { onComingSoon("About / Help") }),
    )
}
