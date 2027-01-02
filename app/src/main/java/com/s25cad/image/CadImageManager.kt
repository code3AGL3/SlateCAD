package com.s25cad.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/** Metadata returned when copying a user-picked image into app-managed storage. */
data class ImportedImageInfo(
    /** Managed relative filename stored under `filesDir/attached_images/`. */
    val storedName: String,
    /** Original user-visible filename (for dialog display / fallback). */
    val displayName: String,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Pure JVM-testable helper math for upright bitmap-to-screen mapping and safe downsampling.
 */
object CadImageMath {
    /**
     * Compute a power-of-two `inSampleSize` so neither decoded dimension exceeds `maxEdgePx`.
     */
    fun computeSampleSize(widthPx: Int, heightPx: Int, maxEdgePx: Int): Int {
        if (widthPx <= 0 || heightPx <= 0 || maxEdgePx <= 0) return 1
        var sample = 1
        var w = widthPx
        var h = heightPx
        while (max(w, h) > maxEdgePx) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }

    /**
     * Build the 8-float destination quad for `Matrix.setPolyToPoly` mapping bitmap pixels
     * `(0,0) -> (bmpW,0) -> (bmpW,bmpH) -> (0,bmpH)` (Y-down bitmap) to screen coordinates
     * `[topLeft, topRight, bottomRight, bottomLeft]` derived from AutoCAD's Y-up `insertion`,
     * `u_vec` (BL->BR), and `v_vec` (BL->TL).
     *
     * Because bitmap pixel `(0, 0)` is top-left while AutoCAD `insertion` is bottom-left:
     * - bitmap `(0, 0)`     -> world `insertion + v_vec`          (TL)
     * - bitmap `(w, 0)`     -> world `insertion + u_vec + v_vec`  (TR)
     * - bitmap `(w, h)`     -> world `insertion + u_vec`          (BR)
     * - bitmap `(0, h)`     -> world `insertion`                  (BL)
     */
    fun computeDstPoly(
        insertionX: Double,
        insertionY: Double,
        uX: Double,
        uY: Double,
        vX: Double,
        vY: Double,
        worldToScreen: (Double, Double) -> Pair<Float, Float>,
    ): FloatArray {
        val tl = worldToScreen(insertionX + vX, insertionY + vY)
        val tr = worldToScreen(insertionX + uX + vX, insertionY + uY + vY)
        val br = worldToScreen(insertionX + uX, insertionY + uY)
        val bl = worldToScreen(insertionX, insertionY)
        return floatArrayOf(
            tl.first, tl.second,
            tr.first, tr.second,
            br.first, br.second,
            bl.first, bl.second,
        )
    }

    /** Build the 8-float source bitmap quad matching [computeDstPoly]. */
    fun computeSrcPoly(bmpW: Int, bmpH: Int): FloatArray = floatArrayOf(
        0f, 0f,
        bmpW.toFloat(), 0f,
        bmpW.toFloat(), bmpH.toFloat(),
        0f, bmpH.toFloat(),
    )

    /** Extract a clean display basename from either Windows (`C:\...`) or POSIX (`/a/b.png`) paths. */
    fun displayBasename(rawPath: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return "image"
        val sep = max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        return if (sep >= 0 && sep + 1 < trimmed.length) trimmed.substring(sep + 1) else trimmed
    }

    /** Compute default world width covering ~60% of the current visible viewport width. */
    fun defaultAttachWidth(viewportWorldWidth: Double): Double {
        if (!viewportWorldWidth.isFinite() || viewportWorldWidth <= 0.0) return 10.0
        return (viewportWorldWidth * 0.6).coerceAtLeast(0.01)
    }
}

/**
 * Manages app-local attached raster images, safe downsampled decoding, LRU caching,
 * path resolution (managed storage, absolute paths, or DWG-relative paths), and print grayscale filter.
 */
object CadImageManager {
    private const val DIR_NAME = "attached_images"
    private const val MAX_VIEWPORT_EDGE = 2048
    private const val MAX_PRINT_EDGE = 4096

    private val maxCacheBytes: Int =
        ((Runtime.getRuntime().maxMemory() / 8L).coerceIn(16L * 1024L * 1024L, 96L * 1024L * 1024L)).toInt()

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    val grayscaleFilter: ColorMatrixColorFilter by lazy {
        val cm = ColorMatrix().apply { setSaturation(0f) }
        ColorMatrixColorFilter(cm)
    }

    private fun imageDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun clearCache() {
        cache.evictAll()
    }

    /**
     * Copy a user-selected SAF image URI into `filesDir/attached_images/<uuid>.<ext>` and inspect
     * its real pixel dimensions with `inJustDecodeBounds = true`.
     */
    fun importImageFromUri(context: Context, uri: Uri): ImportedImageInfo? {
        val cr = context.contentResolver
        val displayName = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "image.png"

        val ext = displayName.substringAfterLast('.', "").lowercase().takeIf {
            it in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
        } ?: when (cr.getType(uri)?.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            "image/bmp" -> "bmp"
            else -> "png"
        }

        val storedName = "${UUID.randomUUID()}.$ext"
        val dest = File(imageDir(context), storedName)
        val copied = runCatching {
            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out)
                }
            } ?: return null
        }.isSuccess
        if (!copied || !dest.exists() || dest.length() == 0L) {
            dest.delete()
            return null
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(dest.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) {
            dest.delete()
            return null
        }
        return ImportedImageInfo(
            storedName = storedName,
            displayName = displayName,
            widthPx = w,
            heightPx = h,
        )
    }

    /**
     * Resolve an image path against:
     * 1. App-managed `filesDir/attached_images/<path>` (or basename)
     * 2. Direct absolute path on device
     * 3. Relative to the open DWG/DXF folder (if known)
     */
    fun resolveImageFile(context: Context, rawPath: String, documentDir: String? = null): File? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return null
        val dir = imageDir(context)
        val managedExact = File(dir, trimmed)
        if (managedExact.isFile) return managedExact

        val abs = File(trimmed)
        if (abs.isAbsolute && abs.isFile) return abs

        val base = CadImageMath.displayBasename(trimmed)
        val managedBase = File(dir, base)
        if (managedBase.isFile) return managedBase

        if (!documentDir.isNullOrBlank()) {
            val rel1 = File(documentDir, trimmed)
            if (rel1.isFile) return rel1
            val rel2 = File(documentDir, base)
            if (rel2.isFile) return rel2
        }
        return null
    }

    /** Load and cache a downsampled bitmap for interactive viewport (`forPrint = false`) or PDF/Print (`forPrint = true`). */
    fun loadBitmap(
        context: Context,
        rawPath: String,
        documentDir: String? = null,
        forPrint: Boolean = false,
    ): Bitmap? {
        val file = resolveImageFile(context, rawPath, documentDir) ?: return null
        val maxEdge = if (forPrint) MAX_PRINT_EDGE else MAX_VIEWPORT_EDGE
        val cacheKey = "${file.absolutePath}@${file.lastModified()}@$maxEdge"
        cache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = CadImageMath.computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull() ?: return null
        cache.put(cacheKey, bmp)
        return bmp
    }

    /** Load a small thumbnail bitmap (max edge 320px) for ImageAttachDialog preview. */
    fun loadThumbnail(context: Context, rawPath: String, maxEdge: Int = 320): Bitmap? {
        val file = resolveImageFile(context, rawPath) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = CadImageMath.computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    /** Helper to populate a reusable Android [Matrix] for upright drawing via `setPolyToPoly`. */
    fun buildPolyMatrix(
        outMatrix: Matrix,
        bmpW: Int,
        bmpH: Int,
        insertionX: Double,
        insertionY: Double,
        uX: Double,
        uY: Double,
        vX: Double,
        vY: Double,
        worldToScreen: (Double, Double) -> Pair<Float, Float>,
    ): Boolean {
        val src = CadImageMath.computeSrcPoly(bmpW, bmpH)
        val dst = CadImageMath.computeDstPoly(insertionX, insertionY, uX, uY, vX, vY, worldToScreen)
        outMatrix.reset()
        return outMatrix.setPolyToPoly(src, 0, dst, 0, 4)
    }
}
