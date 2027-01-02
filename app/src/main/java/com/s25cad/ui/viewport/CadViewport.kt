package com.s25cad.ui.viewport

import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.s25cad.core.Point2D
import com.s25cad.core.RenderBuffer
import com.s25cad.core.SnapKind
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.DraftingOverlays.drawBlockGhostPreview
import com.s25cad.ui.viewport.DraftingOverlays.drawGrid
import com.s25cad.ui.viewport.DraftingOverlays.drawHatchPreview
import com.s25cad.ui.viewport.DraftingOverlays.drawOtrackOverlay
import com.s25cad.ui.viewport.DraftingOverlays.drawPolarTrackingRay
import com.s25cad.ui.viewport.DraftingOverlays.drawRubberBand
import com.s25cad.ui.viewport.DraftingOverlays.drawSelectionBox
import com.s25cad.ui.viewport.DraftingOverlays.drawStylusCrosshair
import com.s25cad.ui.viewport.DraftingOverlays.drawUcsIcon
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.hypot

private const val TWO_TO_ONE_GRACE_MS = 80L
private const val FINGER_DRAW_DISAMBIG_MS = 24L
private const val FINGER_TAP_SLOP_PX = 10f
private const val MIN_PINCH_SPAN_PX = 12f
private const val CANONICAL_TEXT_PX = 64f
private const val MAX_TEXT_WRAP_CACHE_ENTRIES = 4096

// Cached dash patterns matching Rust LineTypeKind::code(): 0=Continuous, 1=Dashed, 2=Center, 3=Hidden, 4=DashDot
private val LinetypeEffects: Array<PathEffect?> = arrayOf(
    null,
    PathEffect.dashPathEffect(floatArrayOf(18f, 10f), 0f),
    PathEffect.dashPathEffect(floatArrayOf(28f, 8f, 6f, 8f), 0f),
    PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f),
    PathEffect.dashPathEffect(floatArrayOf(18f, 8f, 3f, 8f), 0f),
)

private data class TextWrapKey(
    val content: String,
    val height: Float,
    val wrapWidth: Float,
    val fontName: String,
    val isBold: Boolean,
    val isItalic: Boolean,
    val widthFactor: Float,
    val obliqueAngleDeg: Float,
)

private data class FingerGestureState(
    val activeIds: Set<Int> = emptySet(),
    val prevCentroid: Offset? = null,
    val prevSpan: Float? = null,
    val panResumeAfterMs: Long = 0L,
    val drawActive: Boolean = false,
    val drawPendingDownMs: Long = 0L,
    val drawStartPos: Offset? = null,
    val suppressedUntilAllUp: Boolean = false,
)

private data class FingerSample(
    val ids: Set<Int>,
    val centroid: Offset?,
    val span: Float?,
)

