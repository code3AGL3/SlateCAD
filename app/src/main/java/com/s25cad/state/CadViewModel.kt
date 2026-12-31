package com.s25cad.state

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.s25cad.core.CadEngine
import com.s25cad.core.CadException
import com.s25cad.core.CadFileVersion
import com.s25cad.core.DocumentStats
import com.s25cad.core.EntityProperties
import com.s25cad.core.Layer
import com.s25cad.core.Point2D
import com.s25cad.core.RenderBuffer
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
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
import kotlin.math.atan2
import kotlin.math.hypot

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
        osnapMask = 0x1Fu,
        units = UnitSystem.MILLIMETERS,
        dirty = false,
    ),
    val layers: List<Layer> = emptyList(),
    val command: ActiveCommandState = ActiveCommandState(),
    val activeSnap: SnapResult? = null,
    val selectedProps: EntityProperties? = null,
    val activeDocumentName: String = "Drawing1.dwg",
    val activeDocumentIsDwg: Boolean = false,
    val showLayersSheet: Boolean = false,
    val showPropertiesSheet: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showTextPromptAt: Point2D? = null,
    val numericDialogMode: NumericInputMode? = null,
    val radialMenuCenter: Pair<Float, Float>? = null,
    val radialPrimaryAction: RadialAction? = null, // null => open quick radial menu
    val statusMessage: String? = null,
    val isBusy: Boolean = false,
    val exportVersion: CadFileVersion = CadFileVersion.R2018,
    val showGrid: Boolean = true,
    val hoverWorldCoords: Point2D? = null,
    val commandPromptHistory: String = "Command:",
)

class CadViewModel(application: Application) : AndroidViewModel(application) {

    private val engine: CadEngine = CadEngine()

    private val _uiState = MutableStateFlow(CadUiState())
    val uiState: StateFlow<CadUiState> = _uiState.asStateFlow()

    private var viewportMeasured = false
    private var pendingZoomExtents = false

    init {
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
        _uiState.update {
            it.copy(
                command = ActiveCommandState(tool = tool, statusPrompt = tool.shortHint),
                activeSnap = null,
                radialMenuCenter = null,
                statusMessage = null,
            )
        }
        if (tool != DraftingTool.SELECT) {
            _uiState.update { it.copy(showPropertiesSheet = false) }
        }
    }

    fun cancelCommand() {
        engine.clearSelection()
        _uiState.update {
            it.copy(
                command = ActiveCommandState(tool = DraftingTool.SELECT, statusPrompt = DraftingTool.SELECT.shortHint),
                activeSnap = null,
                selectedProps = null,
                showPropertiesSheet = false,
                radialMenuCenter = null,
                showTextPromptAt = null,
                numericDialogMode = null,
            )
        }
        refreshAll()
    }

    fun confirmCommand() {
        val cmd = _uiState.value.command
        when (cmd.tool) {
            DraftingTool.POLYLINE -> {
                if (cmd.points.size >= 2) {
                    runEngineOp("Polyline created") {
                        engine.addPolyline(cmd.points, closed = false)
                    }
                }
                _uiState.update {
                    it.copy(command = ActiveCommandState(tool = DraftingTool.POLYLINE, statusPrompt = DraftingTool.POLYLINE.shortHint))
                }
            }
            else -> cancelCommand()
        }
    }

    fun closePolyline() {
        val cmd = _uiState.value.command
        if (cmd.tool == DraftingTool.POLYLINE && cmd.points.size >= 3) {
            runEngineOp("Closed polyline created") {
                engine.addPolyline(cmd.points, closed = true)
            }
            _uiState.update {
                it.copy(command = ActiveCommandState(tool = DraftingTool.POLYLINE, statusPrompt = DraftingTool.POLYLINE.shortHint))
            }
        }
    }

