package com.s25cad.plot

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.s25cad.core.Bounds2D
import com.s25cad.core.DrawingUnit
import com.s25cad.core.PageSetup
import com.s25cad.core.PaperSize
import com.s25cad.core.PlotArea
import com.s25cad.core.PlotOrientation
import com.s25cad.core.PlotStyle
import com.s25cad.core.RenderBuffer
import com.s25cad.ui.viewport.CadFontManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Pure-JVM geometry and color transform helpers for ISO/Letter vector plotting.
 * Kept free of Android framework calls so unit tests can verify exact engineering scales directly.
 */
object CadPlotMath {
    const val PT_PER_MM: Double = 72.0 / 25.4
    const val MIN_LINEWEIGHT_PT: Double = 0.15
    const val HAIRLINE_PT: Double = 0.45
    const val SHEET_BORDER_MM: Double = 0.35
    const val POINT_CROSS_MM: Double = 1.2

    data class PaperDims(val width: Double, val height: Double)

    data class PlotTransform(
        val pageWidthMm: Double,
        val pageHeightMm: Double,
        val pageWidthPt: Double,
        val pageHeightPt: Double,
        val marginPt: Double,
        val plotBounds: Bounds2D,
        /** PostScript points per 1 world drawing unit. */
        val worldToPt: Double,
        /** Millimeters on paper per 1 world drawing unit. */
        val mmPerWorldUnit: Double,
        /** World drawing units represented by 1 physical mm on paper. */
        val worldUnitsPerMm: Double,
        /** Sheet X (in pt, left=0) where plotBounds.minX maps. */
        val originSheetXPt: Double,
        /** Sheet Y (in pt, top=0, Y grows downward) where plotBounds.minY maps. */
        val originSheetYPt: Double,
        val printableLeftPt: Double,
        val printableTopPt: Double,
        val printableRightPt: Double,
        val printableBottomPt: Double,
        /** Denominator `N` for human-readable `1:N` scale display (accounting for drawing unit). */
        val effectiveScaleDenominator: Double,
    ) {
        fun worldToSheetX(wx: Double): Float =
            (originSheetXPt + (wx - plotBounds.minX) * worldToPt).toFloat()

        fun worldToSheetY(wy: Double): Float =
            (originSheetYPt - (wy - plotBounds.minY) * worldToPt).toFloat()
    }

    /** Standard ISO / ANSI paper dimensions in millimeters, oriented per [orientation]. */
    fun paperDimensionsMm(size: PaperSize, orientation: PlotOrientation): PaperDims {
        val (shortMm, longMm) = when (size) {
            PaperSize.A4 -> 210.0 to 297.0
            PaperSize.A3 -> 297.0 to 420.0
            PaperSize.A2 -> 420.0 to 594.0
            PaperSize.A1 -> 594.0 to 841.0
            PaperSize.A0 -> 841.0 to 1189.0
            PaperSize.LETTER -> 215.9 to 279.4
        }
        return if (orientation == PlotOrientation.LANDSCAPE) {
            PaperDims(width = longMm, height = shortMm)
        } else {
            PaperDims(width = shortMm, height = longMm)
        }
    }

    fun paperDimensionsPt(size: PaperSize, orientation: PlotOrientation): PaperDims {
        val mm = paperDimensionsMm(size, orientation)
        return PaperDims(width = mm.width * PT_PER_MM, height = mm.height * PT_PER_MM)
    }

    /** Millimeters represented by one drawing unit. */
    fun drawingUnitToMm(unit: DrawingUnit): Double = when (unit) {
        DrawingUnit.MILLIMETERS -> 1.0
        DrawingUnit.CENTIMETERS -> 10.0
        DrawingUnit.METERS -> 1000.0
        DrawingUnit.INCHES -> 25.4
    }

    fun unitShortSuffix(unit: DrawingUnit): String = when (unit) {
        DrawingUnit.MILLIMETERS -> "mm"
        DrawingUnit.CENTIMETERS -> "cm"
        DrawingUnit.METERS -> "m"
        DrawingUnit.INCHES -> "in"
    }

