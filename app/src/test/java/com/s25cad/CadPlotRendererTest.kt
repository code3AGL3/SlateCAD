package com.s25cad

import com.s25cad.core.Bounds2D
import com.s25cad.core.DrawingUnit
import com.s25cad.core.PageSetup
import com.s25cad.core.PaperSize
import com.s25cad.core.PlotArea
import com.s25cad.core.PlotOrientation
import com.s25cad.core.PlotStyle
import com.s25cad.core.Point2D
import com.s25cad.plot.CadPlotMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CadPlotRendererTest {

    @Test
    fun engineeringScale_1to50_meters_mapsOneUnitTo20mm() {
        val setup = PageSetup(
            paperSize = PaperSize.A3,
            orientation = PlotOrientation.LANDSCAPE,
            plotArea = PlotArea.EXTENTS,
            windowMin = Point2D(0.0, 0.0),
            windowMax = Point2D(0.0, 0.0),
            fitToPaper = false,
            drawingUnit = DrawingUnit.METERS,
            scaleNumeratorMm = 1.0,
            scaleDenominatorUnits = 50.0,
            centerPlot = true,
            marginMm = 10.0,
            plotStyle = PlotStyle.MONOCHROME,
            plotLineweights = true,
            plotSheetBorder = false,
        )
        val t = CadPlotMath.computePlotTransform(setup, Bounds2D(0.0, 0.0, 15.0, 10.0), null)
        assertEquals(20.0, t.mmPerWorldUnit, 1e-6)
        assertEquals(0.05, t.worldUnitsPerMm, 1e-6)
        assertEquals(20.0 * CadPlotMath.PT_PER_MM, t.worldToPt, 1e-5)
        assertEquals(420.0, t.pageWidthMm, 1e-6)
        assertEquals(297.0, t.pageHeightMm, 1e-6)
        assertTrue(CadPlotMath.formatScaleSummary(setup, t).contains("A3 Landscape • 1:50 (m)"))
    }

    @Test
    fun fitToPaper_respectsMarginsAndPreservesAspectRatio() {
        val setup = PageSetup(
            paperSize = PaperSize.A4,
            orientation = PlotOrientation.LANDSCAPE,
            plotArea = PlotArea.WINDOW,
            windowMin = Point2D(0.0, 0.0),
            windowMax = Point2D(200.0, 50.0),
            fitToPaper = true,
            drawingUnit = DrawingUnit.MILLIMETERS,
            scaleNumeratorMm = 1.0,
            scaleDenominatorUnits = 1.0,
            centerPlot = true,
            marginMm = 15.0,
            plotStyle = PlotStyle.COLOR,
            plotLineweights = true,
            plotSheetBorder = false,
        )
        val t = CadPlotMath.computePlotTransform(setup, null, null)
        val left = t.worldToSheetX(0.0).toDouble()
        val right = t.worldToSheetX(200.0).toDouble()
        val bottom = t.worldToSheetY(0.0).toDouble()
        val top = t.worldToSheetY(50.0).toDouble()

        assertTrue(left >= t.printableLeftPt - 0.05)
        assertTrue(right <= t.printableRightPt + 0.05)
        assertTrue(top >= t.printableTopPt - 0.05)
        assertTrue(bottom <= t.printableBottomPt + 0.05)

        // 200x50 aspect ratio must remain strictly 4:1 on sheet.
        assertEquals(4.0, (right - left) / (bottom - top), 1e-4)
        // Centering check: horizontal and vertical margins around plotted content are balanced.
        assertEquals(left - t.printableLeftPt, t.printableRightPt - right, 0.05)
        assertEquals(top - t.printableTopPt, t.printableBottomPt - bottom, 0.05)
    }

    @Test
    fun plotStyleColorMapping_handlesMonochromeGrayscaleAndWhiteInversion() {
        val pureWhite = 0xFFFFFFFF.toInt()
        val pureCyan = 0xFF00D4FF.toInt()
        val pureRed = 0xFFFF0000.toInt()

        // Monochrome forces everything to pure black.
        assertEquals(0xFF000000.toInt(), CadPlotMath.resolvePlotColor(pureWhite, PlotStyle.MONOCHROME))
        assertEquals(0xFF000000.toInt(), CadPlotMath.resolvePlotColor(pureCyan, PlotStyle.MONOCHROME))

        // Grayscale inverts near-white to dark #111111 and maps colors to BT.601 luminance.
        assertEquals(0xFF111111.toInt(), CadPlotMath.resolvePlotColor(pureWhite, PlotStyle.GRAYSCALE))
        val redGray = CadPlotMath.resolvePlotColor(pureRed, PlotStyle.GRAYSCALE)
        val rr = (redGray ushr 16) and 0xFF
        val rg = (redGray ushr 8) and 0xFF
        val rb = redGray and 0xFF
        assertEquals(rr, rg)
        assertEquals(rg, rb)
        assertEquals(76, rr) // round(0.299 * 255) = 76

        // Color flips near-white to pure black while preserving saturated colors.
        assertEquals(0xFF000000.toInt(), CadPlotMath.resolvePlotColor(pureWhite, PlotStyle.COLOR))
        assertEquals(pureCyan, CadPlotMath.resolvePlotColor(pureCyan, PlotStyle.COLOR))
    }

    @Test
    fun lineweightConversion_respectsPhysicalMmAndHairlineMode() {
        assertEquals(
            CadPlotMath.HAIRLINE_PT.toFloat(),
            CadPlotMath.lineweightToPt(0.70f, plotLineweights = false),
            1e-5f,
        )
        assertEquals(
            (0.50 * CadPlotMath.PT_PER_MM).toFloat(),
            CadPlotMath.lineweightToPt(0.50f, plotLineweights = true),
            1e-5f,
        )
        assertEquals(
            CadPlotMath.MIN_LINEWEIGHT_PT.toFloat(),
            CadPlotMath.lineweightToPt(0.01f, plotLineweights = true),
            1e-5f,
        )
    }

    @Test
    fun computeWindowClipRect_strictlyBoundsPlotWindowInsideSheetMargins() {
        // Wide window (200 x 50) on Portrait A4 -> letterboxed vertically with empty top/bottom bands.
        val portraitFit = PageSetup(
            paperSize = PaperSize.A4,
            orientation = PlotOrientation.PORTRAIT,
            plotArea = PlotArea.WINDOW,
            windowMin = Point2D(10.0, 20.0),
            windowMax = Point2D(210.0, 70.0),
            fitToPaper = true,
            drawingUnit = DrawingUnit.MILLIMETERS,
            scaleNumeratorMm = 1.0,
            scaleDenominatorUnits = 1.0,
            centerPlot = true,
            marginMm = 10.0,
            plotStyle = PlotStyle.MONOCHROME,
            plotLineweights = true,
            plotSheetBorder = false,
        )
        val tFit = CadPlotMath.computePlotTransform(portraitFit, Bounds2D(-500.0, -500.0, 500.0, 500.0), null)
        val clipFit = CadPlotMath.computeWindowClipRect(portraitFit, tFit)!!
        assertTrue(clipFit.left >= tFit.printableLeftPt - 0.05)
        assertTrue(clipFit.right <= tFit.printableRightPt + 0.05)
        // Top/bottom must be tightly clipped to the 200x50 aspect window — strictly INSIDE the margins!
        assertTrue(clipFit.top > tFit.printableTopPt + 20.0)
        assertTrue(clipFit.bottom < tFit.printableBottomPt - 20.0)
        assertEquals(4.0, (clipFit.right - clipFit.left) / (clipFit.bottom - clipFit.top), 1e-3)

        // Explicit scale larger than printable area -> clamped strictly to printable margin box.
        val scaledOverflow = portraitFit.copy(fitToPaper = false, scaleNumeratorMm = 10.0, scaleDenominatorUnits = 1.0)
        val tOver = CadPlotMath.computePlotTransform(scaledOverflow, null, null)
        val clipOver = CadPlotMath.computeWindowClipRect(scaledOverflow, tOver)!!
        assertEquals(tOver.printableLeftPt, clipOver.left, 1e-4)
        assertEquals(tOver.printableRightPt, clipOver.right, 1e-4)
        assertEquals(tOver.printableTopPt, clipOver.top, 1e-4)
        assertEquals(tOver.printableBottomPt, clipOver.bottom, 1e-4)

        // Non-Window modes return null clip rect.
        val extentsSetup = portraitFit.copy(plotArea = PlotArea.EXTENTS)
        assertEquals(null, CadPlotMath.computeWindowClipRect(extentsSetup, tFit))
    }
}
