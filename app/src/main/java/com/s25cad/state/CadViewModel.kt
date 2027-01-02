package com.s25cad.state

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.s25cad.BuildConfig
import com.s25cad.core.BlockCreateMode
import com.s25cad.core.BlockSummary
import com.s25cad.core.Bounds2D
import com.s25cad.core.CadDimStyle
import com.s25cad.core.CadEngine
import com.s25cad.core.CadException
import com.s25cad.core.CadFileVersion
import com.s25cad.core.CadTextStyle
import com.s25cad.core.DimArrowType
import com.s25cad.core.DimTextVertical
import com.s25cad.core.DocumentStats
import com.s25cad.core.DrawingUnit
import com.s25cad.core.EntityProperties
import com.s25cad.core.HatchBoundary
import com.s25cad.core.HatchPattern
import com.s25cad.core.Layer
import com.s25cad.core.LeaderTextPlacement
import com.s25cad.core.LineTypeKind
import com.s25cad.core.MatchPropFlags
import com.s25cad.core.PageSetup
import com.s25cad.core.PaperSize
import com.s25cad.core.PlotArea
import com.s25cad.core.PlotOrientation
import com.s25cad.core.PlotStyle
import com.s25cad.core.Point2D
import com.s25cad.core.RenderBuffer
import com.s25cad.core.SnapKind
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
import com.s25cad.plot.CadPlotMath
import com.s25cad.ui.viewport.DraftingOverlays
import com.s25cad.ui.viewport.ViewportTransform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

data class CadUiState(
    val viewport: ViewportTransform = ViewportTransform(),
    val renderBuffer: RenderBuffer? = null,
    val stats: DocumentStats = DocumentStats(
        entityCount = 0u,
        layerCount = 1u,
        activeLayerId = 0u,
        selectedCount = 0u,
        canUndo = false,
        canRedo = false,
        orthoEnabled = false,
        osnapEnabled = true,
        osnapMask = 0x1FFu,
        units = UnitSystem.MILLIMETERS,
        dirty = false,
        activeColorOverride = null,
        activeLineweightOverride = null,
        activeLinetypeOverride = null,
        dimTextHeight = 2.5,
        dimArrowSize = 1.25,
        dimExtOffset = 0.625,
    ),
    val layers: List<Layer> = emptyList(),
    val blocks: List<BlockSummary> = emptyList(),
    val textStyles: List<CadTextStyle> = emptyList(),
    val activeTextStyle: String = "Standard",
    val dimStyles: List<CadDimStyle> = emptyList(),
    val activeDimStyle: String = "Standard",
    val command: ActiveCommandState = ActiveCommandState(),
    val activeSnap: SnapResult? = null,
    val selectedProps: EntityProperties? = null,
    val activeDocumentName: String = "Drawing1.dwg",
    val activeDocumentIsDwg: Boolean = false,
    val pendingExternalUri: Uri? = null,
    val showLayersSheet: Boolean = false,
    val showPropertiesSheet: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showTextStyleDialog: Boolean = false,
    val showDimStyleDialog: Boolean = false,
    val showPlotDialog: Boolean = false,
    val showWhatsNewDialog: Boolean = false,
    val showLeaderDialog: Boolean = false,
    val pendingLeaderPoints: List<Point2D> = emptyList(),
    val lastLeaderTextPlacement: LeaderTextPlacement = LeaderTextPlacement.AT_END,
    val fontRevision: Int = 0,
    val pageSetup: PageSetup = PageSetup(
        paperSize = PaperSize.A4,
        orientation = PlotOrientation.LANDSCAPE,
        plotArea = PlotArea.EXTENTS,
        windowMin = Point2D(0.0, 0.0),
        windowMax = Point2D(0.0, 0.0),
        fitToPaper = true,
        drawingUnit = DrawingUnit.MILLIMETERS,
        scaleNumeratorMm = 1.0,
        scaleDenominatorUnits = 100.0,
        centerPlot = true,
        marginMm = 10.0,
        plotStyle = PlotStyle.MONOCHROME,
        plotLineweights = true,
        plotSheetBorder = false,
    ),
    val lastExportedPdfUri: Uri? = null,
    val showHatchDialog: Boolean = false,
    val isHatchPreviewMode: Boolean = false,
    val showBlockDialog: Boolean = false,
    val blockDialogTab: BlockDialogTab = BlockDialogTab.MAKE,
    val pendingBlockName: String = "Block1",
    val pendingBlockBasePoint: Point2D = Point2D(0.0, 0.0),
    val pendingBlockCreateMode: BlockCreateMode = BlockCreateMode.CONVERT_TO_BLOCK,
    val pendingInsertBlockName: String? = null,
    val pendingInsertScaleX: Double = 1.0,
    val pendingInsertScaleY: Double = 1.0,
    val pendingInsertRotationDeg: Double = 0.0,
    val blockGhostSegments: List<Float> = emptyList(),
    val showTextPromptAt: Point2D? = null,
    val lastUsedTextHeight: Double = 10.0,
    val numericDialogMode: NumericInputMode? = null,
    val radialMenuCenter: Pair<Float, Float>? = null,
    val radialPrimaryAction: RadialAction? = null, // null => open quick radial menu
    val statusMessage: String? = null,
    val isBusy: Boolean = false,
    val exportVersion: CadFileVersion = CadFileVersion.R2018,
    val showGrid: Boolean = true,
    val gridSnapEnabled: Boolean = false,
    val gridSnapSpacing: Double = 1.0,
    val polarEnabled: Boolean = false,
    val polarIncrementDeg: Double = 45.0,
    val otrackEnabled: Boolean = false,
    val dynInputEnabled: Boolean = true,
    val showLineweights: Boolean = false,
    val polarSnapAngleDeg: Double? = null,
    val acquiredSnapPoints: List<AcquiredOtrackPoint> = emptyList(),
    val activeTrackRays: List<ActiveTrackRay> = emptyList(),
    val otrackIntersection: Point2D? = null,
    val otrackIntersectionLabel: String? = null,
    val fingerDrawEnabled: Boolean = false,
    val hoverWorldCoords: Point2D? = null,
    val commandPromptHistory: String = "Command:",
    val pendingAttachImageInfo: com.s25cad.image.ImportedImageInfo? = null,
    val pendingImageAttachRequest: com.s25cad.ui.controls.ImageAttachRequest? = null,
    val relinkTargetImageId: ULong? = null,
    val imagePickerRequestId: Int = 0,
)

class CadViewModel(application: Application) : AndroidViewModel(application) {