    fun paperShortLabel(size: PaperSize): String = when (size) {
        PaperSize.A4 -> "A4"
        PaperSize.A3 -> "A3"
        PaperSize.A2 -> "A2"
        PaperSize.A1 -> "A1"
        PaperSize.A0 -> "A0"
        PaperSize.LETTER -> "Letter"
    }

    fun orientationLabel(orientation: PlotOrientation): String = when (orientation) {
        PlotOrientation.LANDSCAPE -> "Landscape"
        PlotOrientation.PORTRAIT -> "Portrait"
    }

    /** Normalize a world bounding box so min <= max and width/height stay strictly positive. */
    fun resolvePlotBounds(
        setup: PageSetup,
        extentsBounds: Bounds2D?,
        displayBounds: Bounds2D?,
    ): Bounds2D {
        val raw = when (setup.plotArea) {
            PlotArea.EXTENTS -> extentsBounds ?: displayBounds ?: Bounds2D(0.0, 0.0, 100.0, 100.0)
            PlotArea.DISPLAY -> displayBounds ?: extentsBounds ?: Bounds2D(0.0, 0.0, 100.0, 100.0)
            PlotArea.WINDOW -> {
                val x1 = min(setup.windowMin.x, setup.windowMax.x)
                val x2 = max(setup.windowMin.x, setup.windowMax.x)
                val y1 = min(setup.windowMin.y, setup.windowMax.y)
                val y2 = max(setup.windowMin.y, setup.windowMax.y)
                if (x2 - x1 > 1e-6 && y2 - y1 > 1e-6) {
                    Bounds2D(x1, y1, x2, y2)
                } else {
                    extentsBounds ?: displayBounds ?: Bounds2D(0.0, 0.0, 100.0, 100.0)
                }
            }
        }
        val minX = min(raw.minX, raw.maxX)
        val maxX = max(raw.minX, raw.maxX)
        val minY = min(raw.minY, raw.maxY)
        val maxY = max(raw.minY, raw.maxY)
        val w = (maxX - minX).takeIf { it.isFinite() && it > 1e-6 } ?: 100.0
        val h = (maxY - minY).takeIf { it.isFinite() && it > 1e-6 } ?: 100.0
        return Bounds2D(minX, minY, minX + w, minY + h)
    }

