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
import androidx.compose.ui.unit.dp
import com.s25cad.core.AngularDimPreview
import com.s25cad.core.Bounds2D
import com.s25cad.core.Point2D
import com.s25cad.core.SnapKind
import com.s25cad.core.SnapResult
import com.s25cad.core.UnitSystem
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.DraftingTool
import com.s25cad.state.XLineMode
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
    private val trackingGreen = Color(0xFF00E676)

    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEAF0F7.toInt()
        textSize = 26f
        typeface = Typeface.MONOSPACE
    }

    private val hudSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00D4FF.toInt()
        textSize = 22f
        typeface = Typeface.MONOSPACE
    }

    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC161D26.toInt()
        style = Paint.Style.FILL
    }

    private val hudBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00D4FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val polarBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDD0E221A.toInt()
        style = Paint.Style.FILL
    }

    private val polarBadgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E676.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
    }

    private val polarBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E676.toInt()
        textSize = 21f
        typeface = Typeface.MONOSPACE
    }

    private val dimLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00D4FF.toInt()
        textSize = 26f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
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

    /** Generate regular N-gon vertices (inscribed or circumscribed) centered at `center`. */
    fun regularPolygonVertices(
        center: Point2D,
        cursor: Point2D,
        sides: Int,
        circumscribed: Boolean,
        overrideRadius: Double? = null,
    ): List<Point2D> {
        val n = sides.coerceIn(3, 64)
        val dx = cursor.x - center.x
        val dy = cursor.y - center.y
        val rawDist = overrideRadius ?: hypot(dx, dy)
        if (rawDist <= 1e-6 || !rawDist.isFinite()) return emptyList()
        val baseAngle = if (hypot(dx, dy) > 1e-6) atan2(dy, dx) else 0.0
        val vertexRadius = if (circumscribed) rawDist / cos(PI / n) else rawDist
        val startAngle = if (circumscribed) baseAngle + PI / n else baseAngle
        return List(n) { i ->
            val a = startAngle + (2.0 * PI * i) / n
            Point2D(center.x + vertexRadius * cos(a), center.y + vertexRadius * sin(a))
        }
    }

    /** Clip an infinite line (`origin + t * dir`) to a visible world bounding box. */
    fun clipInfiniteLine(origin: Point2D, dir: Point2D, bounds: Bounds2D): Pair<Point2D, Point2D>? {
        val len = hypot(dir.x, dir.y)
        if (len <= 1e-9 || !len.isFinite()) return null
        val ux = dir.x / len
        val uy = dir.y / len
        var tMin = Double.NEGATIVE_INFINITY
        var tMax = Double.POSITIVE_INFINITY

        if (abs(ux) > 1e-9) {
            val t1 = (bounds.minX - origin.x) / ux
            val t2 = (bounds.maxX - origin.x) / ux
            tMin = maxOf(tMin, minOf(t1, t2))
            tMax = minOf(tMax, maxOf(t1, t2))
        } else if (origin.x < bounds.minX || origin.x > bounds.maxX) {
            return null
        }

        if (abs(uy) > 1e-9) {
            val t1 = (bounds.minY - origin.y) / uy
            val t2 = (bounds.maxY - origin.y) / uy
            tMin = maxOf(tMin, minOf(t1, t2))
            tMax = minOf(tMax, maxOf(t1, t2))
        } else if (origin.y < bounds.minY || origin.y > bounds.maxY) {
            return null
        }

        if (!tMin.isFinite() || !tMax.isFinite() || tMax < tMin) return null
        return Point2D(origin.x + ux * tMin, origin.y + uy * tMin) to
            Point2D(origin.x + ux * tMax, origin.y + uy * tMax)
    }

    /** Smooth cubic Catmull-Rom curve points for live Spline preview. */
    fun sampleCatmullRom(fitPoints: List<Point2D>, closed: Boolean = false, samplesPerSpan: Int = 10): List<Point2D> {
        val n = fitPoints.size
        if (n < 2) return fitPoints
        if (n == 2 && !closed) return fitPoints
        val spans = if (closed) n else n - 1
        val out = ArrayList<Point2D>(spans * samplesPerSpan + 1)

        fun get(idx: Int): Point2D = when {
            closed -> fitPoints[((idx % n) + n) % n]
            idx < 0 -> Point2D(
                2 * fitPoints[0].x - fitPoints[1].x,
                2 * fitPoints[0].y - fitPoints[1].y,
            )
            idx >= n -> Point2D(
                2 * fitPoints[n - 1].x - fitPoints[n - 2].x,
                2 * fitPoints[n - 1].y - fitPoints[n - 2].y,
            )
            else -> fitPoints[idx]
        }

        out.add(fitPoints[0])
        for (i in 0 until spans) {
            val p0 = get(i - 1)
            val p1 = get(i)
            val p2 = get(i + 1)
            val p3 = get(i + 2)
            for (s in 1..samplesPerSpan) {
                val t = s.toDouble() / samplesPerSpan
                val t2 = t * t
                val t3 = t2 * t
                val x = 0.5 * (
                    (2 * p1.x) +
                        (-p0.x + p2.x) * t +
                        (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 +
                        (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3
                    )
                val y = 0.5 * (
                    (2 * p1.y) +
                        (-p0.y + p2.y) * t +
                        (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 +
                        (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3
                    )
                out.add(Point2D(x, y))
            }
        }
        return out
    }

    /** Generate a closed scalloped revision-cloud polyline with outward circular arc bulges. */
    fun buildRevcloudPolyline(rawPoints: List<Point2D>, arcLength: Double, closed: Boolean = true): List<Point2D> {
        if (rawPoints.size < 2 || arcLength <= 1e-4) return rawPoints
        // 1. Resample the path at roughly `arcLength` chord spacing
        val resampled = mutableListOf(rawPoints.first())
        val work = if (closed && rawPoints.size >= 3) rawPoints + rawPoints.first() else rawPoints
        var accum = 0.0
        for (i in 0 until work.size - 1) {
            var a = work[i]
            val b = work[i + 1]
            var segLen = hypot(b.x - a.x, b.y - a.y)
            while (segLen > 1e-6 && accum + segLen >= arcLength) {
                val remain = arcLength - accum
                val t = remain / segLen
                val p = Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                resampled.add(p)
                a = p
                segLen -= remain
                accum = 0.0
            }
            accum += segLen
        }
        if (resampled.size < 2) return rawPoints
        if (closed && resampled.size >= 3) {
            val d = hypot(resampled.last().x - resampled.first().x, resampled.last().y - resampled.first().y)
            if (d < arcLength * 0.4) {
                resampled.removeAt(resampled.lastIndex)
            }
        } else if (!closed) {
            resampled.add(rawPoints.last())
        }

        // Determine polygon signed area to orient bulges consistently outward.
        val areaSign = if (closed && resampled.size >= 3) {
            var area = 0.0
            for (i in resampled.indices) {
                val p1 = resampled[i]
                val p2 = resampled[(i + 1) % resampled.size]
                area += (p1.x * p2.y - p2.x * p1.y)
            }
            // CCW (area > 0) => outward normal is (dy, -dx); CW => (-dy, dx).
            if (area >= 0.0) 1.0 else -1.0
        } else {
            1.0
        }

        // 2. Replace each chord with a smooth semicircular outward arc bulge.
        val out = ArrayList<Point2D>(resampled.size * 6)
        val count = if (closed && resampled.size >= 3) resampled.size else resampled.size - 1
        val segsPerArc = 6
        for (i in 0 until count) {
            val p1 = resampled[i]
            val p2 = resampled[(i + 1) % resampled.size]
            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            val chord = hypot(dx, dy)
            if (chord <= 1e-6) continue
            val mx = 0.5 * (p1.x + p2.x)
            val my = 0.5 * (p1.y + p2.y)
            val nx = (dy / chord) * areaSign
            val ny = (-dx / chord) * areaSign
            val bulgeH = chord * 0.36
            val ux = dx / chord
            val uy = dy / chord
            for (s in 0 until segsPerArc) {
                val ang = PI * s / segsPerArc
                val along = -0.5 * chord * cos(ang)
                val outH = bulgeH * sin(ang)
                out.add(Point2D(mx + ux * along + nx * outH, my + uy * along + ny * outH))
            }
        }
        return if (out.size >= 2) out else rawPoints
    }

    /** Live rubber-band preview of the active drawing or modify command. */
    fun DrawScope.drawRubberBand(
        vp: ViewportTransform,
        command: ActiveCommandState,
        cursorWorld: Point2D,
        leaderTextPlacement: com.s25cad.core.LeaderTextPlacement = com.s25cad.core.LeaderTextPlacement.AT_END,
    ) {
        val pts = command.points
        val visBounds = vp.visibleWorldBounds(0f)

        // Revcloud freehand drag preview (no committed points required yet)
        if (command.tool == DraftingTool.REVCLOUD && command.revcloudDragPoints.size >= 2) {
            val arcLen = command.revcloudArcLength ?: (vp.worldPerPx * 28.0).coerceAtLeast(1.0)
            val preview = buildRevcloudPolyline(command.revcloudDragPoints, arcLen, closed = true)
            drawWorldPath(vp, preview, CadColors.RubberBand, 2.4f, closed = true, dashed = false)
            return
        }

        // XLine H / V / A modes preview immediately on hover even before Point 1 is tapped.
        if (command.tool == DraftingTool.XLINE && command.xlineMode != XLineMode.TWO_POINT) {
            val dir = when (command.xlineMode) {
                XLineMode.HORIZONTAL -> Point2D(1.0, 0.0)
                XLineMode.VERTICAL -> Point2D(0.0, 1.0)
                XLineMode.ANGLE -> {
                    val rad = command.xlineAngleDeg * PI / 180.0
                    Point2D(cos(rad), sin(rad))
                }
                XLineMode.TWO_POINT -> Point2D(1.0, 0.0)
            }
            clipInfiniteLine(cursorWorld, dir, visBounds)?.let { (a, b) ->
                drawWorldDashedLine(vp, a, b, CadColors.RubberBand)
            }
            return
        }

        if (pts.isEmpty() && command.tool != DraftingTool.STRETCH && command.tool != DraftingTool.ARRAY) return

        when (command.tool) {
            DraftingTool.LINE -> {
                drawWorldDashedLine(vp, pts.last(), cursorWorld, CadColors.RubberBand)
            }
            DraftingTool.XLINE -> {
                val origin = pts.first()
                val dir = Point2D(cursorWorld.x - origin.x, cursorWorld.y - origin.y)
                clipInfiniteLine(origin, dir, visBounds)?.let { (a, b) ->
                    drawWorldDashedLine(vp, a, b, CadColors.RubberBand)
                }
            }
            DraftingTool.POLYLINE -> {
                for (i in 0 until pts.size - 1) {
                    drawWorldSolidLine(vp, pts[i], pts[i + 1], CadColors.RubberBand, 2.6f)
                }
                drawWorldDashedLine(vp, pts.last(), cursorWorld, CadColors.RubberBand)
            }
            DraftingTool.POLYGON -> {
                val verts = regularPolygonVertices(
                    center = pts.first(),
                    cursor = cursorWorld,
                    sides = command.polygonSides,
                    circumscribed = command.polygonCircumscribed,
                    overrideRadius = command.lockedLength,
                )
                if (verts.size >= 3) {
                    drawWorldPath(vp, verts, CadColors.RubberBand, 2.4f, closed = true, dashed = true)
                    drawWorldDashedLine(vp, pts.first(), cursorWorld, CadColors.AccentAmber.copy(alpha = 0.65f))
                }
            }
            DraftingTool.SPLINE -> {
                val live = pts + cursorWorld
                val sampled = sampleCatmullRom(live, closed = false, samplesPerSpan = 10)
                drawWorldPath(vp, sampled, CadColors.RubberBand, 2.4f, closed = false, dashed = true)
                for (p in pts) {
                    drawCircle(
                        color = CadColors.AccentAmber,
                        radius = 4f,
                        center = Offset(vp.worldToScreenX(p.x), vp.worldToScreenY(p.y)),
                    )
                }
            }
            DraftingTool.REVCLOUD -> {
                val live = pts + cursorWorld
                val arcLen = command.revcloudArcLength ?: (vp.worldPerPx * 28.0).coerceAtLeast(1.0)
                val preview = buildRevcloudPolyline(live, arcLen, closed = live.size >= 3)
                drawWorldPath(vp, preview, CadColors.RubberBand, 2.4f, closed = live.size >= 3, dashed = true)
            }
            DraftingTool.ELLIPSE -> {
                val c = pts.first()
                if (pts.size == 1) {
                    drawWorldDashedLine(vp, c, cursorWorld, CadColors.AccentAmber)
                } else {
                    val majEnd = pts[1]
                    val majVec = Point2D(majEnd.x - c.x, majEnd.y - c.y)
                    val majLen = hypot(majVec.x, majVec.y)
                    if (majLen > 1e-6) {
                        val nx = -majVec.y / majLen
                        val ny = majVec.x / majLen
                        val minLen = abs((cursorWorld.x - c.x) * nx + (cursorWorld.y - c.y) * ny)
                            .coerceAtLeast(majLen * 0.05)
                        val ratio = minLen / majLen
                        val steps = 48
                        val elPts = List(steps) { i ->
                            val a = 2.0 * PI * i / steps
                            Point2D(
                                c.x + majVec.x * cos(a) + nx * minLen * sin(a),
                                c.y + majVec.y * cos(a) + ny * minLen * sin(a),
                            )
                        }
                        drawWorldPath(vp, elPts, CadColors.RubberBand, 2.4f, closed = true, dashed = true)
                        drawWorldDashedLine(vp, c, majEnd, CadColors.AccentAmber.copy(alpha = 0.6f))
                        if (ratio > 0) {
                            drawWorldDashedLine(vp, c, cursorWorld, CadColors.AccentAmber.copy(alpha = 0.45f))
                        }
                    }
                }
            }
            DraftingTool.RECTANGLE, DraftingTool.PLOT_WINDOW -> {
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
            DraftingTool.IMAGE_PLACE -> {
                val p0 = pts.first()
                val dx = cursorWorld.x - p0.x
                val dy = cursorWorld.y - p0.y
                val minX = minOf(p0.x, cursorWorld.x)
                val maxX = maxOf(p0.x, cursorWorld.x)
                val minY = minOf(p0.y, cursorWorld.y)
                val maxY = maxOf(p0.y, cursorWorld.y)
                val sx0 = vp.worldToScreenX(minX)
                val sy0 = vp.worldToScreenY(maxY)
                val sx1 = vp.worldToScreenX(maxX)
                val sy1 = vp.worldToScreenY(minY)
                drawRect(
                    color = CadColors.AccentCyan.copy(alpha = 0.14f),
                    topLeft = Offset(sx0, sy0),
                    size = androidx.compose.ui.geometry.Size((sx1 - sx0).coerceAtLeast(1f), (sy1 - sy0).coerceAtLeast(1f)),
                )
                drawWorldDashedLine(vp, Point2D(minX, minY), Point2D(maxX, minY), CadColors.AccentCyan)
                drawWorldDashedLine(vp, Point2D(maxX, minY), Point2D(maxX, maxY), CadColors.AccentCyan)
                drawWorldDashedLine(vp, Point2D(maxX, maxY), Point2D(minX, maxY), CadColors.AccentCyan)
                drawWorldDashedLine(vp, Point2D(minX, maxY), Point2D(minX, minY), CadColors.AccentCyan)
                drawWorldDashedLine(vp, p0, cursorWorld, CadColors.AccentAmber)
            }
            DraftingTool.LEADER -> {
                for (i in 0 until pts.size - 1) {
                    drawWorldSolidLine(vp, pts[i], pts[i + 1], CadColors.RubberBand, 2.2f)
                }
                val last = pts.last()
                drawWorldDashedLine(vp, last, cursorWorld, CadColors.RubberBand)
                // Arrowhead at tip (points[0]) pointing away from second vertex / cursor
                val p1 = if (pts.size >= 2) pts[1] else cursorWorld
                val tipX = vp.worldToScreenX(pts[0].x)
                val tipY = vp.worldToScreenY(pts[0].y)
                val p1X = vp.worldToScreenX(p1.x)
                val p1Y = vp.worldToScreenY(p1.y)
                val dx = p1X - tipX
                val dy = p1Y - tipY
                val segLen = hypot(dx, dy)
                if (segLen > 2f) {
                    val ux = dx / segLen
                    val uy = dy / segLen
                    val nx = -uy
                    val ny = ux
                    val aLen = 18f
                    val aHw = 5f
                    val path = Path().apply {
                        moveTo(tipX, tipY)
                        lineTo(tipX + ux * aLen + nx * aHw, tipY + uy * aLen + ny * aHw)
                        lineTo(tipX + ux * aLen - nx * aHw, tipY + uy * aLen - ny * aHw)
                        close()
                    }
                    drawPath(path, color = CadColors.RubberBand)
                }
                // Live horizontal landing dogleg preview at cursor
                val dirX = if (cursorWorld.x >= last.x) 1f else -1f
                val cx = vp.worldToScreenX(cursorWorld.x)
                val cy = vp.worldToScreenY(cursorWorld.y)
                val dogLen = if (leaderTextPlacement == com.s25cad.core.LeaderTextPlacement.AT_END) 36f else 62f
                drawLine(
                    color = CadColors.AccentAmber,
                    start = Offset(cx, cy),
                    end = Offset(cx + dirX * dogLen, cy),
                    strokeWidth = 2.2f,
                )
                val noteHintPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF00D4FF.toInt()
                    textSize = 20f
                    textAlign = if (dirX >= 0f) android.graphics.Paint.Align.LEFT else android.graphics.Paint.Align.RIGHT
                }
                val (nx, ny) = when (leaderTextPlacement) {
                    com.s25cad.core.LeaderTextPlacement.ABOVE -> (cx + dirX * 5f) to (cy - 6f)
                    com.s25cad.core.LeaderTextPlacement.BELOW -> (cx + dirX * 5f) to (cy + 22f)
                    com.s25cad.core.LeaderTextPlacement.AT_END -> (cx + dirX * (dogLen + 6f)) to (cy + 7f)
                }
                drawContext.canvas.nativeCanvas.drawText("NOTE", nx, ny, noteHintPaint)
            }
            DraftingTool.MOVE, DraftingTool.COPY, DraftingTool.MIRROR, DraftingTool.ROTATE -> {
                drawWorldDashedLine(vp, pts.first(), cursorWorld, CadColors.AccentAmber)
            }
            DraftingTool.SCALE -> {
                val basePt = pts.first()
                when (command.scaleRefStage) {
                    com.s25cad.state.ScaleRefStage.REF_P2 -> {
                        val rp1 = command.scaleRefP1 ?: basePt
                        drawScaleCaliper(vp, rp1, cursorWorld, "Ref: %.3f", CadColors.AccentAmber)
                    }
                    com.s25cad.state.ScaleRefStage.NEW_P2 -> {
                        val np1 = command.scaleNewP1 ?: basePt
                        val refLen = command.scaleRefLength ?: 0.0
                        val newLen = hypot(cursorWorld.x - np1.x, cursorWorld.y - np1.y)
                        val ratioStr = if (refLen > 1e-6) " (%.2f×)".format(newLen / refLen) else ""
                        drawScaleCaliper(vp, np1, cursorWorld, "New: %.3f$ratioStr", CadColors.AccentCyan)
                    }
                    com.s25cad.state.ScaleRefStage.REF_NEW, com.s25cad.state.ScaleRefStage.NEW_P1 -> {
                        val refLen = command.scaleRefLength ?: 0.0
                        val rp1 = command.scaleRefP1
                        val rp2 = command.scaleRefP2
                        if (rp1 != null && rp2 != null) {
                            drawWorldSolidLine(vp, rp1, rp2, CadColors.AccentAmber.copy(alpha = 0.7f), 2.0f)
                        }
                        val liveLen = hypot(cursorWorld.x - basePt.x, cursorWorld.y - basePt.y)
                        val liveFactor = if (refLen > 1e-6 && liveLen > 1e-6) liveLen / refLen else 1.0
                        drawWorldDashedLine(vp, basePt, cursorWorld, CadColors.AccentCyan)
                        drawScaleCaliper(vp, basePt, cursorWorld, "Scale: %.2f×", CadColors.AccentCyan, overrideValue = liveFactor)
                    }
                    else -> {
                        drawWorldDashedLine(vp, basePt, cursorWorld, CadColors.AccentAmber)
                    }
                }
            }
            DraftingTool.STRETCH -> {
                val c1 = command.stretchCorner1
                val c2 = command.stretchCorner2
                if (c1 != null) {
                    val end = c2 ?: cursorWorld
                    val sx0 = vp.worldToScreenX(c1.x)
                    val sy0 = vp.worldToScreenY(c1.y)
                    val sx1 = vp.worldToScreenX(end.x)
                    val sy1 = vp.worldToScreenY(end.y)
                    val left = minOf(sx0, sx1)
                    val top = minOf(sy0, sy1)
                    val w = abs(sx1 - sx0)
                    val h = abs(sy1 - sy0)
                    val crossingCol = Color(0xFF22C55E)
                    drawRect(
                        color = crossingCol.copy(alpha = 0.12f),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                    )
                    drawRect(
                        color = crossingCol,
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        style = Stroke(width = 2.0f, pathEffect = dashedEffect),
                    )
                }
                if (pts.isNotEmpty() && c2 != null) {
                    drawWorldDashedLine(vp, pts.first(), cursorWorld, CadColors.AccentAmber)
                }
            }
            DraftingTool.ARRAY -> {
                val pc = command.arrayPolarCenter
                if (pc != null && command.arrayMode == com.s25cad.state.ArrayMode.POLAR) {
                    drawCircle(
                        color = CadColors.AccentAmber,
                        radius = 6f,
                        center = Offset(vp.worldToScreenX(pc.x), vp.worldToScreenY(pc.y)),
                        style = Stroke(width = 2f),
                    )
                }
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
            DraftingTool.DIM_ANGULAR -> {
                val prev = command.angularPreview
                if (prev != null) {
                    drawAngularDimPreview(vp, prev)
                } else if (pts.size == 1) {
                    drawWorldDashedLine(vp, pts[0], cursorWorld, CadColors.AccentAmber)
                } else if (pts.size == 2) {
                    drawWorldDashedLine(vp, pts[0], pts[1], CadColors.AccentAmber.copy(alpha = 0.7f))
                    drawWorldDashedLine(vp, pts[0], cursorWorld, CadColors.AccentAmber)
                }
            }
            else -> Unit
        }
    }

    /** Render live preview of all picked Hatch regions with actual clipped Rust pattern segments & solid fills. */
    fun DrawScope.drawHatchPreview(vp: ViewportTransform, preview: com.s25cad.core.HatchPreview) {
        val nc = drawContext.canvas.nativeCanvas
        if (preview.filledPolygons.isNotEmpty()) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0x5500D4FF
            }
            for (poly in preview.filledPolygons) {
                if (poly.outer.size < 6) continue
                val nativePath = android.graphics.Path().apply {
                    fillType = android.graphics.Path.FillType.EVEN_ODD
                    var i = 0
                    while (i + 1 < poly.outer.size) {
                        val sx = vp.worldToScreenX(poly.outer[i].toDouble())
                        val sy = vp.worldToScreenY(poly.outer[i + 1].toDouble())
                        if (i == 0) moveTo(sx, sy) else lineTo(sx, sy)
                        i += 2
                    }
                    close()
                    for (hole in poly.holes) {
                        if (hole.size < 6) continue
                        var j = 0
                        while (j + 1 < hole.size) {
                            val sx = vp.worldToScreenX(hole[j].toDouble())
                            val sy = vp.worldToScreenY(hole[j + 1].toDouble())
                            if (j == 0) moveTo(sx, sy) else lineTo(sx, sy)
                            j += 2
                        }
                        close()
                    }
                }
                nc.drawPath(nativePath, fillPaint)
            }
        }

        // Draw actual clipped pattern line segments in translucent cyan
        val segs = preview.segments
        val patternColor = CadColors.AccentCyan.copy(alpha = 0.78f)
        var s = 0
        while (s + 3 < segs.size) {
            drawLine(
                color = patternColor,
                start = Offset(vp.worldToScreenX(segs[s].toDouble()), vp.worldToScreenY(segs[s + 1].toDouble())),
                end = Offset(vp.worldToScreenX(segs[s + 2].toDouble()), vp.worldToScreenY(segs[s + 3].toDouble())),
                strokeWidth = 1.6f,
            )
            s += 4
        }

        // Crisp dashed boundary outlines (cyan outer loops, amber island holes)
        for (b in preview.boundaries) {
            if (b.outerLoop.size >= 3) {
                drawWorldPath(vp, b.outerLoop, CadColors.AccentCyan, 2.4f, closed = true, dashed = true)
            }
            for (hole in b.islands) {
                if (hole.size >= 3) {
                    drawWorldPath(vp, hole, CadColors.AccentAmber, 1.8f, closed = true, dashed = true)
                }
            }
        }
    }

    /** AutoCAD Blue Window (L→R, solid border) / Green Crossing (R→L, dashed border) selection rectangle. */
    fun DrawScope.drawSelectionBox(startScreen: Offset, currentScreen: Offset) {
        val crossing = currentScreen.x < startScreen.x
        val left = minOf(startScreen.x, currentScreen.x)
        val top = minOf(startScreen.y, currentScreen.y)
        val width = abs(currentScreen.x - startScreen.x)
        val height = abs(currentScreen.y - startScreen.y)
        val fillColor = if (crossing) Color(0x3300E676) else Color(0x332196F3)
        val borderColor = if (crossing) Color(0xFF00E676) else Color(0xFF2196F3)
        val strokePx = 1.5f * density
        drawRect(
            color = fillColor,
            topLeft = Offset(left, top),
            size = Size(width, height),
        )
        drawRect(
            color = borderColor,
            topLeft = Offset(left, top),
            size = Size(width, height),
            style = Stroke(
                width = strokePx,
                pathEffect = if (crossing) dashedEffect else null,
            ),
        )
    }

    /** Render live translucent ghost segments while placing a BlockReference. */
    fun DrawScope.drawBlockGhostPreview(vp: ViewportTransform, segments: List<Float>) {
        val col = CadColors.AccentCyan.copy(alpha = 0.72f)
        var i = 0
        while (i + 3 < segments.size) {
            drawLine(
                color = col,
                start = Offset(vp.worldToScreenX(segments[i].toDouble()), vp.worldToScreenY(segments[i + 1].toDouble())),
                end = Offset(vp.worldToScreenX(segments[i + 2].toDouble()), vp.worldToScreenY(segments[i + 3].toDouble())),
                strokeWidth = 2.0f,
                pathEffect = dashedEffect,
            )
            i += 4
        }
    }

    /** Render live Angular Dimension preview from Rust's `preview_angular_dimension`. */
    fun DrawScope.drawAngularDimPreview(vp: ViewportTransform, preview: AngularDimPreview) {
        val segs = preview.segments
        val col = CadColors.AccentCyan.copy(alpha = 0.90f)
        var i = 0
        while (i + 3 < segs.size) {
            drawLine(
                color = col,
                start = Offset(vp.worldToScreenX(segs[i].toDouble()), vp.worldToScreenY(segs[i + 1].toDouble())),
                end = Offset(vp.worldToScreenX(segs[i + 2].toDouble()), vp.worldToScreenY(segs[i + 3].toDouble())),
                strokeWidth = 2.0f,
            )
            i += 4
        }
        val nc = drawContext.canvas.nativeCanvas
        val lx = vp.worldToScreenX(preview.labelPos.x)
        val ly = vp.worldToScreenY(preview.labelPos.y)
        nc.save()
        nc.translate(lx, ly)
        nc.rotate(-(preview.labelRotRad * 180f / PI.toFloat()))
        nc.drawText(preview.label, 0f, 0f, dimLabelPaint)
        nc.restore()
    }

    /** Render dashed green Polar Tracking ray across the viewport plus compact `Polar: XX°` badge. */
    fun DrawScope.drawPolarTrackingRay(
        vp: ViewportTransform,
        base: Point2D,
        angleDeg: Double,
        rawScreen: Offset,
    ) {
        val rad = angleDeg * PI / 180.0
        val dir = Point2D(cos(rad), sin(rad))
        clipInfiniteLine(base, dir, vp.visibleWorldBounds(0f))?.let { (a, b) ->
            drawLine(
                color = trackingGreen.copy(alpha = 0.85f),
                start = Offset(vp.worldToScreenX(a.x), vp.worldToScreenY(a.y)),
                end = Offset(vp.worldToScreenX(b.x), vp.worldToScreenY(b.y)),
                strokeWidth = 1.6f,
                pathEffect = dashedEffect,
            )
        }
        val normDeg = ((angleDeg % 360.0) + 360.0) % 360.0
        val label = "Polar: ${"%.0f".format(normDeg)}°"
        val nc = drawContext.canvas.nativeCanvas
        val tw = polarBadgeTextPaint.measureText(label)
        val padX = 12f
        val bh = 34f
        val bw = tw + padX * 2f
        val bx = (rawScreen.x + 28f).coerceIn(12f, (size.width - bw - 12f).coerceAtLeast(12f))
        val by = (rawScreen.y + 24f).coerceIn(12f, (size.height - bh - 12f).coerceAtLeast(12f))
        nc.drawRoundRect(bx, by, bx + bw, by + bh, 8f, 8f, polarBadgeBgPaint)
        nc.drawRoundRect(bx, by, bx + bw, by + bh, 8f, 8f, polarBadgeBorderPaint)
        nc.drawText(label, bx + padX, by + 24f, polarBadgeTextPaint)
    }

    /** Render OTRACK acquired point `+` markers, dashed green alignment rays with labels, and ray-intersection `X` glyph. */
    fun DrawScope.drawOtrackOverlay(
        vp: ViewportTransform,
        acquiredPoints: List<com.s25cad.state.AcquiredOtrackPoint>,
        activeRays: List<com.s25cad.state.ActiveTrackRay>,
        intersection: Point2D?,
        intersectionLabel: String? = null,
    ) {
        val half = 7.dp.toPx()
        val nc = drawContext.canvas.nativeCanvas
        for (ap in acquiredPoints) {
            val sx = vp.worldToScreenX(ap.point.x)
            val sy = vp.worldToScreenY(ap.point.y)
            drawLine(trackingGreen, Offset(sx - half, sy), Offset(sx + half, sy), strokeWidth = 2.0f)
            drawLine(trackingGreen, Offset(sx, sy - half), Offset(sx, sy + half), strokeWidth = 2.0f)
        }
        for (ray in activeRays) {
            val ax = vp.worldToScreenX(ray.origin.x)
            val ay = vp.worldToScreenY(ray.origin.y)
            val bx = vp.worldToScreenX(ray.end.x)
            val by = vp.worldToScreenY(ray.end.y)
            drawLine(
                color = trackingGreen.copy(alpha = 0.85f),
                start = Offset(ax, ay),
                end = Offset(bx, by),
                strokeWidth = 1.6f,
                pathEffect = dashedEffect,
            )
            if (ray.label.isNotEmpty() && intersection == null) {
                val mx = (ax + bx) * 0.5f
                val my = (ay + by) * 0.5f
                val tw = polarBadgeTextPaint.measureText(ray.label)
                val padX = 10f
                val bh = 30f
                val bw = tw + padX * 2f
                val rx = (mx + 12f).coerceIn(8f, (size.width - bw - 8f).coerceAtLeast(8f))
                val ry = (my - bh - 8f).coerceIn(8f, (size.height - bh - 8f).coerceAtLeast(8f))
                nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBgPaint)
                nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBorderPaint)
                nc.drawText(ray.label, rx + padX, ry + 21f, polarBadgeTextPaint)
            }
        }
        if (intersection != null) {
            val ix = vp.worldToScreenX(intersection.x)
            val iy = vp.worldToScreenY(intersection.y)
            val xr = 9.dp.toPx()
            drawLine(trackingGreen, Offset(ix - xr, iy - xr), Offset(ix + xr, iy + xr), strokeWidth = 2.5f)
            drawLine(trackingGreen, Offset(ix + xr, iy - xr), Offset(ix - xr, iy + xr), strokeWidth = 2.5f)
            if (!intersectionLabel.isNullOrEmpty()) {
                val tw = polarBadgeTextPaint.measureText(intersectionLabel)
                val padX = 10f
                val bh = 30f
                val bw = tw + padX * 2f
                val rx = (ix + 16f).coerceIn(8f, (size.width - bw - 8f).coerceAtLeast(8f))
                val ry = (iy - bh - 12f).coerceIn(8f, (size.height - bh - 8f).coerceAtLeast(8f))
                nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBgPaint)
                nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBorderPaint)
                nc.drawText(intersectionLabel, rx + padX, ry + 21f, polarBadgeTextPaint)
            }
        }
    }

    /** Precision S Pen / finger-draw crosshair, OSNAP glyph, and optional DYN floating HUD pill. */
    fun DrawScope.drawStylusCrosshair(
        vp: ViewportTransform,
        rawScreen: Offset,
        effectiveWorld: Point2D,
        snap: SnapResult?,
        units: UnitSystem,
        basePoint: Point2D?,
        dynInputEnabled: Boolean = true,
        command: ActiveCommandState = ActiveCommandState(),
        polarSnapAngleDeg: Double? = null,
    ) {
        val sx = vp.worldToScreenX(effectiveWorld.x)
        val sy = vp.worldToScreenY(effectiveWorld.y)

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

        val boxHalf = 9f
        drawRect(
            color = CadColors.AccentCyan.copy(alpha = 0.85f),
            topLeft = Offset(sx - boxHalf, sy - boxHalf),
            size = Size(boxHalf * 2f, boxHalf * 2f),
            style = Stroke(width = 1.8f),
        )

        if (snap != null) {
            drawSnapMarker(Offset(sx, sy), snap.kind)
        }

        if (!dynInputEnabled) return

        val primaryLine: String
        val secondaryLine: String
        when {
            command.tool == DraftingTool.DIM_ANGULAR && command.angularPreview != null -> {
                primaryLine = "∠ ${command.angularPreview.label}"
                secondaryLine = if (snap != null) snap.kind.name else "R:${formatCoord(command.angularPreview.radius, units)}"
            }
            (command.tool == DraftingTool.RECTANGLE || command.tool == DraftingTool.PLOT_WINDOW) && basePoint != null -> {
                val w = abs(effectiveWorld.x - basePoint.x)
                val h = abs(effectiveWorld.y - basePoint.y)
                primaryLine = "${formatCoord(w, units)} × ${formatCoord(h, units)}"
                secondaryLine = snap?.kind?.name ?: "X:${formatCoord(effectiveWorld.x, units)} Y:${formatCoord(effectiveWorld.y, units)}"
            }
            command.tool == DraftingTool.CIRCLE && basePoint != null -> {
                val r = hypot(effectiveWorld.x - basePoint.x, effectiveWorld.y - basePoint.y)
                primaryLine = "R: ${formatCoord(r, units)}"
                secondaryLine = snap?.kind?.name ?: "D: ${formatCoord(r * 2.0, units)}"
            }
            command.tool == DraftingTool.ROTATE && basePoint != null -> {
                val deg = (atan2(effectiveWorld.y - basePoint.y, effectiveWorld.x - basePoint.x) * 180.0 / PI)
                primaryLine = "∠ ${"%.1f".format(deg)}°"
                secondaryLine = snap?.kind?.name ?: "Pivot"
            }
            basePoint != null -> {
                val dist = hypot(effectiveWorld.x - basePoint.x, effectiveWorld.y - basePoint.y)
                val deg = (atan2(effectiveWorld.y - basePoint.y, effectiveWorld.x - basePoint.x) * 180.0 / PI)
                primaryLine = "L:${formatCoord(dist, units)}  ∠${"%.1f".format(deg)}°"
                secondaryLine = buildString {
                    if (snap != null) append(snap.kind.name)
                    if (polarSnapAngleDeg != null) {
                        if (isNotEmpty()) append(" · ")
                        append("POLAR")
                    }
                }
            }
            else -> {
                primaryLine = "X:${formatCoord(effectiveWorld.x, units)}  Y:${formatCoord(effectiveWorld.y, units)}"
                secondaryLine = snap?.kind?.name ?: ""
            }
        }

        val nc = drawContext.canvas.nativeCanvas
        val padX = 16f
        val padY = 10f
        val offsetPx = 32.dp.toPx()
        val w1 = hudTextPaint.measureText(primaryLine)
        val w2 = if (secondaryLine.isNotEmpty()) hudSubPaint.measureText(secondaryLine) else 0f
        val boxW = maxOf(w1, w2) + padX * 2f
        val boxH = if (secondaryLine.isNotEmpty()) 68f else 44f

        val anchorX = rawScreen.x.coerceIn(0f, size.width)
        val anchorY = rawScreen.y.coerceIn(0f, size.height)
        val hudLeft = (anchorX - boxW - offsetPx * 0.55f).coerceIn(14f, (size.width - boxW - 14f).coerceAtLeast(14f))
        val hudTop = (anchorY - boxH - offsetPx).coerceIn(14f, (size.height - boxH - 14f).coerceAtLeast(14f))

        nc.drawRoundRect(hudLeft, hudTop, hudLeft + boxW, hudTop + boxH, 10f, 10f, hudBgPaint)
        nc.drawRoundRect(hudLeft, hudTop, hudLeft + boxW, hudTop + boxH, 10f, 10f, hudBorderPaint)
        nc.drawText(primaryLine, hudLeft + padX, hudTop + padY + 21f, hudTextPaint)
        if (secondaryLine.isNotEmpty()) {
            nc.drawText(secondaryLine, hudLeft + padX, hudTop + padY + 46f, hudSubPaint)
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

        drawLine(Color(0xFF34D399), Offset(originX, originY), Offset(originX, originY - axisLen), 2.6f)
        drawLine(Color(0xFF34D399), Offset(originX - arrow * 0.65f, originY - axisLen + arrow), Offset(originX, originY - axisLen), 2.4f)
        drawLine(Color(0xFF34D399), Offset(originX + arrow * 0.65f, originY - axisLen + arrow), Offset(originX, originY - axisLen), 2.4f)

        drawLine(Color(0xFFF87171), Offset(originX, originY), Offset(originX + axisLen, originY), 2.6f)
        drawLine(Color(0xFFF87171), Offset(originX + axisLen - arrow, originY - arrow * 0.65f), Offset(originX + axisLen, originY), 2.4f)
        drawLine(Color(0xFFF87171), Offset(originX + axisLen - arrow, originY + arrow * 0.65f), Offset(originX + axisLen, originY), 2.4f)

        drawRect(CadColors.VoidBlack, Offset(originX - boxHalf, originY - boxHalf), Size(boxHalf * 2f, boxHalf * 2f))
        drawRect(CadColors.TextPrimary, Offset(originX - boxHalf, originY - boxHalf), Size(boxHalf * 2f, boxHalf * 2f), style = Stroke(width = 1.8f))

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
                drawRect(CadColors.SnapEndpoint, Offset(center.x - r, center.y - r), Size(r * 2f, r * 2f), style = stroke)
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
                drawCircle(CadColors.SnapCenter, r, center, style = stroke)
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
            SnapKind.NODE -> {
                drawCircle(CadColors.SnapEndpoint, r * 0.85f, center, style = stroke)
                drawLine(CadColors.SnapEndpoint, Offset(center.x - r, center.y - r), Offset(center.x + r, center.y + r), 2.5f)
                drawLine(CadColors.SnapEndpoint, Offset(center.x + r, center.y - r), Offset(center.x - r, center.y + r), 2.5f)
            }
            SnapKind.QUADRANT -> {
                val p = Path().apply {
                    moveTo(center.x, center.y - r)
                    lineTo(center.x + r, center.y)
                    lineTo(center.x, center.y + r)
                    lineTo(center.x - r, center.y)
                    close()
                }
                drawPath(p, color = CadColors.SnapCenter, style = stroke)
            }
            SnapKind.NEAREST -> {
                val p = Path().apply {
                    moveTo(center.x - r * 0.9f, center.y - r * 0.9f)
                    lineTo(center.x + r * 0.9f, center.y - r * 0.9f)
                    lineTo(center.x - r * 0.9f, center.y + r * 0.9f)
                    lineTo(center.x + r * 0.9f, center.y + r * 0.9f)
                    close()
                }
                drawPath(p, color = CadColors.SnapMidpoint, style = stroke)
            }
            SnapKind.INSERTION -> {
                drawRect(CadColors.SnapCenter, Offset(center.x - r, center.y - r), Size(r * 2f, r * 2f), style = stroke)
                drawLine(CadColors.SnapCenter, Offset(center.x - r * 0.5f, center.y), Offset(center.x + r * 0.5f, center.y), 2.2f)
                drawLine(CadColors.SnapCenter, Offset(center.x, center.y - r * 0.5f), Offset(center.x, center.y + r * 0.5f), 2.2f)
            }
        }
    }

    private fun DrawScope.drawWorldPath(
        vp: ViewportTransform,
        pts: List<Point2D>,
        color: Color,
        width: Float,
        closed: Boolean,
        dashed: Boolean,
    ) {
        if (pts.size < 2) return
        val path = Path().apply {
            moveTo(vp.worldToScreenX(pts[0].x), vp.worldToScreenY(pts[0].y))
            for (i in 1 until pts.size) {
                lineTo(vp.worldToScreenX(pts[i].x), vp.worldToScreenY(pts[i].y))
            }
            if (closed) close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = width, pathEffect = if (dashed) dashedEffect else null),
        )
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

    private fun DrawScope.drawScaleCaliper(
        vp: ViewportTransform,
        a: Point2D,
        b: Point2D,
        labelFormat: String,
        color: Color,
        overrideValue: Double? = null,
    ) {
        val ax = vp.worldToScreenX(a.x)
        val ay = vp.worldToScreenY(a.y)
        val bx = vp.worldToScreenX(b.x)
        val by = vp.worldToScreenY(b.y)
        drawLine(color, Offset(ax, ay), Offset(bx, by), strokeWidth = 2.4f, pathEffect = dashedEffect)
        drawCircle(color, 5f, Offset(ax, ay), style = Stroke(width = 2f))
        drawCircle(color, 5f, Offset(bx, by), style = Stroke(width = 2f))
        val dx = bx - ax
        val dy = by - ay
        val sLen = hypot(dx, dy)
        if (sLen > 6f) {
            val nx = -dy / sLen
            val ny = dx / sLen
            val tick = 9f
            drawLine(color, Offset(ax - nx * tick, ay - ny * tick), Offset(ax + nx * tick, ay + ny * tick), strokeWidth = 2f)
            drawLine(color, Offset(bx - nx * tick, by - ny * tick), Offset(bx + nx * tick, by + ny * tick), strokeWidth = 2f)
        }
        val value = overrideValue ?: hypot(b.x - a.x, b.y - a.y)
        val label = labelFormat.format(value)
        val nc = drawContext.canvas.nativeCanvas
        val tw = polarBadgeTextPaint.measureText(label)
        val padX = 10f
        val bh = 30f
        val bw = tw + padX * 2f
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val rx = (mx + 12f).coerceIn(8f, (size.width - bw - 8f).coerceAtLeast(8f))
        val ry = (my - bh - 12f).coerceIn(8f, (size.height - bh - 8f).coerceAtLeast(8f))
        nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBgPaint)
        nc.drawRoundRect(rx, ry, rx + bw, ry + bh, 6f, 6f, polarBadgeBorderPaint)
        nc.drawText(label, rx + padX, ry + 21f, polarBadgeTextPaint)
    }
}