private fun sampleActiveFingers(event: MotionEvent): FingerSample {
    val action = event.actionMasked
    val ignoredIdx = if (
        action == MotionEvent.ACTION_POINTER_UP ||
        action == MotionEvent.ACTION_UP ||
        action == MotionEvent.ACTION_CANCEL
    ) {
        event.actionIndex
    } else {
        -1
    }

    val ids = mutableSetOf<Int>()
    var sumX = 0.0
    var sumY = 0.0
    var firstX = 0f
    var firstY = 0f
    var secondX = 0f
    var secondY = 0f
    var count = 0

    for (i in 0 until event.pointerCount) {
        if (action == MotionEvent.ACTION_CANCEL || i == ignoredIdx) continue
        if (event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue
        val x = event.getX(i)
        val y = event.getY(i)
        ids.add(event.getPointerId(i))
        sumX += x
        sumY += y
        if (count == 0) {
            firstX = x
            firstY = y
        } else if (count == 1) {
            secondX = x
            secondY = y
        }
        count++
    }

    if (count == 0) {
        return FingerSample(ids = emptySet(), centroid = null, span = null)
    }
    val centroid = Offset((sumX / count).toFloat(), (sumY / count).toFloat())
    val span = if (count >= 2) {
        // Compute average radial distance for >2 fingers or exact chord for 2 fingers.
        if (count == 2) {
            hypot(secondX - firstX, secondY - firstY)
        } else {
            var radialSum = 0.0
            for (i in 0 until event.pointerCount) {
                if (i == ignoredIdx || event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue
                radialSum += hypot(event.getX(i) - centroid.x, event.getY(i) - centroid.y)
            }
            ((radialSum / count) * 2.0).toFloat()
        }
    } else {
        null
    }
    return FingerSample(ids = ids, centroid = centroid, span = span)
}

/**
 * Hardware-accelerated 120Hz CAD drafting viewport with strict S Pen / finger separation,
 * AutoCAD Blue Window / Green Crossing box selection, and optional Finger Drawing Mode:
 * - `TOOL_TYPE_STYLUS`: hover crosshair, live OSNAP, rubber-band preview, draw/select, side button radial menu
 * - `TOOL_TYPE_FINGER` when `canDrawWithFinger == false`: 1-finger pan & 2-finger pinch-zoom (implicit palm rejection)
 * - `TOOL_TYPE_FINGER` when `canDrawWithFinger == true`: 1-finger drafting (with 24ms pinch disambiguation), 2-finger pan/zoom
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CadViewport(
    viewport: ViewportTransform,
    renderBuffer: RenderBuffer?,
    command: ActiveCommandState,
    selectedCount: UInt = 0u,
    blockGhostSegments: List<Float> = emptyList(),
    leaderTextPlacement: com.s25cad.core.LeaderTextPlacement = com.s25cad.core.LeaderTextPlacement.AT_END,
    activeSnap: SnapResult?,
    units: UnitSystem,
    showGrid: Boolean,
    showLineweights: Boolean = false,
    dynInputEnabled: Boolean = true,
    polarSnapAngleDeg: Double? = null,
    otrackEnabled: Boolean = false,
    acquiredSnapPoints: List<com.s25cad.state.AcquiredOtrackPoint> = emptyList(),
    activeTrackRays: List<com.s25cad.state.ActiveTrackRay> = emptyList(),
    otrackIntersection: Point2D? = null,
    otrackIntersectionLabel: String? = null,
    canDrawWithFinger: Boolean = false,
    onDwellOtrackPoint: (Point2D, List<Double>) -> Unit = { _, _ -> },
    onStylusActivityDetected: () -> Unit = {},
    onViewportSized: (Float, Float) -> Unit,
    onPanBy: (Float, Float) -> Unit,
    onPanAndZoomAt: (Float, Float, Float, Float, Double) -> Unit,
    onResolveDraftingPoint: (Point2D) -> Pair<Point2D, SnapResult?>,
    onHoverCoordsChanged: (Point2D?) -> Unit,
    onStylusCommit: (Point2D) -> Unit,
    onSelectInRect: (Point2D, Point2D, Boolean) -> Unit = { _, _, _ -> },
    onRevcloudDragStart: (Point2D) -> Unit = {},
    onRevcloudDragMove: (Point2D) -> Unit = {},
    onRevcloudDragEnd: (Point2D) -> Unit = {},
    onStylusPrimaryButton: (Float, Float) -> Unit,
    onHoverExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { CadFontManager.init(context) }
    val currentViewport by rememberUpdatedState(viewport)
    val currentCommand by rememberUpdatedState(command)
    val currentSelectedCount by rememberUpdatedState(selectedCount)
    val currentCanFingerDraw by rememberUpdatedState(canDrawWithFinger)
    val currentOnDwellOtrack by rememberUpdatedState(onDwellOtrackPoint)
    val selectionDragThresholdPx = with(LocalDensity.current) { 10.dp.toPx() }
    val densityPx = LocalDensity.current.density

    var stylusScreenPos by remember { mutableStateOf<Offset?>(null) }
    var stylusEffectiveWorld by remember { mutableStateOf<Point2D?>(null) }
    var stylusButtonDown by remember { mutableStateOf(false) }

    // OTRACK point acquisition dwell timer (~300ms stylus hover, ~350ms 1-finger draw)
    val acquirableSnap = activeSnap?.takeIf {
        it.kind in setOf(
            SnapKind.ENDPOINT,
            SnapKind.MIDPOINT,
            SnapKind.CENTER,
            SnapKind.INTERSECTION,
            SnapKind.QUADRANT,
            SnapKind.NODE,
            SnapKind.INSERTION,
        )
    }
    LaunchedEffect(otrackEnabled, acquirableSnap?.point?.x, acquirableSnap?.point?.y, acquirableSnap?.kind, canDrawWithFinger) {
        if (!otrackEnabled || acquirableSnap == null) return@LaunchedEffect
        val dwellMs = if (canDrawWithFinger) 350L else 300L
        delay(dwellMs)
        currentOnDwellOtrack(acquirableSnap.point, acquirableSnap.tangentAnglesRad)
    }

    // Live Blue Window / Green Crossing drag-box state (works for S Pen and 1-finger draw mode)
    var selBoxStartScreen by remember { mutableStateOf<Offset?>(null) }
    var selBoxCurrentScreen by remember { mutableStateOf<Offset?>(null) }
    var selBoxStartWorld by remember { mutableStateOf<Point2D?>(null) }
    var selBoxActive by remember { mutableStateOf(false) }

    // Mutable holder avoids recomposing Canvas just to track raw gesture pointer state.
    val fingerState = remember { mutableStateOf(FingerGestureState()) }

    val solidFillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }

    val entityTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.LEFT
            textSize = CANONICAL_TEXT_PX
            flags = flags or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG
            hinting = Paint.HINTING_OFF
        }
    }
    val canonicalFontMetrics = remember(entityTextPaint) { entityTextPaint.fontMetrics }
    val textWrapCache = remember {
        object : LinkedHashMap<TextWrapKey, List<String>>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TextWrapKey, List<String>>?): Boolean =
                size > MAX_TEXT_WRAP_CACHE_ENTRIES
        }
    }

    fun clearHoverOverlay() {
        if (stylusScreenPos != null || stylusEffectiveWorld != null) {
            stylusScreenPos = null
            stylusEffectiveWorld = null
            onHoverCoordsChanged(null)
            onHoverExit()
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(CadColors.VoidBlack)
            .onSizeChanged { sz ->
                onViewportSized(sz.width.toFloat(), sz.height.toFloat())
            }
            .pointerInteropFilter { event ->
                val action = event.actionMasked
                val actionToolType = event.getToolType(event.actionIndex.coerceIn(0, (event.pointerCount - 1).coerceAtLeast(0)))

                // Handle S Pen side button (BUTTON_STYLUS_PRIMARY)
                val primaryDown = (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                if (primaryDown && !stylusButtonDown &&
                    (actionToolType == MotionEvent.TOOL_TYPE_STYLUS || actionToolType == MotionEvent.TOOL_TYPE_ERASER)
                ) {
                    stylusButtonDown = true
                    onStylusActivityDetected()
                    onStylusPrimaryButton(event.x, event.y)
                    return@pointerInteropFilter true
                } else if (!primaryDown && stylusButtonDown) {
                    stylusButtonDown = false
                }

                // Any stylus/eraser event is handled strictly for drafting & hover.
                val hasStylus = (0 until event.pointerCount).any {
                    val tt = event.getToolType(it)
                    tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER
                }
                if (actionToolType == MotionEvent.TOOL_TYPE_STYLUS ||
                    actionToolType == MotionEvent.TOOL_TYPE_ERASER ||
                    (hasStylus && (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_HOVER_EXIT))
                ) {
                    onStylusActivityDetected()
                    val idx = (0 until event.pointerCount).firstOrNull {
                        val tt = event.getToolType(it)
                        tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER
                    } ?: 0
                    val sx = event.getX(idx)
                    val sy = event.getY(idx)
                    val vp = currentViewport

                    when (action) {
                        MotionEvent.ACTION_HOVER_ENTER,
                        MotionEvent.ACTION_HOVER_MOVE -> {
                            val raw = Offset(sx, sy)
                            stylusScreenPos = raw
                            val (eff, _) = onResolveDraftingPoint(vp.screenToWorld(raw.x, raw.y))
                            stylusEffectiveWorld = eff
                            onHoverCoordsChanged(eff)
                            true
                        }
                        MotionEvent.ACTION_DOWN -> {
                            val raw = Offset(sx, sy)
                            stylusScreenPos = raw
                            val rawWorld = vp.screenToWorld(raw.x, raw.y)
                            if (currentCommand.tool == DraftingTool.REVCLOUD) {
                                onRevcloudDragStart(rawWorld)
                            } else if (currentCommand.supportsSelectionBox(currentSelectedCount)) {
                                selBoxStartScreen = raw
                                selBoxCurrentScreen = raw
                                selBoxStartWorld = rawWorld
                                selBoxActive = false
                            }
                            val (eff, _) = onResolveDraftingPoint(rawWorld)
                            stylusEffectiveWorld = eff
                            onHoverCoordsChanged(eff)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val raw = Offset(sx, sy)
                            stylusScreenPos = raw
                            val rawWorld = vp.screenToWorld(raw.x, raw.y)
                            if (currentCommand.tool == DraftingTool.REVCLOUD) {
                                onRevcloudDragMove(rawWorld)
                            } else if (selBoxStartScreen != null) {
                                selBoxCurrentScreen = raw
                                val st = selBoxStartScreen!!
                                if (!selBoxActive && hypot(raw.x - st.x, raw.y - st.y) >= selectionDragThresholdPx) {
                                    selBoxActive = true
                                }
                            }
                            val (eff, _) = onResolveDraftingPoint(rawWorld)
                            stylusEffectiveWorld = eff
                            onHoverCoordsChanged(eff)
                            true
                        }
                        MotionEvent.ACTION_HOVER_EXIT,
                        MotionEvent.ACTION_CANCEL -> {
                            selBoxStartScreen = null
                            selBoxCurrentScreen = null
                            selBoxStartWorld = null
                            selBoxActive = false
                            clearHoverOverlay()
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val rawWorld = vp.screenToWorld(sx, sy)
                            if (selBoxActive && selBoxStartScreen != null && selBoxStartWorld != null) {
                                val crossing = sx < selBoxStartScreen!!.x
                                onSelectInRect(selBoxStartWorld!!, rawWorld, crossing)
                            } else if (currentCommand.tool == DraftingTool.REVCLOUD) {
                                onRevcloudDragEnd(rawWorld)
                            } else {
                                onStylusCommit(rawWorld)
                            }
                            selBoxStartScreen = null
                            selBoxCurrentScreen = null
                            selBoxStartWorld = null
                            selBoxActive = false
                            val (eff, _) = onResolveDraftingPoint(rawWorld)
                            stylusEffectiveWorld = eff
                            onHoverCoordsChanged(eff)
                            true
                        }
                        else -> false
                    }
                } else if (actionToolType == MotionEvent.TOOL_TYPE_FINGER) {
                    // Reject single-finger palm blobs with very large contact area.
                    if (event.size > 0.35f && event.pointerCount == 1) {
                        return@pointerInteropFilter true
                    }

                    val sample = sampleActiveFingers(event)
                    val prev = fingerState.value
                    val vp = currentViewport
                    val fingerDraw = currentCanFingerDraw

                    // Pointer count or ID set changed (0->1, 1->2, 2->1, swap, lift)
                    if (sample.ids != prev.activeIds) {
                        // A) Finger Draw Mode: lifting single finger cleanly commits pending draft/box/tap
                        if (fingerDraw && prev.activeIds.size == 1 && sample.ids.isEmpty() && !prev.suppressedUntilAllUp) {
                            val liftPos = prev.prevCentroid ?: prev.drawStartPos
                            if (liftPos != null && (prev.drawActive || action == MotionEvent.ACTION_UP)) {
                                val rawWorld = vp.screenToWorld(liftPos.x, liftPos.y)
                                if (selBoxActive && selBoxStartScreen != null && selBoxStartWorld != null) {
                                    val crossing = liftPos.x < selBoxStartScreen!!.x
                                    onSelectInRect(selBoxStartWorld!!, rawWorld, crossing)
                                } else if (currentCommand.tool == DraftingTool.REVCLOUD && prev.drawActive) {
                                    onRevcloudDragEnd(rawWorld)
                                } else {
                                    onStylusCommit(rawWorld)
                                }
                            }
                            selBoxStartScreen = null
                            selBoxCurrentScreen = null
                            selBoxStartWorld = null
                            selBoxActive = false
                            clearHoverOverlay()
                            fingerState.value = FingerGestureState()
                            return@pointerInteropFilter true
                        }

                        // B) Finger Draw Mode: 0 -> 1 finger begins disambiguation window (so pinch cancels draft)
                        if (fingerDraw && prev.activeIds.isEmpty() && sample.ids.size == 1 && sample.centroid != null && action == MotionEvent.ACTION_DOWN) {
                            val raw = sample.centroid
                            val rawWorld = vp.screenToWorld(raw.x, raw.y)
                            if (currentCommand.supportsSelectionBox(currentSelectedCount)) {
                                selBoxStartScreen = raw
                                selBoxCurrentScreen = raw
                                selBoxStartWorld = rawWorld
                                selBoxActive = false
                            }
                            val (eff, _) = onResolveDraftingPoint(rawWorld)
                            stylusScreenPos = raw
                            stylusEffectiveWorld = eff
                            onHoverCoordsChanged(eff)
                            fingerState.value = FingerGestureState(
                                activeIds = sample.ids,
                                prevCentroid = raw,
                                prevSpan = null,
                                panResumeAfterMs = 0L,
                                drawActive = false,
                                drawPendingDownMs = event.eventTime,
                                drawStartPos = raw,
                                suppressedUntilAllUp = false,
                            )
                            return@pointerInteropFilter true
                        }

                        // C) Entering 2+ fingers cancels any single-finger draw/box and suppresses commit until all lift.
                        if (sample.ids.size >= 2) {
                            selBoxStartScreen = null
                            selBoxCurrentScreen = null
                            selBoxStartWorld = null
                            selBoxActive = false
                            clearHoverOverlay()
                            fingerState.value = FingerGestureState(
                                activeIds = sample.ids,
                                prevCentroid = sample.centroid,
                                prevSpan = sample.span,
                                panResumeAfterMs = prev.panResumeAfterMs,
                                drawActive = false,
                                suppressedUntilAllUp = true,
                            )
                            return@pointerInteropFilter true
                        }

                        // D) Dropping 2 -> 1 finger starts 80ms grace period and keeps suppressed until lift.
                        val graceUntil = if (prev.activeIds.size >= 2 && sample.ids.size == 1) {
                            event.eventTime + TWO_TO_ONE_GRACE_MS
                        } else if (sample.ids.isEmpty()) {
                            0L
                        } else {
                            prev.panResumeAfterMs
                        }
                        if (sample.ids.isEmpty() || !fingerDraw) {
                            selBoxStartScreen = null
                            selBoxCurrentScreen = null
                            selBoxStartWorld = null
                            selBoxActive = false
                            clearHoverOverlay()
                        }
                        fingerState.value = FingerGestureState(
                            activeIds = sample.ids,
                            prevCentroid = sample.centroid,
                            prevSpan = sample.span,
                            panResumeAfterMs = graceUntil,
                            drawActive = false,
                            suppressedUntilAllUp = if (sample.ids.isEmpty()) false else (prev.suppressedUntilAllUp || prev.activeIds.size >= 2),
                        )
                        return@pointerInteropFilter true
                    }

                    if (action == MotionEvent.ACTION_MOVE) {
                        val curCentroid = sample.centroid
                        val prevCentroid = prev.prevCentroid
                        if (sample.ids.size == 1 && curCentroid != null && prevCentroid != null) {
                            if (fingerDraw && !prev.suppressedUntilAllUp) {
                                // Activate live 1-finger drafting after 24ms or tap-slop movement.
                                val dist = prev.drawStartPos?.let { hypot(curCentroid.x - it.x, curCentroid.y - it.y) } ?: 0f
                                val elapsed = event.eventTime - prev.drawPendingDownMs
                                val shouldActivate = prev.drawActive || elapsed >= FINGER_DRAW_DISAMBIG_MS || dist >= FINGER_TAP_SLOP_PX
                                if (shouldActivate) {
                                    val rawWorld = vp.screenToWorld(curCentroid.x, curCentroid.y)
                                    if (currentCommand.tool == DraftingTool.REVCLOUD) {
                                        if (!prev.drawActive) onRevcloudDragStart(rawWorld)
                                        onRevcloudDragMove(rawWorld)
                                    } else if (selBoxStartScreen != null) {
                                        selBoxCurrentScreen = curCentroid
                                        val st = selBoxStartScreen!!
                                        if (!selBoxActive && hypot(curCentroid.x - st.x, curCentroid.y - st.y) >= selectionDragThresholdPx) {
                                            selBoxActive = true
                                        }
                                    }
                                    val (eff, _) = onResolveDraftingPoint(rawWorld)
                                    stylusScreenPos = curCentroid
                                    stylusEffectiveWorld = eff
                                    onHoverCoordsChanged(eff)
                                    fingerState.value = prev.copy(
                                        prevCentroid = curCentroid,
                                        drawActive = true,
                                    )
                                } else {
                                    fingerState.value = prev.copy(prevCentroid = curCentroid)
                                }
                            } else if (!fingerDraw && event.eventTime >= prev.panResumeAfterMs) {
                                clearHoverOverlay()
                                val dx = curCentroid.x - prevCentroid.x
                                val dy = curCentroid.y - prevCentroid.y
                                if (hypot(dx, dy) > 0.2f) {
                                    onPanBy(dx, dy)
                                }
                                fingerState.value = prev.copy(prevCentroid = curCentroid, prevSpan = null)
                            } else {
                                fingerState.value = prev.copy(prevCentroid = curCentroid, prevSpan = null)
                            }
                        } else if (sample.ids.size >= 2 && curCentroid != null && prevCentroid != null) {
                            clearHoverOverlay()
                            val dx = curCentroid.x - prevCentroid.x
                            val dy = curCentroid.y - prevCentroid.y
                            val curSpan = sample.span
                            val prevSpan = prev.prevSpan
                            val zoomFactor = if (curSpan != null && prevSpan != null &&
                                prevSpan > MIN_PINCH_SPAN_PX && curSpan > MIN_PINCH_SPAN_PX
                            ) {
                                (curSpan / prevSpan).toDouble().coerceIn(0.5, 2.0)
                            } else {
                                1.0
                            }
                            if (hypot(dx, dy) > 0.1f || zoomFactor != 1.0) {
                                onPanAndZoomAt(dx, dy, curCentroid.x, curCentroid.y, zoomFactor)
                            }
                            fingerState.value = prev.copy(prevCentroid = curCentroid, prevSpan = curSpan, suppressedUntilAllUp = true)
                        }
                    }
                    true
                } else {
                    false
                }
            },
    ) {
        // Hard clip ALL CAD rendering (grid, geometry, text, rubber-band, crosshair, UCS) to viewport bounds.
        clipRect {
            // 1. Adaptive CAD grid + axes (controlled by Status Bar GRID toggle)
            if (showGrid) {
                drawGrid(viewport)
            }

            // 2. Viewport-culled entity primitives from Rust R*-tree flat buffers
            if (renderBuffer != null) {
                // 2.0 Attached Raster Image UNDERLAYS (drawOrder < 0) sit behind CAD lines for tracing.
                if (renderBuffer.images.any { it.drawOrder < 0 }) {
                    drawRasterImages(
                        context = context,
                        canvas = drawContext.canvas.nativeCanvas,
                        viewport = viewport,
                        images = renderBuffer.images,
                        underlayOnly = true,
                    )
                }

                // Solid-fill Hatch polygons rendered underneath line geometry via EVEN_ODD fill (clean island holes).
                val fills = renderBuffer.filledPolygons
                if (fills.isNotEmpty()) {
                    val ncFill = drawContext.canvas.nativeCanvas
                    for (poly in fills) {
                        if (poly.outer.size < 6) continue
                        val p = android.graphics.Path().apply {
                            fillType = android.graphics.Path.FillType.EVEN_ODD
                            var i = 0
                            while (i + 1 < poly.outer.size) {
                                val sx = viewport.worldToScreenX(poly.outer[i].toDouble())
                                val sy = viewport.worldToScreenY(poly.outer[i + 1].toDouble())
                                if (i == 0) moveTo(sx, sy) else lineTo(sx, sy)
                                i += 2
                            }
                            close()
                            for (hole in poly.holes) {
                                if (hole.size < 6) continue
                                var j = 0
                                while (j + 1 < hole.size) {
                                    val sx = viewport.worldToScreenX(hole[j].toDouble())
                                    val sy = viewport.worldToScreenY(hole[j + 1].toDouble())
                                    if (j == 0) moveTo(sx, sy) else lineTo(sx, sy)
                                    j += 2
                                }
                                close()
                            }
                        }
                        solidFillPaint.color = if (poly.selected) 0xBB00D4FF.toInt() else poly.colorArgb.toInt()
                        ncFill.drawPath(p, solidFillPaint)
                    }
                }

                val segs = renderBuffer.segments
                val colors = renderBuffer.segmentColors
                val widths = renderBuffer.segmentWidths
                val linetypes = renderBuffer.segmentLinetypes
                val selectedFlags = renderBuffer.segmentSelected
                val count = colors.size

                for (i in 0 until count) {
                    val base = i * 4
                    val sx1 = viewport.worldToScreenX(segs[base].toDouble())
                    val sy1 = viewport.worldToScreenY(segs[base + 1].toDouble())
                    val sx2 = viewport.worldToScreenX(segs[base + 2].toDouble())
                    val sy2 = viewport.worldToScreenY(segs[base + 3].toDouble())

                    val isSel = selectedFlags[i] != 0.toByte()
                    val argb = if (isSel) CadColors.AccentCyan else Color(colors[i].toInt())
                    val strokePx = if (isSel) {
                        if (showLineweights) {
                            (lineweightToDp(widths[i]) * densityPx + 1.4f).coerceIn(3.2f, 12f)
                        } else {
                            2.8f
                        }
                    } else if (showLineweights) {
                        lineweightToDp(widths[i]) * densityPx
                    } else {
                        1.35f
                    }
                    val ltIdx = linetypes.getOrNull(i)?.toInt()?.coerceIn(0, LinetypeEffects.lastIndex) ?: 0
                    val dashEffect = LinetypeEffects[ltIdx]

                    drawLine(
                        color = argb,
                        start = Offset(sx1, sy1),
                        end = Offset(sx2, sy2),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect,
                    )
                }

                // Point entities rendered as crisp fixed-screen-size 6.dp crosshairs (+) with center dot.
                val pts = renderBuffer.points
                val ptColors = renderBuffer.pointColors
                val ptSelected = renderBuffer.pointSelected
                val ptHalf = 3.dp.toPx()
                val ptDotR = 1.4.dp.toPx()
                val ptStroke = 1.3.dp.toPx()
                for (i in ptColors.indices) {
                    val base = i * 2
                    val px = viewport.worldToScreenX(pts[base].toDouble())
                    val py = viewport.worldToScreenY(pts[base + 1].toDouble())
                    val col = if (ptSelected[i] != 0.toByte()) CadColors.AccentCyan else Color(ptColors[i].toInt())
                    drawLine(col, Offset(px - ptHalf, py), Offset(px + ptHalf, py), strokeWidth = ptStroke)
                    drawLine(col, Offset(px, py - ptHalf), Offset(px, py + ptHalf), strokeWidth = ptStroke)
                    drawCircle(col, radius = ptDotR, center = Offset(px, py))
                }

                // Text & dimension values: zoom-invariant layout measured & cached at CANONICAL_TEXT_PX
                // and rendered via Canvas.scale(pxH / CANONICAL_TEXT_PX) so wrapping/spacing stay rigid.
                val nc = drawContext.canvas.nativeCanvas
                val lineStepCanonical = CANONICAL_TEXT_PX * 1.2f
                for (txt in renderBuffer.texts) {
                    val pxH = (txt.height.toDouble() * viewport.scale).toFloat()
                    if (!pxH.isFinite() || pxH < 1.5f) {
                        continue
                    }

                    entityTextPaint.typeface = CadFontManager.getTypeface(txt.fontName, txt.isBold, txt.isItalic)
                    entityTextPaint.textScaleX = txt.widthFactor.coerceIn(0.1f, 10f)
                    entityTextPaint.textSkewX = -kotlin.math.tan(txt.obliqueAngleDeg.toDouble() * PI / 180.0).toFloat()
                    val wrapKey = TextWrapKey(
                        txt.content,
                        txt.height,
                        txt.wrapWidth,
                        txt.fontName,
                        txt.isBold,
                        txt.isItalic,
                        txt.widthFactor,
                        txt.obliqueAngleDeg,
                    )
                    val lines = textWrapCache.getOrPut(wrapKey) {
                        val canonicalMaxWidth = if (
                            txt.wrapWidth.isFinite() && txt.wrapWidth > 0f &&
                            txt.height.isFinite() && txt.height > 0f
                        ) {
                            (txt.wrapWidth / txt.height) * CANONICAL_TEXT_PX
                        } else {
                            0f
                        }
                        wrapTextLines(txt.content, canonicalMaxWidth, entityTextPaint)
                    }
                    if (lines.isEmpty()) continue

                    val sx = viewport.worldToScreenX(txt.x.toDouble())
                    val sy = viewport.worldToScreenY(txt.y.toDouble())
                    entityTextPaint.color = if (txt.selected) 0xFF00D4FF.toInt() else txt.colorArgb.toInt()
                    entityTextPaint.textAlign = when (txt.hAlign.toInt()) {
                        1 -> Paint.Align.CENTER
                        2 -> Paint.Align.RIGHT
                        else -> Paint.Align.LEFT
                    }

                    val fm = entityTextPaint.fontMetrics ?: canonicalFontMetrics
                    val startY = when (txt.vAlign.toInt()) {
                        1 -> { // Middle
                            val totalH = (lines.size - 1) * lineStepCanonical +
                                (fm.descent - fm.ascent)
                            -totalH * 0.5f - fm.ascent
                        }
                        2 -> { // Top
                            -fm.ascent
                        }
                        3 -> { // Bottom (clears descenders cleanly above line underneath)
                            -((lines.size - 1) * lineStepCanonical) - fm.descent
                        }
                        else -> { // Baseline
                            -((lines.size - 1) * lineStepCanonical)
                        }
                    }

                    val scaleFactor = pxH / CANONICAL_TEXT_PX
                    nc.save()
                    nc.translate(sx, sy)
                    if (txt.rotationRad != 0f) {
                        nc.rotate(-(txt.rotationRad * 180.0 / PI).toFloat())
                    }
                    nc.scale(scaleFactor, scaleFactor)
                    for (li in lines.indices) {
                        nc.drawText(lines[li], 0f, startY + li * lineStepCanonical, entityTextPaint)
                    }
                    nc.restore()
                }

                // 2.4 Attached Raster Image OVERLAYS (drawOrder >= 0) drawn above CAD vector geometry.
                if (renderBuffer.images.any { it.drawOrder >= 0 }) {
                    drawRasterImages(
                        context = context,
                        canvas = drawContext.canvas.nativeCanvas,
                        viewport = viewport,
                        images = renderBuffer.images,
                        underlayOnly = false,
                    )
                }

                // Selected entity grips
                val grips = renderBuffer.selectedGrips
                val gripHalf = 8f
                var g = 0
                while (g + 1 < grips.size) {
                    val gx = viewport.worldToScreenX(grips[g].toDouble())
                    val gy = viewport.worldToScreenY(grips[g + 1].toDouble())
                    drawRect(
                        color = CadColors.GripFill,
                        topLeft = Offset(gx - gripHalf, gy - gripHalf),
                        size = Size(gripHalf * 2f, gripHalf * 2f),
                    )
                    drawRect(
                        color = CadColors.GripBorder,
                        topLeft = Offset(gx - gripHalf, gy - gripHalf),
                        size = Size(gripHalf * 2f, gripHalf * 2f),
                        style = Stroke(width = 1.6f),
                    )
                    g += 2
                }
            }

            // 2.5 Active multi-region Hatch pattern preview (actual clipped Rust pattern)
            val hPrev = command.hatchPreviewData
            if (hPrev != null) {
                drawHatchPreview(viewport, hPrev)
            }

            // 2.6 Live Block ghost preview during Insert Block placement
            if (blockGhostSegments.isNotEmpty()) {
                drawBlockGhostPreview(viewport, blockGhostSegments)
            }

            // 3. Active command rubber-band preview
            val effWorld = stylusEffectiveWorld
            if (effWorld != null) {
                drawRubberBand(viewport, command, effWorld, leaderTextPlacement)
            }

            // 3.5 AutoCAD Blue Window / Green Crossing drag selection rectangle
            val boxStart = selBoxStartScreen
            val boxCurrent = selBoxCurrentScreen
            if (selBoxActive && boxStart != null && boxCurrent != null) {
                drawSelectionBox(boxStart, boxCurrent)
            }

            // 3.8 Object Snap Tracking (OTRACK) markers, alignment rays, and ray-intersection glyph
            if (otrackEnabled && (acquiredSnapPoints.isNotEmpty() || activeTrackRays.isNotEmpty() || otrackIntersection != null)) {
                drawOtrackOverlay(
                    vp = viewport,
                    acquiredPoints = acquiredSnapPoints,
                    activeRays = activeTrackRays,
                    intersection = otrackIntersection,
                    intersectionLabel = otrackIntersectionLabel,
                )
            }

            // 4. S Pen / finger-draw crosshair + POLAR ray + OSNAP marker + DYN HUD
            val rawPos = stylusScreenPos
            if (rawPos != null && effWorld != null) {
                val basePt = command.basePoint
                if (polarSnapAngleDeg != null && basePt != null) {
                    drawPolarTrackingRay(viewport, basePt, polarSnapAngleDeg, rawPos)
                }
                drawStylusCrosshair(
                    vp = viewport,
                    rawScreen = rawPos,
                    effectiveWorld = effWorld,
                    snap = activeSnap,
                    units = units,
                    basePoint = basePt,
                    dynInputEnabled = dynInputEnabled,
                    command = command,
                    polarSnapAngleDeg = polarSnapAngleDeg,
                )
            }

            // 5. Classic AutoCAD 2007 bottom-left X/Y UCS axis icon
            drawUcsIcon()
        }
    }
}

/** Map CAD lineweight (mm) cleanly to dp (`0.09 mm` -> `1.0.dp` up to `1.00 mm` -> `4.2.dp`). */
private fun lineweightToDp(mm: Float): Float {
    val clamped = mm.coerceIn(0.09f, 1.00f)
    val t = (clamped - 0.09f) / (1.00f - 0.09f)
    return 1.0f + t * 3.2f
}

private fun wrapTextLines(content: String, maxWidthPx: Float, paint: Paint): List<String> {
    val rawLines = content.split('\n')
    if (maxWidthPx <= 0f) return rawLines

    val out = ArrayList<String>(rawLines.size)
    for (paragraph in rawLines) {
        if (paragraph.isEmpty() || paint.measureText(paragraph) <= maxWidthPx) {
            out.add(paragraph)
            continue
        }
        val words = paragraph.split(' ')
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (current.isEmpty() || paint.measureText(candidate) <= maxWidthPx) {
                current.clear()
                current.append(candidate)
            } else {
                out.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) {
            out.add(current.toString())
        }
    }
    return out
}

private val rasterImageMatrix = android.graphics.Matrix()
private val rasterImagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
private val missingImageStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 2.0f
    color = 0xCCFF8A65.toInt()
    pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
}
private val missingImageTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = 0xEEFFAB91.toInt()
    textSize = 24f
    textAlign = Paint.Align.CENTER
    typeface = android.graphics.Typeface.MONOSPACE
}