    /** Compute effective drafting point applying OSNAP, Ortho, and numeric polar lock. */
    fun resolveDraftingPoint(rawWorld: Point2D): Pair<Point2D, SnapResult?> {
        val state = _uiState.value
        val tolWorld = 24.0 * state.viewport.worldPerPx
        val snap = engine.querySnap(rawWorld, tolWorld, state.command.basePoint)
        var pt = snap?.point ?: rawWorld
        val base = state.command.basePoint
        if (base != null && snap == null) {
            pt = engine.applyOrthoPoint(base, pt)
            if (state.command.lockedLength != null || state.command.lockedAngleDeg != null) {
                pt = DraftingOverlays.applyPolarLock(
                    base = base,
                    cursor = pt,
                    length = state.command.lockedLength,
                    angleDeg = state.command.lockedAngleDeg,
                )
            }
        }
        if (state.activeSnap != snap) {
            _uiState.update { it.copy(activeSnap = snap) }
        }
        return pt to snap
    }

    fun onHoverExit() {
        if (_uiState.value.activeSnap != null) {
            _uiState.update { it.copy(activeSnap = null) }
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
                val hit = engine.selectAt(rawWorld, tolWorld, additive = false)
                val props = if (hit != null) engine.getSelectedProperties() else null
                _uiState.update {
                    it.copy(
                        selectedProps = props,
                        showPropertiesSheet = props != null,
                    )
                }
                refreshAll()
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
                        val textH = (14.0 * state.viewport.worldPerPx).coerceAtLeast(2.5)
                        runEngineOp("Dimension placed") { engine.addDimension(p1, p2, pt, aligned, textH) }
                        _uiState.update { it.copy(command = ActiveCommandState(tool = cmd.tool, statusPrompt = cmd.tool.shortHint)) }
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
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = false)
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
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = false)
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
                    val hit = engine.selectAt(rawWorld, tolWorld, additive = false)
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
        }
    }

    fun submitTextEntity(content: String, height: Double) {
        val pos = _uiState.value.showTextPromptAt ?: return
        _uiState.update { it.copy(showTextPromptAt = null) }
        if (content.isNotBlank()) {
            runEngineOp("Text added") { engine.addText(pos, content.trim(), height.coerceAtLeast(1.0), 0.0) }
        }
    }

    fun dismissTextPrompt() {
        _uiState.update { it.copy(showTextPromptAt = null) }
    }

    // ---- Numeric Input Chip ----

    fun openNumericDialog(mode: NumericInputMode) {
        _uiState.update { it.copy(numericDialogMode = mode) }
    }

    fun dismissNumericDialog() {
        _uiState.update { it.copy(numericDialogMode = null) }
    }

    fun applyNumericInput(mode: NumericInputMode, value: Double) {
        _uiState.update { state ->
            val cmd = state.command
            when (mode) {
                NumericInputMode.LENGTH -> state.copy(
                    command = cmd.copy(lockedLength = value.coerceAtLeast(0.001)),
                    numericDialogMode = null,
                    statusMessage = "Length locked: $value",
                )
                NumericInputMode.RADIUS -> {
                    if (cmd.tool == DraftingTool.CIRCLE && cmd.points.isNotEmpty() && value > 0.0) {
                        val c = cmd.points.first()
                        viewModelScope.launch {
                            runEngineOp("Circle R=$value created") { engine.addCircle(c, value) }
                        }
                        state.copy(
                            command = ActiveCommandState(tool = DraftingTool.CIRCLE, statusPrompt = DraftingTool.CIRCLE.shortHint),
                            numericDialogMode = null,
                        )
                    } else {
                        state.copy(
                            command = cmd.copy(lockedLength = value.coerceAtLeast(0.001)),
                            numericDialogMode = null,
                        )
                    }
                }
                NumericInputMode.ANGLE -> state.copy(
                    command = cmd.copy(lockedAngleDeg = value),
                    numericDialogMode = null,
                    statusMessage = "Angle locked: $value°",
                )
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
            }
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
        _uiState.update { it.copy(statusMessage = if (next) "Ortho ON" else "Ortho OFF") }
        refreshStatsAndLayers()
    }

    fun toggleOsnap() {
        val next = !_uiState.value.stats.osnapEnabled
        engine.setOsnapEnabled(next)
        _uiState.update { it.copy(statusMessage = if (next) "OSNAP ON" else "OSNAP OFF") }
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

    /** Parse AutoCAD-style command line entries: tool aliases, coordinates (x,y), or numeric values. */
    fun submitCommandLineInput(rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) {
            confirmCommand()
            return
        }
        val lower = text.lowercase().replace(Regex("\\s+"), " ")
        val state = _uiState.value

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

        // 2. Single numeric value for active tool (length/radius/offset/fillet/angle)
        val num = text.toDoubleOrNull()
        if (num != null && num.isFinite()) {
            val mode = when (state.command.tool) {
                DraftingTool.CIRCLE -> NumericInputMode.RADIUS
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
            "pl", "pline", "polyline" -> selectTool(DraftingTool.POLYLINE)
            "rec", "rect", "rectangle" -> selectTool(DraftingTool.RECTANGLE)
            "c", "circle" -> {
                if (state.command.tool == DraftingTool.POLYLINE && state.command.points.size >= 3) {
                    closePolyline()
                } else {
                    selectTool(DraftingTool.CIRCLE)
                }
            }
            "a", "arc" -> selectTool(DraftingTool.ARC)
            "t", "text", "dt", "mtext" -> selectTool(DraftingTool.TEXT)
            "m", "move" -> selectTool(DraftingTool.MOVE)
            "co", "cp", "copy" -> selectTool(DraftingTool.COPY)
            "ro", "rotate" -> selectTool(DraftingTool.ROTATE)
            "mi", "mirror" -> selectTool(DraftingTool.MIRROR)
            "o", "offset" -> selectTool(DraftingTool.OFFSET)
            "tr", "trim" -> selectTool(DraftingTool.TRIM)
            "ex", "extend" -> selectTool(DraftingTool.EXTEND)
            "f", "fillet" -> selectTool(DraftingTool.FILLET)
            "e", "erase", "del" -> selectTool(DraftingTool.ERASE)
            "dim", "dli", "dimlin" -> selectTool(DraftingTool.DIM_LINEAR)
            "dal", "dimaln" -> selectTool(DraftingTool.DIM_ALIGNED)
            "u", "undo" -> undo()
            "redo" -> redo()
            "z", "z e", "ze", "zoom", "fit" -> zoomExtents()
            "grid" -> toggleGrid()
            "ortho" -> toggleOrtho()
            "osnap", "snap" -> toggleOsnap()
            "la", "layer", "layers" -> setLayersSheetOpen(true)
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

    fun addLayer(name: String, colorArgb: UInt, lineweightMm: Float) {
        runEngineOp("Layer '$name' created") {
            engine.addLayer(name, colorArgb, lineweightMm)
        }
    }

    fun updateLayer(layer: Layer) {
        runEngineOp { engine.updateLayer(layer) }
    }

    fun removeLayer(layerId: UInt) {
        runEngineOp("Layer deleted") { engine.removeLayer(layerId) }
    }

    fun setActiveLayer(layerId: UInt) {
        runEngineOp { engine.setActiveLayer(layerId) }
    }

    // ---- Properties Editing ----

    fun updateEntityStyle(entityId: ULong, layerId: UInt, colorOverride: UInt?, lineweightOverride: Float?) {
        runEngineOp("Properties updated") {
            engine.updateEntityStyle(entityId, layerId, colorOverride, lineweightOverride)
        }
    }

    fun updateEntityGeometry(entityId: ULong, p1: Point2D, p2: Point2D?, radius: Double?, textContent: String?) {
        runEngineOp("Geometry updated") {
            engine.updateEntityGeometry(entityId, p1, p2, radius, textContent)
        }
    }

    fun eraseSelectedEntity() {
        runEngineOp("Erased") { engine.eraseSelected() }
        _uiState.update { it.copy(showPropertiesSheet = false, selectedProps = null) }
    }

    // ---- SAF File I/O (acadrust DXF / DWG) ----

    fun openDocument(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Opening CAD file...") }
            try {
                val displayName = queryDisplayName(context, uri) ?: "drawing.dxf"
                val ext = if (displayName.lowercase().endsWith(".dwg")) ".dwg" else ".dxf"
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

    private fun refreshAll() {
        refreshStatsAndLayers()
        refreshRenderBuffer()
    }

    private fun refreshStatsAndLayers() {
        val stats = engine.getStats()
        val layers = engine.listLayers()
        val props = engine.getSelectedProperties()
        _uiState.update { it.copy(stats = stats, layers = layers, selectedProps = props) }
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
}