    private val engine: CadEngine = CadEngine()
    private val prefs = application.getSharedPreferences("slatecad_prefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        CadUiState(
            showWhatsNewDialog = BuildConfig.VERSION_CODE > prefs.getInt("last_seen_version_code", 0),
            fingerDrawEnabled = prefs.getBoolean("finger_draw_enabled", false),
            gridSnapEnabled = prefs.getBoolean("grid_snap_enabled", false),
            gridSnapSpacing = prefs.getFloat("grid_snap_spacing", 1.0f).toDouble().coerceAtLeast(0.01),
            polarEnabled = prefs.getBoolean("polar_enabled", false),
            polarIncrementDeg = prefs.getFloat("polar_increment_deg", 45.0f).toDouble().coerceIn(5.0, 90.0),
            otrackEnabled = prefs.getBoolean("otrack_enabled", false),
            dynInputEnabled = prefs.getBoolean("dyn_input_enabled", true),
            showLineweights = prefs.getBoolean("show_lineweights", false),
            lastLeaderTextPlacement = prefs.getString("last_leader_text_placement", null)
                ?.let { runCatching { LeaderTextPlacement.valueOf(it) }.getOrNull() }
                ?: LeaderTextPlacement.AT_END,
            pageSetup = loadDefaultPageSetup(),
        ),
    )
    val uiState: StateFlow<CadUiState> = _uiState.asStateFlow()

    private var viewportMeasured = false
    private var pendingZoomExtents = false
    private var matchSourcePick: Pair<Point2D, Double>? = null

    init {
        engine.setPageSetup(_uiState.value.pageSetup)
        refreshAll()
    }

    fun onViewportSized(widthPx: Float, heightPx: Float) {
        if (widthPx <= 0f || heightPx <= 0f) return
        val current = _uiState.value.viewport
        val firstMeasure = !viewportMeasured
        viewportMeasured = true
        if (!firstMeasure && current.widthPx == widthPx && current.heightPx == heightPx) return
        _uiState.update { it.copy(viewport = current.copy(widthPx = widthPx, heightPx = heightPx)) }
        if (pendingZoomExtents) {
            pendingZoomExtents = false
            zoomExtents()
        } else {
            refreshRenderBuffer()
        }
    }

    fun panBy(dxPx: Float, dyPx: Float) {
        _uiState.update { it.copy(viewport = it.viewport.panByScreenDelta(dxPx, dyPx)) }
        refreshRenderBuffer()
    }

    fun zoomAt(focusX: Float, focusY: Float, zoomFactor: Double) {
        _uiState.update { it.copy(viewport = it.viewport.zoomAt(focusX, focusY, zoomFactor)) }
        refreshRenderBuffer()
    }

    /** Atomically pan by `(dxPx, dyPx)` and zoom by `zoomFactor` around viewport-local `(focusX, focusY)`. */
    fun panAndZoomAt(dxPx: Float, dyPx: Float, focusX: Float, focusY: Float, zoomFactor: Double) {
        _uiState.update { state ->
            var vp = state.viewport
            if (dxPx != 0f || dyPx != 0f) {
                vp = vp.panByScreenDelta(dxPx, dyPx)
            }
            if (zoomFactor.isFinite() && zoomFactor > 0.0 && zoomFactor != 1.0) {
                vp = vp.zoomAt(focusX, focusY, zoomFactor)
            }
            state.copy(viewport = vp)
        }
        refreshRenderBuffer()
    }

    fun zoomExtents() {
        if (!viewportMeasured || _uiState.value.viewport.widthPx <= 0f || _uiState.value.viewport.heightPx <= 0f) {
            pendingZoomExtents = true
            return
        }
        val bounds = engine.getDocumentBounds()
        if (bounds == null ||
            !bounds.minX.isFinite() || !bounds.minY.isFinite() ||
            !bounds.maxX.isFinite() || !bounds.maxY.isFinite()
        ) {
            _uiState.update {
                it.copy(
                    viewport = it.viewport.copy(centerX = 0.0, centerY = 0.0, scale = 4.0),
                    statusMessage = "Canvas reset to origin",
                )
            }
            refreshRenderBuffer()
            return
        }
        // ~8% padding on all four sides => content spans 84% of width/height.
        _uiState.update { it.copy(viewport = it.viewport.fitBounds(bounds, marginFactor = 1.0 / 0.84)) }
        refreshRenderBuffer()
    }

    fun selectTool(tool: DraftingTool) {
        if (tool == DraftingTool.HATCH) {
            _uiState.update {
                it.copy(
                    command = ActiveCommandState(tool = DraftingTool.HATCH, statusPrompt = DraftingTool.HATCH.shortHint),
                    activeSnap = null,
                    radialMenuCenter = null,
                    showPropertiesSheet = false,
                    showHatchDialog = true,
                    isHatchPreviewMode = false,
                    blockGhostSegments = emptyList(),
                    statusMessage = null,
                )
            }
            return
        }
        if (tool == DraftingTool.BLOCK_INSERT) {
            val defaultTab = if (_uiState.value.blocks.isNotEmpty()) BlockDialogTab.INSERT else BlockDialogTab.MAKE
            openBlockDialog(defaultTab)
            return
        }
        if (tool == DraftingTool.MATCH_PROPERTIES) {
            val s = _uiState.value
            val preSel = if (s.stats.selectedCount == 1u) s.selectedProps else null
            val layerName = preSel?.let { p -> s.layers.firstOrNull { it.id == p.layerId }?.name ?: "0" }
            if (preSel == null) {
                engine.clearSelection()
            }
            refreshAll()
            _uiState.update {
                it.copy(
                    command = ActiveCommandState(
                        tool = DraftingTool.MATCH_PROPERTIES,
                        matchSourceId = preSel?.id,
                        matchSourceSummary = preSel?.let { p -> "${p.kindName} ($layerName)" },
                        statusPrompt = if (preSel != null) {
                            "Select destination object(s) (tap or Blue/Green box)"
                        } else {
                            "Select source object"
                        },
                    ),
                    activeSnap = null,
                    radialMenuCenter = null,
                    showPropertiesSheet = false,
                    showHatchDialog = false,
                    isHatchPreviewMode = false,
                    showBlockDialog = false,
                    blockGhostSegments = emptyList(),
                    statusMessage = null,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                command = ActiveCommandState(tool = tool, statusPrompt = tool.shortHint),
                activeSnap = null,
                radialMenuCenter = null,
                showHatchDialog = false,
                isHatchPreviewMode = false,
                showBlockDialog = false,
                blockGhostSegments = emptyList(),
                statusMessage = null,
            )
        }
        if (tool != DraftingTool.SELECT) {
            _uiState.update { it.copy(showPropertiesSheet = false) }
        }
    }

    fun setXLineMode(mode: XLineMode) {
        val hint = when (mode) {
            XLineMode.TWO_POINT -> "Tap origin point"
            XLineMode.HORIZONTAL -> "Tap point for horizontal XLine"
            XLineMode.VERTICAL -> "Tap point for vertical XLine"
            XLineMode.ANGLE -> "Tap point (angle locked)"
        }
        _uiState.update {
            it.copy(
                command = it.command.copy(
                    tool = DraftingTool.XLINE,
                    xlineMode = mode,
                    points = emptyList(),
                    statusPrompt = hint,
                ),
                commandPromptHistory = "XLINE mode: ${mode.shortLabel}",
            )
        }
    }

    fun setPolygonSides(sides: Int) {
        val clamped = sides.coerceIn(3, 64)
        _uiState.update {
            it.copy(
                command = it.command.copy(polygonSides = clamped),
                commandPromptHistory = "POLYGON sides: $clamped",
            )
        }
    }

    fun togglePolygonCircumscribed() {
        _uiState.update {
            val next = !it.command.polygonCircumscribed
            it.copy(
                command = it.command.copy(polygonCircumscribed = next),
                commandPromptHistory = if (next) "POLYGON: Circumscribed" else "POLYGON: Inscribed",
            )
        }
    }

    fun setAngularDimMode(mode: AngularDimMode) {
        val hint = if (mode == AngularDimMode.SELECT_ENTITIES) {
            DraftingTool.DIM_ANGULAR.shortHint
        } else {
            "Tap angle vertex"
        }
        _uiState.update {
            it.copy(
                command = ActiveCommandState(
                    tool = DraftingTool.DIM_ANGULAR,
                    angularDimMode = mode,
                    statusPrompt = hint,
                ),
                commandPromptHistory = "DIMANGULAR mode: ${mode.shortLabel}",
            )
        }
    }

    /** Ring-buffer acquisition of up to 4 OSNAP tracking points (with segment tangent angles); re-hovering removes it. */
    fun acquireOtrackPoint(pt: Point2D, anglesRad: List<Double> = emptyList()) {
        val state = _uiState.value
        if (!state.otrackEnabled || !state.stats.osnapEnabled) return
        val tol = (8.0 * state.viewport.worldPerPx).coerceAtLeast(1e-4)
        val existingIdx = state.acquiredSnapPoints.indexOfFirst { hypot(it.point.x - pt.x, it.point.y - pt.y) <= tol }
        val next = if (existingIdx >= 0) {
            state.acquiredSnapPoints.toMutableList().apply { removeAt(existingIdx) }
        } else {
            (state.acquiredSnapPoints + AcquiredOtrackPoint(pt, anglesRad)).takeLast(4)
        }
        _uiState.update { it.copy(acquiredSnapPoints = next) }
    }

    fun cancelCommand() {
        val wasPlotWindow = _uiState.value.command.tool == DraftingTool.PLOT_WINDOW
        engine.clearSelection()
        _uiState.update {
            it.copy(
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
                activeSnap = null,
                polarSnapAngleDeg = null,
                acquiredSnapPoints = emptyList(),
                activeTrackRays = emptyList(),
                otrackIntersection = null,
                otrackIntersectionLabel = null,
                selectedProps = null,
                showPropertiesSheet = false,
                showHatchDialog = false,
                isHatchPreviewMode = false,
                showBlockDialog = false,
                showPlotDialog = wasPlotWindow,
                blockGhostSegments = emptyList(),
                radialMenuCenter = null,
                showTextPromptAt = null,
                numericDialogMode = null,
            )
        }
        refreshAll()
    }

    fun confirmCommand() {
        val state = _uiState.value
        val cmd = state.command
        when (cmd.tool) {
            DraftingTool.DIM_ANGULAR -> {
                if (cmd.angularDimMode == AngularDimMode.SELECT_ENTITIES && cmd.angularEntity1Id == null) {
                    setAngularDimMode(AngularDimMode.THREE_POINT)
                } else {
                    cancelCommand()
                }
            }
            DraftingTool.HATCH -> {
                if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                    applyHatch()
                } else {
                    cancelCommand()
                }
            }
            DraftingTool.BLOCK_SELECT -> finishBlockSelect()
            DraftingTool.LEADER -> {
                if (cmd.points.size >= 2) {
                    openLeaderDialog()
                } else {
                    cancelCommand()
                }
            }
            DraftingTool.POLYLINE -> {
                if (cmd.points.size >= 2) {
                    runEngineOp("Polyline created") {
                        engine.addPolyline(cmd.points, closed = false)
                    }
                }
                _uiState.update {
                    it.copy(
                        command = ActiveCommandState(tool = DraftingTool.POLYLINE, statusPrompt = DraftingTool.POLYLINE.shortHint),
                        acquiredSnapPoints = emptyList(),
                        activeTrackRays = emptyList(),
                        otrackIntersection = null,
                    )
                }
            }
            DraftingTool.SPLINE -> {
                if (cmd.points.size >= 2) {
                    runEngineOp("Spline created") {
                        engine.addSpline(cmd.points, closed = false)
                    }
                }
                _uiState.update {
                    it.copy(
                        command = ActiveCommandState(tool = DraftingTool.SPLINE, statusPrompt = DraftingTool.SPLINE.shortHint),
                        acquiredSnapPoints = emptyList(),
                        activeTrackRays = emptyList(),
                        otrackIntersection = null,
                    )
                }
            }
            DraftingTool.REVCLOUD -> {
                if (cmd.points.size >= 2) {
                    val arcLen = cmd.revcloudArcLength ?: (state.viewport.worldPerPx * 28.0).coerceAtLeast(1.0)
                    val cloudPts = DraftingOverlays.buildRevcloudPolyline(cmd.points, arcLen, closed = cmd.points.size >= 3)
                    runEngineOp("Revcloud created") {
                        engine.addPolyline(cloudPts, closed = cmd.points.size >= 3)
                    }
                }
                _uiState.update {
                    it.copy(
                        command = ActiveCommandState(tool = DraftingTool.REVCLOUD, revcloudArcLength = cmd.revcloudArcLength, statusPrompt = DraftingTool.REVCLOUD.shortHint),
                        acquiredSnapPoints = emptyList(),
                        activeTrackRays = emptyList(),
                        otrackIntersection = null,
                    )
                }
            }
            else -> cancelCommand()
        }
    }

    fun closePolyline() {
        val cmd = _uiState.value.command
        when (cmd.tool) {
            DraftingTool.POLYLINE -> if (cmd.points.size >= 3) {
                runEngineOp("Closed polyline created") {
                    engine.addPolyline(cmd.points, closed = true)
                }
                _uiState.update {
                    it.copy(command = ActiveCommandState(tool = DraftingTool.POLYLINE, statusPrompt = DraftingTool.POLYLINE.shortHint))
                }
            }
            DraftingTool.SPLINE -> if (cmd.points.size >= 3) {
                runEngineOp("Closed spline created") {
                    engine.addSpline(cmd.points, closed = true)
                }
                _uiState.update {
                    it.copy(command = ActiveCommandState(tool = DraftingTool.SPLINE, statusPrompt = DraftingTool.SPLINE.shortHint))
                }
            }
            else -> Unit
        }
    }

    /** Compute effective drafting point applying OSNAP, OTRACK, POLAR, Ortho, Grid Snap, and numeric polar lock. */
    fun resolveDraftingPoint(rawWorld: Point2D): Pair<Point2D, SnapResult?> {
        val state = _uiState.value
        val tolWorld = 24.0 * state.viewport.worldPerPx
        val rawSnap = engine.querySnap(rawWorld, tolWorld, state.command.basePoint)
        var snap: SnapResult? = rawSnap
        val isExactSnap = rawSnap != null && rawSnap.kind != SnapKind.NEAREST
        var pt = rawSnap?.point ?: rawWorld
        val base = state.command.basePoint
        var polarAngle: Double? = null
        var trackRays: List<ActiveTrackRay> = emptyList()
        var trackIntersection: Point2D? = null
        var trackIntersectionLabel: String? = null

        if (!isExactSnap) {
            // 1. OTRACK alignment rays (Ortho/Polar + exact off-angle Extension, Perpendicular & Parallel)
            //    and ray-ray intersection snapping (~12.dp screen aperture)
            if (state.otrackEnabled && state.stats.osnapEnabled && state.acquiredSnapPoints.isNotEmpty()) {
                val trackTol = (12.0 * getApplication<Application>().resources.displayMetrics.density) * state.viewport.worldPerPx
                val globalAngles = if (state.polarEnabled) {
                    val inc = state.polarIncrementDeg.coerceIn(5.0, 90.0)
                    generateSequence(0.0) { it + inc }.takeWhile { it < 180.0 }.map { it to "Polar" }.toList()
                } else {
                    listOf(0.0 to "Ortho", 90.0 to "Ortho")
                }

                data class CandidateRay(
                    val originId: Int,
                    val origin: Point2D,
                    val angleDeg: Double,
                    val kind: String,
                    val label: String,
                    val proj: Point2D,
                    val dist: Double,
                )

                fun normDeg180(deg: Double): Double {
                    var d = deg % 180.0
                    if (d < 0.0) d += 180.0
                    if (d >= 180.0 - 1e-6) d = 0.0
                    return d
                }

                val hits = mutableListOf<CandidateRay>()
                fun testRay(originId: Int, origin: Point2D, angleDegRaw: Double, kind: String, label: String) {
                    val angleDeg = normDeg180(angleDegRaw)
                    val rad = angleDeg * PI / 180.0
                    val ux = cos(rad)
                    val uy = sin(rad)
                    val dx = rawWorld.x - origin.x
                    val dy = rawWorld.y - origin.y
                    val t = dx * ux + dy * uy
                    val px = origin.x + t * ux
                    val py = origin.y + t * uy
                    val d = hypot(rawWorld.x - px, rawWorld.y - py)
                    if (d <= trackTol) {
                        hits.add(CandidateRay(originId, origin, angleDeg, kind, label, Point2D(px, py), d))
                    }
                }

                for ((idx, ap) in state.acquiredSnapPoints.withIndex()) {
                    // Global ortho / polar rays
                    for ((deg, kind) in globalAngles) {
                        val lbl = if (kind == "Polar") "Polar: ${"%.0f".format(deg)}°" else ""
                        testRay(idx, ap.point, deg, kind, lbl)
                    }
                    // Off-angle Extension and Perpendicular rays along attached segments
                    for (rad in ap.anglesRad) {
                        val extDeg = normDeg180(rad * 180.0 / PI)
                        val perpDeg = normDeg180(extDeg + 90.0)
                        testRay(idx, ap.point, extDeg, "Ext", "Ext: ${"%.1f".format(extDeg)}°")
                        testRay(idx, ap.point, perpDeg, "Perp", "Perp: ${"%.1f".format(perpDeg)}°")
                    }
                }

                // Parallel tracking when drafting the second point of a Line or Polyline
                if (base != null && state.command.tool in setOf(DraftingTool.LINE, DraftingTool.POLYLINE)) {
                    val parOriginId = 10_000
                    val seenPar = mutableListOf<Double>()
                    for (ap in state.acquiredSnapPoints) {
                        for (rad in ap.anglesRad) {
                            val deg = normDeg180(rad * 180.0 / PI)
                            if (seenPar.any { abs(it - deg) < 0.05 || abs(abs(it - deg) - 180.0) < 0.05 }) continue
                            seenPar.add(deg)
                            testRay(parOriginId, base, deg, "Par", "Par: ${"%.1f".format(deg)}°")
                        }
                    }
                }

                // Prefer intersection of any two non-parallel rays from DISTINCT origins
                var bestInter: Triple<Point2D, List<ActiveTrackRay>, String>? = null
                var bestInterDist = Double.MAX_VALUE
                for (i in 0 until hits.size) {
                    for (j in i + 1 until hits.size) {
                        val h1 = hits[i]
                        val h2 = hits[j]
                        if (h1.originId == h2.originId) continue
                        val r1x = cos(h1.angleDeg * PI / 180.0)
                        val r1y = sin(h1.angleDeg * PI / 180.0)
                        val r2x = cos(h2.angleDeg * PI / 180.0)
                        val r2y = sin(h2.angleDeg * PI / 180.0)
                        val denom = r1x * r2y - r1y * r2x
                        if (abs(denom) < 1e-4) continue
                        val qx = h2.origin.x - h1.origin.x
                        val qy = h2.origin.y - h1.origin.y
                        val t = (qx * r2y - qy * r2x) / denom
                        val ip = Point2D(h1.origin.x + t * r1x, h1.origin.y + t * r1y)
                        val dIp = hypot(rawWorld.x - ip.x, rawWorld.y - ip.y)
                        if (dIp <= trackTol * 1.4 && dIp < bestInterDist) {
                            bestInterDist = dIp
                            val badge = "${h1.kind} × ${h2.kind}"
                            bestInter = Triple(
                                ip,
                                listOf(
                                    ActiveTrackRay(h1.origin, ip, h1.label),
                                    ActiveTrackRay(h2.origin, ip, h2.label),
                                ),
                                badge,
                            )
                        }
                    }
                }

                // Also test EVERY active tracking ray (Ortho/Polar/Ext/Perp/Par) analytically against CAD objects
                // so OTRACK / Ext x Object intersections beat NEAREST and never disappear when crossing entities.
                val rustRayHit = if (hits.isNotEmpty()) {
                    val rustRays = hits.map { h ->
                        com.s25cad.core.TrackRay(
                            origin = h.origin,
                            angleRad = h.angleDeg * PI / 180.0,
                            kind = h.kind,
                            label = h.label,
                        )
                    }
                    engine.queryTrackRayIntersection(rawWorld, trackTol * 1.45, rustRays)
                } else {
                    null
                }
                val objInterDist = rustRayHit?.let { hypot(rawWorld.x - it.point.x, rawWorld.y - it.point.y) }
                    ?: Double.MAX_VALUE

                if (rustRayHit != null && (bestInter == null || objInterDist <= bestInterDist)) {
                    val srcRay = hits[rustRayHit.rayIndex.toInt()]
                    pt = rustRayHit.point
                    snap = null // Ext x Int / Track x Int must override NEAREST
                    trackIntersection = rustRayHit.point
                    trackRays = listOf(ActiveTrackRay(srcRay.origin, rustRayHit.point, srcRay.label))
                    trackIntersectionLabel = rustRayHit.label
                } else if (bestInter != null) {
                    pt = bestInter.first
                    snap = null // OTRACK x OTRACK must override NEAREST
                    trackIntersection = bestInter.first
                    trackRays = bestInter.second
                    trackIntersectionLabel = bestInter.third
                } else {
                    val closest = hits.minByOrNull { it.dist }
                    if (closest != null) {
                        // Single-axis OTRACK / Ext ray projection outranks NEAREST.
                        pt = closest.proj
                        snap = null
                        trackRays = listOf(ActiveTrackRay(closest.origin, closest.proj, closest.label))
                    } else if (rawSnap != null) {
                        // Fallback to NEAREST only when no OTRACK ray or intersection matched.
                        pt = rawSnap.point
                    }
                }
            }

            // 2. Ortho / Polar Tracking / numeric polar lock relative to base point
            if (snap == null && base != null && trackIntersection == null) {
                if (state.stats.orthoEnabled && trackRays.isEmpty()) {
                    pt = engine.applyOrthoPoint(base, pt)
                } else if (state.polarEnabled && trackRays.isEmpty()) {
                    val dx = pt.x - base.x
                    val dy = pt.y - base.y
                    val dist = hypot(dx, dy)
                    if (dist > 1e-6) {
                        val inc = state.polarIncrementDeg.coerceIn(5.0, 90.0)
                        val rawDeg = ((atan2(dy, dx) * 180.0 / PI) % 360.0 + 360.0) % 360.0
                        val snappedDeg = (rawDeg / inc).roundToInt() * inc
                        var diff = abs(rawDeg - snappedDeg)
                        if (diff > 180.0) diff = 360.0 - diff
                        if (diff <= 5.0) {
                            val rad = snappedDeg * PI / 180.0
                            pt = Point2D(base.x + dist * cos(rad), base.y + dist * sin(rad))
                            polarAngle = snappedDeg
                        }
                    }
                }
                if (state.command.lockedLength != null || state.command.lockedAngleDeg != null) {
                    pt = DraftingOverlays.applyPolarLock(
                        base = base,
                        cursor = pt,
                        length = state.command.lockedLength,
                        angleDeg = state.command.lockedAngleDeg,
                    )
                }
            }

            // 3. Grid Snap quantization (only when no OSNAP hit and not locked onto OTRACK intersection)
            if (snap == null && state.gridSnapEnabled && trackIntersection == null && trackRays.isEmpty() && polarAngle == null) {
                val step = state.gridSnapSpacing.coerceAtLeast(0.01)
                pt = Point2D(
                    x = (pt.x / step).roundToInt() * step,
                    y = (pt.y / step).roundToInt() * step,
                )
            }
        }

        // Live Angular Dimension preview (2-line quadrant preview, single-arc preview, or 3-point preview)
        val cmd = state.command
        val angularPreview = if (cmd.tool == DraftingTool.DIM_ANGULAR) {
            if (cmd.angularDimMode == AngularDimMode.SELECT_ENTITIES && cmd.angularEntity1Id != null) {
                engine.resolveAngularDimFromEntities(cmd.angularEntity1Id, cmd.angularEntity2Id ?: 0u, pt)
            } else if (cmd.angularDimMode == AngularDimMode.THREE_POINT && cmd.points.size >= 3) {
                engine.previewAngularDimension(cmd.points[0], cmd.points[1], cmd.points[2], pt, twoLine = false)
            } else {
                null
            }
        } else {
            null
        }

        val ghost = if (cmd.tool == DraftingTool.BLOCK_INSERT && !state.pendingInsertBlockName.isNullOrBlank()) {
            engine.previewBlockInsert(
                blockName = state.pendingInsertBlockName,
                insertPoint = pt,
                scaleX = state.pendingInsertScaleX,
                scaleY = state.pendingInsertScaleY,
                rotationRad = state.pendingInsertRotationDeg * PI / 180.0,
            )
        } else {
            emptyList()
        }

        if (state.activeSnap != snap ||
            state.polarSnapAngleDeg != polarAngle ||
            state.activeTrackRays != trackRays ||
            state.otrackIntersection != trackIntersection ||
            state.otrackIntersectionLabel != trackIntersectionLabel ||
            ghost != state.blockGhostSegments ||
            angularPreview != cmd.angularPreview
        ) {
            _uiState.update {
                it.copy(
                    activeSnap = snap,
                    polarSnapAngleDeg = polarAngle,
                    activeTrackRays = trackRays,
                    otrackIntersection = trackIntersection,
                    otrackIntersectionLabel = trackIntersectionLabel,
                    blockGhostSegments = ghost,
                    command = if (angularPreview != it.command.angularPreview) {
                        it.command.copy(angularPreview = angularPreview)
                    } else {
                        it.command
                    },
                )
            }
        }
        return pt to snap
    }

    fun onHoverExit() {
        val s = _uiState.value
        if (s.activeSnap != null ||
            s.polarSnapAngleDeg != null ||
            s.activeTrackRays.isNotEmpty() ||
            s.otrackIntersection != null ||
            s.otrackIntersectionLabel != null ||
            s.blockGhostSegments.isNotEmpty()
        ) {
            _uiState.update {
                it.copy(
                    activeSnap = null,
                    polarSnapAngleDeg = null,
                    activeTrackRays = emptyList(),
                    otrackIntersection = null,
                    otrackIntersectionLabel = null,
                    blockGhostSegments = emptyList(),
                )
            }
        }
    }

    /** Handle a stylus tap/placement in world coordinates. */
    fun onStylusCommit(rawWorld: Point2D) {
        val (pt, _) = resolveDraftingPoint(rawWorld)
        val state = _uiState.value
        val cmd = state.command
        val tolWorld = 22.0 * state.viewport.worldPerPx

        when (cmd.tool) {
            DraftingTool.SELECT -> {
                val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                if (hit == null) {
                    engine.clearSelection()
                    _uiState.update {
                        it.copy(
                            selectedProps = null,
                            showPropertiesSheet = false,
                        )
                    }
                    refreshAll()
                } else {
                    refreshAll()
                    val count = _uiState.value.stats.selectedCount
                    _uiState.update {
                        it.copy(
                            statusMessage = if (count > 0u) "Selected $count entit${if (count == 1u) "y" else "ies"}" else "Deselected",
                            commandPromptHistory = "$count selected",
                        )
                    }
                }
            }

            DraftingTool.BLOCK_PICK_BASE -> {
                _uiState.update {
                    it.copy(
                        pendingBlockBasePoint = pt,
                        showBlockDialog = true,
                        blockDialogTab = BlockDialogTab.MAKE,
                        command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
                    )
                }
            }

            DraftingTool.BLOCK_SELECT -> {
                val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                if (hit != null) {
                    refreshAll()
                    val count = _uiState.value.stats.selectedCount
                    _uiState.update {
                        it.copy(command = cmd.copy(statusPrompt = "$count selected · Tap Done"))
                    }
                }
            }

            DraftingTool.BLOCK_INSERT -> {
                val bname = state.pendingInsertBlockName
                if (!bname.isNullOrBlank()) {
                    runEngineOp("Inserted block '$bname'") {
                        engine.insertBlock(
                            blockName = bname,
                            insertPoint = pt,
                            scaleX = state.pendingInsertScaleX,
                            scaleY = state.pendingInsertScaleY,
                            rotationRad = state.pendingInsertRotationDeg * PI / 180.0,
                        )
                    }
                }
            }

            DraftingTool.LINE -> {
                if (cmd.points.isEmpty()) {
                    _uiState.update {
                        it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap end point (or lock length/angle)"))
                    }
                } else {
                    val start = cmd.points.last()
                    runEngineOp {
                        engine.addLine(start, pt)
                    }
                    // Chain continuous line drafting like AutoCAD
                    _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                points = listOf(pt),
                                lockedLength = null,
                                lockedAngleDeg = null,
                                statusPrompt = "Next point · Cancel to finish",
                            ),
                        )
                    }
                }
            }

            DraftingTool.XLINE -> {
                when (cmd.xlineMode) {
                    XLineMode.HORIZONTAL -> {
                        runEngineOp("Horizontal XLine placed") {
                            engine.addXline(pt, Point2D(1.0, 0.0))
                        }
                    }
                    XLineMode.VERTICAL -> {
                        runEngineOp("Vertical XLine placed") {
                            engine.addXline(pt, Point2D(0.0, 1.0))
                        }
                    }
                    XLineMode.ANGLE -> {
                        val rad = cmd.xlineAngleDeg * PI / 180.0
                        runEngineOp("XLine ∠${"%.1f".format(cmd.xlineAngleDeg)}° placed") {
                            engine.addXline(pt, Point2D(cos(rad), sin(rad)))
                        }
                    }
                    XLineMode.TWO_POINT -> {
                        if (cmd.points.isEmpty()) {
                            _uiState.update {
                                it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap through-point (Esc to exit)"))
                            }
                        } else {
                            val origin = cmd.points.first()
                            val dir = Point2D(pt.x - origin.x, pt.y - origin.y)
                            runEngineOp("XLine placed") {
                                engine.addXline(origin, dir)
                            }
                            // Multi-place mode from Point 1 like AutoCAD until Esc/Enter.
                        }
                    }
                }
            }

            DraftingTool.POLYGON -> {
                if (cmd.points.isEmpty()) {
                    _uiState.update {
                        it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap radius point or type Radius"))
                    }
                } else {
                    val center = cmd.points.first()
                    val verts = DraftingOverlays.regularPolygonVertices(
                        center = center,
                        cursor = pt,
                        sides = cmd.polygonSides,
                        circumscribed = cmd.polygonCircumscribed,
                        overrideRadius = cmd.lockedLength,
                    )
                    if (verts.size >= 3) {
                        runEngineOp("${cmd.polygonSides}-sided polygon created") {
                            engine.addPolyline(verts, closed = true)
                        }
                    }
                    _uiState.update {
                        it.copy(
                            command = ActiveCommandState(
                                tool = DraftingTool.POLYGON,
                                polygonSides = cmd.polygonSides,
                                polygonCircumscribed = cmd.polygonCircumscribed,
                                statusPrompt = DraftingTool.POLYGON.shortHint,
                            ),
                        )
                    }
                }
            }

            DraftingTool.POINT -> {
                runEngineOp("Point placed") {
                    engine.addPoint(pt)
                }
            }

            DraftingTool.ELLIPSE -> {
                when (cmd.points.size) {
                    0 -> _uiState.update {
                        it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap major axis endpoint"))
                    }
                    1 -> {
                        val c = cmd.points[0]
                        if (hypot(pt.x - c.x, pt.y - c.y) > 1e-4) {
                            _uiState.update {
                                it.copy(command = cmd.copy(points = cmd.points + pt, statusPrompt = "Tap minor radius point"))
                            }
                        }
                    }
                    else -> {
                        val c = cmd.points[0]
                        val majEnd = cmd.points[1]
                        val majVec = Point2D(majEnd.x - c.x, majEnd.y - c.y)
                        val majLen = hypot(majVec.x, majVec.y)
                        if (majLen > 1e-4) {
                            val nx = -majVec.y / majLen
                            val ny = majVec.x / majLen
                            val minLen = abs((pt.x - c.x) * nx + (pt.y - c.y) * ny).coerceAtLeast(majLen * 0.05)
                            val ratio = minLen / majLen
                            runEngineOp("Ellipse created") {
                                engine.addEllipse(c, majVec, ratio, 0.0, 2.0 * PI)
                            }
                        }
                        _uiState.update {
                            it.copy(command = ActiveCommandState(tool = DraftingTool.ELLIPSE, statusPrompt = DraftingTool.ELLIPSE.shortHint))
                        }
                    }
                }
            }

            DraftingTool.SPLINE -> {
                val updated = cmd.points + pt
                _uiState.update {
                    it.copy(
                        command = cmd.copy(
                            points = updated,
                            statusPrompt = "${updated.size} fit pts · Enter to finish",
                        ),
                    )
                }
            }

            DraftingTool.REVCLOUD -> {
                val updated = cmd.points + pt
                _uiState.update {
                    it.copy(
                        command = cmd.copy(
                            points = updated,
                            statusPrompt = "${updated.size} pts · Enter to close cloud",
                        ),
                    )
                }
            }

            DraftingTool.POLYLINE -> {
                val updated = cmd.points + pt
                _uiState.update {
                    it.copy(
                        command = cmd.copy(
                            points = updated,
                            lockedLength = null,
                            lockedAngleDeg = null,
                            statusPrompt = "${updated.size} pts · Enter to finish",
                        ),
                    )
                }
            }

            DraftingTool.RECTANGLE -> {
                if (cmd.points.isEmpty()) {
                    _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap opposite corner")) }
                } else {
                    val p1 = cmd.points.first()
                    runEngineOp("Rectangle created") { engine.addRectangle(p1, pt) }
                    _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.RECTANGLE, statusPrompt = DraftingTool.RECTANGLE.shortHint)) }
                }
            }

            DraftingTool.PLOT_WINDOW -> {
                if (cmd.points.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                points = listOf(pt),
                                statusPrompt = "Pick Window: Tap opposite corner",
                            ),
                        )
                    }
                } else {
                    val p1 = cmd.points.first()
                    val minX = minOf(p1.x, pt.x)
                    val maxX = maxOf(p1.x, pt.x)
                    val minY = minOf(p1.y, pt.y)
                    val maxY = maxOf(p1.y, pt.y)
                    if (maxX - minX > 1e-4 && maxY - minY > 1e-4) {
                        val updated = _uiState.value.pageSetup.copy(
                            plotArea = PlotArea.WINDOW,
                            windowMin = Point2D(minX, minY),
                            windowMax = Point2D(maxX, maxY),
                        )
                        engine.setPageSetup(updated)
                        _uiState.update {
                            it.copy(
                                pageSetup = updated,
                                showPlotDialog = true,
                                command = ActiveCommandState(
                                    tool = DraftingTool.SELECT,
                                    statusPrompt = DraftingTool.SELECT.shortHint,
                                ),
                                statusMessage = "Plot window set",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                statusMessage = "Plot window too small — pick opposite corner",
                            )
                        }
                    }
                }
            }

            DraftingTool.IMAGE_PLACE -> {
                handleImagePlaceTap(pt)
            }

            DraftingTool.LEADER -> {
                val updated = cmd.points + pt
                _uiState.update {
                    it.copy(
                        command = cmd.copy(
                            points = updated,
                            statusPrompt = if (updated.size == 1) {
                                "Tap elbow / landing point"
                            } else {
                                "${updated.size} pts · Tap Done / Add Text or Enter"
                            },
                        ),
                    )
                }
            }

            DraftingTool.CIRCLE -> {
                if (cmd.points.isEmpty()) {
                    _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap circumference or type Radius")) }
                } else {
                    val center = cmd.points.first()
                    val r = cmd.lockedLength ?: hypot(pt.x - center.x, pt.y - center.y)
                    runEngineOp("Circle created") { engine.addCircle(center, r) }
                    _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.CIRCLE, statusPrompt = DraftingTool.CIRCLE.shortHint)) }
                }
            }

            DraftingTool.ARC -> {
                when (cmd.points.size) {
                    0 -> _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap second point on arc")) }
                    1 -> _uiState.update { it.copy(command = cmd.copy(points = cmd.points + pt, statusPrompt = "Tap end point on arc")) }
                    else -> {
                        val p1 = cmd.points[0]
                        val p2 = cmd.points[1]
                        runEngineOp("Arc created") { engine.addArcThreePoint(p1, p2, pt) }
                        _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.ARC, statusPrompt = DraftingTool.ARC.shortHint)) }
                    }
                }
            }

            DraftingTool.TEXT -> {
                _uiState.update { it.copy(showTextPromptAt = pt) }
            }

            DraftingTool.DIM_LINEAR, DraftingTool.DIM_ALIGNED -> {
                val aligned = cmd.tool == DraftingTool.DIM_ALIGNED
                when (cmd.points.size) {
                    0 -> _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap second extension origin")) }
                    1 -> _uiState.update { it.copy(command = cmd.copy(points = cmd.points + pt, statusPrompt = "Place dimension line")) }
                    else -> {
                        val p1 = cmd.points[0]
                        val p2 = cmd.points[1]
                        runEngineOp("Dimension placed") { engine.addDimension(p1, p2, pt, aligned, 0.0) }
                        _uiState.update {
                            it.copy(
                                command = ActiveCommandState(tool = cmd.tool, statusPrompt = cmd.tool.shortHint),
                                acquiredSnapPoints = emptyList(),
                                activeTrackRays = emptyList(),
                                otrackIntersection = null,
                            )
                        }
                    }
                }
            }

            DraftingTool.DIM_ANGULAR -> {
                if (cmd.angularDimMode == AngularDimMode.SELECT_ENTITIES) {
                    if (cmd.angularEntity1Id == null) {
                        val hit = engine.hitTest(rawWorld, tolWorld)
                        if (hit == null) {
                            _uiState.update { it.copy(statusMessage = "Tap an Arc or first Line/XLine") }
                        } else {
                            val arcPreview = engine.resolveAngularDimFromEntities(hit, 0u, pt)
                            if (arcPreview != null) {
                                _uiState.update {
                                    it.copy(
                                        command = cmd.copy(
                                            angularEntity1Id = hit,
                                            angularEntity2Id = 0u,
                                            angularPreview = arcPreview,
                                            statusPrompt = "Move & tap to place arc dimension",
                                        ),
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        command = cmd.copy(
                                            angularEntity1Id = hit,
                                            angularEntity2Id = null,
                                            statusPrompt = "Select second Line/XLine/Polyline",
                                        ),
                                    )
                                }
                            }
                        }
                    } else if (cmd.angularEntity2Id == null) {
                        val hit2 = engine.hitTest(rawWorld, tolWorld)
                        if (hit2 == null || hit2 == cmd.angularEntity1Id) {
                            _uiState.update { it.copy(statusMessage = "Tap a different second Line/XLine") }
                        } else {
                            val check = engine.resolveAngularDimFromEntities(cmd.angularEntity1Id, hit2, pt)
                            if (check == null) {
                                _uiState.update { it.copy(statusMessage = "Lines are parallel or not angular-dimensionable") }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        command = cmd.copy(
                                            angularEntity2Id = hit2,
                                            angularPreview = check,
                                            statusPrompt = "Move around intersection & tap to place arc",
                                        ),
                                    )
                                }
                            }
                        }
                    } else {
                        val prev = engine.resolveAngularDimFromEntities(cmd.angularEntity1Id, cmd.angularEntity2Id, pt)
                        if (prev != null) {
                            runEngineOp("Angular dimension (${prev.label}) placed") {
                                engine.addAngularDimension(
                                    vertex = prev.vertex,
                                    arm1 = prev.arm1,
                                    arm2 = prev.arm2,
                                    arcPoint = prev.arcPoint,
                                    twoLine = prev.twoLine,
                                    textOverride = "",
                                    textHeight = 0.0,
                                )
                            }
                            _uiState.update {
                                it.copy(
                                    command = ActiveCommandState(
                                        tool = DraftingTool.DIM_ANGULAR,
                                        angularDimMode = AngularDimMode.SELECT_ENTITIES,
                                        statusPrompt = DraftingTool.DIM_ANGULAR.shortHint,
                                    ),
                                    acquiredSnapPoints = emptyList(),
                                    activeTrackRays = emptyList(),
                                    otrackIntersection = null,
                                )
                            }
                        }
                    }
                } else {
                    // 3-Point mode: Vertex -> Arm 1 -> Arm 2 -> Arc placement (supports reflex > 180°)
                    when (cmd.points.size) {
                        0 -> _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap first angle endpoint")) }
                        1 -> _uiState.update { it.copy(command = cmd.copy(points = cmd.points + pt, statusPrompt = "Tap second angle endpoint")) }
                        2 -> _uiState.update { it.copy(command = cmd.copy(points = cmd.points + pt, statusPrompt = "Tap to place dimension arc (acute or reflex)")) }
                        else -> {
                            val v = cmd.points[0]
                            val a1 = cmd.points[1]
                            val a2 = cmd.points[2]
                            runEngineOp("Angular dimension placed") {
                                engine.addAngularDimension(v, a1, a2, pt, twoLine = false, textOverride = "", textHeight = 0.0)
                            }
                            _uiState.update {
                                it.copy(
                                    command = ActiveCommandState(
                                        tool = DraftingTool.DIM_ANGULAR,
                                        angularDimMode = AngularDimMode.THREE_POINT,
                                        statusPrompt = "Tap angle vertex",
                                    ),
                                    acquiredSnapPoints = emptyList(),
                                    activeTrackRays = emptyList(),
                                    otrackIntersection = null,
                                )
                            }
                        }
                    }
                }
            }

            DraftingTool.ERASE -> {
                val hit = engine.hitTest(rawWorld, tolWorld)
                if (hit != null) {
                    runEngineOp("Entity erased") { engine.eraseEntity(hit) }
                }
            }

            DraftingTool.TRIM -> {
                runEngineOp {
                    val didTrim = engine.trimAt(rawWorld, tolWorld)
                    if (!didTrim) _uiState.update { it.copy(statusMessage = "No cutting intersection found") }
                }
            }

            DraftingTool.EXTEND -> {
                runEngineOp {
                    val didExtend = engine.extendAt(rawWorld, tolWorld)
                    if (!didExtend) _uiState.update { it.copy(statusMessage = "No boundary found along ray") }
                }
            }

            DraftingTool.OFFSET -> {
                if (cmd.pendingEntityId == null) {
                    val hit = engine.hitTest(rawWorld, tolWorld)
                    if (hit != null) {
                        _uiState.update {
                            it.copy(
                                command = cmd.copy(
                                    pendingEntityId = hit,
                                    statusPrompt = "Tap side to offset (d=${"%.2f".format(cmd.offsetDistance)})",
                                ),
                            )
                        }
                    }
                } else {
                    val eid = cmd.pendingEntityId
                    val dist = cmd.offsetDistance
                    runEngineOp("Offset created") { engine.offsetEntity(eid, dist, rawWorld) }
                    _uiState.update {
                        it.copy(command = ActiveCommandState(tool = DraftingTool.OFFSET, offsetDistance = dist, statusPrompt = DraftingTool.OFFSET.shortHint))
                    }
                }
            }

            DraftingTool.FILLET -> {
                val hit = engine.hitTest(rawWorld, tolWorld) ?: return
                if (cmd.pendingEntityId == null) {
                    _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                pendingEntityId = hit,
                                pendingEntityPick = rawWorld,
                                statusPrompt = "Tap second line (R=${"%.2f".format(cmd.filletRadius)})",
                            ),
                        )
                    }
                } else {
                    val id1 = cmd.pendingEntityId
                    val p1 = cmd.pendingEntityPick ?: rawWorld
                    val r = cmd.filletRadius
                    runEngineOp("Fillet applied") { engine.filletLines(id1, p1, hit, rawWorld, r) }
                    _uiState.update {
                        it.copy(command = ActiveCommandState(tool = DraftingTool.FILLET, filletRadius = r, statusPrompt = DraftingTool.FILLET.shortHint))
                    }
                }
            }

            DraftingTool.MOVE, DraftingTool.COPY -> {
                val isCopy = cmd.tool == DraftingTool.COPY
                val sel = engine.getSelectedIds()
                if (sel.isEmpty()) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                    if (hit != null) {
                        _uiState.update { it.copy(command = cmd.copy(statusPrompt = "Tap base point")) }
                        refreshAll()
                    }
                    return
                }
                if (cmd.points.isEmpty()) {
                    _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap destination point")) }
                } else {
                    val base = cmd.points.first()
                    val dx = pt.x - base.x
                    val dy = pt.y - base.y
                    runEngineOp(if (isCopy) "Copied" else "Moved") {
                        if (isCopy) engine.copyEntities(sel, dx, dy) else engine.moveEntities(sel, dx, dy)
                    }
                    _uiState.update {
                        it.copy(command = ActiveCommandState(tool = cmd.tool, statusPrompt = cmd.tool.shortHint))
                    }
                }
            }

            DraftingTool.ROTATE -> {
                val sel = engine.getSelectedIds()
                if (sel.isEmpty()) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                    if (hit != null) {
                        _uiState.update { it.copy(command = cmd.copy(statusPrompt = "Tap pivot center")) }
                        refreshAll()
                    }
                    return
                }
                if (cmd.points.isEmpty()) {
                    _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap angle direction or lock Angle")) }
                } else {
                    val center = cmd.points.first()
                    val ang = cmd.lockedAngleDeg?.let { it * PI / 180.0 }
                        ?: atan2(pt.y - center.y, pt.x - center.x)
                    runEngineOp("Rotated") { engine.rotateEntities(sel, center, ang) }
                    _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.ROTATE, statusPrompt = DraftingTool.ROTATE.shortHint)) }
                }
            }

            DraftingTool.MIRROR -> {
                val sel = engine.getSelectedIds()
                if (sel.isEmpty()) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                    if (hit != null) {
                        _uiState.update { it.copy(command = cmd.copy(statusPrompt = "Tap first mirror axis point")) }
                        refreshAll()
                    }
                    return
                }
                if (cmd.points.isEmpty()) {
                    _uiState.update { it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap second mirror axis point")) }
                } else {
                    val a = cmd.points.first()
                    runEngineOp("Mirrored copy created") { engine.mirrorEntities(sel, a, pt, eraseSource = false) }
                    _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.MIRROR, statusPrompt = DraftingTool.MIRROR.shortHint)) }
                }
            }

            DraftingTool.HATCH -> {
                if (state.isHatchPreviewMode) {
                    returnFromHatchPreview()
                    return
                }
                if (cmd.hatchPickMode == HatchPickMode.PICK_POINT) {
                    val existingIdx = cmd.pickedHatchBoundaries.indexOfFirst { b ->
                        pointInHatchLoop(rawWorld, b)
                    }
                    if (existingIdx >= 0) {
                        val updated = cmd.pickedHatchBoundaries.toMutableList().apply { removeAt(existingIdx) }
                        val prev = if (updated.isNotEmpty()) {
                            engine.previewHatchBoundaries(updated, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
                        } else null
                        _uiState.update {
                            it.copy(
                                command = cmd.copy(
                                    pickedHatchBoundaries = updated,
                                    hatchPreviewData = prev,
                                    statusPrompt = "Removed region · Picked: ${updated.size}",
                                ),
                            )
                        }
                        return
                    }
                    val b = engine.findHatchBoundaryAt(rawWorld)
                    if (b != null) {
                        val updated = cmd.pickedHatchBoundaries + b
                        val prev = engine.previewHatchBoundaries(updated, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
                        _uiState.update {
                            it.copy(
                                command = cmd.copy(
                                    pickedHatchBoundaries = updated,
                                    hatchPreviewData = prev,
                                    statusPrompt = "Picked: ${updated.size} · Tap Apply or Options",
                                ),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(statusMessage = "No closed boundary found around point") }
                    }
                } else {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                    if (hit != null) {
                        val b = engine.findHatchBoundaryFromIds(listOf(hit))
                        if (b != null) {
                            val dupIdx = cmd.pickedHatchBoundaries.indexOfFirst { sameHatchBoundary(it, b) }
                            val updated = if (dupIdx >= 0) {
                                cmd.pickedHatchBoundaries.toMutableList().apply { removeAt(dupIdx) }
                            } else {
                                cmd.pickedHatchBoundaries + b
                            }
                            val prev = if (updated.isNotEmpty()) {
                                engine.previewHatchBoundaries(updated, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
                            } else null
                            _uiState.update {
                                it.copy(
                                    command = cmd.copy(
                                        pickedHatchBoundaries = updated,
                                        hatchPreviewData = prev,
                                        statusPrompt = "Picked: ${updated.size} closed loop${if (updated.size == 1) "" else "s"}",
                                    ),
                                )
                            }
                        } else {
                            _uiState.update { it.copy(statusMessage = "Select a closed Polyline, Rectangle, Circle, or Ellipse") }
                        }
                        refreshAll()
                    }
                }
            }

            DraftingTool.SCALE -> {
                val sel = engine.getSelectedIds()
                if (sel.isEmpty()) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = false)
                    if (hit != null) {
                        _uiState.update { it.copy(command = cmd.copy(statusPrompt = "Tap base point")) }
                        refreshAll()
                    }
                    return
                }
                when {
                    cmd.points.isEmpty() -> _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                points = listOf(pt),
                                statusPrompt = if (cmd.scaleReferenceMode) {
                                    "SCALE · Ref pt 1 (or type length)"
                                } else {
                                    "Tap new scale point or Ref (R) / Factor"
                                },
                                scaleRefStage = if (cmd.scaleReferenceMode) ScaleRefStage.REF_P1 else ScaleRefStage.NONE,
                            ),
                        )
                    }
                    cmd.scaleRefStage == ScaleRefStage.REF_P1 -> _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                scaleRefP1 = pt,
                                scaleRefP2 = null,
                                scaleRefStage = ScaleRefStage.REF_P2,
                                statusPrompt = "SCALE · Ref pt 2",
                            ),
                        )
                    }
                    cmd.scaleRefStage == ScaleRefStage.REF_P2 -> {
                        val rp1 = cmd.scaleRefP1 ?: pt
                        val refLen = hypot(pt.x - rp1.x, pt.y - rp1.y)
                        if (refLen < 1e-6) {
                            _uiState.update { it.copy(statusMessage = "Reference length cannot be zero") }
                        } else {
                            _uiState.update {
                                it.copy(
                                    command = cmd.copy(
                                        scaleRefP2 = pt,
                                        scaleRefLength = refLen,
                                        scaleRefStage = ScaleRefStage.REF_NEW,
                                        statusPrompt = "SCALE · New length (or tap P / Points)",
                                    ),
                                )
                            }
                        }
                    }
                    cmd.scaleRefStage == ScaleRefStage.REF_NEW -> {
                        val refLen = cmd.scaleRefLength
                        val base = cmd.points.first()
                        val targetLen = hypot(pt.x - base.x, pt.y - base.y)
                        if (refLen != null && refLen >= 1e-6 && targetLen >= 1e-6) {
                            applyScaleFactor(targetLen / refLen)
                        } else {
                            _uiState.update {
                                it.copy(
                                    numericDialogMode = NumericInputMode.SCALE_REF_LEN,
                                    statusMessage = "Type new length or tap Points (P)",
                                )
                            }
                        }
                    }
                    cmd.scaleRefStage == ScaleRefStage.NEW_P1 -> _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                scaleNewP1 = pt,
                                scaleRefStage = ScaleRefStage.NEW_P2,
                                statusPrompt = "SCALE · New pt 2",
                            ),
                        )
                    }
                    cmd.scaleRefStage == ScaleRefStage.NEW_P2 -> {
                        val np1 = cmd.scaleNewP1 ?: pt
                        val refLen = cmd.scaleRefLength
                        val newLen = hypot(pt.x - np1.x, pt.y - np1.y)
                        if (newLen < 1e-6) {
                            _uiState.update { it.copy(statusMessage = "New length cannot be zero") }
                        } else if (refLen != null && refLen >= 1e-6) {
                            applyScaleFactor(newLen / refLen)
                        }
                    }
                    else -> applyScale()
                }
            }

            DraftingTool.STRETCH -> {
                when {
                    cmd.stretchCorner1 == null -> _uiState.update {
                        it.copy(command = cmd.copy(stretchCorner1 = pt, statusPrompt = "Tap opposite corner of crossing box"))
                    }
                    cmd.stretchCorner2 == null -> _uiState.update {
                        it.copy(command = cmd.copy(stretchCorner2 = pt, statusPrompt = "Tap displacement base point"))
                    }
                    cmd.points.isEmpty() -> _uiState.update {
                        it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = "Tap destination point"))
                    }
                    else -> {
                        val c1 = cmd.stretchCorner1
                        val c2 = cmd.stretchCorner2
                        val base = cmd.points.first()
                        val dx = pt.x - base.x
                        val dy = pt.y - base.y
                        val minX = minOf(c1.x, c2.x)
                        val minY = minOf(c1.y, c2.y)
                        val maxX = maxOf(c1.x, c2.x)
                        val maxY = maxOf(c1.y, c2.y)
                        runEngineOp {
                            val count = engine.stretchInWindow(minX, minY, maxX, maxY, dx, dy)
                            _uiState.update {
                                it.copy(
                                    statusMessage = if (count > 0u) "Stretched $count entities" else "No vertices inside crossing box",
                                    command = ActiveCommandState(tool = DraftingTool.STRETCH, statusPrompt = DraftingTool.STRETCH.shortHint),
                                )
                            }
                        }
                    }
                }
            }

            DraftingTool.ARRAY -> {
                val sel = engine.getSelectedIds()
                if (sel.isEmpty()) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                    if (hit != null) {
                        _uiState.update {
                            it.copy(
                                command = cmd.copy(
                                    statusPrompt = if (cmd.arrayMode == ArrayMode.POLAR) {
                                        "Tap polar center or Apply"
                                    } else {
                                        "Configure Rows/Cols/Spacing · Apply"
                                    },
                                ),
                            )
                        }
                        refreshAll()
                    }
                } else if (cmd.arrayMode == ArrayMode.POLAR) {
                    _uiState.update {
                        it.copy(command = cmd.copy(arrayPolarCenter = pt, statusPrompt = "Center set · Tap Apply"))
                    }
                }
            }

            DraftingTool.CHAMFER -> {
                val hit = engine.hitTest(rawWorld, tolWorld) ?: return
                if (cmd.pendingEntityId == null) {
                    _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                pendingEntityId = hit,
                                pendingEntityPick = rawWorld,
                                statusPrompt = "Tap second line (D1=${"%.1f".format(cmd.chamferDist1)}, D2=${"%.1f".format(cmd.chamferDist2)})",
                            ),
                        )
                    }
                } else {
                    val id1 = cmd.pendingEntityId
                    val p1 = cmd.pendingEntityPick ?: rawWorld
                    val d1 = cmd.chamferDist1
                    val d2 = cmd.chamferDist2
                    runEngineOp("Chamfer applied") { engine.chamferLines(id1, p1, hit, rawWorld, d1, d2) }
                    _uiState.update {
                        it.copy(command = ActiveCommandState(tool = DraftingTool.CHAMFER, chamferDist1 = d1, chamferDist2 = d2, statusPrompt = DraftingTool.CHAMFER.shortHint))
                    }
                }
            }

            DraftingTool.BREAK -> {
                if (cmd.pendingEntityId == null) {
                    val hit = engine.hitTest(rawWorld, tolWorld) ?: return
                    if (cmd.breakAtSinglePoint) {
                        runEngineOp("Broken at point") { engine.breakEntityAt(hit, pt, null) }
                    } else {
                        _uiState.update {
                            it.copy(
                                command = cmd.copy(
                                    pendingEntityId = hit,
                                    pendingEntityPick = pt,
                                    statusPrompt = "Tap second break point",
                                ),
                            )
                        }
                    }
                } else {
                    val eid = cmd.pendingEntityId
                    val p1 = cmd.pendingEntityPick ?: pt
                    runEngineOp("Entity broken") { engine.breakEntityAt(eid, p1, pt) }
                    _uiState.update {
                        it.copy(command = ActiveCommandState(tool = DraftingTool.BREAK, breakAtSinglePoint = cmd.breakAtSinglePoint, statusPrompt = DraftingTool.BREAK.shortHint))
                    }
                }
            }

            DraftingTool.JOIN -> {
                val hit = engine.selectAt(rawWorld, tolWorld, additive = true)
                if (hit != null) {
                    refreshAll()
                    val count = _uiState.value.stats.selectedCount
                    _uiState.update {
                        it.copy(command = cmd.copy(statusPrompt = "$count selected · Tap Join when ready"))
                    }
                }
            }

            DraftingTool.EXPLODE -> {
                val hit = engine.hitTest(rawWorld, tolWorld)
                if (hit != null) {
                    runEngineOp("Exploded") { engine.explodeEntities(listOf(hit)) }
                }
            }

            DraftingTool.MATCH_PROPERTIES -> {
                val srcId = cmd.matchSourceId
                if (srcId == null) {
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = false) ?: return
                    val props = engine.getSelectedProperties()
                    matchSourcePick = rawWorld to tolWorld
                    refreshAll()
                    val layerName = props?.let { p -> state.layers.firstOrNull { it.id == p.layerId }?.name ?: "0" } ?: "0"
                    val summary = "${props?.kindName ?: "Entity"} ($layerName)"
                    _uiState.update {
                        it.copy(
                            command = cmd.copy(
                                matchSourceId = hit,
                                matchSourceSummary = summary,
                                statusPrompt = "Select destination object(s) (tap or Blue/Green box)",
                            ),
                            statusMessage = "Source: $summary",
                        )
                    }
                } else {
                    val hit = engine.hitTest(rawWorld, tolWorld) ?: return
                    if (hit != srcId) {
                        val flags = toRustMatchFlags(cmd.matchFilters)
                        runEngineOp {
                            val changed = engine.matchProperties(srcId, listOf(hit), flags)
                            _uiState.update {
                                it.copy(
                                    statusMessage = if (changed > 0u) "Matched $changed object" else "No matching change (locked or identical)",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun toRustMatchFlags(f: MatchPropFilter): MatchPropFlags = MatchPropFlags(
        layer = f.layer,
        color = f.color,
        linetype = f.linetype,
        lineweight = f.lineweight,
        textStyle = f.style,
        dimStyle = f.style,
        hatch = f.style,
    )

    fun toggleMatchFilter(key: String) {
        _uiState.update { s ->
            val cur = s.command.matchFilters
            val next = when (key) {
                "layer" -> cur.copy(layer = !cur.layer)
                "color" -> cur.copy(color = !cur.color)
                "lw" -> cur.copy(lineweight = !cur.lineweight)
                "lt" -> cur.copy(linetype = !cur.linetype)
                "style" -> cur.copy(style = !cur.style)
                else -> cur
            }
            s.copy(command = s.command.copy(matchFilters = next))
        }
    }

    fun matchNewSource() {
        matchSourcePick = null
        engine.clearSelection()
        refreshAll()
        _uiState.update {
            it.copy(
                command = it.command.copy(
                    matchSourceId = null,
                    matchSourceSummary = null,
                    statusPrompt = "Select source object",
                ),
            )
        }
    }

    fun matchDone() {
        cancelCommand()
    }

    fun submitTextEntity(
        content: String,
        height: Double,
        fontName: String? = null,
        isBold: Boolean? = null,
        isItalic: Boolean? = null,
        widthFactor: Double = 1.0,
        obliqueDeg: Double = 0.0,
    ) {
        val pos = _uiState.value.showTextPromptAt ?: return
        val effH = height.coerceAtLeast(0.01)
        _uiState.update { it.copy(showTextPromptAt = null, lastUsedTextHeight = effH) }
        if (content.isNotBlank()) {
            runEngineOp("Text added") {
                engine.addText(
                    pos,
                    content.trim(),
                    effH,
                    0.0,
                    fontName,
                    isBold,
                    isItalic,
                    widthFactor,
                    obliqueDeg,
                )
            }
        }
    }

    fun dismissTextPrompt() {
        _uiState.update { it.copy(showTextPromptAt = null) }
    }

    // ---- Revcloud Freehand S Pen Drag ----

    fun onRevcloudDragStart(worldPt: Point2D) {
        _uiState.update { it.copy(command = it.command.copy(revcloudDragPoints = listOf(worldPt))) }
    }

    fun onRevcloudDragMove(worldPt: Point2D) {
        val state = _uiState.value
        val cur = state.command.revcloudDragPoints
        if (cur.isEmpty()) return
        val last = cur.last()
        val minStep = state.viewport.worldPerPx * 4.0
        if (hypot(worldPt.x - last.x, worldPt.y - last.y) >= minStep) {
            _uiState.update { it.copy(command = it.command.copy(revcloudDragPoints = cur + worldPt)) }
        }
    }

    fun onRevcloudDragEnd(worldPt: Point2D) {
        val state = _uiState.value
        val dragPts = state.command.revcloudDragPoints
        _uiState.update { it.copy(command = it.command.copy(revcloudDragPoints = emptyList())) }
        if (dragPts.size >= 4) {
            val arcLen = state.command.revcloudArcLength ?: (state.viewport.worldPerPx * 28.0).coerceAtLeast(1.0)
            val cloudPts = DraftingOverlays.buildRevcloudPolyline(dragPts, arcLen, closed = true)
            runEngineOp("Revcloud created") {
                engine.addPolyline(cloudPts, closed = true)
            }
        } else {
            // Short tap falls back cleanly to tap-point mode
            onStylusCommit(worldPt)
        }
    }

    // ---- Numeric Input Chip ----

    fun openNumericDialog(mode: NumericInputMode) {
        _uiState.update { it.copy(numericDialogMode = mode) }
    }

    fun dismissNumericDialog() {
        _uiState.update { it.copy(numericDialogMode = null) }
    }

    fun applyNumericInput(mode: NumericInputMode, value: Double) {
        val prevCmd = _uiState.value.command
        var pendingScaleFactor: Double? = null
        _uiState.update { state ->
            val cmd = state.command
            when (mode) {
                NumericInputMode.LENGTH -> state.copy(
                    command = cmd.copy(lockedLength = value.coerceAtLeast(0.001)),
                    numericDialogMode = null,
                    statusMessage = "Length locked: $value",
                )
                NumericInputMode.RADIUS -> {
                    when {
                        cmd.tool == DraftingTool.CIRCLE && cmd.points.isNotEmpty() && value > 0.0 -> {
                            val c = cmd.points.first()
                            viewModelScope.launch {
                                runEngineOp("Circle R=$value created") { engine.addCircle(c, value) }
                            }
                            state.copy(
                                command = ActiveCommandState(tool = DraftingTool.CIRCLE, statusPrompt = DraftingTool.CIRCLE.shortHint),
                                numericDialogMode = null,
                            )
                        }
                        cmd.tool == DraftingTool.POLYGON && cmd.points.isNotEmpty() && value > 0.0 -> {
                            val c = cmd.points.first()
                            val verts = DraftingOverlays.regularPolygonVertices(
                                center = c,
                                cursor = Point2D(c.x + value, c.y),
                                sides = cmd.polygonSides,
                                circumscribed = cmd.polygonCircumscribed,
                                overrideRadius = value,
                            )
                            if (verts.size >= 3) {
                                viewModelScope.launch {
                                    runEngineOp("${cmd.polygonSides}-sided polygon R=$value created") {
                                        engine.addPolyline(verts, closed = true)
                                    }
                                }
                            }
                            state.copy(
                                command = ActiveCommandState(
                                    tool = DraftingTool.POLYGON,
                                    polygonSides = cmd.polygonSides,
                                    polygonCircumscribed = cmd.polygonCircumscribed,
                                    statusPrompt = DraftingTool.POLYGON.shortHint,
                                ),
                                numericDialogMode = null,
                            )
                        }
                        cmd.tool == DraftingTool.ELLIPSE && cmd.points.size == 1 && value > 0.0 -> {
                            val c = cmd.points.first()
                            state.copy(
                                command = cmd.copy(
                                    points = listOf(c, Point2D(c.x + value, c.y)),
                                    statusPrompt = "Tap minor radius point or enter Minor R",
                                ),
                                numericDialogMode = null,
                            )
                        }
                        else -> state.copy(
                            command = cmd.copy(lockedLength = value.coerceAtLeast(0.001)),
                            numericDialogMode = null,
                        )
                    }
                }
                NumericInputMode.MINOR_RADIUS -> {
                    if (cmd.tool == DraftingTool.ELLIPSE && cmd.points.size >= 2 && value > 0.0) {
                        val c = cmd.points[0]
                        val majEnd = cmd.points[1]
                        val majVec = Point2D(majEnd.x - c.x, majEnd.y - c.y)
                        val majLen = hypot(majVec.x, majVec.y)
                        if (majLen > 1e-4) {
                            val ratio = (value / majLen).coerceIn(0.01, 100.0)
                            viewModelScope.launch {
                                runEngineOp("Ellipse created") {
                                    engine.addEllipse(c, majVec, ratio, 0.0, 2.0 * PI)
                                }
                            }
                        }
                        state.copy(
                            command = ActiveCommandState(tool = DraftingTool.ELLIPSE, statusPrompt = DraftingTool.ELLIPSE.shortHint),
                            numericDialogMode = null,
                        )
                    } else {
                        state.copy(numericDialogMode = null)
                    }
                }
                NumericInputMode.POLYGON_SIDES -> {
                    val sides = value.roundToInt().coerceIn(3, 64)
                    state.copy(
                        command = cmd.copy(polygonSides = sides),
                        numericDialogMode = null,
                        statusMessage = "Polygon sides: $sides",
                    )
                }
                NumericInputMode.REVCLOUD_ARC_LEN -> state.copy(
                    command = cmd.copy(revcloudArcLength = value.coerceAtLeast(0.1)),
                    numericDialogMode = null,
                    statusMessage = "Revcloud arc length: $value",
                )
                NumericInputMode.ANGLE -> {
                    if (cmd.tool == DraftingTool.XLINE) {
                        state.copy(
                            command = cmd.copy(
                                xlineMode = XLineMode.ANGLE,
                                xlineAngleDeg = value,
                                points = emptyList(),
                                statusPrompt = "Tap point for XLine ∠${"%.1f".format(value)}°",
                            ),
                            numericDialogMode = null,
                            statusMessage = "XLine angle: $value°",
                        )
                    } else {
                        state.copy(
                            command = cmd.copy(lockedAngleDeg = value),
                            numericDialogMode = null,
                            statusMessage = "Angle locked: $value°",
                        )
                    }
                }
                NumericInputMode.OFFSET_DIST -> state.copy(
                    command = cmd.copy(offsetDistance = value.coerceAtLeast(0.001)),
                    numericDialogMode = null,
                    statusMessage = "Offset distance: $value",
                )
                NumericInputMode.FILLET_RADIUS -> state.copy(
                    command = cmd.copy(filletRadius = value.coerceAtLeast(0.0)),
                    numericDialogMode = null,
                    statusMessage = "Fillet radius: $value",
                )
                NumericInputMode.CHAMFER_DIST1 -> state.copy(
                    command = cmd.copy(chamferDist1 = value.coerceAtLeast(0.0)),
                    numericDialogMode = null,
                    statusMessage = "Chamfer Dist 1: $value",
                )
                NumericInputMode.CHAMFER_DIST2 -> state.copy(
                    command = cmd.copy(chamferDist2 = value.coerceAtLeast(0.0)),
                    numericDialogMode = null,
                    statusMessage = "Chamfer Dist 2: $value",
                )
                NumericInputMode.SCALE_FACTOR -> state.copy(
                    command = cmd.copy(scaleFactor = value.coerceAtLeast(0.001)),
                    numericDialogMode = null,
                    statusMessage = "Scale factor: ${value}×",
                )
                NumericInputMode.SCALE_REF_LEN -> {
                    if (cmd.scaleRefStage == ScaleRefStage.REF_P1) {
                        if (value <= 0.0) {
                            state.copy(numericDialogMode = null, statusMessage = "Reference length must be > 0")
                        } else {
                            state.copy(
                                command = cmd.copy(
                                    scaleRefP1 = null,
                                    scaleRefP2 = null,
                                    scaleRefLength = value,
                                    scaleRefStage = ScaleRefStage.REF_NEW,
                                    statusPrompt = "SCALE · New length (or tap P / Points)",
                                ),
                                numericDialogMode = null,
                                statusMessage = "Reference length: ${"%.3f".format(value)}",
                            )
                        }
                    } else {
                        val refLen = cmd.scaleRefLength
                        if (refLen == null || refLen < 1e-6 || value <= 0.0) {
                            state.copy(numericDialogMode = null, statusMessage = "New length must be > 0")
                        } else {
                            val factor = value / refLen
                            if (cmd.points.isNotEmpty()) {
                                pendingScaleFactor = factor
                                state.copy(numericDialogMode = null)
                            } else {
                                state.copy(
                                    command = cmd.copy(
                                        scaleFactor = factor,
                                        scaleReferenceMode = false,
                                        scaleRefStage = ScaleRefStage.NONE,
                                        scaleRefLength = null,
                                        scaleRefP1 = null,
                                        scaleRefP2 = null,
                                        scaleNewP1 = null,
                                    ),
                                    numericDialogMode = null,
                                    statusMessage = "Reference scale: ${"%.3f".format(factor)}×",
                                )
                            }
                        }
                    }
                }
                NumericInputMode.HATCH_SCALE -> {
                    val s = value.coerceAtLeast(0.01)
                    val prev = if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                        engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, cmd.hatchPattern, s, cmd.hatchAngleDeg)
                    } else null
                    state.copy(
                        command = cmd.copy(hatchScale = s, hatchPreviewData = prev),
                        numericDialogMode = null,
                        statusMessage = "Hatch scale: ${s}×",
                    )
                }
                NumericInputMode.HATCH_ANGLE -> {
                    val a = ((value % 360.0) + 360.0) % 360.0
                    val prev = if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                        engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, cmd.hatchPattern, cmd.hatchScale, a)
                    } else null
                    state.copy(
                        command = cmd.copy(hatchAngleDeg = a, hatchPreviewData = prev),
                        numericDialogMode = null,
                        statusMessage = "Hatch angle: ${a}°",
                    )
                }
                NumericInputMode.ARRAY_ROWS -> state.copy(
                    command = cmd.copy(arrayRows = value.roundToInt().coerceIn(1, 50)),
                    numericDialogMode = null,
                )
                NumericInputMode.ARRAY_COLS -> state.copy(
                    command = cmd.copy(arrayCols = value.roundToInt().coerceIn(1, 50)),
                    numericDialogMode = null,
                )
                NumericInputMode.ARRAY_ROW_SPACING -> state.copy(
                    command = cmd.copy(arrayRowSpacing = value),
                    numericDialogMode = null,
                )
                NumericInputMode.ARRAY_COL_SPACING -> state.copy(
                    command = cmd.copy(arrayColSpacing = value),
                    numericDialogMode = null,
                )
                NumericInputMode.ARRAY_ITEMS -> state.copy(
                    command = cmd.copy(arrayPolarItems = value.roundToInt().coerceIn(2, 120)),
                    numericDialogMode = null,
                )
                NumericInputMode.ARRAY_FILL_ANGLE -> state.copy(
                    command = cmd.copy(arrayPolarFillDeg = value.coerceIn(-360.0, 360.0)),
                    numericDialogMode = null,
                )
            }
        }
        if (mode == NumericInputMode.SCALE_REF_LEN &&
            prevCmd.scaleRefStage != ScaleRefStage.REF_P1 &&
            pendingScaleFactor != null
        ) {
            applyScaleFactor(pendingScaleFactor!!)
        }
    }

    // ---- Hatch Dialog, Multi-Pick & Live Preview Actions ----

    fun openHatchDialog() {
        _uiState.update { it.copy(showHatchDialog = true, isHatchPreviewMode = false) }
    }

    fun startHatchPickPoints() {
        _uiState.update {
            it.copy(
                showHatchDialog = false,
                isHatchPreviewMode = false,
                command = it.command.copy(
                    tool = DraftingTool.HATCH,
                    hatchPickMode = HatchPickMode.PICK_POINT,
                    statusPrompt = "Tap inside closed regions (Picked: ${it.command.pickedHatchBoundaries.size})",
                ),
            )
        }
    }

    fun startHatchSelectObjects() {
        _uiState.update {
            it.copy(
                showHatchDialog = false,
                isHatchPreviewMode = false,
                command = it.command.copy(
                    tool = DraftingTool.HATCH,
                    hatchPickMode = HatchPickMode.SELECT_OBJECT,
                    statusPrompt = "Select or drag box over closed objects (Picked: ${it.command.pickedHatchBoundaries.size})",
                ),
            )
        }
    }

    fun enterHatchPreviewMode() {
        val cmd = _uiState.value.command
        if (cmd.pickedHatchBoundaries.isEmpty()) return
        val prev = engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
        _uiState.update {
            it.copy(
                showHatchDialog = false,
                isHatchPreviewMode = true,
                command = cmd.copy(hatchPreviewData = prev, statusPrompt = "Hatch Preview · Tap screen or Back to return"),
            )
        }
    }

    fun returnFromHatchPreview() {
        _uiState.update { it.copy(isHatchPreviewMode = false, showHatchDialog = true) }
    }

    fun undoHatchPick() {
        _uiState.update { state ->
            val cmd = state.command
            if (cmd.pickedHatchBoundaries.isEmpty()) return@update state
            val updated = cmd.pickedHatchBoundaries.dropLast(1)
            val prev = if (updated.isNotEmpty()) {
                engine.previewHatchBoundaries(updated, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
            } else null
            state.copy(
                command = cmd.copy(
                    pickedHatchBoundaries = updated,
                    hatchPreviewData = prev,
                    statusPrompt = "Picked: ${updated.size}",
                ),
            )
        }
    }

    fun clearHatchSelection() {
        _uiState.update {
            it.copy(
                command = it.command.copy(
                    pickedHatchBoundaries = emptyList(),
                    hatchPreviewData = null,
                    statusPrompt = DraftingTool.HATCH.shortHint,
                ),
            )
        }
    }

    fun setHatchPickMode(mode: HatchPickMode) {
        _uiState.update {
            it.copy(
                command = it.command.copy(
                    hatchPickMode = mode,
                    statusPrompt = if (mode == HatchPickMode.PICK_POINT) {
                        "Tap inside closed region"
                    } else {
                        "Select closed Polyline/Rect/Circle"
                    },
                ),
            )
        }
    }

    fun setHatchPattern(pattern: HatchPattern) {
        _uiState.update { state ->
            val cmd = state.command
            val prev = if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, pattern, cmd.hatchScale, cmd.hatchAngleDeg)
            } else null
            state.copy(command = cmd.copy(hatchPattern = pattern, hatchPreviewData = prev))
        }
    }

    fun setHatchScale(scale: Double) {
        val clamped = scale.coerceAtLeast(0.01)
        _uiState.update { state ->
            val cmd = state.command
            val prev = if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, cmd.hatchPattern, clamped, cmd.hatchAngleDeg)
            } else null
            state.copy(command = cmd.copy(hatchScale = clamped, hatchPreviewData = prev))
        }
    }

    fun setHatchAngle(angleDeg: Double) {
        val norm = ((angleDeg % 360.0) + 360.0) % 360.0
        _uiState.update { state ->
            val cmd = state.command
            val prev = if (cmd.pickedHatchBoundaries.isNotEmpty()) {
                engine.previewHatchBoundaries(cmd.pickedHatchBoundaries, cmd.hatchPattern, cmd.hatchScale, norm)
            } else null
            state.copy(command = cmd.copy(hatchAngleDeg = norm, hatchPreviewData = prev))
        }
    }

    fun applyHatch() {
        val cmd = _uiState.value.command
        if (cmd.pickedHatchBoundaries.isEmpty()) return
        val count = cmd.pickedHatchBoundaries.size
        runEngineOp("Created $count hatch${if (count == 1) "" else "es"} (${cmd.hatchPattern.name})") {
            engine.addHatchesBatch(cmd.pickedHatchBoundaries, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
        }
        _uiState.update {
            it.copy(
                showHatchDialog = false,
                isHatchPreviewMode = false,
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
            )
        }
    }

    fun cancelHatch() {
        _uiState.update {
            it.copy(
                showHatchDialog = false,
                isHatchPreviewMode = false,
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
            )
        }
    }

    fun updateHatchProperties(entityId: ULong, pattern: HatchPattern, scale: Double, angleDeg: Double) {
        runEngineOp("Hatch updated") {
            engine.updateHatchProperties(entityId, pattern, scale, angleDeg)
        }
    }

    // ---- Block System Actions ----

    fun openBlockDialog(tab: BlockDialogTab = BlockDialogTab.MAKE) {
        val blocks = engine.listBlocks()
        _uiState.update { state ->
            val pickedName = state.pendingInsertBlockName?.takeIf { cur -> blocks.any { it.name == cur } }
                ?: blocks.firstOrNull()?.name
            state.copy(
                blocks = blocks,
                showBlockDialog = true,
                blockDialogTab = tab,
                pendingInsertBlockName = pickedName,
                blockGhostSegments = emptyList(),
            )
        }
    }

    fun dismissBlockDialog() {
        _uiState.update {
            it.copy(
                showBlockDialog = false,
                blockGhostSegments = emptyList(),
            )
        }
    }

    fun setBlockDialogTab(tab: BlockDialogTab) {
        _uiState.update { it.copy(blockDialogTab = tab) }
    }

    fun setPendingBlockName(name: String) {
        _uiState.update { it.copy(pendingBlockName = name) }
    }

    fun setPendingBlockCreateMode(mode: BlockCreateMode) {
        _uiState.update { it.copy(pendingBlockCreateMode = mode) }
    }

    fun startBlockPickBasePoint() {
        _uiState.update {
            it.copy(
                showBlockDialog = false,
                command = ActiveCommandState(tool = DraftingTool.BLOCK_PICK_BASE, statusPrompt = DraftingTool.BLOCK_PICK_BASE.shortHint),
            )
        }
    }

    fun startBlockSelectObjects() {
        _uiState.update {
            it.copy(
                showBlockDialog = false,
                command = ActiveCommandState(tool = DraftingTool.BLOCK_SELECT, statusPrompt = DraftingTool.BLOCK_SELECT.shortHint),
            )
        }
    }

    fun finishBlockSelect() {
        _uiState.update {
            it.copy(
                showBlockDialog = true,
                blockDialogTab = BlockDialogTab.MAKE,
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
            )
        }
    }

    fun createBlockFromDialog() {
        val state = _uiState.value
        val name = state.pendingBlockName.trim()
        val ids = engine.getSelectedIds()
        if (name.isEmpty() || ids.isEmpty()) return
        runEngineOp("Block '$name' created") {
            engine.createBlock(name, state.pendingBlockBasePoint, ids, state.pendingBlockCreateMode)
        }
        val nextIndex = engine.listBlocks().size + 1
        _uiState.update {
            it.copy(
                showBlockDialog = false,
                pendingBlockName = "Block$nextIndex",
                pendingInsertBlockName = name,
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
            )
        }
    }

    fun selectInsertBlockName(name: String) {
        _uiState.update { it.copy(pendingInsertBlockName = name) }
    }

    fun setInsertBlockParams(scaleX: Double, scaleY: Double, rotationDeg: Double) {
        _uiState.update {
            it.copy(
                pendingInsertScaleX = scaleX,
                pendingInsertScaleY = scaleY,
                pendingInsertRotationDeg = rotationDeg,
            )
        }
    }

    fun startBlockInsertPlacement() {
        val name = _uiState.value.pendingInsertBlockName ?: return
        _uiState.update {
            it.copy(
                showBlockDialog = false,
                command = ActiveCommandState(tool = DraftingTool.BLOCK_INSERT, statusPrompt = "Tap insertion point for '$name' (Esc to finish)"),
            )
        }
    }

    fun deleteBlockDefinition(name: String) {
        runEngineOp("Block '$name' deleted") {
            engine.deleteBlockDefinition(name)
        }
    }

    fun updateBlockReference(entityId: ULong, insert: Point2D, scaleX: Double, scaleY: Double, rotationRad: Double) {
        runEngineOp("Block updated") {
            engine.updateBlockReference(entityId, insert, scaleX, scaleY, rotationRad)
        }
    }

    fun explodeEntityById(entityId: ULong) {
        runEngineOp("Block exploded") {
            engine.explodeEntities(listOf(entityId))
        }
        _uiState.update { it.copy(showPropertiesSheet = false, selectedProps = null) }
    }

    // ---- AutoCAD Blue Window / Green Crossing Selection ----

    fun selectInRect(corner1: Point2D, corner2: Point2D, crossing: Boolean) {
        val cmd = _uiState.value.command
        if (cmd.tool == DraftingTool.MATCH_PROPERTIES) {
            val srcId = cmd.matchSourceId ?: return
            val matched = engine.selectInRect(corner1, corner2, crossing, additive = false)
            val targets = matched.filter { it != srcId }
            val flags = toRustMatchFlags(cmd.matchFilters)
            runEngineOp {
                val changed = if (targets.isNotEmpty()) {
                    engine.matchProperties(srcId, targets, flags)
                } else {
                    0u
                }
                val sp = matchSourcePick
                if (sp != null) {
                    engine.selectAt(sp.first, sp.second, additive = false)
                } else {
                    engine.clearSelection()
                }
                _uiState.update {
                    it.copy(
                        statusMessage = if (changed > 0u) "Matched $changed object${if (changed == 1u) "" else "s"}" else "No matching changes",
                    )
                }
            }
            return
        }
        val matched = engine.selectInRect(corner1, corner2, crossing, additive = true)
        val modeLabel = if (crossing) "Crossing" else "Window"
        if (cmd.tool == DraftingTool.HATCH && cmd.hatchPickMode == HatchPickMode.SELECT_OBJECT) {
            val nextList = cmd.pickedHatchBoundaries.toMutableList()
            var added = 0
            for (eid in matched) {
                val b = engine.findHatchBoundaryFromIds(listOf(eid)) ?: continue
                if (nextList.none { sameHatchBoundary(it, b) }) {
                    nextList.add(b)
                    added++
                }
            }
            val prev = if (nextList.isNotEmpty()) {
                engine.previewHatchBoundaries(nextList, cmd.hatchPattern, cmd.hatchScale, cmd.hatchAngleDeg)
            } else null
            refreshAll()
            _uiState.update {
                it.copy(
                    command = cmd.copy(
                        pickedHatchBoundaries = nextList,
                        hatchPreviewData = prev,
                        statusPrompt = "Picked: ${nextList.size} closed loops",
                    ),
                    statusMessage = "$modeLabel: +$added closed region${if (added == 1) "" else "s"}",
                )
            }
            return
        }
        refreshAll()
        val total = _uiState.value.stats.selectedCount
        val prompt = when (cmd.tool) {
            DraftingTool.BLOCK_SELECT -> "$total selected · Tap Done"
            DraftingTool.JOIN -> "$total selected · Tap Join when ready"
            DraftingTool.MOVE, DraftingTool.COPY -> if (total > 0u) "Tap base point" else cmd.tool.shortHint
            DraftingTool.ROTATE -> if (total > 0u) "Tap pivot center" else cmd.tool.shortHint
            DraftingTool.MIRROR -> if (total > 0u) "Tap first mirror axis point" else cmd.tool.shortHint
            DraftingTool.SCALE -> if (total > 0u) "Tap base point" else cmd.tool.shortHint
            else -> DraftingTool.SELECT.shortHint
        }
        _uiState.update {
            it.copy(
                command = cmd.copy(statusPrompt = prompt),
                statusMessage = "$modeLabel: Selected ${matched.size} ($total total)",
                commandPromptHistory = "$modeLabel selected ${matched.size} ($total total)",
            )
        }
    }

    fun toggleBreakAtSinglePoint() {
        _uiState.update {
            val next = !it.command.breakAtSinglePoint
            it.copy(
                command = it.command.copy(
                    breakAtSinglePoint = next,
                    pendingEntityId = null,
                    pendingEntityPick = null,
                    statusPrompt = if (next) "Tap entity to split at point" else "Tap entity at first break point",
                ),
            )
        }
    }

    fun toggleScaleRefMode() {
        _uiState.update {
            val cmd = it.command
            val entering = cmd.scaleRefStage == ScaleRefStage.NONE
            if (entering) {
                val hasBase = cmd.points.isNotEmpty()
                it.copy(
                    command = cmd.copy(
                        scaleReferenceMode = true,
                        scaleRefStage = if (hasBase) ScaleRefStage.REF_P1 else ScaleRefStage.NONE,
                        scaleRefP1 = null,
                        scaleRefP2 = null,
                        scaleRefLength = null,
                        scaleNewP1 = null,
                        statusPrompt = if (hasBase) "SCALE · Ref pt 1 (or type length)" else "SCALE · Pick base point (Reference)",
                    ),
                )
            } else {
                it.copy(
                    command = cmd.copy(
                        scaleReferenceMode = false,
                        scaleRefStage = ScaleRefStage.NONE,
                        scaleRefP1 = null,
                        scaleRefP2 = null,
                        scaleRefLength = null,
                        scaleNewP1 = null,
                        statusPrompt = if (cmd.points.isNotEmpty()) "Tap new scale point or Ref (R) / Factor" else DraftingTool.SCALE.shortHint,
                    ),
                )
            }
        }
    }

    fun enterScaleRefPointsMode() {
        _uiState.update {
            val cmd = it.command
            if (cmd.tool != DraftingTool.SCALE || cmd.scaleRefLength == null) return@update it
            it.copy(
                command = cmd.copy(
                    scaleRefStage = ScaleRefStage.NEW_P1,
                    scaleNewP1 = null,
                    statusPrompt = "SCALE · New pt 1",
                ),
            )
        }
    }

    fun scaleRefUndoPoint() {
        _uiState.update {
            val cmd = it.command
            when (cmd.scaleRefStage) {
                ScaleRefStage.REF_P2 -> it.copy(
                    command = cmd.copy(
                        scaleRefP1 = null,
                        scaleRefStage = ScaleRefStage.REF_P1,
                        statusPrompt = "SCALE · Ref pt 1 (or type length)",
                    ),
                )
                ScaleRefStage.NEW_P2 -> it.copy(
                    command = cmd.copy(
                        scaleNewP1 = null,
                        scaleRefStage = ScaleRefStage.NEW_P1,
                        statusPrompt = "SCALE · New pt 1",
                    ),
                )
                else -> it
            }
        }
    }

    fun scaleRefBack() {
        _uiState.update {
            it.copy(
                command = it.command.copy(
                    scaleRefStage = ScaleRefStage.REF_P1,
                    scaleRefP1 = null,
                    scaleRefP2 = null,
                    scaleRefLength = null,
                    scaleNewP1 = null,
                    statusPrompt = "SCALE · Ref pt 1 (or type length)",
                ),
            )
        }
    }

    fun applyScaleFactor(factor: Double) {
        val cmd = _uiState.value.command
        val sel = engine.getSelectedIds()
        val base = cmd.points.firstOrNull() ?: return
        if (sel.isEmpty() || !factor.isFinite() || factor <= 0.0) return
        runEngineOp("Scaled ${"%.3f".format(factor)}×") {
            engine.scaleEntities(sel, base, factor)
        }
        _uiState.update {
            it.copy(
                command = ActiveCommandState(
                    tool = DraftingTool.SCALE,
                    scaleFactor = factor,
                    statusPrompt = DraftingTool.SCALE.shortHint,
                ),
            )
        }
    }

    fun applyScale() {
        applyScaleFactor(_uiState.value.command.scaleFactor)
    }

    fun clearStretchBox() {
        _uiState.update {
            it.copy(command = it.command.copy(stretchCorner1 = null, stretchCorner2 = null, points = emptyList(), statusPrompt = DraftingTool.STRETCH.shortHint))
        }
    }

    fun setArrayMode(mode: ArrayMode) {
        _uiState.update { it.copy(command = it.command.copy(arrayMode = mode)) }
    }

    fun toggleArrayPolarRotate() {
        _uiState.update { it.copy(command = it.command.copy(arrayPolarRotate = !it.command.arrayPolarRotate)) }
    }

    fun applyArray() {
        val cmd = _uiState.value.command
        val sel = engine.getSelectedIds()
        if (sel.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Select entity first for Array") }
            return
        }
        if (cmd.arrayMode == ArrayMode.RECTANGULAR) {
            runEngineOp("Rectangular array created") {
                engine.arrayRectangular(sel, cmd.arrayRows.toUInt(), cmd.arrayCols.toUInt(), cmd.arrayRowSpacing, cmd.arrayColSpacing)
            }
        } else {
            val center = cmd.arrayPolarCenter ?: Point2D(0.0, 0.0)
            runEngineOp("Polar array created") {
                engine.arrayPolar(sel, center, cmd.arrayPolarItems.toUInt(), cmd.arrayPolarFillDeg, cmd.arrayPolarRotate)
            }
        }
        _uiState.update {
            it.copy(command = ActiveCommandState(tool = DraftingTool.ARRAY, arrayMode = cmd.arrayMode, arrayRows = cmd.arrayRows, arrayCols = cmd.arrayCols, arrayRowSpacing = cmd.arrayRowSpacing, arrayColSpacing = cmd.arrayColSpacing, arrayPolarItems = cmd.arrayPolarItems, arrayPolarFillDeg = cmd.arrayPolarFillDeg, arrayPolarRotate = cmd.arrayPolarRotate, statusPrompt = DraftingTool.ARRAY.shortHint))
        }
    }

    fun applyJoin() {
        val sel = engine.getSelectedIds()
        val tol = (_uiState.value.viewport.worldPerPx * 8.0).coerceAtLeast(0.5)
        runEngineOp("Joined entities") {
            engine.joinEntities(sel, tol)
        }
        _uiState.update { it.copy(command = ActiveCommandState(tool = DraftingTool.JOIN, statusPrompt = DraftingTool.JOIN.shortHint)) }
    }

    fun toggleFingerDraw(isSPenOut: Boolean, onClearStylusFallback: () -> Unit = {}) {
        val cur = _uiState.value.fingerDrawEnabled
        if (cur && isSPenOut) {
            onClearStylusFallback()
            _uiState.update { it.copy(statusMessage = "Dock S Pen to draw with finger") }
            return
        }
        val next = !cur
        prefs.edit().putBoolean("finger_draw_enabled", next).apply()
        _uiState.update {
            it.copy(
                fingerDrawEnabled = next,
                statusMessage = when {
                    next && isSPenOut -> "S Pen detached — finger drawing paused"
                    next -> "Finger Drawing ON (2-finger pan/zoom)"
                    else -> "Finger Drawing OFF (S Pen only)"
                },
            )
        }
    }

    fun notifySPenDetachedWhileFingerDrawOn() {
        if (_uiState.value.fingerDrawEnabled) {
            _uiState.update { it.copy(statusMessage = "S Pen detached — finger drawing paused") }
        }
    }

    // ---- S Pen Side Button & Radial Menu ----

    fun onStylusPrimaryButton(screenX: Float, screenY: Float) {
        val action = _uiState.value.radialPrimaryAction
        if (action == null) {
            _uiState.update { it.copy(radialMenuCenter = screenX to screenY) }
        } else {
            executeRadialAction(action)
        }
    }

    fun dismissRadialMenu() {
        _uiState.update { it.copy(radialMenuCenter = null) }
    }

    fun executeRadialAction(action: RadialAction) {
        _uiState.update { it.copy(radialMenuCenter = null) }
        when (action) {
            RadialAction.TOGGLE_ORTHO -> toggleOrtho()
            RadialAction.TOGGLE_OSNAP -> toggleOsnap()
            RadialAction.UNDO -> undo()
            RadialAction.CONFIRM -> confirmCommand()
            RadialAction.CANCEL -> cancelCommand()
            RadialAction.ZOOM_EXTENTS -> zoomExtents()
        }
    }

    // ---- Drafting Toggles & Undo/Redo ----

    fun toggleOrtho() {
        val next = !_uiState.value.stats.orthoEnabled
        engine.setOrtho(next)
        if (next && _uiState.value.polarEnabled) {
            prefs.edit().putBoolean("polar_enabled", false).apply()
            _uiState.update {
                it.copy(
                    polarEnabled = false,
                    polarSnapAngleDeg = null,
                    statusMessage = "Ortho ON (Polar OFF)",
                )
            }
        } else {
            _uiState.update { it.copy(statusMessage = if (next) "Ortho ON" else "Ortho OFF") }
        }
        refreshStatsAndLayers()
    }

    fun togglePolar() {
        val next = !_uiState.value.polarEnabled
        prefs.edit().putBoolean("polar_enabled", next).apply()
        if (next && _uiState.value.stats.orthoEnabled) {
            engine.setOrtho(false)
            _uiState.update {
                it.copy(
                    polarEnabled = true,
                    statusMessage = "Polar ON (${it.polarIncrementDeg.toInt()}°, Ortho OFF)",
                    commandPromptHistory = "POLAR: <On ${it.polarIncrementDeg.toInt()}°>",
                )
            }
            refreshStatsAndLayers()
        } else {
            _uiState.update {
                it.copy(
                    polarEnabled = next,
                    polarSnapAngleDeg = if (next) it.polarSnapAngleDeg else null,
                    statusMessage = if (next) "Polar ON (${it.polarIncrementDeg.toInt()}°)" else "Polar OFF",
                    commandPromptHistory = if (next) "POLAR: <On ${it.polarIncrementDeg.toInt()}°>" else "POLAR: <Off>",
                )
            }
        }
    }

    fun setPolarIncrementDeg(deg: Double) {
        val clamped = deg.coerceIn(5.0, 90.0)
        prefs.edit().putFloat("polar_increment_deg", clamped.toFloat()).apply()
        _uiState.update {
            it.copy(
                polarIncrementDeg = clamped,
                statusMessage = "Polar increment: ${clamped.toInt()}°",
                commandPromptHistory = "POLARANG: ${clamped.toInt()}°",
            )
        }
    }

    fun toggleGridSnap() {
        val next = !_uiState.value.gridSnapEnabled
        prefs.edit().putBoolean("grid_snap_enabled", next).apply()
        _uiState.update {
            it.copy(
                gridSnapEnabled = next,
                statusMessage = if (next) "SNAP ON (${it.gridSnapSpacing})" else "SNAP OFF",
                commandPromptHistory = if (next) "SNAP: <On ${it.gridSnapSpacing}>" else "SNAP: <Off>",
            )
        }
    }

    fun setGridSnapSpacing(step: Double) {
        val clamped = step.coerceAtLeast(0.01)
        prefs.edit().putFloat("grid_snap_spacing", clamped.toFloat()).apply()
        _uiState.update {
            it.copy(
                gridSnapSpacing = clamped,
                statusMessage = "Grid Snap spacing: $clamped",
                commandPromptHistory = "SNAPUNIT: $clamped",
            )
        }
    }

    fun toggleOtrack() {
        val next = !_uiState.value.otrackEnabled
        prefs.edit().putBoolean("otrack_enabled", next).apply()
        _uiState.update {
            it.copy(
                otrackEnabled = next,
                acquiredSnapPoints = if (next) it.acquiredSnapPoints else emptyList(),
                activeTrackRays = if (next) it.activeTrackRays else emptyList(),
                otrackIntersection = if (next) it.otrackIntersection else null,
                statusMessage = if (next) "OTRACK ON" else "OTRACK OFF",
                commandPromptHistory = if (next) "OTRACK: <On>" else "OTRACK: <Off>",
            )
        }
    }

    fun toggleDynInput() {
        val next = !_uiState.value.dynInputEnabled
        prefs.edit().putBoolean("dyn_input_enabled", next).apply()
        _uiState.update {
            it.copy(
                dynInputEnabled = next,
                statusMessage = if (next) "DYN Input ON" else "DYN Input OFF",
                commandPromptHistory = if (next) "DYNMODE: <On>" else "DYNMODE: <Off>",
            )
        }
    }

    fun toggleLineweights() {
        val next = !_uiState.value.showLineweights
        prefs.edit().putBoolean("show_lineweights", next).apply()
        _uiState.update {
            it.copy(
                showLineweights = next,
                statusMessage = if (next) "Lineweight Display ON" else "Lineweight Display OFF",
                commandPromptHistory = if (next) "LWDISPLAY: <On>" else "LWDISPLAY: <Off>",
            )
        }
    }

    fun toggleOsnap() {
        val next = !_uiState.value.stats.osnapEnabled
        engine.setOsnapEnabled(next)
        _uiState.update {
            it.copy(
                activeTrackRays = if (next) it.activeTrackRays else emptyList(),
                otrackIntersection = if (next) it.otrackIntersection else null,
                statusMessage = if (next) "OSNAP ON" else "OSNAP OFF",
            )
        }
        refreshStatsAndLayers()
    }

    fun toggleOsnapFlag(bit: UInt) {
        val mask = _uiState.value.stats.osnapMask xor bit
        engine.setOsnapMask(mask)
        refreshStatsAndLayers()
    }

    fun toggleGrid() {
        val next = !_uiState.value.showGrid
        _uiState.update {
            it.copy(
                showGrid = next,
                statusMessage = if (next) "GRID ON" else "GRID OFF",
                commandPromptHistory = if (next) "GRID: <On>" else "GRID: <Off>",
            )
        }
    }

    fun onHoverCoordsChanged(pt: Point2D?) {
        _uiState.update { it.copy(hoverWorldCoords = pt) }
    }

    fun showComingSoon(feature: String) {
        _uiState.update {
            it.copy(
                statusMessage = "$feature — Coming soon",
                commandPromptHistory = "Command: $feature (coming soon)",
            )
        }
    }

    /** Parse AutoCAD-style command line entries: tool aliases, sub-options, coordinates (x,y), or numeric values. */
    fun submitCommandLineInput(rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) {
            confirmCommand()
            return
        }
        val lower = text.lowercase().replace(Regex("\\s+"), " ")
        val state = _uiState.value

        // Active-tool sub-options (XLine H/V/A, Polygon I/C, Polyline/Spline C)
        if (state.command.tool == DraftingTool.XLINE) {
            when (lower) {
                "h", "hor" -> { setXLineMode(XLineMode.HORIZONTAL); return }
                "v", "ver" -> { setXLineMode(XLineMode.VERTICAL); return }
                "a", "ang" -> {
                    setXLineMode(XLineMode.ANGLE)
                    openNumericDialog(NumericInputMode.ANGLE)
                    return
                }
            }
        }
        if (state.command.tool == DraftingTool.POLYGON) {
            when (lower) {
                "i" -> {
                    _uiState.update { it.copy(command = it.command.copy(polygonCircumscribed = false), commandPromptHistory = "POLYGON: Inscribed") }
                    return
                }
                "c" -> {
                    _uiState.update { it.copy(command = it.command.copy(polygonCircumscribed = true), commandPromptHistory = "POLYGON: Circumscribed") }
                    return
                }
            }
        }
        if (state.command.tool == DraftingTool.SCALE) {
            if (lower == "r") {
                toggleScaleRefMode()
                return
            }
            if ((lower == "p" || lower == "points") && state.command.scaleRefStage == ScaleRefStage.REF_NEW) {
                enterScaleRefPointsMode()
                return
            }
            val directNum = text.toDoubleOrNull()
            if (directNum != null && directNum.isFinite()) {
                when (state.command.scaleRefStage) {
                    ScaleRefStage.REF_P1 -> {
                        if (directNum <= 0.0) {
                            _uiState.update { it.copy(statusMessage = "Reference length must be > 0") }
                        } else {
                            _uiState.update {
                                it.copy(
                                    command = it.command.copy(
                                        scaleRefP1 = null,
                                        scaleRefP2 = null,
                                        scaleRefLength = directNum,
                                        scaleRefStage = ScaleRefStage.REF_NEW,
                                        statusPrompt = "SCALE · New length (or tap P / Points)",
                                    ),
                                )
                            }
                        }
                        return
                    }
                    ScaleRefStage.REF_NEW -> {
                        val refLen = state.command.scaleRefLength
                        if (directNum <= 0.0 || refLen == null || refLen < 1e-6) {
                            _uiState.update { it.copy(statusMessage = "New length must be > 0") }
                        } else {
                            applyScaleFactor(directNum / refLen)
                        }
                        return
                    }
                    ScaleRefStage.NONE -> {
                        if (state.command.points.isNotEmpty() && directNum > 0.0) {
                            applyScaleFactor(directNum)
                            return
                        }
                    }
                    else -> {}
                }
            }
        }
        if (lower == "c" && (state.command.tool == DraftingTool.POLYLINE || state.command.tool == DraftingTool.SPLINE) && state.command.points.size >= 3) {
            closePolyline()
            return
        }

        // 1. Exact 2D coordinate entry: "x,y"
        val coordParts = text.split(",")
        if (coordParts.size == 2) {
            val x = coordParts[0].trim().toDoubleOrNull()
            val y = coordParts[1].trim().toDoubleOrNull()
            if (x != null && y != null && x.isFinite() && y.isFinite()) {
                _uiState.update { it.copy(commandPromptHistory = "Point: $x, $y") }
                onStylusCommit(Point2D(x, y))
                return
            }
        }

        // 2. Single numeric value for active tool
        val num = text.toDoubleOrNull()
        if (num != null && num.isFinite()) {
            val mode = when (state.command.tool) {
                DraftingTool.CIRCLE -> NumericInputMode.RADIUS
                DraftingTool.POLYGON -> if (state.command.points.isEmpty()) NumericInputMode.POLYGON_SIDES else NumericInputMode.RADIUS
                DraftingTool.ELLIPSE -> if (state.command.points.size >= 2) NumericInputMode.MINOR_RADIUS else NumericInputMode.RADIUS
                DraftingTool.XLINE -> NumericInputMode.ANGLE
                DraftingTool.REVCLOUD -> NumericInputMode.REVCLOUD_ARC_LEN
                DraftingTool.OFFSET -> NumericInputMode.OFFSET_DIST
                DraftingTool.FILLET -> NumericInputMode.FILLET_RADIUS
                DraftingTool.ROTATE -> NumericInputMode.ANGLE
                else -> NumericInputMode.LENGTH
            }
            applyNumericInput(mode, num)
            _uiState.update { it.copy(commandPromptHistory = "${mode.label}: $num") }
            return
        }

        // 3. Common AutoCAD command aliases
        when (lower) {
            "l", "line" -> selectTool(DraftingTool.LINE)
            "xl", "xline" -> selectTool(DraftingTool.XLINE)
            "pl", "pline", "polyline" -> selectTool(DraftingTool.POLYLINE)
            "pol", "polygon" -> selectTool(DraftingTool.POLYGON)
            "rec", "rect", "rectangle" -> selectTool(DraftingTool.RECTANGLE)
            "c", "circle" -> selectTool(DraftingTool.CIRCLE)
            "a", "arc" -> selectTool(DraftingTool.ARC)
            "revcloud", "cloud" -> selectTool(DraftingTool.REVCLOUD)
            "spl", "spline" -> selectTool(DraftingTool.SPLINE)
            "el", "ellipse" -> selectTool(DraftingTool.ELLIPSE)
            "b", "block" -> openBlockDialog(BlockDialogTab.MAKE)
            "i", "insert" -> openBlockDialog(BlockDialogTab.INSERT)
            "po", "point" -> selectTool(DraftingTool.POINT)
            "h", "hatch" -> selectTool(DraftingTool.HATCH)
            "t", "text", "dt", "mtext" -> selectTool(DraftingTool.TEXT)
            "m", "move" -> selectTool(DraftingTool.MOVE)
            "co", "cp", "copy" -> selectTool(DraftingTool.COPY)
            "ro", "rotate" -> selectTool(DraftingTool.ROTATE)
            "mi", "mirror" -> selectTool(DraftingTool.MIRROR)
            "o", "offset" -> selectTool(DraftingTool.OFFSET)
            "ar", "array" -> selectTool(DraftingTool.ARRAY)
            "sc", "scale" -> selectTool(DraftingTool.SCALE)
            "s", "stretch" -> selectTool(DraftingTool.STRETCH)
            "tr", "trim" -> selectTool(DraftingTool.TRIM)
            "ex", "extend" -> selectTool(DraftingTool.EXTEND)
            "br", "break" -> selectTool(DraftingTool.BREAK)
            "j", "join" -> selectTool(DraftingTool.JOIN)
            "cha", "chamfer" -> selectTool(DraftingTool.CHAMFER)
            "f", "fillet" -> selectTool(DraftingTool.FILLET)
            "x", "explode" -> selectTool(DraftingTool.EXPLODE)
            "e", "erase", "del" -> selectTool(DraftingTool.ERASE)
            "dim", "dli", "dimlin" -> selectTool(DraftingTool.DIM_LINEAR)
            "dal", "dimaln" -> selectTool(DraftingTool.DIM_ALIGNED)
            "dan", "dimangular", "angular" -> selectTool(DraftingTool.DIM_ANGULAR)
            "u", "undo" -> undo()
            "redo" -> redo()
            "z", "z e", "ze", "zoom", "fit" -> zoomExtents()
            "grid" -> toggleGrid()
            "snap" -> toggleGridSnap()
            "ortho" -> toggleOrtho()
            "polar" -> togglePolar()
            "osnap" -> toggleOsnap()
            "otrack" -> toggleOtrack()
            "dyn" -> toggleDynInput()
            "lwt", "lwdisplay" -> toggleLineweights()
            "la", "layer", "layers" -> setLayersSheetOpen(true)
            "st", "style", "textstyles" -> setTextStyleDialogOpen(true)
            "d", "dimstyle", "ddim", "dimstyles" -> setDimStyleDialogOpen(true)
            "ma", "matchprop", "match" -> selectTool(DraftingTool.MATCH_PROPERTIES)
            "le", "leader", "mleader" -> selectTool(DraftingTool.LEADER)
            "imageattach", "attach", "image", "im" -> requestAttachImage()
            "plot", "print", "pagesetup", "pdf" -> openPlotDialog()
            "whatsnew" -> openWhatsNewDialog()
            "esc", "cancel" -> cancelCommand()
            else -> _uiState.update {
                it.copy(
                    statusMessage = "Unknown command: $text",
                    commandPromptHistory = "Unknown command \"$text\".",
                )
            }
        }
    }

    fun setUnits(units: UnitSystem) {
        engine.setUnits(units)
        refreshStatsAndLayers()
    }

    fun setExportVersion(version: CadFileVersion) {
        _uiState.update { it.copy(exportVersion = version) }
    }

    fun setRadialPrimaryAction(action: RadialAction?) {
        _uiState.update { it.copy(radialPrimaryAction = action) }
    }

    fun undo() {
        if (engine.undo()) {
            _uiState.update { it.copy(statusMessage = "Undone") }
            refreshAll()
        }
    }

    fun redo() {
        if (engine.redo()) {
            _uiState.update { it.copy(statusMessage = "Redone") }
            refreshAll()
        }
    }

    // ---- Sheets & Dialogs ----

    fun setLayersSheetOpen(open: Boolean) {
        _uiState.update { it.copy(showLayersSheet = open) }
    }

    fun setPropertiesSheetOpen(open: Boolean) {
        _uiState.update { it.copy(showPropertiesSheet = open) }
    }

    fun setSettingsDialogOpen(open: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = open) }
    }

    // ---- Layers ----

    fun countEntitiesOnLayer(layerId: UInt): UInt = engine.countEntitiesOnLayer(layerId)

    fun addLayer(
        name: String,
        colorArgb: UInt,
        lineweightMm: Float,
        linetype: LineTypeKind,
        textFont: String = "OSIFont",
        textBold: Boolean = false,
        textItalic: Boolean = false,
        textHeight: Double = 0.0,
    ) {
        runEngineOp("Layer '$name' created") {
            engine.addLayer(name, colorArgb, lineweightMm, linetype, textFont, textBold, textItalic, textHeight)
        }
    }

    fun updateLayer(layer: Layer) {
        runEngineOp { engine.updateLayer(layer) }
    }

    fun editLayerByName(
        oldName: String,
        newName: String,
        colorArgb: UInt,
        lineweightMm: Float,
        linetype: LineTypeKind,
        visible: Boolean,
        locked: Boolean,
        textFont: String = "OSIFont",
        textBold: Boolean = false,
        textItalic: Boolean = false,
        textHeight: Double = 0.0,
    ) {
        runEngineOp("Layer '$newName' updated") {
            engine.updateLayerByName(oldName, newName, colorArgb, lineweightMm, linetype, visible, locked, textFont, textBold, textItalic, textHeight)
        }
    }

    fun setEntityTextProps(
        entityId: ULong,
        fontName: String?,
        isBold: Boolean?,
        isItalic: Boolean?,
        widthFactor: Double,
        obliqueAngleDeg: Double,
    ) {
        runEngineOp("Text style updated") {
            engine.setEntityTextProps(entityId, fontName, isBold, isItalic, widthFactor, obliqueAngleDeg)
        }
    }

    fun deleteLayerByName(name: String) {
        runEngineOp("Layer '$name' deleted") {
            val moved = engine.deleteLayerByName(name)
            if (moved > 0u) {
                _uiState.update { it.copy(statusMessage = "Deleted '$name' ($moved moved to '0')") }
            }
        }
    }

    fun setActiveLayer(layerId: UInt) {
        runEngineOp { engine.setActiveLayer(layerId) }
    }

    // ---- Top Toolbar Property Dropdowns ----

    fun pickLayerFromToolbar(layerId: UInt) {
        if (_uiState.value.stats.selectedCount > 0u) {
            runEngineOp("Selection moved to layer") {
                engine.updateSelectedStyle(layerId, false, null, false, null, false, null)
            }
        } else {
            runEngineOp { engine.setActiveLayer(layerId) }
        }
    }

    fun pickColorFromToolbar(color: UInt?) {
        val st = _uiState.value.stats
        if (st.selectedCount > 0u) {
            runEngineOp("Color updated") {
                engine.updateSelectedStyle(null, true, color, false, null, false, null)
            }
        } else {
            engine.setActiveStyleOverrides(color, st.activeLineweightOverride, st.activeLinetypeOverride)
            refreshStatsAndLayers()
        }
    }

    fun pickLineweightFromToolbar(lw: Float?) {
        val st = _uiState.value.stats
        if (st.selectedCount > 0u) {
            runEngineOp("Lineweight updated") {
                engine.updateSelectedStyle(null, false, null, true, lw, false, null)
            }
        } else {
            engine.setActiveStyleOverrides(st.activeColorOverride, lw, st.activeLinetypeOverride)
            refreshStatsAndLayers()
        }
    }

    fun pickLinetypeFromToolbar(lt: LineTypeKind?) {
        val st = _uiState.value.stats
        if (st.selectedCount > 0u) {
            runEngineOp("Linetype updated") {
                engine.updateSelectedStyle(null, false, null, false, null, true, lt)
            }
        } else {
            engine.setActiveStyleOverrides(st.activeColorOverride, st.activeLineweightOverride, lt)
            refreshStatsAndLayers()
        }
    }

    // ---- Properties Editing ----

    fun updateEntityStyle(
        entityId: ULong,
        layerId: UInt,
        colorOverride: UInt?,
        lineweightOverride: Float?,
        linetypeOverride: LineTypeKind?,
    ) {
        runEngineOp("Properties updated") {
            engine.updateEntityStyle(entityId, layerId, colorOverride, lineweightOverride, linetypeOverride)
        }
    }

    fun updateEntityGeometry(
        entityId: ULong,
        p1: Point2D,
        p2: Point2D?,
        radius: Double?,
        textContent: String?,
        textHeight: Double?,
    ) {
        runEngineOp("Geometry updated") {
            engine.updateEntityGeometry(entityId, p1, p2, radius, textContent, textHeight)
        }
    }

    fun eraseSelectedEntity() {
        runEngineOp("Erased") { engine.eraseSelected() }
        _uiState.update { it.copy(showPropertiesSheet = false, selectedProps = null) }
    }

    // ---- External Intent Handling ----

    fun handleExternalFileIntent(context: Context, uri: Uri) {
        if (_uiState.value.stats.dirty) {
            _uiState.update { it.copy(pendingExternalUri = uri) }
        } else {
            openDocument(context, uri)
        }
    }

    fun discardAndOpenPendingExternal(context: Context) {
        val uri = _uiState.value.pendingExternalUri ?: return
        _uiState.update { it.copy(pendingExternalUri = null) }
        openDocument(context, uri)
    }

    fun clearPendingExternal(): Uri? {
        val uri = _uiState.value.pendingExternalUri
        _uiState.update { it.copy(pendingExternalUri = null) }
        return uri
    }

    // ---- SAF File I/O (acadrust DXF / DWG) ----

    fun openDocument(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Opening CAD file...") }
            try {
                val displayName = queryDisplayName(context, uri)
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "drawing.dxf"
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
                val looksDwg = displayName.lowercase().endsWith(".dwg") ||
                    uri.path.orEmpty().lowercase().endsWith(".dwg") ||
                    mime.contains("dwg") || mime.contains("acad")
                val ext = if (looksDwg) ".dwg" else ".dxf"
                val tmp = withContext(Dispatchers.IO) {
                    val f = File(context.cacheDir, "import_${System.currentTimeMillis()}$ext")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        f.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Cannot open input stream")
                    f
                }
                val summary = withContext(Dispatchers.IO) {
                    engine.loadFile(tmp.absolutePath)
                }
                tmp.delete()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeDocumentName = displayName,
                        activeDocumentIsDwg = ext == ".dwg",
                        statusMessage = "Loaded ${summary.entitiesCount} entities (${summary.format})",
                    )
                }
                refreshAll()
                zoomExtents()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Open failed: ${e.message}")
                }
            }
        }
    }

    fun saveDocument(context: Context, uri: Uri, forceDxf: Boolean, onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            val state = _uiState.value
            val ext = if (forceDxf) ".dxf" else ".dwg"
            _uiState.update { it.copy(isBusy = true, statusMessage = "Saving ${ext.uppercase()}...") }
            try {
                val tmp = File(context.cacheDir, "export_${System.currentTimeMillis()}$ext")
                val summary = withContext(Dispatchers.IO) {
                    engine.saveFile(tmp.absolutePath, state.exportVersion, forceDxf)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                        tmp.inputStream().use { input -> input.copyTo(output) }
                    } ?: error("Cannot open output stream")
                }
                tmp.delete()
                val savedName = queryDisplayName(context, uri) ?: state.activeDocumentName
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeDocumentName = savedName,
                        activeDocumentIsDwg = !forceDxf,
                        statusMessage = "Saved ${summary.entitiesCount} entities as ${summary.format}",
                    )
                }
                refreshStatsAndLayers()
                onSaved?.invoke()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Save failed: ${e.message}")
                }
            }
        }
    }

    fun newDocument() {
        engine.resetDocument()
        _uiState.update {
            it.copy(
                activeDocumentName = "Drawing1.dwg",
                activeDocumentIsDwg = false,
                command = ActiveCommandState(),
                selectedProps = null,
                showPropertiesSheet = false,
                statusMessage = "New 2D drawing",
            )
        }
        refreshAll()
        zoomExtents()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // ---- Helpers ----

    private fun runEngineOp(successMessage: String? = null, block: () -> Unit) {
        try {
            block()
            if (successMessage != null) {
                _uiState.update { it.copy(statusMessage = successMessage) }
            }
        } catch (e: CadException) {
            _uiState.update { it.copy(statusMessage = e.message ?: "CAD error") }
        }
        refreshAll()
    }

    // ---- Text Style Manager (STYLE / ST) ----

    fun setTextStyleDialogOpen(open: Boolean) {
        _uiState.update { it.copy(showTextStyleDialog = open) }
    }

    fun upsertTextStyle(style: CadTextStyle) {
        runEngineOp("Text style '${style.name}' saved") {
            engine.upsertTextStyle(style)
        }
    }

    fun setActiveTextStyle(name: String) {
        runEngineOp("Active text style: $name") {
            engine.setActiveTextStyle(name)
        }
    }

    fun deleteTextStyle(name: String) {
        runEngineOp("Deleted text style '$name'") {
            engine.deleteTextStyle(name)
        }
    }

    fun setEntityTextStyle(entityId: ULong, styleName: String) {
        runEngineOp("Text style set to '$styleName'") {
            engine.setEntityTextStyle(entityId, styleName)
        }
    }

    // ---- Dimension Style Manager (DIMSTYLE / D) ----

    fun setDimStyleDialogOpen(open: Boolean) {
        _uiState.update { it.copy(showDimStyleDialog = open) }
    }

    fun upsertDimStyle(style: CadDimStyle) {
        runEngineOp("Dimension style '${style.name}' saved") {
            engine.upsertDimStyle(style)
        }
    }

    fun setActiveDimStyle(name: String) {
        runEngineOp("Active dimension style: $name") {
            engine.setActiveDimStyle(name)
        }
    }

    fun deleteDimStyle(name: String) {
        runEngineOp("Deleted dimension style '$name'") {
            engine.deleteDimStyle(name)
        }
    }

    fun setEntityDimStyle(entityId: ULong, styleName: String) {
        runEngineOp("Dimension style set to '$styleName'") {
            engine.setEntityDimStyle(entityId, styleName)
        }
    }

    // -------------------------------------------------------------------------
    // Page Setup & Plot (Vector PDF Export & Printing)
    // -------------------------------------------------------------------------

    fun openPlotDialog() {
        _uiState.update { it.copy(showPlotDialog = true, pageSetup = engine.getPageSetup()) }
    }

    fun dismissPlotDialog() {
        _uiState.update { it.copy(showPlotDialog = false) }
    }

    fun updatePageSetup(setup: PageSetup, persistAsDefault: Boolean = false) {
        engine.setPageSetup(setup)
        if (persistAsDefault) {
            saveDefaultPageSetup(setup)
        }
        _uiState.update {
            it.copy(
                pageSetup = setup,
                statusMessage = if (persistAsDefault) "Page setup saved as default" else null,
            )
        }
    }

    fun startPlotWindowPick(currentSetup: PageSetup) {
        engine.setPageSetup(currentSetup)
        _uiState.update {
            it.copy(
                pageSetup = currentSetup,
                showPlotDialog = false,
                command = ActiveCommandState(
                    tool = DraftingTool.PLOT_WINDOW,
                    statusPrompt = DraftingTool.PLOT_WINDOW.shortHint,
                ),
            )
        }
    }

    fun getDocumentBounds(): Bounds2D? = engine.getDocumentBounds()

    fun getDisplayBounds(): Bounds2D = _uiState.value.viewport.visibleWorldBounds(padPx = 0f)

    fun buildPlotBufferForSetup(setup: PageSetup): RenderBuffer {
        val extents = engine.getDocumentBounds()
        val display = getDisplayBounds()
        val transform = CadPlotMath.computePlotTransform(setup, extents, display)
        val b = if (setup.plotArea == PlotArea.WINDOW) {
            val minX = minOf(setup.windowMin.x, setup.windowMax.x)
            val maxX = maxOf(setup.windowMin.x, setup.windowMax.x)
            val minY = minOf(setup.windowMin.y, setup.windowMax.y)
            val maxY = maxOf(setup.windowMin.y, setup.windowMax.y)
            if (maxX - minX > 1e-6 && maxY - minY > 1e-6) {
                Bounds2D(minX, minY, maxX, maxY)
            } else {
                transform.plotBounds
            }
        } else {
            transform.plotBounds
        }
        return engine.buildPlotBuffer(b.minX, b.minY, b.maxX, b.maxY, transform.worldUnitsPerMm)
    }

    // -------------------------------------------------------------------------
    // What's New Launch Dialog
    // -------------------------------------------------------------------------

    fun openWhatsNewDialog() {
        _uiState.update { it.copy(showWhatsNewDialog = true) }
    }

    fun dismissWhatsNewDialog() {
        prefs.edit().putInt("last_seen_version_code", BuildConfig.VERSION_CODE).apply()
        _uiState.update { it.copy(showWhatsNewDialog = false) }
    }

    // -------------------------------------------------------------------------
    // Custom Font Import Notification
    // -------------------------------------------------------------------------

    fun notifyFontImported(name: String?) {
        if (name != null) {
            _uiState.update {
                it.copy(
                    fontRevision = it.fontRevision + 1,
                    statusMessage = "Imported font: $name",
                )
            }
            refreshRenderBuffer()
        } else {
            _uiState.update { it.copy(statusMessage = "Failed to import font (use a valid .ttf or .otf file)") }
        }
    }

    // -------------------------------------------------------------------------
    // Leader / MultiLeader (LE)
    // -------------------------------------------------------------------------

    fun undoLeaderPoint() {
        _uiState.update { state ->
            val cmd = state.command
            if (cmd.tool == DraftingTool.LEADER && cmd.points.isNotEmpty()) {
                val dropped = cmd.points.dropLast(1)
                state.copy(
                    command = cmd.copy(
                        points = dropped,
                        statusPrompt = if (dropped.isEmpty()) DraftingTool.LEADER.shortHint else "${dropped.size} pts",
                    ),
                )
            } else {
                state
            }
        }
    }

    fun openLeaderDialog() {
        val pts = _uiState.value.command.points
        if (pts.size < 2) return
        _uiState.update { it.copy(showLeaderDialog = true, pendingLeaderPoints = pts) }
    }

    fun dismissLeaderDialog() {
        _uiState.update { it.copy(showLeaderDialog = false) }
    }

    fun submitLeader(
        text: String,
        height: Double,
        arrowType: DimArrowType,
        arrowSize: Double,
        landingLength: Double,
        fontName: String?,
        isBold: Boolean?,
        isItalic: Boolean?,
        textPlacement: LeaderTextPlacement,
    ) {
        prefs.edit().putString("last_leader_text_placement", textPlacement.name).apply()
        val pts = _uiState.value.pendingLeaderPoints.ifEmpty { _uiState.value.command.points }
        if (pts.size >= 2) {
            runEngineOp("Leader created") {
                engine.addLeader(pts, landingLength, text, height, arrowType, arrowSize, fontName, isBold, isItalic, textPlacement)
            }
        }
        _uiState.update {
            it.copy(
                showLeaderDialog = false,
                pendingLeaderPoints = emptyList(),
                lastUsedTextHeight = height.coerceAtLeast(0.01),
                lastLeaderTextPlacement = textPlacement,
                command = ActiveCommandState(tool = DraftingTool.LEADER, statusPrompt = DraftingTool.LEADER.shortHint),
            )
        }
    }

    fun updateLeaderProperties(
        id: ULong,
        text: String,
        height: Double,
        arrowType: DimArrowType,
        arrowSize: Double,
        landingLength: Double,
        fontName: String?,
        isBold: Boolean?,
        isItalic: Boolean?,
        textPlacement: LeaderTextPlacement,
    ) {
        runEngineOp("Leader updated") {
            engine.updateLeaderProperties(id, text, height, arrowType, arrowSize, landingLength, fontName, isBold, isItalic, textPlacement)
        }
    }

    fun updateDimensionTextLayout(
        id: ULong,
        placementV: DimTextVertical?,
        textAligned: Boolean?,
    ) {
        runEngineOp("Dimension layout updated") {
            engine.updateDimensionTextLayout(id, placementV, textAligned)
        }
    }

    fun setLastExportedPdfUri(uri: Uri?, statusMessage: String?) {
        _uiState.update {
            it.copy(
                lastExportedPdfUri = uri,
                statusMessage = statusMessage,
            )
        }
    }

    private fun loadDefaultPageSetup(): PageSetup {
        val paper = prefs.getString("plot_paper_size", null)
            ?.let { runCatching { PaperSize.valueOf(it) }.getOrNull() } ?: PaperSize.A4
        val orientation = prefs.getString("plot_orientation", null)
            ?.let { runCatching { PlotOrientation.valueOf(it) }.getOrNull() } ?: PlotOrientation.LANDSCAPE
        val area = prefs.getString("plot_area", null)
            ?.let { runCatching { PlotArea.valueOf(it) }.getOrNull() } ?: PlotArea.EXTENTS
        val fitToPaper = prefs.getBoolean("plot_fit_to_paper", true)
        val unit = prefs.getString("plot_drawing_unit", null)
            ?.let { runCatching { DrawingUnit.valueOf(it) }.getOrNull() } ?: DrawingUnit.MILLIMETERS
        val scaleNum = prefs.getFloat("plot_scale_num", 1.0f).toDouble().takeIf { it > 0.0 } ?: 1.0
        val scaleDen = prefs.getFloat("plot_scale_den", 100.0f).toDouble().takeIf { it > 0.0 } ?: 100.0
        val centerPlot = prefs.getBoolean("plot_center", true)
        val marginMm = prefs.getFloat("plot_margin_mm", 10.0f).toDouble().coerceIn(0.0, 100.0)
        val style = prefs.getString("plot_style", null)
            ?.let { runCatching { PlotStyle.valueOf(it) }.getOrNull() } ?: PlotStyle.MONOCHROME
        val plotLineweights = prefs.getBoolean("plot_lineweights", true)
        val plotSheetBorder = prefs.getBoolean("plot_sheet_border", false)
        return PageSetup(
            paperSize = paper,
            orientation = orientation,
            plotArea = if (area == PlotArea.WINDOW) PlotArea.EXTENTS else area,
            windowMin = Point2D(0.0, 0.0),
            windowMax = Point2D(0.0, 0.0),
            fitToPaper = fitToPaper,
            drawingUnit = unit,
            scaleNumeratorMm = scaleNum,
            scaleDenominatorUnits = scaleDen,
            centerPlot = centerPlot,
            marginMm = marginMm,
            plotStyle = style,
            plotLineweights = plotLineweights,
            plotSheetBorder = plotSheetBorder,
        )
    }

    private fun saveDefaultPageSetup(setup: PageSetup) {
        prefs.edit()
            .putString("plot_paper_size", setup.paperSize.name)
            .putString("plot_orientation", setup.orientation.name)
            .putString("plot_area", if (setup.plotArea == PlotArea.WINDOW) PlotArea.EXTENTS.name else setup.plotArea.name)
            .putBoolean("plot_fit_to_paper", setup.fitToPaper)
            .putString("plot_drawing_unit", setup.drawingUnit.name)
            .putFloat("plot_scale_num", setup.scaleNumeratorMm.toFloat())
            .putFloat("plot_scale_den", setup.scaleDenominatorUnits.toFloat())
            .putBoolean("plot_center", setup.centerPlot)
            .putFloat("plot_margin_mm", setup.marginMm.toFloat())
            .putString("plot_style", setup.plotStyle.name)
            .putBoolean("plot_lineweights", setup.plotLineweights)
            .putBoolean("plot_sheet_border", setup.plotSheetBorder)
            .apply()
    }

    private fun refreshAll() {
        refreshStatsAndLayers()
        refreshRenderBuffer()
    }

    private fun refreshStatsAndLayers() {
        val stats = engine.getStats()
        val layers = engine.listLayers()
        val blocks = engine.listBlocks()
        val textStyles = engine.listTextStyles()
        val activeTextStyle = engine.getActiveTextStyle()
        val dimStyles = engine.listDimStyles()
        val activeDimStyle = engine.getActiveDimStyle()
        val props = engine.getSelectedProperties()
        val setup = engine.getPageSetup()
        _uiState.update {
            it.copy(
                stats = stats,
                layers = layers,
                blocks = blocks,
                textStyles = textStyles,
                activeTextStyle = activeTextStyle,
                dimStyles = dimStyles,
                activeDimStyle = activeDimStyle,
                selectedProps = props,
                pageSetup = setup,
            )
        }
    }

    private fun refreshRenderBuffer() {
        val vp = _uiState.value.viewport
        val b = vp.visibleWorldBounds(padPx = 24f)
        val buf = engine.getRenderBuffer(b.minX, b.minY, b.maxX, b.maxY, vp.worldPerPx)
        _uiState.update { it.copy(renderBuffer = buf) }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private fun pointInPolygon(pt: Point2D, poly: List<Point2D>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            val intersect = ((pi.y > pt.y) != (pj.y > pt.y)) &&
                (pt.x < (pj.x - pi.x) * (pt.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-12 } ?: 1e-12) + pi.x)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    private fun pointInHatchLoop(pt: Point2D, b: HatchBoundary): Boolean =
        pointInPolygon(pt, b.outerLoop) && b.islands.none { pointInPolygon(pt, it) }

    private fun sameHatchBoundary(a: HatchBoundary, b: HatchBoundary): Boolean {
        if (a.outerLoop.size != b.outerLoop.size || a.islands.size != b.islands.size) return false
        val ca = Point2D(a.outerLoop.map { it.x }.average(), a.outerLoop.map { it.y }.average())
        val cb = Point2D(b.outerLoop.map { it.x }.average(), b.outerLoop.map { it.y }.average())
        return hypot(ca.x - cb.x, ca.y - cb.y) < 1e-2
    }

    // ---- Raster Image Attach (IMAGEATTACH / IMAGE / ATTACH) ----

    fun requestAttachImage() {
        _uiState.update {
            it.copy(
                relinkTargetImageId = null,
                imagePickerRequestId = it.imagePickerRequestId + 1,
            )
        }
    }

    fun requestRelinkImage(entityId: ULong) {
        _uiState.update {
            it.copy(
                relinkTargetImageId = entityId,
                imagePickerRequestId = it.imagePickerRequestId + 1,
            )
        }
    }

    fun defaultAttachImageWidth(): Double {
        val b = getDisplayBounds()
        return com.s25cad.image.CadImageMath.defaultAttachWidth(b.maxX - b.minX)
    }

    fun onImagePicked(info: com.s25cad.image.ImportedImageInfo) {
        val relinkId = _uiState.value.relinkTargetImageId
        if (relinkId != null) {
            val props = _uiState.value.selectedProps?.takeIf { it.id == relinkId }
                ?: runCatching { engine.getSelectedProperties()?.takeIf { it.id == relinkId } }.getOrNull()
            if (props != null) {
                updateRasterImageProperties(
                    id = relinkId,
                    insertion = props.p1,
                    width = props.imageWidth ?: 10.0,
                    height = props.imageHeight ?: 10.0,
                    rotationRad = props.imageRotationRad ?: 0.0,
                    fade = props.imageFade ?: 0f,
                    showImage = props.imageShowImage ?: true,
                    showBorder = props.imageShowBorder ?: true,
                    drawOrder = props.imageDrawOrder ?: -10,
                    imagePath = info.storedName,
                )
            }
            _uiState.update {
                it.copy(
                    relinkTargetImageId = null,
                    statusMessage = "Relinked image: ${info.displayName}",
                )
            }
            return
        }
        _uiState.update { it.copy(pendingAttachImageInfo = info) }
    }

    fun dismissImageAttachDialog() {
        _uiState.update { it.copy(pendingAttachImageInfo = null) }
    }

    fun confirmImageAttach(req: com.s25cad.ui.controls.ImageAttachRequest) {
        if (!req.specifyInsertionOnScreen && !req.specifyScaleOnScreen && !req.specifyRotationOnScreen) {
            commitRasterImage(
                req = req,
                insertion = Point2D(req.insertionX, req.insertionY),
                width = req.worldWidth,
                height = req.worldHeight,
                rotationRad = Math.toRadians(req.rotationDeg),
            )
            _uiState.update { it.copy(pendingAttachImageInfo = null, pendingImageAttachRequest = null) }
            return
        }
        val initPts = if (!req.specifyInsertionOnScreen) {
            listOf(Point2D(req.insertionX, req.insertionY))
        } else {
            emptyList()
        }
        val prompt = if (initPts.isEmpty()) {
            "Tap insertion corner for ${req.imageInfo.displayName}"
        } else if (req.specifyScaleOnScreen) {
            "Tap opposite corner to set image width"
        } else {
            "Tap angle point to set image rotation"
        }
        _uiState.update {
            it.copy(
                pendingAttachImageInfo = null,
                pendingImageAttachRequest = req,
                command = ActiveCommandState(
                    tool = DraftingTool.IMAGE_PLACE,
                    points = initPts,
                    statusPrompt = prompt,
                ),
            )
        }
    }

    private fun handleImagePlaceTap(pt: Point2D) {
        val req = _uiState.value.pendingImageAttachRequest ?: run {
            cancelCommand()
            return
        }
        val cmd = _uiState.value.command
        val aspect = if (req.imageInfo.heightPx > 0) {
            req.imageInfo.widthPx.toDouble() / req.imageInfo.heightPx.toDouble()
        } else {
            1.0
        }
        if (cmd.points.isEmpty()) {
            if (!req.specifyScaleOnScreen && !req.specifyRotationOnScreen) {
                commitRasterImage(
                    req = req,
                    insertion = pt,
                    width = req.worldWidth,
                    height = req.worldHeight,
                    rotationRad = Math.toRadians(req.rotationDeg),
                )
                _uiState.update {
                    it.copy(
                        pendingImageAttachRequest = null,
                        command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
                    )
                }
            } else {
                val nextPrompt = if (req.specifyScaleOnScreen) {
                    "Tap opposite corner to set image size"
                } else {
                    "Tap angle point to set image rotation"
                }
                _uiState.update {
                    it.copy(command = cmd.copy(points = listOf(pt), statusPrompt = nextPrompt))
                }
            }
        } else {
            val ins = cmd.points.first()
            val dx = pt.x - ins.x
            val dy = pt.y - ins.y
            val dist = kotlin.math.hypot(dx, dy)
            val width = if (req.specifyScaleOnScreen) {
                kotlin.math.abs(dx).takeIf { it > 1e-4 } ?: dist.takeIf { it > 1e-4 } ?: req.worldWidth
            } else {
                req.worldWidth
            }
            val height = if (req.specifyScaleOnScreen) {
                (width / aspect).coerceAtLeast(1e-4)
            } else {
                req.worldHeight
            }
            val rotRad = if (req.specifyRotationOnScreen && dist > 1e-4) {
                kotlin.math.atan2(dy, dx)
            } else {
                Math.toRadians(req.rotationDeg)
            }
            val finalIns = if (req.specifyScaleOnScreen && !req.specifyRotationOnScreen) {
                Point2D(minOf(ins.x, pt.x), minOf(ins.y, pt.y))
            } else {
                ins
            }
            commitRasterImage(req, finalIns, width, height, rotRad)
            _uiState.update {
                it.copy(
                    pendingImageAttachRequest = null,
                    command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
                )
            }
        }
    }

    private fun commitRasterImage(
        req: com.s25cad.ui.controls.ImageAttachRequest,
        insertion: Point2D,
        width: Double,
        height: Double,
        rotationRad: Double,
    ) {
        val prevLayer = _uiState.value.stats.activeLayerId
        runEngineOp("Attached image: ${req.imageInfo.displayName}") {
            if (req.layerId != prevLayer) {
                runCatching { engine.setActiveLayer(req.layerId) }
            }
            try {
                engine.addRasterImage(
                    imagePath = req.imageInfo.storedName,
                    insertion = insertion,
                    width = width,
                    height = height,
                    rotationRad = rotationRad,
                    widthPx = req.imageInfo.widthPx.toUInt(),
                    heightPx = req.imageInfo.heightPx.toUInt(),
                    fade = req.fade,
                    showBorder = req.showBorder,
                    drawOrder = req.drawOrder,
                )
            } finally {
                if (req.layerId != prevLayer) {
                    runCatching { engine.setActiveLayer(prevLayer) }
                }
            }
        }
    }

    fun updateRasterImageProperties(
        id: ULong,
        insertion: Point2D,
        width: Double,
        height: Double,
        rotationRad: Double,
        fade: Float,
        showImage: Boolean,
        showBorder: Boolean,
        drawOrder: Int,
        imagePath: String,
    ) {
        runEngineOp("Updated image properties") {
            engine.updateRasterImageProperties(
                id = id,
                insertion = insertion,
                width = width,
                height = height,
                rotationRad = rotationRad,
                fade = fade,
                showImage = showImage,
                showBorder = showBorder,
                drawOrder = drawOrder,
                imagePath = imagePath,
            )
        }
    }

    fun setEntityDrawOrder(ids: List<ULong>, drawOrder: Int) {
        runEngineOp(if (drawOrder < 0) "Sent to Back" else "Brought to Front") {
            engine.setEntityDrawOrder(ids, drawOrder)
        }
    }
}