    /** Compute the exact world-to-sheet coordinate transformation in PostScript points. */
    fun computePlotTransform(
        setup: PageSetup,
        extentsBounds: Bounds2D?,
        displayBounds: Bounds2D?,
    ): PlotTransform {
        val mm = paperDimensionsMm(setup.paperSize, setup.orientation)
        val pageWPt = mm.width * PT_PER_MM
        val pageHPt = mm.height * PT_PER_MM
        val clampedMarginMm = setup.marginMm.coerceIn(0.0, min(mm.width, mm.height) * 0.4)
        val marginPt = clampedMarginMm * PT_PER_MM
        val printW = (pageWPt - 2.0 * marginPt).coerceAtLeast(1.0)
        val printH = (pageHPt - 2.0 * marginPt).coerceAtLeast(1.0)
        val printLeft = marginPt
        val printTop = marginPt
        val printRight = pageWPt - marginPt
        val printBottom = pageHPt - marginPt

        val bounds = resolvePlotBounds(setup, extentsBounds, displayBounds)
        val worldW = (bounds.maxX - bounds.minX).coerceAtLeast(1e-6)
        val worldH = (bounds.maxY - bounds.minY).coerceAtLeast(1e-6)

        val unitMm = drawingUnitToMm(setup.drawingUnit)
        val mmPerWorldUnit = if (setup.fitToPaper) {
            val availWMm = (mm.width - 2.0 * clampedMarginMm).coerceAtLeast(1.0)
            val availHMm = (mm.height - 2.0 * clampedMarginMm).coerceAtLeast(1.0)
            // Small 2% pad when fitting extents so outer strokes stay cleanly inside border.
            val padFactor = if (setup.plotArea == PlotArea.EXTENTS) 0.96 else 1.0
            min(availWMm / worldW, availHMm / worldH) * padFactor
        } else {
            val num = setup.scaleNumeratorMm.takeIf { it.isFinite() && it > 1e-9 } ?: 1.0
            val den = setup.scaleDenominatorUnits.takeIf { it.isFinite() && it > 1e-9 } ?: 1.0
            unitMm * (num / den)
        }

        val worldToPt = (mmPerWorldUnit * PT_PER_MM).coerceAtLeast(1e-9)
        val worldUnitsPerMm = (1.0 / mmPerWorldUnit).coerceAtLeast(1e-9)
        val drawWPt = worldW * worldToPt
        val drawHPt = worldH * worldToPt

        val originXPt = if (setup.centerPlot) {
            printLeft + (printW - drawWPt) * 0.5
        } else {
            printLeft
        }
        val originYPt = if (setup.centerPlot) {
            printBottom - (printH - drawHPt) * 0.5
        } else {
            printBottom
        }

        val effectiveScaleDenom = if (mmPerWorldUnit > 1e-9) unitMm / mmPerWorldUnit else 1.0

        return PlotTransform(
            pageWidthMm = mm.width,
            pageHeightMm = mm.height,
            pageWidthPt = pageWPt,
            pageHeightPt = pageHPt,
            marginPt = marginPt,
            plotBounds = bounds,
            worldToPt = worldToPt,
            mmPerWorldUnit = mmPerWorldUnit,
            worldUnitsPerMm = worldUnitsPerMm,
            originSheetXPt = originXPt,
            originSheetYPt = originYPt,
            printableLeftPt = printLeft,
            printableTopPt = printTop,
            printableRightPt = printRight,
            printableBottomPt = printBottom,
            effectiveScaleDenominator = effectiveScaleDenom,
        )
    }

    data class SheetRect(val left: Double, val top: Double, val right: Double, val bottom: Double)

    /**
     * When [setup.plotArea] is [PlotArea.WINDOW], compute the exact intersection between
     * the printable margin box and the plotted window rectangle in PostScript points.
     * Returns `null` for `EXTENTS` / `DISPLAY` modes.
     */
    fun computeWindowClipRect(setup: PageSetup, transform: PlotTransform): SheetRect? {
        if (setup.plotArea != PlotArea.WINDOW) return null
        val x1 = min(setup.windowMin.x, setup.windowMax.x)
        val x2 = max(setup.windowMin.x, setup.windowMax.x)
        val y1 = min(setup.windowMin.y, setup.windowMax.y)
        val y2 = max(setup.windowMin.y, setup.windowMax.y)
        if (x2 - x1 <= 1e-6 || y2 - y1 <= 1e-6) return null

        val wxLeft = transform.worldToSheetX(x1).toDouble()
        val wxRight = transform.worldToSheetX(x2).toDouble()
        val wyTop = transform.worldToSheetY(y2).toDouble()
        val wyBottom = transform.worldToSheetY(y1).toDouble()

        val left = max(transform.printableLeftPt, min(wxLeft, wxRight))
        val right = min(transform.printableRightPt, max(wxLeft, wxRight))
        val top = max(transform.printableTopPt, min(wyTop, wyBottom))
        val bottom = min(transform.printableBottomPt, max(wyTop, wyBottom))
        return if (right > left && bottom > top) {
            SheetRect(left, top, right, bottom)
        } else {
            SheetRect(
                transform.printableLeftPt,
                transform.printableTopPt,
                transform.printableLeftPt,
                transform.printableTopPt,
            )
        }
    }