private fun drawRasterImages(
    context: android.content.Context,
    canvas: android.graphics.Canvas,
    viewport: ViewportTransform,
    images: List<com.s25cad.core.RenderImage>,
    underlayOnly: Boolean,
) {
    for (im in images) {
        if (underlayOnly && im.drawOrder >= 0) continue
        if (!underlayOnly && im.drawOrder < 0) continue
        if (!im.showImage) continue

        val bmp = com.s25cad.image.CadImageManager.loadBitmap(
            context = context,
            rawPath = im.imagePath,
            forPrint = false,
        )
        if (bmp != null) {
            val ok = com.s25cad.image.CadImageManager.buildPolyMatrix(
                outMatrix = rasterImageMatrix,
                bmpW = bmp.width,
                bmpH = bmp.height,
                insertionX = im.insertion.x,
                insertionY = im.insertion.y,
                uX = im.uVec.x,
                uY = im.uVec.y,
                vX = im.vVec.x,
                vY = im.vVec.y,
                worldToScreen = { wx, wy ->
                    Pair(viewport.worldToScreenX(wx), viewport.worldToScreenY(wy))
                },
            )
            if (ok) {
                rasterImagePaint.alpha =
                    (((1f - im.fade.coerceIn(0f, 0.9f)) * 255f).toInt()).coerceIn(0, 255)
                canvas.drawBitmap(bmp, rasterImageMatrix, rasterImagePaint)
            }
        } else {
            // AutoCAD-style dashed missing-image wireframe box displaying the filename.
            val blx = viewport.worldToScreenX(im.insertion.x)
            val bly = viewport.worldToScreenY(im.insertion.y)
            val brx = viewport.worldToScreenX(im.insertion.x + im.uVec.x)
            val bry = viewport.worldToScreenY(im.insertion.y + im.uVec.y)
            val trx = viewport.worldToScreenX(im.insertion.x + im.uVec.x + im.vVec.x)
            val try_ = viewport.worldToScreenY(im.insertion.y + im.uVec.y + im.vVec.y)
            val tlx = viewport.worldToScreenX(im.insertion.x + im.vVec.x)
            val tly = viewport.worldToScreenY(im.insertion.y + im.vVec.y)
            val path = android.graphics.Path().apply {
                moveTo(blx, bly); lineTo(brx, bry); lineTo(trx, try_); lineTo(tlx, tly); close()
                moveTo(blx, bly); lineTo(trx, try_)
                moveTo(tlx, tly); lineTo(brx, bry)
            }
            canvas.drawPath(path, missingImageStrokePaint)
            val cx = 0.25f * (blx + brx + trx + tlx)
            val cy = 0.25f * (bly + bry + try_ + tly)
            val label = "Missing: ${com.s25cad.image.CadImageMath.displayBasename(im.imagePath)}"
            canvas.drawText(label, cx, cy, missingImageTextPaint)
        }
    }
}

