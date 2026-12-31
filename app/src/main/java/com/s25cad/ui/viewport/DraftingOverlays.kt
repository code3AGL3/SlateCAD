package com.s25cad.ui.viewport

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.s25cad.core.Point2D
import com.s25cad.core.SnapKind
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

object DraftingOverlays {

    private val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    private val crosshairEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 6f), 0f)

    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEAF0F7.toInt()
        textSize = 28f
        typeface = Typeface.MONOSPACE
    }

    private val hudSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF59E0B.toInt()
        textSize = 23f
        typeface = Typeface.MONOSPACE
    }

    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDD0C1016.toInt()
        style = Paint.Style.FILL
    }

    private val hudBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2B3A4D.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    fun formatCoord(value: Double, units: UnitSystem): String = when (units) {
        UnitSystem.MILLIMETERS -> "%.2f".format(value)
        UnitSystem.METERS -> "%.3f".format(value / 1000.0)
        UnitSystem.FEET_INCHES -> {
            val totalInches = value / 25.4
            val sign = if (totalInches < 0) "-" else ""
            val absIn = abs(totalInches)
            val feet = floor(absIn / 12.0).toInt()
            val inches = absIn - feet * 12.0
            "$sign${feet}'-${"%.2f".format(inches)}\""
        }
    }

    fun unitsSuffix(units: UnitSystem): String = when (units) {
        UnitSystem.MILLIMETERS -> "mm"
        UnitSystem.METERS -> "m"
        UnitSystem.FEET_INCHES -> "ft-in"
    }

    /** Adaptive CAD drafting grid with origin axes. */
    fun DrawScope.drawGrid(vp: ViewportTransform) {
        val targetMinorPx = 42.0
        val rawStep = targetMinorPx / vp.scale
        val exp = floor(log10(rawStep.coerceAtLeast(1e-6)))
        val base = 10.0.pow(exp)
        val frac = rawStep / base
        val minorStep = when {
            frac <= 1.0 -> base
            frac <= 2.0 -> 2.0 * base
            frac <= 5.0 -> 5.0 * base
            else -> 10.0 * base
        }
        val majorStep = minorStep * 5.0
        val bounds = vp.visibleWorldBounds(0f)

        val startX = floor(bounds.minX / minorStep) * minorStep
        val endX = ceil(bounds.maxX / minorStep) * minorStep
        val startY = floor(bounds.minY / minorStep) * minorStep
        val endY = ceil(bounds.maxY / minorStep) * minorStep

        // Guard against extreme iteration counts
        if ((endX - startX) / minorStep > 200 || (endY - startY) / minorStep > 200) return

        var x = startX
        while (x <= endX) {
            val sx = vp.worldToScreenX(x)
            val isMajor = abs((x / majorStep) - (x / majorStep).roundToInt()) < 1e-4
            val isAxis = abs(x) < minorStep * 0.01
            drawLine(
                color = when {
                    isAxis -> CadColors.AxisY
                    isMajor -> CadColors.GridMajor
                    else -> CadColors.GridMinor
                },
                start = Offset(sx, 0f),
                end = Offset(sx, size.height),
                strokeWidth = when {
                    isAxis -> 2f
                    isMajor -> 1.25f
                    else -> 0.8f
                },
            )
            x += minorStep
        }

        var y = startY
        while (y <= endY) {
            val sy = vp.worldToScreenY(y)
            val isMajor = abs((y / majorStep) - (y / majorStep).roundToInt()) < 1e-4
            val isAxis = abs(y) < minorStep * 0.01
            drawLine(
                color = when {
                    isAxis -> CadColors.AxisX
                    isMajor -> CadColors.GridMajor
                    else -> CadColors.GridMinor
                },
                start = Offset(0f, sy),
                end = Offset(size.width, sy),
                strokeWidth = when {
                    isAxis -> 2f
                    isMajor -> 1.25f
                    else -> 0.8f
                },
            )
            y += minorStep
        }
    }

    /** Live rubber-band preview of the active drawing or modify command. */
    fun DrawScope.drawRubberBand(
        vp: ViewportTransform,
        command: ActiveCommandState,
        cursorWorld: Point2D,
    ) {
        val pts = command.points
        if (pts.isEmpty()) return

        when (command.tool) {
            DraftingTool.LINE -> {
                val p0 = pts.last()
                drawWorldDashedLine(vp, p0, cursorWorld, CadColors.RubberBand)
            }
            DraftingTool.POLYLINE -> {
                for (i in 0 until pts.size - 1) {
                    drawWorldSolidLine(vp, pts[i], pts[i + 1], CadColors.RubberBand, 2.6f)
                }
                drawWorldDashedLine(vp, pts.last(), cursorWorld, CadColors.RubberBand)
            }
            DraftingTool.RECTANGLE -> {
                val p0 = pts.first()
                val sx0 = vp.worldToScreenX(p0.x)
                val sy0 = vp.worldToScreenY(p0.y)
                val sx1 = vp.worldToScreenX(cursorWorld.x)
                val sy1 = vp.worldToScreenY(cursorWorld.y)
                val left = minOf(sx0, sx1)
                val top = minOf(sy0, sy1)
                val w = abs(sx1 - sx0)
                val h = abs(sy1 - sy0)
                drawRect(
                    color = CadColors.RubberBand.copy(alpha = 0.08f),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                )
                drawRect(
                    color = CadColors.RubberBand,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    style = Stroke(width = 2.4f, pathEffect = dashedEffect),
                )
            }
            DraftingTool.CIRCLE -> {
                val c = pts.first()
                val r = hypot(cursorWorld.x - c.x, cursorWorld.y - c.y)
                drawCircle(
                    color = CadColors.RubberBand,
                    radius = (r * vp.scale).toFloat(),
                    center = Offset(vp.worldToScreenX(c.x), vp.worldToScreenY(c.y)),
                    style = Stroke(width = 2.4f, pathEffect = dashedEffect),
                )
                drawWorldDashedLine(vp, c, cursorWorld, CadColors.AccentAmber.copy(alpha = 0.7f))
            }
            DraftingTool.ARC -> {
                if (pts.size == 1) {
                    drawWorldDashedLine(vp, pts[0], cursorWorld, CadColors.RubberBand)
                } else {
                    drawWorldSolidLine(vp, pts[0], pts[1], CadColors.RubberBand.copy(alpha = 0.5f), 1.8f)
                    drawWorldDashedLine(vp, pts[1], cursorWorld, CadColors.RubberBand)
                }
            }
            DraftingTool.MOVE, DraftingTool.COPY, DraftingTool.MIRROR, DraftingTool.ROTATE -> {
                drawWorldDashedLine(vp, pts.first(), cursorWorld, CadColors.AccentAmber)
            }
            DraftingTool.DIM_LINEAR, DraftingTool.DIM_ALIGNED -> {
                if (pts.size == 1) {
                    drawWorldDashedLine(vp, pts[0], cursorWorld, CadColors.AccentAmber)
                } else {
                    val p1 = pts[0]
                    val p2 = pts[1]
                    drawWorldDashedLine(vp, p1, p2, CadColors.AccentAmber.copy(alpha = 0.5f))
                    drawWorldDashedLine(vp, p2, cursorWorld, CadColors.AccentAmber)
                }
            }
            else -> Unit
        }
    }

    /** Precision S Pen hover crosshair, OSNAP glyph, and offset coordinate HUD. */
    fun DrawScope.drawStylusCrosshair(
        vp: ViewportTransform,
        rawScreen: Offset,
        effectiveWorld: Point2D,
        snap: SnapResult?,
        units: UnitSystem,
        basePoint: Point2D?,
    ) {
        val sx = vp.worldToScreenX(effectiveWorld.x)
        val sy = vp.worldToScreenY(effectiveWorld.y)

        // Full-span hairline crosshair centered at the snapped/ortho point
        drawLine(
            color = CadColors.Crosshair,
            start = Offset(0f, sy),
            end = Offset(size.width, sy),
            strokeWidth = 1.2f,
            pathEffect = crosshairEffect,
        )
        drawLine(
            color = CadColors.Crosshair,
            start = Offset(sx, 0f),
            end = Offset(sx, size.height),
            strokeWidth = 1.2f,
            pathEffect = crosshairEffect,
        )

        // Center aperture box (classic AutoCAD pickbox feel)
        val boxHalf = 9f
        drawRect(
            color = CadColors.AccentCyan.copy(alpha = 0.85f),
            topLeft = Offset(sx - boxHalf, sy - boxHalf),
            size = Size(boxHalf * 2f, boxHalf * 2f),
            style = Stroke(width = 1.8f),
        )

        // Visual OSNAP marker
        if (snap != null) {
            drawSnapMarker(Offset(sx, sy), snap.kind)
        }

        // Coordinate readout offset above-left of the S Pen nib so the hand doesn't obscure it
        val coordLine = "X:${formatCoord(effectiveWorld.x, units)}  Y:${formatCoord(effectiveWorld.y, units)}"
        val metaLine = buildString {
            if (snap != null) {
                append(snap.kind.name)
            }
            if (basePoint != null) {
                val dist = hypot(effectiveWorld.x - basePoint.x, effectiveWorld.y - basePoint.y)
                val deg = (atan2(effectiveWorld.y - basePoint.y, effectiveWorld.x - basePoint.x) * 180.0 / PI)
                if (isNotEmpty()) append(" · ")
                append("L:${formatCoord(dist, units)}  ∠${"%.1f".format(deg)}°")
            }
        }

        val nc = drawContext.canvas.nativeCanvas
        val padX = 18f
        val padY = 12f
        val w1 = hudTextPaint.measureText(coordLine)
        val w2 = if (metaLine.isNotEmpty()) hudSubPaint.measureText(metaLine) else 0f
        val boxW = maxOf(w1, w2) + padX * 2f
        val boxH = if (metaLine.isNotEmpty()) 74f else 46f

        val anchorX = rawScreen.x.coerceIn(0f, size.width)
        val anchorY = rawScreen.y.coerceIn(0f, size.height)
        val hudLeft = (anchorX - boxW - 28f).coerceIn(14f, (size.width - boxW - 14f).coerceAtLeast(14f))
        val hudTop = (anchorY - boxH - 46f).coerceIn(14f, (size.height - boxH - 14f).coerceAtLeast(14f))

        nc.drawRoundRect(hudLeft, hudTop, hudLeft + boxW, hudTop + boxH, 12f, 12f, hudBgPaint)
        nc.drawRoundRect(hudLeft, hudTop, hudLeft + boxW, hudTop + boxH, 12f, 12f, hudBorderPaint)
        nc.drawText(coordLine, hudLeft + padX, hudTop + padY + 22f, hudTextPaint)
        if (metaLine.isNotEmpty()) {
            nc.drawText(metaLine, hudLeft + padX, hudTop + padY + 50f, hudSubPaint)
        }
    }

    private val ucsLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEAF0F7.toInt()
        textSize = 24f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    /** Classic AutoCAD 2007 X/Y UCS axis icon anchored at the bottom-left corner of the viewport. */
    fun DrawScope.drawUcsIcon() {
        val originX = 34f
        val originY = size.height - 34f
        val axisLen = 64f
        val arrow = 9f
        val boxHalf = 7f

        // Y axis (green)
        drawLine(
            color = Color(0xFF34D399),
            start = Offset(originX, originY),
            end = Offset(originX, originY - axisLen),
            strokeWidth = 2.6f,
        )
        drawLine(
            color = Color(0xFF34D399),
            start = Offset(originX - arrow * 0.65f, originY - axisLen + arrow),
            end = Offset(originX, originY - axisLen),
            strokeWidth = 2.4f,
        )
        drawLine(
            color = Color(0xFF34D399),
            start = Offset(originX + arrow * 0.65f, originY - axisLen + arrow),
            end = Offset(originX, originY - axisLen),
            strokeWidth = 2.4f,
        )

        // X axis (red)
        drawLine(
            color = Color(0xFFF87171),
            start = Offset(originX, originY),
            end = Offset(originX + axisLen, originY),
            strokeWidth = 2.6f,
        )
        drawLine(
            color = Color(0xFFF87171),
            start = Offset(originX + axisLen - arrow, originY - arrow * 0.65f),
            end = Offset(originX + axisLen, originY),
            strokeWidth = 2.4f,
        )
        drawLine(
            color = Color(0xFFF87171),
            start = Offset(originX + axisLen - arrow, originY + arrow * 0.65f),
            end = Offset(originX + axisLen, originY),
            strokeWidth = 2.4f,
        )

        // Origin square
        drawRect(
            color = CadColors.VoidBlack,
            topLeft = Offset(originX - boxHalf, originY - boxHalf),
            size = Size(boxHalf * 2f, boxHalf * 2f),
        )
        drawRect(
            color = CadColors.TextPrimary,
            topLeft = Offset(originX - boxHalf, originY - boxHalf),
            size = Size(boxHalf * 2f, boxHalf * 2f),
            style = Stroke(width = 1.8f),
        )

        // X and Y labels
        val nc = drawContext.canvas.nativeCanvas
        ucsLabelPaint.color = 0xFF34D399.toInt()
        nc.drawText("Y", originX - 8f, originY - axisLen - 10f, ucsLabelPaint)
        ucsLabelPaint.color = 0xFFF87171.toInt()
        nc.drawText("X", originX + axisLen + 8f, originY + 8f, ucsLabelPaint)
    }

    private fun DrawScope.drawSnapMarker(center: Offset, kind: SnapKind) {
        val r = 13f
        val stroke = Stroke(width = 3f)
        when (kind) {
            SnapKind.ENDPOINT -> {
                drawRect(
                    color = CadColors.SnapEndpoint,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke,
                )
            }
            SnapKind.MIDPOINT -> {
                val p = Path().apply {
                    moveTo(center.x, center.y - r * 1.15f)
                    lineTo(center.x + r * 1.05f, center.y + r * 0.9f)
                    lineTo(center.x - r * 1.05f, center.y + r * 0.9f)
                    close()
                }
                drawPath(p, color = CadColors.SnapMidpoint, style = stroke)
            }
            SnapKind.CENTER -> {
                drawCircle(
                    color = CadColors.SnapCenter,
                    radius = r,
                    center = center,
                    style = stroke,
                )
            }
            SnapKind.INTERSECTION -> {
                drawLine(CadColors.SnapIntersection, Offset(center.x - r, center.y - r), Offset(center.x + r, center.y + r), 3f)
                drawLine(CadColors.SnapIntersection, Offset(center.x + r, center.y - r), Offset(center.x - r, center.y + r), 3f)
            }
            SnapKind.PERPENDICULAR -> {
                val p = Path().apply {
                    moveTo(center.x - r, center.y - r)
                    lineTo(center.x - r, center.y + r)
                    lineTo(center.x + r, center.y + r)
                    moveTo(center.x - r, center.y)
                    lineTo(center.x, center.y)
                    lineTo(center.x, center.y + r)
                }
                drawPath(p, color = CadColors.SnapPerp, style = stroke)
            }
        }
    }

    private fun DrawScope.drawWorldSolidLine(
        vp: ViewportTransform,
        a: Point2D,
        b: Point2D,
        color: Color,
        width: Float,
    ) {
        drawLine(
            color = color,
            start = Offset(vp.worldToScreenX(a.x), vp.worldToScreenY(a.y)),
            end = Offset(vp.worldToScreenX(b.x), vp.worldToScreenY(b.y)),
            strokeWidth = width,
        )
    }

    private fun DrawScope.drawWorldDashedLine(
        vp: ViewportTransform,
        a: Point2D,
        b: Point2D,
        color: Color,
    ) {
        drawLine(
            color = color,
            start = Offset(vp.worldToScreenX(a.x), vp.worldToScreenY(a.y)),
            end = Offset(vp.worldToScreenX(b.x), vp.worldToScreenY(b.y)),
            strokeWidth = 2.4f,
            pathEffect = dashedEffect,
        )
    }

    fun applyPolarLock(base: Point2D, cursor: Point2D, length: Double?, angleDeg: Double?): Point2D {
        val dx = cursor.x - base.x
        val dy = cursor.y - base.y
        val curAngle = atan2(dy, dx)
        val curLen = hypot(dx, dy)
        val effAngle = if (angleDeg != null) angleDeg * PI / 180.0 else curAngle
        val effLen = length ?: curLen
        return Point2D(
            x = base.x + effLen * cos(effAngle),
            y = base.y + effLen * sin(effAngle),
        )
    }
}
