package com.s25cad.ui.viewport

import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import com.s25cad.core.Point2D
import com.s25cad.core.RenderBuffer
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
import com.s25cad.state.ActiveCommandState
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.DraftingOverlays.drawGrid
import com.s25cad.ui.viewport.DraftingOverlays.drawRubberBand
import com.s25cad.ui.viewport.DraftingOverlays.drawStylusCrosshair
import com.s25cad.ui.viewport.DraftingOverlays.drawUcsIcon
import kotlin.math.PI
import kotlin.math.hypot

/**
 * Hardware-accelerated 120Hz CAD drafting viewport with strict S Pen / finger separation:
 * - `TOOL_TYPE_STYLUS`: hover crosshair, live OSNAP, rubber-band preview, draw/select, side button radial menu
 * - `TOOL_TYPE_FINGER`: 1-finger pan, 2-finger pinch zoom/pan (implicit palm rejection)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CadViewport(
    viewport: ViewportTransform,
    renderBuffer: RenderBuffer?,
    command: ActiveCommandState,
    activeSnap: SnapResult?,
    units: UnitSystem,
    showGrid: Boolean,
    onViewportSized: (Float, Float) -> Unit,
    onPanBy: (Float, Float) -> Unit,
    onZoomAt: (Float, Float, Double) -> Unit,
    onResolveDraftingPoint: (Point2D) -> Pair<Point2D, SnapResult?>,
    onHoverCoordsChanged: (Point2D?) -> Unit,
    onStylusCommit: (Point2D) -> Unit,
    onStylusPrimaryButton: (Float, Float) -> Unit,
    onHoverExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    var stylusScreenPos by remember { mutableStateOf<Offset?>(null) }
    var stylusEffectiveWorld by remember { mutableStateOf<Point2D?>(null) }
    var stylusButtonDown by remember { mutableStateOf(false) }

    var lastPanX by remember { mutableStateOf(0f) }
    var lastPanY by remember { mutableStateOf(0f) }
    var isFingerPanning by remember { mutableStateOf(false) }

    val scaleDetector = remember(context) {
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val factor = detector.scaleFactor.toDouble()
                    if (factor.isFinite() && factor > 0.0) {
                        onZoomAt(detector.focusX, detector.focusY, factor)
                    }
                    return true
                }
            },
        )
    }

    val entityTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.LEFT
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(CadColors.VoidBlack)
            .onSizeChanged { sz ->
                onViewportSized(sz.width.toFloat(), sz.height.toFloat())
            }
            .pointerInteropFilter { event ->
                val toolType = event.getToolType(0)

                // Handle S Pen side button (BUTTON_STYLUS_PRIMARY)
                val primaryDown = (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                if (primaryDown && !stylusButtonDown &&
                    (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER)
                ) {
                    stylusButtonDown = true
                    onStylusPrimaryButton(event.x, event.y)
                    return@pointerInteropFilter true
                } else if (!primaryDown && stylusButtonDown) {
                    stylusButtonDown = false
                }

                when (toolType) {
                    MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER -> {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_HOVER_ENTER,
                            MotionEvent.ACTION_HOVER_MOVE -> {
                                val raw = Offset(event.x, event.y)
                                stylusScreenPos = raw
                                val (eff, _) = onResolveDraftingPoint(viewport.screenToWorld(raw.x, raw.y))
                                stylusEffectiveWorld = eff
                                onHoverCoordsChanged(eff)
                                true
                            }
                            MotionEvent.ACTION_HOVER_EXIT -> {
                                stylusScreenPos = null
                                stylusEffectiveWorld = null
                                onHoverCoordsChanged(null)
                                onHoverExit()
                                true
                            }
                            MotionEvent.ACTION_DOWN -> {
                                val raw = Offset(event.x, event.y)
                                stylusScreenPos = raw
                                val (eff, _) = onResolveDraftingPoint(viewport.screenToWorld(raw.x, raw.y))
                                stylusEffectiveWorld = eff
                                onHoverCoordsChanged(eff)
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val raw = Offset(event.x, event.y)
                                stylusScreenPos = raw
                                val (eff, _) = onResolveDraftingPoint(viewport.screenToWorld(raw.x, raw.y))
                                stylusEffectiveWorld = eff
                                onHoverCoordsChanged(eff)
                                true
                            }
                            MotionEvent.ACTION_UP -> {
                                val rawWorld = viewport.screenToWorld(event.x, event.y)
                                onStylusCommit(rawWorld)
                                val (eff, _) = onResolveDraftingPoint(rawWorld)
                                stylusEffectiveWorld = eff
                                onHoverCoordsChanged(eff)
                                true
                            }
                            MotionEvent.ACTION_CANCEL -> {
                                stylusScreenPos = null
                                stylusEffectiveWorld = null
                                onHoverCoordsChanged(null)
                                true
                            }
                            else -> false
                        }
                    }

                    MotionEvent.TOOL_TYPE_FINGER -> {
                        // Touch is dedicated to pan/zoom navigation (implicit palm rejection: ignore stylus draw).
                        // Also reject palm blobs with very large touch contact area.
                        if (event.size > 0.35f && event.pointerCount == 1) {
                            return@pointerInteropFilter true
                        }
                        scaleDetector.onTouchEvent(event)
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                isFingerPanning = true
                                lastPanX = event.x
                                lastPanY = event.y
                                true
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                isFingerPanning = false
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (isFingerPanning && !scaleDetector.isInProgress && event.pointerCount == 1) {
                                    val dx = event.x - lastPanX
                                    val dy = event.y - lastPanY
                                    if (hypot(dx, dy) > 0.25f) {
                                        onPanBy(dx, dy)
                                    }
                                    lastPanX = event.x
                                    lastPanY = event.y
                                } else if (event.pointerCount >= 2) {
                                    // Two-finger pan tracking uses average focus
                                    val fx = (0 until event.pointerCount).sumOf { event.getX(it).toDouble() }.toFloat() / event.pointerCount
                                    val fy = (0 until event.pointerCount).sumOf { event.getY(it).toDouble() }.toFloat() / event.pointerCount
                                    if (lastPanX != 0f || lastPanY != 0f) {
                                        onPanBy(fx - lastPanX, fy - lastPanY)
                                    }
                                    lastPanX = fx
                                    lastPanY = fy
                                }
                                true
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                lastPanX = 0f
                                lastPanY = 0f
                                isFingerPanning = false
                                true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                isFingerPanning = false
                                lastPanX = 0f
                                lastPanY = 0f
                                true
                            }
                            else -> true
                        }
                    }

                    else -> false
                }
            },
    ) {
        // 1. Adaptive CAD grid + axes (controlled by Status Bar GRID toggle)
        if (showGrid) {
            drawGrid(viewport)
        }

        // 2. Viewport-culled entity primitives from Rust R*-tree flat buffers
        if (renderBuffer != null) {
            val segs = renderBuffer.segments
            val colors = renderBuffer.segmentColors
            val widths = renderBuffer.segmentWidths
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
                    (widths[i] * 3.8f).coerceIn(3.2f, 9f)
                } else {
                    (widths[i] * 2.8f).coerceIn(1.4f, 7f)
                }

                drawLine(
                    color = argb,
                    start = Offset(sx1, sy1),
                    end = Offset(sx2, sy2),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }

            // Text & dimension values
            val nc = drawContext.canvas.nativeCanvas
            for (txt in renderBuffer.texts) {
                val sx = viewport.worldToScreenX(txt.x.toDouble())
                val sy = viewport.worldToScreenY(txt.y.toDouble())
                val pxH = (txt.height * viewport.scale).toFloat().coerceIn(14f, 120f)
                entityTextPaint.textSize = pxH
                entityTextPaint.color = if (txt.selected) 0xFF38BDF8.toInt() else txt.colorArgb.toInt()
                nc.save()
                nc.translate(sx, sy)
                if (txt.rotationRad != 0f) {
                    nc.rotate(-(txt.rotationRad * 180.0 / PI).toFloat())
                }
                nc.drawText(txt.content, 0f, 0f, entityTextPaint)
                nc.restore()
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

        // 3. Active command rubber-band preview
        val effWorld = stylusEffectiveWorld
        if (effWorld != null) {
            drawRubberBand(viewport, command, effWorld)
        }

        // 4. S Pen hover crosshair + OSNAP marker + coordinate readout
        val rawPos = stylusScreenPos
        if (rawPos != null && effWorld != null) {
            drawStylusCrosshair(
                vp = viewport,
                rawScreen = rawPos,
                effectiveWorld = effWorld,
                snap = activeSnap,
                units = units,
                basePoint = command.basePoint,
            )
        }
        // 5. Classic AutoCAD 2007 bottom-left X/Y UCS axis icon
        drawUcsIcon()
    }
}
