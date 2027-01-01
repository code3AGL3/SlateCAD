package com.s25cad.ui.viewport

import android.content.Context
import android.graphics.Typeface
import java.util.concurrent.ConcurrentHashMap

data class BundledFontOption(
    val displayName: String,
    val familyKey: String,
    val description: String,
)

/**
 * Loads and caches bundled open-source CAD/drafting TTF fonts from `assets/fonts/` once.
 * Automatically maps legacy AutoCAD DWG/DXF font names (`.shx`, Windows TTF names, etc.)
 * to the closest bundled typeface for consistent offline rendering on Android.
 */
object CadFontManager {

    val availableFonts: List<BundledFontOption> = listOf(
        BundledFontOption("OSIFont", "OSIFont", "ISO 3098 CAD lettering"),
        BundledFontOption("Liberation Sans", "Liberation Sans", "Metric-compatible Arial"),
        BundledFontOption("Liberation Serif", "Liberation Serif", "Metric-compatible Times"),
        BundledFontOption("Liberation Mono", "Liberation Mono", "Monospace engineering font"),
        BundledFontOption("Roboto", "Roboto", "Clean Android UI sans"),
    )

    private val rawCache = ConcurrentHashMap<String, Typeface>()
    private val resolvedCache = ConcurrentHashMap<String, Typeface>()
    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val assetFiles = listOf(
            "osifont-lgpl3fe.ttf",
            "LiberationSans-Regular.ttf",
            "LiberationSans-Bold.ttf",
            "LiberationSans-Italic.ttf",
            "LiberationSerif-Regular.ttf",
            "LiberationSerif-Bold.ttf",
            "LiberationMono-Regular.ttf",
            "Roboto-Regular.ttf",
            "Roboto-Bold.ttf",
        )
        for (file in assetFiles) {
            try {
                rawCache[file] = Typeface.createFromAsset(appContext.assets, "fonts/$file")
            } catch (_: Throwable) {
                // Keep graceful system fallback if a font asset is missing.
            }
        }
        initialized = true
    }

    /** Map any AutoCAD SHX / TTF / SlateCAD font name to one of the 5 bundled family keys. */
    fun mapFontFamily(rawName: String?): String {
        val n = rawName?.trim()?.lowercase()?.substringBeforeLast('.') ?: return "OSIFont"
        return when {
            n.isEmpty() || n == "txt" || n == "simplex" || n == "romans" ||
                n.contains("isocp") || n.contains("osifont") || n == "iso" -> "OSIFont"
            n.contains("arial") || n.contains("helvetica") || n.contains("calibri") ||
                n.contains("swis721") || n.contains("liberation sans") || n == "sans" -> "Liberation Sans"
            n.contains("times") || n.contains("bookman") || n.contains("georgia") ||
                n == "romand" || n.contains("liberation serif") || n.contains("serif") -> "Liberation Serif"
            n.contains("courier") || n.contains("consolas") || n == "monotxt" ||
                n.contains("liberation mono") || n.contains("mono") -> "Liberation Mono"
            n.contains("roboto") || n == "default" -> "Roboto"
            else -> "OSIFont"
        }
    }

    /** Retrieve a cached Android `Typeface` matching the given font name + bold/italic flags. */
    fun getTypeface(fontName: String?, bold: Boolean = false, italic: Boolean = false): Typeface {
        val family = mapFontFamily(fontName)
        val styleBits = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        val cacheKey = "$family|$styleBits"
        resolvedCache[cacheKey]?.let { return it }

        val tf = when (family) {
            "OSIFont" -> {
                val base = rawCache["osifont-lgpl3fe.ttf"] ?: Typeface.MONOSPACE
                if (styleBits == 0) base else Typeface.create(base, styleBits)
            }
            "Liberation Sans" -> when {
                bold && italic -> Typeface.create(rawCache["LiberationSans-Bold.ttf"] ?: rawCache["LiberationSans-Regular.ttf"] ?: Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                bold -> rawCache["LiberationSans-Bold.ttf"] ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                italic -> rawCache["LiberationSans-Italic.ttf"] ?: Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                else -> rawCache["LiberationSans-Regular.ttf"] ?: Typeface.SANS_SERIF
            }
            "Liberation Serif" -> when {
                bold && italic -> Typeface.create(rawCache["LiberationSerif-Bold.ttf"] ?: Typeface.SERIF, Typeface.BOLD_ITALIC)
                bold -> rawCache["LiberationSerif-Bold.ttf"] ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
                italic -> Typeface.create(rawCache["LiberationSerif-Regular.ttf"] ?: Typeface.SERIF, Typeface.ITALIC)
                else -> rawCache["LiberationSerif-Regular.ttf"] ?: Typeface.SERIF
            }
            "Liberation Mono" -> {
                val base = rawCache["LiberationMono-Regular.ttf"] ?: Typeface.MONOSPACE
                if (styleBits == 0) base else Typeface.create(base, styleBits)
            }
            "Roboto" -> when {
                bold && italic -> Typeface.create(rawCache["Roboto-Bold.ttf"] ?: Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                bold -> rawCache["Roboto-Bold.ttf"] ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                italic -> Typeface.create(rawCache["Roboto-Regular.ttf"] ?: Typeface.SANS_SERIF, Typeface.ITALIC)
                else -> rawCache["Roboto-Regular.ttf"] ?: Typeface.SANS_SERIF
            }
            else -> rawCache["osifont-lgpl3fe.ttf"] ?: Typeface.MONOSPACE
        }
        resolvedCache[cacheKey] = tf
        return tf
    }
}
