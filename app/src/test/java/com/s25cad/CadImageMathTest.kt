package com.s25cad

import com.s25cad.image.CadImageMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CadImageMathTest {

    @Test
    fun computeSampleSize_downsamplesLargeScansSafely() {
        assertEquals(1, CadImageMath.computeSampleSize(1024, 768, 2048))
        assertEquals(1, CadImageMath.computeSampleSize(2048, 1500, 2048))
        assertEquals(2, CadImageMath.computeSampleSize(4000, 3000, 2048))
        assertEquals(4, CadImageMath.computeSampleSize(8000, 6000, 2048))
        assertEquals(2, CadImageMath.computeSampleSize(8000, 6000, 4096))
        assertEquals(1, CadImageMath.computeSampleSize(0, 0, 2048))
    }

    @Test
    fun computeDstPoly_mapsUprightYUpWorldToYDownScreen() {
        // Simple screen transform: x * 10, (10 - y) * 10 (Y-up world -> Y-down screen)
        val dst = CadImageMath.computeDstPoly(
            insertionX = 1.0,
            insertionY = 2.0,
            uX = 4.0,
            uY = 0.0,
            vX = 0.0,
            vY = 3.0,
            worldToScreen = { wx, wy -> Pair((wx * 10.0).toFloat(), ((10.0 - wy) * 10.0).toFloat()) },
        )
        // Bitmap (0,0) = TL = insertion + v_vec = (1, 5) -> screen (10, 50)
        assertEquals(10f, dst[0], 1e-4f)
        assertEquals(50f, dst[1], 1e-4f)
        // Bitmap (w,0) = TR = insertion + u + v = (5, 5) -> screen (50, 50)
        assertEquals(50f, dst[2], 1e-4f)
        assertEquals(50f, dst[3], 1e-4f)
        // Bitmap (w,h) = BR = insertion + u = (5, 2) -> screen (50, 80)
        assertEquals(50f, dst[4], 1e-4f)
        assertEquals(80f, dst[5], 1e-4f)
        // Bitmap (0,h) = BL = insertion = (1, 2) -> screen (10, 80)
        assertEquals(10f, dst[6], 1e-4f)
        assertEquals(80f, dst[7], 1e-4f)
        // Verify upright: top-left screen Y < bottom-left screen Y
        assertTrue("Image must render upright (TL.y < BL.y)", dst[1] < dst[7])
    }

    @Test
    fun displayBasename_handlesWindowsAndPosixPaths() {
        assertEquals("site_plan.png", CadImageMath.displayBasename("""C:\Projects\CAD\site_plan.png"""))
        assertEquals("scan.jpg", CadImageMath.displayBasename("/storage/emulated/0/Download/scan.jpg"))
        assertEquals("floor.webp", CadImageMath.displayBasename("floor.webp"))
    }

    @Test
    fun defaultAttachWidth_usesSixtyPercentOfViewport() {
        assertEquals(6.0, CadImageMath.defaultAttachWidth(10.0), 1e-6)
        assertEquals(10.0, CadImageMath.defaultAttachWidth(Double.NaN), 1e-6)
    }
}