    /** Human-readable sheet summary chip text, e.g. `A3 Landscape • 1:50 (m)`. */
    fun formatScaleSummary(setup: PageSetup, transform: PlotTransform): String {
        val paper = "${paperShortLabel(setup.paperSize)} ${orientationLabel(setup.orientation)}"
        val unit = unitShortSuffix(setup.drawingUnit)
        return if (setup.fitToPaper) {
            val d = transform.effectiveScaleDenominator
            val dStr = if (d >= 100.0) "%.0f".format(d) else "%.1f".format(d)
            "$paper • Fit (1:$dStr $unit)"
        } else {
            val numStr = if (abs(setup.scaleNumeratorMm - 1.0) < 1e-4) {
                "1"
            } else {
                "%.1f".format(setup.scaleNumeratorMm).trimEnd('0').trimEnd('.')
            }
            val denStr = if (abs(setup.scaleDenominatorUnits - setup.scaleDenominatorUnits.roundToInt()) < 1e-4) {
                setup.scaleDenominatorUnits.roundToInt().toString()
            } else {
                "%.2f".format(setup.scaleDenominatorUnits).trimEnd('0').trimEnd('.')
            }
            "$paper • $numStr:$denStr ($unit)"
        }
    }

    /** Map an entity ARGB color onto white `#FFFFFF` paper according to [style]. */
    fun resolvePlotColor(argb: Int, style: PlotStyle): Int {
        val a = (argb ushr 24) and 0xFF
        val alpha = if (a == 0) 0xFF else a
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return when (style) {
            PlotStyle.MONOCHROME -> (alpha shl 24)
            PlotStyle.GRAYSCALE -> {
                val lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                if (lum > 0.85) {
                    (alpha shl 24) or 0x111111
                } else {
                    val gray = (lum * 255.0).roundToInt().coerceIn(0, 255)
                    (alpha shl 24) or (gray shl 16) or (gray shl 8) or gray
                }
            }
            PlotStyle.COLOR -> {
                if (r > 235 && g > 235 && b > 235) {
                    (alpha shl 24)
                } else {
                    (alpha shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
    }

    /** Convert physical lineweight in mm to PostScript points (or hairline when disabled). */
    fun lineweightToPt(lineweightMm: Float, plotLineweights: Boolean): Float {
        if (!plotLineweights) return HAIRLINE_PT.toFloat()
        val lw = if (lineweightMm.isFinite() && lineweightMm > 0f) lineweightMm.toDouble() else 0.25
        return max(lw * PT_PER_MM, MIN_LINEWEIGHT_PT).toFloat()
    }
}

/**
 * Shared vector sheet renderer used by:
 * 1. Live white-sheet preview in [com.s25cad.ui.controls.PlotDialog]
 * 2. Vector PDF export via `android.graphics.pdf.PdfDocument`
 * 3. Android system printing via `PrintDocumentAdapter`
 */
object CadPlotRenderer {

    private const val CANONICAL_TEXT_PX = 64f

    private val dashEffectsPt: Array<DashPathEffect?> by lazy {
        val pt = CadPlotMath.PT_PER_MM.toFloat()
        arrayOf(
            null, // 0: Continuous
            DashPathEffect(floatArrayOf(4.0f * pt, 2.0f * pt), 0f), // 1: Dashed
            DashPathEffect(floatArrayOf(6.0f * pt, 1.5f * pt, 1.5f * pt, 1.5f * pt), 0f), // 2: Center
            DashPathEffect(floatArrayOf(2.2f * pt, 1.2f * pt), 0f), // 3: Hidden
            DashPathEffect(floatArrayOf(5.0f * pt, 1.5f * pt, 0.5f * pt, 1.5f * pt), 0f), // 4: DashDot
        )
    }

    /**
     * Render a complete white paper sheet onto [canvas].
     *
     * When exporting PDF / printing, pass `targetWidthPx = pageWidthPt` and `targetHeightPx = pageHeightPt`
     * (1:1 PostScript point space). For UI previews, pass the preview Canvas pixel size and set
     * [drawPreviewMarginGuides] = `true` to show faint dashed margin guides.
     */
    fun renderSheet(
        canvas: Canvas,
        buffer: RenderBuffer?,
        setup: PageSetup,
        extentsBounds: Bounds2D?,
        displayBounds: Bounds2D?,
        targetWidthPx: Float,
        targetHeightPx: Float,
        drawPreviewMarginGuides: Boolean = false,
        context: android.content.Context? = null,
        documentDir: String? = null,
    ): CadPlotMath.PlotTransform {
        val transform = CadPlotMath.computePlotTransform(setup, extentsBounds, displayBounds)
        if (targetWidthPx <= 0f || targetHeightPx <= 0f) return transform

        val pageW = transform.pageWidthPt.toFloat()
        val pageH = transform.pageHeightPt.toFloat()
        val sheetScale = min(targetWidthPx / pageW, targetHeightPx / pageH)
        val sheetOffsetX = (targetWidthPx - pageW * sheetScale) * 0.5f
        val sheetOffsetY = (targetHeightPx - pageH * sheetScale) * 0.5f

        canvas.save()
        canvas.translate(sheetOffsetX, sheetOffsetY)
        canvas.scale(sheetScale, sheetScale)

        // 1. Crisp white paper background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, pageW, pageH, bgPaint)

        val marginRect = RectF(
            transform.printableLeftPt.toFloat(),
            transform.printableTopPt.toFloat(),
            transform.printableRightPt.toFloat(),
            transform.printableBottomPt.toFloat(),
        )

        // 2. Drawing content clipped strictly inside printable margin box (and exact Window rect if active)
        if (buffer != null) {
            canvas.save()
            canvas.clipRect(marginRect)
            val winClip = CadPlotMath.computeWindowClipRect(setup, transform)
            if (winClip != null) {
                canvas.clipRect(
                    winClip.left.toFloat(),
                    winClip.top.toFloat(),
                    winClip.right.toFloat(),
                    winClip.bottom.toFloat(),
                )
            }

            // 2.0 Attached Raster Image underlays (drawOrder < 0) clipped cleanly inside sheet/window.
            if (context != null && buffer.images.any { it.drawOrder < 0 && it.showImage }) {
                drawPlotRasterImages(context, documentDir, canvas, buffer.images, transform, setup.plotStyle, underlayOnly = true)
            }

            // 2a. Solid-fill Hatch polygons (EVEN_ODD fill handles islands cleanly)
            if (buffer.filledPolygons.isNotEmpty()) {
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                }
                for (poly in buffer.filledPolygons) {
                    if (poly.outer.size < 6) continue
                    val p = Path().apply {
                        fillType = Path.FillType.EVEN_ODD
                        var i = 0
                        while (i + 1 < poly.outer.size) {
                            val sx = transform.worldToSheetX(poly.outer[i].toDouble())
                            val sy = transform.worldToSheetY(poly.outer[i + 1].toDouble())
                            if (i == 0) moveTo(sx, sy) else lineTo(sx, sy)
                            i += 2
                        }
                        close()
                        for (hole in poly.holes) {
                            if (hole.size < 6) continue
                            var j = 0
                            while (j + 1 < hole.size) {
                                val sx = transform.worldToSheetX(hole[j].toDouble())
                                val sy = transform.worldToSheetY(hole[j + 1].toDouble())
                                if (j == 0) moveTo(sx, sy) else lineTo(sx, sy)
                                j += 2
                            }
                            close()
                        }
                    }
                    fillPaint.color = CadPlotMath.resolvePlotColor(poly.colorArgb.toInt(), setup.plotStyle)
                    canvas.drawPath(p, fillPaint)
                }
            }

            // 2b. Linework segments with physical lineweights & mm-scaled CAD linetypes
            val segs = buffer.segments
            val colors = buffer.segmentColors
            val widths = buffer.segmentWidths
            val linetypes = buffer.segmentLinetypes
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            for (i in colors.indices) {
                val base = i * 4
                if (base + 3 >= segs.size) break
                val sx1 = transform.worldToSheetX(segs[base].toDouble())
                val sy1 = transform.worldToSheetY(segs[base + 1].toDouble())
                val sx2 = transform.worldToSheetX(segs[base + 2].toDouble())
                val sy2 = transform.worldToSheetY(segs[base + 3].toDouble())

                strokePaint.color = CadPlotMath.resolvePlotColor(colors[i].toInt(), setup.plotStyle)
                strokePaint.strokeWidth = CadPlotMath.lineweightToPt(widths[i], setup.plotLineweights)
                val ltIdx = linetypes.getOrNull(i)?.toInt()?.coerceIn(0, dashEffectsPt.lastIndex) ?: 0
                strokePaint.pathEffect = dashEffectsPt[ltIdx]

                canvas.drawLine(sx1, sy1, sx2, sy2, strokePaint)
            }
            strokePaint.pathEffect = null

            // 2c. Point entities as crisp 1.2 mm crosshairs
            val pts = buffer.points
            val ptColors = buffer.pointColors
            val ptHalfPt = (CadPlotMath.POINT_CROSS_MM * 0.5 * CadPlotMath.PT_PER_MM).toFloat()
            val ptStrokePt = max(0.18 * CadPlotMath.PT_PER_MM, CadPlotMath.MIN_LINEWEIGHT_PT).toDouble().toFloat()
            strokePaint.strokeWidth = ptStrokePt
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (i in ptColors.indices) {
                val base = i * 2
                if (base + 1 >= pts.size) break
                val px = transform.worldToSheetX(pts[base].toDouble())
                val py = transform.worldToSheetY(pts[base + 1].toDouble())
                val col = CadPlotMath.resolvePlotColor(ptColors[i].toInt(), setup.plotStyle)
                strokePaint.color = col
                dotPaint.color = col
                canvas.drawLine(px - ptHalfPt, py, px + ptHalfPt, py, strokePaint)
                canvas.drawLine(px, py - ptHalfPt, px, py + ptHalfPt, strokePaint)
                canvas.drawCircle(px, py, ptHalfPt * 0.25f, dotPaint)
            }

            // 2d. Vector text using zoom-invariant canonical layout (64f, linear unhinted metrics)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = CANONICAL_TEXT_PX
                flags = flags or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG
                hinting = Paint.HINTING_OFF
            }
            val lineStepCanonical = CANONICAL_TEXT_PX * 1.2f
            for (txt in buffer.texts) {
                val ptH = (txt.height.toDouble() * transform.worldToPt).toFloat()
                if (!ptH.isFinite() || ptH < 0.3f) continue

                textPaint.typeface = CadFontManager.getTypeface(txt.fontName, txt.isBold, txt.isItalic)
                textPaint.textScaleX = txt.widthFactor.coerceIn(0.1f, 10f)
                textPaint.textSkewX = -tan(txt.obliqueAngleDeg.toDouble() * PI / 180.0).toFloat()
                textPaint.color = CadPlotMath.resolvePlotColor(txt.colorArgb.toInt(), setup.plotStyle)
                textPaint.textAlign = when (txt.hAlign.toInt()) {
                    1 -> Paint.Align.CENTER
                    2 -> Paint.Align.RIGHT
                    else -> Paint.Align.LEFT
                }

                val canonicalMaxWidth = if (
                    txt.wrapWidth.isFinite() && txt.wrapWidth > 0f &&
                    txt.height.isFinite() && txt.height > 0f
                ) {
                    (txt.wrapWidth / txt.height) * CANONICAL_TEXT_PX
                } else {
                    0f
                }
                val lines = wrapPlotTextLines(txt.content, canonicalMaxWidth, textPaint)
                if (lines.isEmpty()) continue

                val fm = textPaint.fontMetrics
                val startY = when (txt.vAlign.toInt()) {
                    1 -> { // Middle
                        val totalH = (lines.size - 1) * lineStepCanonical + (fm.descent - fm.ascent)
                        -totalH * 0.5f - fm.ascent
                    }
                    2 -> -fm.ascent // Top
                    3 -> -((lines.size - 1) * lineStepCanonical) - fm.descent // Bottom (clears descenders)
                    else -> -((lines.size - 1) * lineStepCanonical) // Baseline
                }

                val sx = transform.worldToSheetX(txt.x.toDouble())
                val sy = transform.worldToSheetY(txt.y.toDouble())
                val textScale = ptH / CANONICAL_TEXT_PX
                canvas.save()
                canvas.translate(sx, sy)
                if (txt.rotationRad != 0f) {
                    canvas.rotate(-(txt.rotationRad * 180.0 / PI).toFloat())
                }
                canvas.scale(textScale, textScale)
                for (li in lines.indices) {
                    canvas.drawText(lines[li], 0f, startY + li * lineStepCanonical, textPaint)
                }
                canvas.restore()
            }

            // 2.9 Attached Raster Image overlays (drawOrder >= 0) drawn above CAD vectors.
            if (context != null && buffer.images.any { it.drawOrder >= 0 && it.showImage }) {
                drawPlotRasterImages(context, documentDir, canvas, buffer.images, transform, setup.plotStyle, underlayOnly = false)
            }

            canvas.restore()
        }

        // 3. Optional crisp 0.35 mm physical sheet margin border
        if (setup.plotSheetBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF000000.toInt()
                style = Paint.Style.STROKE
                strokeWidth = (CadPlotMath.SHEET_BORDER_MM * CadPlotMath.PT_PER_MM).toFloat()
            }
            canvas.drawRect(marginRect, borderPaint)
        } else if (drawPreviewMarginGuides) {
            val pt = CadPlotMath.PT_PER_MM.toFloat()
            val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x66475569
                style = Paint.Style.STROKE
                strokeWidth = (0.25f * pt)
                pathEffect = DashPathEffect(floatArrayOf(2.5f * pt, 2.0f * pt), 0f)
            }
            canvas.drawRect(marginRect, guidePaint)
        }

        canvas.restore()
        return transform
    }

