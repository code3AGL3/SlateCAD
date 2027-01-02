package com.s25cad.ui

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.s25cad.core.PageSetup
import com.s25cad.plot.CadPdfExporter
import com.s25cad.state.CadViewModel
import com.s25cad.state.NumericInputMode
import com.s25cad.ui.controls.BlockDialog
import com.s25cad.ui.controls.ClassicCommandAndStatus
import com.s25cad.ui.controls.ClassicDrawRail
import com.s25cad.ui.controls.ClassicModifyRail
import com.s25cad.ui.controls.ClassicTitleAndMenuBar
import com.s25cad.ui.controls.ClassicToolbars
import com.s25cad.ui.controls.HatchDialog
import com.s25cad.ui.controls.LayersSheet
import com.s25cad.ui.controls.NumericInputChipBar
import com.s25cad.ui.controls.NumericInputDialog
import com.s25cad.ui.controls.PlotDialog
import com.s25cad.ui.controls.PropertiesSheet
import com.s25cad.ui.controls.RadialMenuOverlay
import com.s25cad.ui.controls.SettingsDialog
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadViewport
import kotlinx.coroutines.launch

/**
 * Root SlateCAD screen arranged in the **AutoCAD 2007 Classic** workspace layout,
 * with automatic compact landscape adaptation, Clean Screen toggle, and strict 4-sided viewport clipping.
 */
