package com.s25cad.ui.viewport

import com.s25cad.core.Bounds2D
import com.s25cad.core.Point2D
import kotlin.math.max
import kotlin.math.min

/**
 * Immutable 2D camera mapping between right-handed CAD world space (+X right, +Y up)
 * and Android screen pixel space (+X right, +Y down).
 */
data class ViewportTransform(
    val centerX: Double = 0.0,
    val centerY: Double = 0.0,
    /** Pixels per world unit (default ~4 px/mm for a crisp mm drafting grid). */
    val scale: Double = 4.0,
    val widthPx: Float = 1080f,
    val heightPx: Float = 2340f,
) {
    val worldPerPx: Double get() = if (scale > 0.0) 1.0 / scale else 1.0

    fun worldToScreenX(wx: Double): Float =
        ((wx - centerX) * scale + widthPx * 0.5).toFloat()

    fun worldToScreenY(wy: Double): Float =
        (heightPx * 0.5 - (wy - centerY) * scale).toFloat()

    fun screenToWorld(sx: Float, sy: Float): Point2D {
        val wx = (sx - widthPx * 0.5) / scale + centerX
        val wy = (heightPx * 0.5 - sy) / scale + centerY
        return Point2D(wx, wy)
    }

    fun visibleWorldBounds(padPx: Float = 16f): Bounds2D {
        val tl = screenToWorld(-padPx, -padPx)
        val br = screenToWorld(widthPx + padPx, heightPx + padPx)
        return Bounds2D(
            minX = min(tl.x, br.x),
            minY = min(tl.y, br.y),
            maxX = max(tl.x, br.x),
            maxY = max(tl.y, br.y),
        )
    }

    fun panByScreenDelta(dxPx: Float, dyPx: Float): ViewportTransform = copy(
        centerX = centerX - dxPx / scale,
        centerY = centerY + dyPx / scale,
    )

    fun zoomAt(focusX: Float, focusY: Float, zoomFactor: Double): ViewportTransform {
        val before = screenToWorld(focusX, focusY)
        val newScale = (scale * zoomFactor).coerceIn(1e-4, 5000.0)
        val newCenterX = before.x - (focusX - widthPx * 0.5) / newScale
        val newCenterY = before.y + (focusY - heightPx * 0.5) / newScale
        return copy(
            centerX = newCenterX,
            centerY = newCenterY,
            scale = newScale,
        )
    }

    fun fitBounds(bounds: Bounds2D, marginFactor: Double = 1.0 / 0.84): ViewportTransform {
        if (widthPx <= 0f || heightPx <= 0f) return this
        if (!bounds.minX.isFinite() || !bounds.minY.isFinite() ||
            !bounds.maxX.isFinite() || !bounds.maxY.isFinite()
        ) {
            return this
        }
        val safeMargin = marginFactor.coerceAtLeast(1.0)
        val w = (bounds.maxX - bounds.minX).coerceAtLeast(1e-3) * safeMargin
        val h = (bounds.maxY - bounds.minY).coerceAtLeast(1e-3) * safeMargin
        val sx = widthPx / w
        val sy = heightPx / h
        val newScale = min(sx, sy).coerceIn(1e-4, 5000.0)
        return copy(
            centerX = 0.5 * (bounds.minX + bounds.maxX),
            centerY = 0.5 * (bounds.minY + bounds.maxY),
            scale = newScale,
        )
    }
}
