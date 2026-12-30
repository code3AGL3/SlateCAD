package com.s25cad.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.s25cad.state.CadViewModel
import com.s25cad.state.NumericInputMode
import com.s25cad.ui.controls.BottomToolDock
import com.s25cad.ui.controls.LayersSheet
import com.s25cad.ui.controls.NumericInputChipBar
import com.s25cad.ui.controls.NumericInputDialog
import com.s25cad.ui.controls.PropertiesSheet
import com.s25cad.ui.controls.RadialMenuOverlay
import com.s25cad.ui.controls.SettingsDialog
import com.s25cad.ui.controls.TopActionBar
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadViewport
import kotlinx.coroutines.delay

@Composable
fun CadDraftingScreen(vm: CadViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current

    // SAF Open Document launcher (.dxf / .dwg)
    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.openDocument(context, uri)
    }

    // SAF Save As DXF (always safe fallback so original DWG is never corrupted)
    val saveDxfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/dxf"),
    ) { uri ->
        if (uri != null) vm.saveDocument(context, uri, forceDxf = true)
    }

    // SAF Export As DWG
    val saveDwgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/acad"),
    ) { uri ->
        if (uri != null) vm.saveDocument(context, uri, forceDxf = false)
    }

    // Auto-clear brief toast status messages
    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            delay(2800)
            vm.clearStatusMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.VoidBlack),
    ) {
        // Full-bleed 120Hz CAD drafting canvas
        CadViewport(
            viewport = state.viewport,
            renderBuffer = state.renderBuffer,
            command = state.command,
            activeSnap = state.activeSnap,
            units = state.stats.units,
            onViewportSized = vm::onViewportSized,
            onPanBy = vm::panBy,
            onZoomAt = vm::zoomAt,
            onResolveDraftingPoint = vm::resolveDraftingPoint,
            onStylusCommit = vm::onStylusCommit,
            onStylusPrimaryButton = vm::onStylusPrimaryButton,
            onHoverExit = vm::onHoverExit,
            modifier = Modifier.fillMaxSize(),
        )

        // Minimal top bar
        TopActionBar(
            documentName = state.activeDocumentName,
            dirty = state.stats.dirty,
            canUndo = state.stats.canUndo,
            canRedo = state.stats.canRedo,
            units = state.stats.units,
            onNew = vm::newDocument,
            onOpen = { openLauncher.launch(arrayOf("*/*")) },
            onSaveDxf = {
                val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "drawing" }
                saveDxfLauncher.launch("$base.dxf")
            },
            onSaveDwg = {
                val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "drawing" }
                saveDwgLauncher.launch("$base.dwg")
            },
            onUndo = vm::undo,
            onRedo = vm::redo,
            onOpenLayers = { vm.setLayersSheetOpen(true) },
            onOpenSettings = { vm.setSettingsDialogOpen(true) },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Command prompt & numeric input chip bar above bottom dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 112.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NumericInputChipBar(
                command = state.command,
                onOpenMode = vm::openNumericDialog,
                modifier = Modifier.padding(bottom = 6.dp),
            )

            Surface(
                color = CadColors.SurfaceDark.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = state.statusMessage ?: state.command.statusPrompt,
                    color = if (state.statusMessage != null) CadColors.AccentAmber else CadColors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }

        // Compact mobile-first bottom tool dock
        BottomToolDock(
            activeTool = state.command.tool,
            orthoEnabled = state.stats.orthoEnabled,
            osnapEnabled = state.stats.osnapEnabled,
            onSelectTool = vm::selectTool,
            onToggleOrtho = vm::toggleOrtho,
            onToggleOsnap = vm::toggleOsnap,
            onConfirm = vm::confirmCommand,
            onCancel = vm::cancelCommand,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // S Pen side-button quick radial menu
        val radialCenter = state.radialMenuCenter
        if (radialCenter != null) {
            RadialMenuOverlay(
                centerPx = radialCenter,
                orthoEnabled = state.stats.orthoEnabled,
                osnapEnabled = state.stats.osnapEnabled,
                onSelect = vm::executeRadialAction,
                onDismiss = vm::dismissRadialMenu,
            )
        }

        // Busy indicator for large DWG/DXF I/O
        if (state.isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CadColors.VoidBlack.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = CadColors.AccentCyan)
            }
        }
    }

    // Layers manager sheet
    if (state.showLayersSheet) {
        LayersSheet(
            layers = state.layers,
            activeLayerId = state.stats.activeLayerId,
            onSelectActive = vm::setActiveLayer,
            onToggleVisible = { l -> vm.updateLayer(l.copy(visible = !l.visible)) },
            onToggleLocked = { l -> vm.updateLayer(l.copy(locked = !l.locked)) },
            onAddLayer = vm::addLayer,
            onDeleteLayer = vm::removeLayer,
            onDismiss = { vm.setLayersSheetOpen(false) },
        )
    }

    // Properties sheet for selected entity
    val props = state.selectedProps
    if (state.showPropertiesSheet && props != null) {
        PropertiesSheet(
            props = props,
            layers = state.layers,
            onUpdateStyle = vm::updateEntityStyle,
            onUpdateGeometry = vm::updateEntityGeometry,
            onErase = vm::eraseSelectedEntity,
            onDismiss = { vm.setPropertiesSheetOpen(false) },
        )
    }

    // Settings dialog
    if (state.showSettingsDialog) {
        SettingsDialog(
            units = state.stats.units,
            osnapMask = state.stats.osnapMask,
            exportVersion = state.exportVersion,
            radialPrimaryAction = state.radialPrimaryAction,
            onSetUnits = vm::setUnits,
            onToggleOsnapBit = vm::toggleOsnapFlag,
            onSetExportVersion = vm::setExportVersion,
            onSetRadialPrimaryAction = vm::setRadialPrimaryAction,
            onDismiss = { vm.setSettingsDialogOpen(false) },
        )
    }

    // Numeric input dialog
    val numMode = state.numericDialogMode
    if (numMode != null) {
        val initVal = when (numMode) {
            NumericInputMode.LENGTH -> state.command.lockedLength?.toString() ?: ""
            NumericInputMode.RADIUS -> state.command.lockedLength?.toString() ?: ""
            NumericInputMode.ANGLE -> state.command.lockedAngleDeg?.toString() ?: ""
            NumericInputMode.OFFSET_DIST -> state.command.offsetDistance.toString()
            NumericInputMode.FILLET_RADIUS -> state.command.filletRadius.toString()
        }
        NumericInputDialog(
            mode = numMode,
            initialValue = initVal,
            onConfirm = { v -> vm.applyNumericInput(numMode, v) },
            onDismiss = vm::dismissNumericDialog,
        )
    }

    // Text entity placement dialog
    if (state.showTextPromptAt != null) {
        var textContent by remember { mutableStateOf("") }
        var textHeight by remember { mutableStateOf("10") }
        AlertDialog(
            onDismissRequest = vm::dismissTextPrompt,
            containerColor = CadColors.SurfaceElevated,
            title = { Text("Insert Text", color = CadColors.TextPrimary) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = textContent,
                        onValueChange = { textContent = it },
                        label = { Text("Label") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = textHeight,
                        onValueChange = { textHeight = it },
                        label = { Text("Height") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = textContent.isNotBlank(),
                    onClick = { vm.submitTextEntity(textContent, textHeight.toDoubleOrNull() ?: 10.0) },
                ) {
                    Text("Place", color = CadColors.AccentCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissTextPrompt) {
                    Text("Cancel", color = CadColors.TextSecondary)
                }
            },
        )
    }
}