@Composable
fun CadDraftingScreen(
    incomingExternalUri: Uri? = null,
    onConsumeExternalUri: () -> Unit = {},
    isSPenOut: Boolean = false,
    onStylusActivityDetected: () -> Unit = {},
    onClearStylusFallback: () -> Unit = {},
    vm: CadViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenHeightDp < 500
    val canDrawWithFinger = state.fingerDrawEnabled && !isSPenOut

    var prevPenOut by remember { mutableStateOf(isSPenOut) }
    LaunchedEffect(isSPenOut, state.fingerDrawEnabled) {
        if (isSPenOut && !prevPenOut && state.fingerDrawEnabled) {
            vm.notifySPenDetachedWhileFingerDrawOn()
        }
        prevPenOut = isSPenOut
    }

    var cleanScreen by remember { mutableStateOf(false) }
    var isMenuOpen by remember { mutableStateOf(false) }
    var dismissMenuSignal by remember { mutableStateOf(0) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var exitAfterSave by remember { mutableStateOf(false) }
    var openAfterSaveUri by remember { mutableStateOf<Uri?>(null) }
    var lastBackPressMs by remember { mutableStateOf(0L) }
    val activity = context as? Activity

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(incomingExternalUri) {
        val uri = incomingExternalUri ?: return@LaunchedEffect
        vm.handleExternalFileIntent(context, uri)
        onConsumeExternalUri()
    }

    val showComingSoon: (String) -> Unit = { feature ->
        vm.showComingSoon(feature)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = "$feature — Coming soon",
                duration = SnackbarDuration.Short,
            )
        }
    }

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
        val shouldExit = exitAfterSave
        val nextExternalUri = openAfterSaveUri
        exitAfterSave = false
        openAfterSaveUri = null
        if (uri != null) {
            vm.saveDocument(
                context = context,
                uri = uri,
                forceDxf = true,
                onSaved = {
                    when {
                        nextExternalUri != null -> vm.openDocument(context, nextExternalUri)
                        shouldExit -> activity?.finish()
                    }
                },
            )
        }
    }

    // SAF Export As DWG
    val saveDwgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/acad"),
    ) { uri ->
        if (uri != null) vm.saveDocument(context, uri, forceDxf = false)
    }

    // SAF Import custom .ttf / .otf font (for MS Word / custom CAD fonts)
    val fontImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val imported = com.s25cad.ui.viewport.CadFontManager.importFontFromUri(context, uri)
            vm.notifyFontImported(imported)
        }
    }
    val importFontAction = {
        fontImportLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream", "*/*"))
    }

    // Single SAF OpenDocument launcher for Raster Image Attach & Relink
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val info = com.s25cad.image.CadImageManager.importImageFromUri(context, uri)
            if (info != null) {
                vm.onImagePicked(info)
            } else {
                Toast.makeText(context, "Could not read selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(state.imagePickerRequestId) {
        if (state.imagePickerRequestId > 0) {
            imagePickerLauncher.launch(arrayOf("image/*"))
        }
    }

    var pendingPlotSetup by remember { mutableStateOf<PageSetup?>(null) }

    val sharePdf: (Uri) -> Unit = { pdfUri ->
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
        }.onFailure { err ->
            Toast.makeText(context, "Unable to share PDF: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // SAF Export Vector PDF
    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val setup = pendingPlotSetup ?: state.pageSetup
        pendingPlotSetup = null
        if (uri != null) {
            val extents = vm.getDocumentBounds()
            val display = vm.getDisplayBounds()
            val buffer = vm.buildPlotBufferForSetup(setup)
            val result = CadPdfExporter.exportToPdf(context, uri, buffer, setup, extents, display)
            result.onSuccess { summary ->
                vm.setLastExportedPdfUri(uri, null)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val res = snackbarHostState.showSnackbar(
                        message = "Saved PDF ($summary)",
                        actionLabel = "Share PDF",
                        duration = SnackbarDuration.Long,
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        sharePdf(uri)
                    }
                }
            }.onFailure { err ->
                vm.setLastExportedPdfUri(null, "PDF export failed: ${err.message}")
            }
        }
    }

    val openAction = { openLauncher.launch(arrayOf("*/*")) }
    val saveDxfAction = {
        val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "Drawing1" }
        saveDxfLauncher.launch("$base.dxf")
    }
    val saveDwgAction = {
        val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "Drawing1" }
        saveDwgLauncher.launch("$base.dwg")
    }
    val exportPdfAction: (PageSetup) -> Unit = { setup ->
        pendingPlotSetup = setup
        vm.updatePageSetup(setup, persistAsDefault = false)
        val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "Drawing1" }
        exportPdfLauncher.launch("$base.pdf")
    }
    val printAction: (PageSetup) -> Unit = { setup ->
        val act = activity
        if (act != null) {
            vm.updatePageSetup(setup, persistAsDefault = false)
            val extents = vm.getDocumentBounds()
            val display = vm.getDisplayBounds()
            val buffer = vm.buildPlotBufferForSetup(setup)
            val base = state.activeDocumentName.substringBeforeLast('.').ifBlank { "Drawing1" }
            CadPdfExporter.printDrawing(act, base, buffer, setup, extents, display)
        }
    }

    // Intercept Back button & edge Back gesture: dismiss overlays first, then prompt if dirty or double-back to exit.
    BackHandler(enabled = true) {
        when {
            state.showWhatsNewDialog -> vm.dismissWhatsNewDialog()
            isMenuOpen -> dismissMenuSignal++
            state.radialMenuCenter != null -> vm.dismissRadialMenu()
            state.numericDialogMode != null -> vm.dismissNumericDialog()
            state.showTextPromptAt != null -> vm.dismissTextPrompt()
            state.pendingAttachImageInfo != null -> vm.dismissImageAttachDialog()
            state.showLeaderDialog -> vm.dismissLeaderDialog()
            state.isHatchPreviewMode -> vm.returnFromHatchPreview()
            state.showHatchDialog -> vm.cancelHatch()
            state.showBlockDialog -> vm.dismissBlockDialog()
            state.showPlotDialog -> vm.dismissPlotDialog()
            state.showTextStyleDialog -> vm.setTextStyleDialogOpen(false)
            state.showDimStyleDialog -> vm.setDimStyleDialogOpen(false)
            state.pendingExternalUri != null -> vm.clearPendingExternal()
            showUnsavedExitDialog -> showUnsavedExitDialog = false
            state.showSettingsDialog -> vm.setSettingsDialogOpen(false)
            state.showLayersSheet -> vm.setLayersSheetOpen(false)
            state.showPropertiesSheet -> vm.setPropertiesSheetOpen(false)
            state.stats.dirty -> showUnsavedExitDialog = true
            else -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackPressMs <= 2000L) {
                    activity?.finish()
                } else {
                    lastBackPressMs = now
                    Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        com.s25cad.ui.viewport.CadFontManager.init(context)
    }

    // Surface non-placeholder engine status messages through the compact snackbar
    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        if (!msg.endsWith("Coming soon")) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        }
        vm.clearStatusMessage()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.VoidBlack),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Title & Menu Bar (hidden when Clean Screen is toggled ON)
            if (!cleanScreen) {
                ClassicTitleAndMenuBar(
                    documentName = state.activeDocumentName,
                    dirty = state.stats.dirty,
                    isLandscape = isLandscape,
                    canUndo = state.stats.canUndo,
                    canRedo = state.stats.canRedo,
                    showGrid = state.showGrid,
                    orthoEnabled = state.stats.orthoEnabled,
                    osnapEnabled = state.stats.osnapEnabled,
                    onNew = vm::newDocument,
                    onOpen = openAction,
                    onSaveDxf = saveDxfAction,
                    onSaveDwg = saveDwgAction,
                    onOpenPlot = vm::openPlotDialog,
                    onExportPdf = { exportPdfAction(state.pageSetup) },
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onZoomExtents = vm::zoomExtents,
                    onToggleGrid = vm::toggleGrid,
                    onToggleOrtho = vm::toggleOrtho,
                    onToggleOsnap = vm::toggleOsnap,
                    onSelectTool = vm::selectTool,
                    onOpenBlockDialog = vm::openBlockDialog,
                    onAttachImage = vm::requestAttachImage,
                    onOpenLayers = { vm.setLayersSheetOpen(true) },
                    onOpenTextStyles = { vm.setTextStyleDialogOpen(true) },
                    onOpenDimStyles = { vm.setDimStyleDialogOpen(true) },
                    onOpenSettings = { vm.setSettingsDialogOpen(true) },
                    onOpenWhatsNew = vm::openWhatsNewDialog,
                    onComingSoon = showComingSoon,
                    dismissMenuSignal = dismissMenuSignal,
                    onMenuOpenChanged = { isMenuOpen = it },
                )
            }

            // 2. Top Docked Toolbars (merged single 36.dp row in landscape; 2 rows in portrait)
            ClassicToolbars(
                activeTool = state.command.tool,
                layers = state.layers,
                activeLayerId = state.stats.activeLayerId,
                activeColorOverride = state.stats.activeColorOverride,
                activeLineweightOverride = state.stats.activeLineweightOverride,
                activeLinetypeOverride = state.stats.activeLinetypeOverride,
                selectedProps = state.selectedProps,
                isLandscape = isLandscape,
                cleanScreen = cleanScreen,
                canUndo = state.stats.canUndo,
                canRedo = state.stats.canRedo,
                hasSelection = state.selectedProps != null,
                onOpen = openAction,
                onSaveDxf = saveDxfAction,
                onSaveDwg = saveDwgAction,
                onOpenPlot = vm::openPlotDialog,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onZoomExtents = vm::zoomExtents,
                onSelectTool = vm::selectTool,
                onPickLayer = vm::pickLayerFromToolbar,
                onPickColor = vm::pickColorFromToolbar,
                onPickLineweight = vm::pickLineweightFromToolbar,
                onPickLinetype = vm::pickLinetypeFromToolbar,
                onOpenLayers = { vm.setLayersSheetOpen(true) },
                onOpenProperties = { vm.setPropertiesSheetOpen(true) },
                onOpenSettings = { vm.setSettingsDialogOpen(true) },
                onToggleCleanScreen = { cleanScreen = !cleanScreen },
                onComingSoon = showComingSoon,
            )

            // 3. Main Drafting Workspace: Left DRAW Rail | Clipped Center Viewport | Right MODIFY Rail
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                ClassicDrawRail(
                    activeTool = state.command.tool,
                    isLandscape = isLandscape,
                    onSelectTool = vm::selectTool,
                    onComingSoon = showComingSoon,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clipToBounds()
                        .background(CadColors.VoidBlack),
                ) {
                    CadViewport(
                        viewport = state.viewport,
                        renderBuffer = state.renderBuffer,
                        command = state.command,
                        selectedCount = state.stats.selectedCount,
                        blockGhostSegments = state.blockGhostSegments,
                        leaderTextPlacement = state.lastLeaderTextPlacement,
                        activeSnap = state.activeSnap,
                        units = state.stats.units,
                        showGrid = state.showGrid,
                        showLineweights = state.showLineweights,
                        dynInputEnabled = state.dynInputEnabled,
                        polarSnapAngleDeg = state.polarSnapAngleDeg,
                        otrackEnabled = state.otrackEnabled && state.stats.osnapEnabled,
                        acquiredSnapPoints = state.acquiredSnapPoints,
                        activeTrackRays = state.activeTrackRays,
                        otrackIntersection = state.otrackIntersection,
                        otrackIntersectionLabel = state.otrackIntersectionLabel,
                        canDrawWithFinger = canDrawWithFinger,
                        onDwellOtrackPoint = vm::acquireOtrackPoint,
                        onStylusActivityDetected = onStylusActivityDetected,
                        onViewportSized = vm::onViewportSized,
                        onPanBy = vm::panBy,
                        onPanAndZoomAt = vm::panAndZoomAt,
                        onResolveDraftingPoint = vm::resolveDraftingPoint,
                        onHoverCoordsChanged = vm::onHoverCoordsChanged,
                        onStylusCommit = vm::onStylusCommit,
                        onSelectInRect = vm::selectInRect,
                        onRevcloudDragStart = vm::onRevcloudDragStart,
                        onRevcloudDragMove = vm::onRevcloudDragMove,
                        onRevcloudDragEnd = vm::onRevcloudDragEnd,
                        onStylusPrimaryButton = vm::onStylusPrimaryButton,
                        onHoverExit = vm::onHoverExit,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Floating tap-to-type numeric dimension chip & quick mode chips
                    NumericInputChipBar(
                        command = state.command,
                        selectedCount = state.stats.selectedCount,
                        onOpenMode = vm::openNumericDialog,
                        onSetXLineMode = vm::setXLineMode,
                        onSetPolygonSides = vm::setPolygonSides,
                        onTogglePolygonCircumscribed = vm::togglePolygonCircumscribed,
                        onSetHatchPickMode = vm::setHatchPickMode,
                        onUndoHatchPick = {
                            if (state.command.tool == com.s25cad.state.DraftingTool.LEADER) {
                                vm.undoLeaderPoint()
                            } else {
                                vm.undoHatchPick()
                            }
                        },
                        onOpenHatchDialog = vm::openHatchDialog,
                        onApplyHatch = vm::applyHatch,
                        onCancelHatch = vm::cancelHatch,
                        onOpenBlockDialog = { vm.openBlockDialog(state.blockDialogTab) },
                        onFinishBlockSelect = vm::finishBlockSelect,
                        onCancelBlockAction = vm::cancelCommand,
                        onToggleBreakAtSinglePoint = vm::toggleBreakAtSinglePoint,
                        onToggleScaleRefMode = vm::toggleScaleRefMode,
                        onScaleRefPointsMode = vm::enterScaleRefPointsMode,
                        onScaleRefUndoPoint = vm::scaleRefUndoPoint,
                        onScaleRefBack = vm::scaleRefBack,
                        onApplyScale = vm::applyScale,
                        onSetArrayMode = vm::setArrayMode,
                        onToggleArrayPolarRotate = vm::toggleArrayPolarRotate,
                        onApplyArray = vm::applyArray,
                        onApplyJoin = vm::applyJoin,
                        onClearStretch = vm::clearStretchBox,
                        onSetAngularDimMode = vm::setAngularDimMode,
                        onToggleMatchFilter = vm::toggleMatchFilter,
                        onMatchNewSource = vm::matchNewSource,
                        onMatchDone = vm::matchDone,
                        onConfirmCommand = vm::confirmCommand,
                        onCloseCurve = vm::closePolyline,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    )

                    // Snackbar host inside viewport (clear of bottom command bar and side rails)
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    ) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = CadColors.SurfaceElevated,
                            contentColor = CadColors.TextPrimary,
                        )
                    }

                    // S Pen side-button quick radial menu (aligned to viewport-local S Pen coords)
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
                }

                ClassicModifyRail(
                    activeTool = state.command.tool,
                    isLandscape = isLandscape,
                    onSelectTool = vm::selectTool,
                    onComingSoon = showComingSoon,
                )
            }

            // 4. Bottom Command Line Prompt + Status Bar (live coords + toggles)
            ClassicCommandAndStatus(
                command = state.command,
                commandHistory = state.commandPromptHistory,
                hoverWorldCoords = state.hoverWorldCoords,
                isLandscape = isLandscape,
                showGrid = state.showGrid,
                gridSnapEnabled = state.gridSnapEnabled,
                gridSnapSpacing = state.gridSnapSpacing,
                orthoEnabled = state.stats.orthoEnabled,
                polarEnabled = state.polarEnabled,
                polarIncrementDeg = state.polarIncrementDeg,
                osnapEnabled = state.stats.osnapEnabled,
                otrackEnabled = state.otrackEnabled,
                dynInputEnabled = state.dynInputEnabled,
                showLineweights = state.showLineweights,
                fingerDrawEnabled = state.fingerDrawEnabled,
                isSPenOut = isSPenOut,
                onSubmitCommand = vm::submitCommandLineInput,
                onToggleGrid = vm::toggleGrid,
                onToggleGridSnap = vm::toggleGridSnap,
                onSetGridSnapSpacing = vm::setGridSnapSpacing,
                onToggleOrtho = vm::toggleOrtho,
                onTogglePolar = vm::togglePolar,
                onSetPolarIncrementDeg = vm::setPolarIncrementDeg,
                onToggleOsnap = vm::toggleOsnap,
                onToggleOtrack = vm::toggleOtrack,
                onToggleDynInput = vm::toggleDynInput,
                onToggleLineweights = vm::toggleLineweights,
                onToggleFingerDraw = { vm.toggleFingerDraw(isSPenOut, onClearStylusFallback) },
                onComingSoon = showComingSoon,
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
            entityCountOnLayer = vm::countEntitiesOnLayer,
            onSelectActive = vm::setActiveLayer,
            onToggleVisible = { l -> vm.updateLayer(l.copy(visible = !l.visible)) },
            onToggleLocked = { l -> vm.updateLayer(l.copy(locked = !l.locked)) },
            onAddLayer = vm::addLayer,
            onEditLayer = vm::editLayerByName,
            onDeleteLayer = vm::deleteLayerByName,
            onImportFont = importFontAction,
            onDismiss = { vm.setLayersSheetOpen(false) },
        )
    }

    // Properties sheet for selected entity
    val props = state.selectedProps
    if (state.showPropertiesSheet && props != null) {
        PropertiesSheet(
            props = props,
            layers = state.layers,
            textStyles = state.textStyles,
            dimStyles = state.dimStyles,
            onUpdateStyle = vm::updateEntityStyle,
            onUpdateGeometry = vm::updateEntityGeometry,
            onSetTextStyle = vm::setEntityTextStyle,
            onSetTextProps = vm::setEntityTextProps,
            onSetDimStyle = vm::setEntityDimStyle,
            onUpdateDimTextLayout = vm::updateDimensionTextLayout,
            onUpdateHatch = vm::updateHatchProperties,
            onUpdateBlock = vm::updateBlockReference,
            onUpdateLeader = vm::updateLeaderProperties,
            onUpdateRasterImage = vm::updateRasterImageProperties,
            onRelinkImage = vm::requestRelinkImage,
            onImportFont = importFontAction,
            onExplode = vm::explodeEntityById,
            onErase = vm::eraseSelectedEntity,
            onDismiss = { vm.setPropertiesSheetOpen(false) },
        )
    }

    // Text Style Manager dialog (STYLE / ST)
    if (state.showTextStyleDialog) {
        com.s25cad.ui.controls.TextStyleDialog(
            styles = state.textStyles,
            activeStyleName = state.activeTextStyle,
            onUpsertStyle = vm::upsertTextStyle,
            onSetActiveStyle = vm::setActiveTextStyle,
            onDeleteStyle = vm::deleteTextStyle,
            onDismiss = { vm.setTextStyleDialogOpen(false) },
        )
    }

    // Dimension Style Manager dialog (DIMSTYLE / D)
    if (state.showDimStyleDialog) {
        com.s25cad.ui.controls.DimStyleDialog(
            dimStyles = state.dimStyles,
            activeDimStyleName = state.activeDimStyle,
            textStyles = state.textStyles,
            onUpsertDimStyle = vm::upsertDimStyle,
            onSetActiveDimStyle = vm::setActiveDimStyle,
            onDeleteDimStyle = vm::deleteDimStyle,
            onImportFont = importFontAction,
            onDismiss = { vm.setDimStyleDialogOpen(false) },
        )
    }

    // AutoCAD-style Hatch dialog
    if (state.showHatchDialog) {
        HatchDialog(
            selectedPattern = state.command.hatchPattern,
            scale = state.command.hatchScale,
            angleDeg = state.command.hatchAngleDeg,
            pickedCount = state.command.pickedHatchBoundaries.size,
            onSelectPattern = vm::setHatchPattern,
            onSetScale = vm::setHatchScale,
            onSetAngle = vm::setHatchAngle,
            onAddPickPoints = vm::startHatchPickPoints,
            onAddSelectObjects = vm::startHatchSelectObjects,
            onClearSelection = vm::clearHatchSelection,
            onPreview = vm::enterHatchPreviewMode,
            onConfirm = vm::applyHatch,
            onCancel = vm::cancelHatch,
        )
    }

    // Tabbed Make / Insert Block dialog
    if (state.showBlockDialog) {
        BlockDialog(
            activeTab = state.blockDialogTab,
            blocks = state.blocks,
            blockName = state.pendingBlockName,
            basePoint = state.pendingBlockBasePoint,
            selectedEntityCount = state.stats.selectedCount.toInt(),
            createMode = state.pendingBlockCreateMode,
            insertBlockName = state.pendingInsertBlockName,
            insertScaleX = state.pendingInsertScaleX,
            insertScaleY = state.pendingInsertScaleY,
            insertRotationDeg = state.pendingInsertRotationDeg,
            onSelectTab = vm::setBlockDialogTab,
            onSetBlockName = vm::setPendingBlockName,
            onPickBasePoint = vm::startBlockPickBasePoint,
            onSelectObjects = vm::startBlockSelectObjects,
            onSetCreateMode = vm::setPendingBlockCreateMode,
            onCreateBlock = vm::createBlockFromDialog,
            onSelectInsertBlock = vm::selectInsertBlockName,
            onDeleteBlockDefinition = vm::deleteBlockDefinition,
            onSetInsertParams = vm::setInsertBlockParams,
            onStartInsertPlacement = vm::startBlockInsertPlacement,
            onDismiss = vm::dismissBlockDialog,
        )
    }

    // Settings dialog
    if (state.showSettingsDialog) {
        SettingsDialog(
            units = state.stats.units,
            osnapMask = state.stats.osnapMask,
            exportVersion = state.exportVersion,
            radialPrimaryAction = state.radialPrimaryAction,
            fingerDrawEnabled = state.fingerDrawEnabled,
            isSPenOut = isSPenOut,
            gridSnapEnabled = state.gridSnapEnabled,
            gridSnapSpacing = state.gridSnapSpacing,
            polarEnabled = state.polarEnabled,
            polarIncrementDeg = state.polarIncrementDeg,
            otrackEnabled = state.otrackEnabled,
            dynInputEnabled = state.dynInputEnabled,
            showLineweights = state.showLineweights,
            onSetUnits = vm::setUnits,
            onToggleOsnapBit = vm::toggleOsnapFlag,
            onSetExportVersion = vm::setExportVersion,
            onSetRadialPrimaryAction = vm::setRadialPrimaryAction,
            onToggleFingerDraw = { vm.toggleFingerDraw(isSPenOut, onClearStylusFallback) },
            onToggleGridSnap = vm::toggleGridSnap,
            onSetGridSnapSpacing = vm::setGridSnapSpacing,
            onTogglePolar = vm::togglePolar,
            onSetPolarIncrementDeg = vm::setPolarIncrementDeg,
            onToggleOtrack = vm::toggleOtrack,
            onToggleDynInput = vm::toggleDynInput,
            onToggleLineweights = vm::toggleLineweights,
            onImportFont = importFontAction,
            onDismiss = { vm.setSettingsDialogOpen(false) },
        )
    }

    // Launch flash "What's New & Fixed" dialog
    if (state.showWhatsNewDialog) {
        com.s25cad.ui.controls.WhatsNewDialog(
            onDismiss = vm::dismissWhatsNewDialog,
        )
    }

    // AutoCAD-style Leader / MultiLeader annotation dialog
    if (state.showLeaderDialog) {
        val activeLayer = state.layers.firstOrNull { it.id == state.stats.activeLayerId }
        val activeDim = state.dimStyles.firstOrNull { it.name == state.activeDimStyle }
        val rawStyleH = activeDim?.let { it.textHeight * it.overallScale }?.takeIf { it.isFinite() && it > 0.0 }
        val docH = state.stats.dimTextHeight.takeIf { it.isFinite() && it > 0.0 }
        val defH = when {
            rawStyleH != null && docH != null && (rawStyleH > docH * 3.0 || rawStyleH < docH / 3.0) -> docH
            rawStyleH != null -> rawStyleH
            docH != null -> docH
            else -> 2.5
        }.coerceAtLeast(0.01)
        val rawStyleArrow = activeDim?.let { it.arrowSize * it.overallScale }?.takeIf { it.isFinite() && it > 0.0 }
        val docArrow = state.stats.dimArrowSize.takeIf { it.isFinite() && it > 0.0 }
        val defArrowSz = when {
            rawStyleArrow != null && (rawStyleArrow > defH * 3.0 || rawStyleArrow < defH * 0.05) ->
                docArrow?.takeIf { it <= defH * 3.0 && it >= defH * 0.05 } ?: (defH * 0.5)
            rawStyleArrow != null -> rawStyleArrow
            docArrow != null -> docArrow
            else -> defH * 0.5
        }.coerceAtLeast(0.01)
        val lPts = state.pendingLeaderPoints
        val approachFromLeft = if (lPts.size >= 2) lPts.last().x >= lPts[lPts.size - 2].x else true
        com.s25cad.ui.controls.LeaderDialog(
            activeLayer = activeLayer,
            initialHeight = defH,
            initialArrowType = activeDim?.arrowType ?: com.s25cad.core.DimArrowType.CLOSED_FILLED,
            initialArrowSize = defArrowSz,
            initialLandingLength = defH * 1.5,
            initialTextPlacement = state.lastLeaderTextPlacement,
            approachFromLeft = approachFromLeft,
            fontRevision = state.fontRevision,
            onImportFont = importFontAction,
            onConfirm = vm::submitLeader,
            onDismiss = vm::dismissLeaderDialog,
        )
    }

    // AutoCAD-style Raster Image Attach dialog (IMAGEATTACH / IMAGE / ATTACH)
    val attachInfo = state.pendingAttachImageInfo
    if (attachInfo != null) {
        com.s25cad.ui.controls.ImageAttachDialog(
            imageInfo = attachInfo,
            defaultWorldWidth = vm.defaultAttachImageWidth(),
            layers = state.layers,
            activeLayerId = state.stats.activeLayerId,
            onAttach = vm::confirmImageAttach,
            onDismiss = vm::dismissImageAttachDialog,
        )
    }

    // Page Setup & Plot dialog (Vector PDF export + Android system printing)
    if (state.showPlotDialog) {
        val extents = remember(state.renderBuffer, state.stats.entityCount) {
            vm.getDocumentBounds()
        }
        val display = remember(state.viewport) {
            vm.getDisplayBounds()
        }
        PlotDialog(
            initialSetup = state.pageSetup,
            extentsBounds = extents,
            displayBounds = display,
            previewBufferProvider = { setup -> vm.buildPlotBufferForSetup(setup) },
            onSetupChanged = { setup -> vm.updatePageSetup(setup, persistAsDefault = false) },
            onPickWindow = { setup -> vm.startPlotWindowPick(setup) },
            onSaveSetup = { setup -> vm.updatePageSetup(setup, persistAsDefault = true) },
            onExportPdf = exportPdfAction,
            onPrint = printAction,
            onDismiss = vm::dismissPlotDialog,
        )
    }

    // Numeric input dialog
    val numMode = state.numericDialogMode
    if (numMode != null) {
        val initVal = when (numMode) {
            NumericInputMode.LENGTH -> state.command.lockedLength?.toString() ?: ""
            NumericInputMode.RADIUS -> state.command.lockedLength?.toString() ?: ""
            NumericInputMode.ANGLE -> if (state.command.tool == com.s25cad.state.DraftingTool.XLINE) {
                state.command.xlineAngleDeg.toString()
            } else {
                state.command.lockedAngleDeg?.toString() ?: ""
            }
            NumericInputMode.OFFSET_DIST -> state.command.offsetDistance.toString()
            NumericInputMode.FILLET_RADIUS -> state.command.filletRadius.toString()
            NumericInputMode.CHAMFER_DIST1 -> state.command.chamferDist1.toString()
            NumericInputMode.CHAMFER_DIST2 -> state.command.chamferDist2.toString()
            NumericInputMode.SCALE_FACTOR -> state.command.scaleFactor.toString()
            NumericInputMode.SCALE_REF_LEN -> if (state.command.scaleRefStage == com.s25cad.state.ScaleRefStage.REF_P1) {
                state.command.scaleRefLength?.let { "%.3f".format(it) } ?: ""
            } else {
                ""
            }
            NumericInputMode.HATCH_SCALE -> state.command.hatchScale.toString()
            NumericInputMode.HATCH_ANGLE -> state.command.hatchAngleDeg.toString()
            NumericInputMode.ARRAY_ROWS -> state.command.arrayRows.toString()
            NumericInputMode.ARRAY_COLS -> state.command.arrayCols.toString()
            NumericInputMode.ARRAY_ROW_SPACING -> state.command.arrayRowSpacing.toString()
            NumericInputMode.ARRAY_COL_SPACING -> state.command.arrayColSpacing.toString()
            NumericInputMode.ARRAY_ITEMS -> state.command.arrayPolarItems.toString()
            NumericInputMode.ARRAY_FILL_ANGLE -> state.command.arrayPolarFillDeg.toString()
            NumericInputMode.POLYGON_SIDES -> state.command.polygonSides.toString()
            NumericInputMode.MINOR_RADIUS -> ""
            NumericInputMode.REVCLOUD_ARC_LEN -> state.command.revcloudArcLength?.toString() ?: ""
        }
        val labelOverride = if (numMode == NumericInputMode.SCALE_REF_LEN) {
            if (state.command.scaleRefStage == com.s25cad.state.ScaleRefStage.REF_P1) {
                "Reference Length"
            } else {
                "New Length"
            }
        } else {
            null
        }
        val confirmLabel = if (numMode == NumericInputMode.SCALE_REF_LEN &&
            state.command.scaleRefStage != com.s25cad.state.ScaleRefStage.REF_P1
        ) {
            "Apply"
        } else {
            "Lock"
        }
        NumericInputDialog(
            mode = numMode,
            initialValue = initVal,
            onConfirm = { v -> vm.applyNumericInput(numMode, v) },
            onDismiss = vm::dismissNumericDialog,
            labelOverride = labelOverride,
            confirmLabel = confirmLabel,
        )
    }

    // Text / MText entity placement dialog
    if (state.showTextPromptAt != null) {
        val activeLayer = state.layers.firstOrNull { it.id == state.stats.activeLayerId }
        com.s25cad.ui.controls.InsertTextDialog(
            activeLayer = activeLayer,
            lastUsedHeight = state.lastUsedTextHeight,
            onConfirm = { content, height, fontName, isBold, isItalic, widthFactor, obliqueDeg ->
                vm.submitTextEntity(content, height, fontName, isBold, isItalic, widthFactor, obliqueDeg)
            },
            onImportFont = importFontAction,
            onDismiss = vm::dismissTextPrompt,
        )
    }

    // Unsaved changes confirmation dialog on Back press/gesture
    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitDialog = false },
            containerColor = CadColors.SurfaceElevated,
            title = { Text("Unsaved Changes", color = CadColors.TextPrimary) },
            text = {
                Text(
                    "Save changes to ${state.activeDocumentName} before exiting?",
                    color = CadColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsavedExitDialog = false
                        exitAfterSave = true
                        saveDxfAction()
                    },
                ) {
                    Text("Save", color = CadColors.AccentCyan)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            showUnsavedExitDialog = false
                            activity?.finish()
                        },
                    ) {
                        Text("Discard & Exit", color = CadColors.Danger)
                    }
                    TextButton(onClick = { showUnsavedExitDialog = false }) {
                        Text("Cancel", color = CadColors.TextSecondary)
                    }
                }
            },
        )
    }

    // Unsaved changes confirmation dialog when opening a DWG/DXF from another app
    if (state.pendingExternalUri != null) {
        AlertDialog(
            onDismissRequest = { vm.clearPendingExternal() },
            containerColor = CadColors.SurfaceElevated,
            title = { Text("Unsaved Changes", color = CadColors.TextPrimary) },
            text = {
                Text(
                    "Save changes to ${state.activeDocumentName} before opening the incoming file?",
                    color = CadColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pending = vm.clearPendingExternal()
                        if (pending != null) {
                            openAfterSaveUri = pending
                            saveDxfAction()
                        }
                    },
                ) {
                    Text("Save & Open", color = CadColors.AccentCyan)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = { vm.discardAndOpenPendingExternal(context) },
                    ) {
                        Text("Discard & Open", color = CadColors.Danger)
                    }
                    TextButton(onClick = { vm.clearPendingExternal() }) {
                        Text("Cancel", color = CadColors.TextSecondary)
                    }
                }
            },
        )
    }
}