    private fun wrapPlotTextLines(content: String, maxWidthPx: Float, paint: Paint): List<String> {
        val out = ArrayList<String>()
        for (rawLine in content.split('\n')) {
            val line = rawLine.trimEnd('\r')
            if (maxWidthPx <= 0f || line.isEmpty() || paint.measureText(line) <= maxWidthPx) {
                out.add(line)
                continue
            }
            val words = line.split(' ')
            val cur = StringBuilder()
            for (word in words) {
                val candidate = if (cur.isEmpty()) word else "$cur $word"
                if (cur.isEmpty() || paint.measureText(candidate) <= maxWidthPx) {
                    if (cur.isNotEmpty()) cur.append(' ')
                    cur.append(word)
                } else {
                    out.add(cur.toString())
                    cur.setLength(0)
                    cur.append(word)
                }
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
        }
        return out
    }

    private fun drawPlotRasterImages(
        context: android.content.Context,
        documentDir: String?,
        canvas: Canvas,
        images: List<com.s25cad.core.RenderImage>,
        transform: CadPlotMath.PlotTransform,
        plotStyle: PlotStyle,
        underlayOnly: Boolean,
    ) {
        val matrix = android.graphics.Matrix()
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (plotStyle == PlotStyle.GRAYSCALE || plotStyle == PlotStyle.MONOCHROME) {
                colorFilter = com.s25cad.image.CadImageManager.grayscaleFilter
            }
        }
        for (im in images) {
            if (!im.showImage) continue
            if (underlayOnly && im.drawOrder >= 0) continue
            if (!underlayOnly && im.drawOrder < 0) continue
            val bmp = com.s25cad.image.CadImageManager.loadBitmap(
                context = context,
                rawPath = im.imagePath,
                documentDir = documentDir,
                forPrint = true,
            ) ?: continue
            val ok = com.s25cad.image.CadImageManager.buildPolyMatrix(
                outMatrix = matrix,
                bmpW = bmp.width,
                bmpH = bmp.height,
                insertionX = im.insertion.x,
                insertionY = im.insertion.y,
                uX = im.uVec.x,
                uY = im.uVec.y,
                vX = im.vVec.x,
                vY = im.vVec.y,
                worldToScreen = { wx, wy ->
                    Pair(transform.worldToSheetX(wx), transform.worldToSheetY(wy))
                },
            )
            if (!ok) continue
            imgPaint.alpha = (((1f - im.fade.coerceIn(0f, 0.9f)) * 255f).toInt()).coerceIn(0, 255)
            canvas.drawBitmap(bmp, matrix, imgPaint)
        }
    }
}
