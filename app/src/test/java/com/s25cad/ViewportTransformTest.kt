package com.s25cad

import com.s25cad.core.Bounds2D
import com.s25cad.ui.viewport.ViewportTransform
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTransformTest {

    @Test
    fun roundTripScreenToWorld() {
        val vp = ViewportTransform(
            centerX = 120.5,
            centerY = -45.25,
            scale = 8.0,
            widthPx = 1440f,
            heightPx = 3120f,
        )
        val wx = 210.0
        val wy = 15.75
        val sx = vp.worldToScreenX(wx)
        val sy = vp.worldToScreenY(wy)
        val back = vp.screenToWorld(sx, sy)
        assertEquals(wx, back.x, 1e-3)
        assertEquals(wy, back.y, 1e-3)
    }

    @Test
    fun zoomKeepsFocusPointFixed() {
        val vp = ViewportTransform(centerX = 0.0, centerY = 0.0, scale = 4.0, widthPx = 1000f, heightPx = 2000f)
        val before = vp.screenToWorld(300f, 700f)
        val zoomed = vp.zoomAt(300f, 700f, 2.5)
        val after = zoomed.screenToWorld(300f, 700f)
        assertEquals(before.x, after.x, 1e-3)
        assertEquals(before.y, after.y, 1e-3)
    }

    @Test
    fun fitBoundsCentersDocument() {
        val vp = ViewportTransform(widthPx = 1000f, heightPx = 1000f)
        val fitted = vp.fitBounds(Bounds2D(0.0, 0.0, 200.0, 100.0), marginFactor = 1.0)
        assertEquals(100.0, fitted.centerX, 1e-6)
        assertEquals(50.0, fitted.centerY, 1e-6)
        assertEquals(5.0, fitted.scale, 1e-6)
    }
}
