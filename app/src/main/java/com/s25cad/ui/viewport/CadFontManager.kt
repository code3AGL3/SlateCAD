package com.s25cad.ui.viewport

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class BundledFontOption(
    val displayName: String,
    val familyKey: String,
    val description: String,
    val isCustom: Boolean = false,
)

/**
 * Loads and caches 12 bundled open-source CAD/drafting TTF font families from `assets/fonts/`
 * plus any user-imported `.ttf` / `.otf` custom fonts stored in `filesDir/custom_fonts/`.
 *
 * Automatically maps legacy AutoCAD DWG/DXF font names (`.shx`, Windows/MS Word TTF names, etc.)
 * to the closest bundled or imported typeface for consistent offline rendering and vector PDF plot.
 */
object CadFontManager {

    private const val PREFS_NAME = "slatecad_fonts"
    private const val PREFS_CUSTOM_LIST = "custom_font_names"
    private const val CUSTOM_DIR = "custom_fonts"

    val bundledFonts: List<BundledFontOption> = listOf(
        BundledFontOption("OSIFont", "OSIFont", "ISO 3098 CAD lettering"),
        BundledFontOption("Carlito", "Carlito", "Metric-compatible Calibri"),
        BundledFontOption("Caladea", "Caladea", "Metric-compatible Cambria"),
        BundledFontOption("Liberation Sans", "Liberation Sans", "Metric-compatible Arial"),
        BundledFontOption("Liberation Serif", "Liberation Serif", "Metric-compatible Times New Roman"),
        BundledFontOption("Liberation Mono", "Liberation Mono", "Metric-compatible Courier New"),
        BundledFontOption("Roboto", "Roboto", "Clean Android UI sans"),
        BundledFontOption("Open Sans", "Open Sans", "Modern humanist sans"),
        BundledFontOption("Archivo Narrow", "Archivo Narrow", "Condensed Arial Narrow match"),
        BundledFontOption("EB Garamond", "EB Garamond", "Classic Garamond serif"),
        BundledFontOption("Merriweather", "Merriweather", "Georgia / Bookman serif"),
        BundledFontOption("Architects Daughter", "Architects Daughter", "Architectural hand-lettering"),
    )

    private val customFontFiles = ConcurrentHashMap<String, File>()
    private val customFontList = ArrayList<BundledFontOption>()

    /** Live list of all selectable fonts: bundled families first, then user-imported custom fonts. */
    @Volatile
    var availableFonts: List<BundledFontOption> = bundledFonts
        private set

    private val rawCache = ConcurrentHashMap<String, Typeface>()
    private val resolvedCache = ConcurrentHashMap<String, Typeface>()
    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val assetFiles = listOf(
            "osifont-lgpl3fe.ttf",
            "Carlito-Regular.ttf",
            "Carlito-Bold.ttf",
            "Carlito-Italic.ttf",
            "Caladea-Regular.ttf",
            "Caladea-Bold.ttf",
            "Caladea-Italic.ttf",
            "LiberationSans-Regular.ttf",
            "LiberationSans-Bold.ttf",
            "LiberationSans-Italic.ttf",
            "LiberationSerif-Regular.ttf",
            "LiberationSerif-Bold.ttf",
            "LiberationSerif-Italic.ttf",
            "LiberationMono-Regular.ttf",
            "LiberationMono-Bold.ttf",
            "LiberationMono-Italic.ttf",
            "Roboto-Regular.ttf",
            "Roboto-Bold.ttf",
            "OpenSans-Regular.ttf",
            "OpenSans-Bold.ttf",
            "ArchivoNarrow-Regular.ttf",
            "ArchivoNarrow-Bold.ttf",
            "EBGaramond-Regular.ttf",
            "EBGaramond-Bold.ttf",
            "Merriweather-Regular.ttf",
            "Merriweather-Bold.ttf",
            "ArchitectsDaughter-Regular.ttf",
        )
        for (file in assetFiles) {
            try {
                rawCache[file] = Typeface.createFromAsset(appContext.assets, "fonts/$file")
            } catch (_: Throwable) {
                // Graceful fallback if an asset is unavailable.
            }
        }
        loadPersistedCustomFonts(appContext)
        initialized = true
    }

    /** Return all currently available fonts (12 bundled + imported custom `.ttf`/`.otf` fonts). */
    fun availableFontsList(): List<BundledFontOption> = availableFonts

    /**
     * Copy a user-selected `.ttf` or `.otf` font from [uri] into `filesDir/custom_fonts/`,
     * register its display name in `SharedPreferences`, and load it immediately into cache.
     * Returns the registered display name on success, or `null` on failure.
     */
    fun importFontFromUri(context: Context, uri: Uri): String? {
        val appContext = context.applicationContext
        if (!initialized) init(appContext)

        val rawName = queryDisplayName(appContext, uri) ?: "CustomFont.ttf"
        val ext = rawName.substringAfterLast('.', "").lowercase()
        if (ext != "ttf" && ext != "otf") return null

        val displayName = rawName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Custom Font" }

        val safeFileName = "${displayName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}.$ext"
        val dir = File(appContext.filesDir, CUSTOM_DIR).apply { mkdirs() }
        val outFile = File(dir, safeFileName)

        return try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (outFile.length() < 1024L) {
                outFile.delete()
                return null
            }
            val tf = Typeface.createFromFile(outFile) ?: run {
                outFile.delete()
                return null
            }
            synchronized(customFontList) {
                customFontFiles[displayName] = outFile
                rawCache["custom:$displayName"] = tf
                resolvedCache.keys.removeAll { it.startsWith("$displayName|") }
                customFontList.removeAll { it.familyKey.equals(displayName, ignoreCase = true) }
                customFontList.add(
                    BundledFontOption(
                        displayName = displayName,
                        familyKey = displayName,
                        description = "Imported .${ext.uppercase()} font",
                        isCustom = true,
                    ),
                )
                rebuildAvailableFontsLocked()
                persistCustomFontsLocked(appContext)
            }
            displayName
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    private fun loadPersistedCustomFonts(appContext: Context) {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(PREFS_CUSTOM_LIST, null) ?: return
        val dir = File(appContext.filesDir, CUSTOM_DIR)
        synchronized(customFontList) {
            customFontList.clear()
            customFontFiles.clear()
            runCatching {
                val arr = JSONArray(json)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name")
                    val fileName = obj.optString("file")
                    val f = File(dir, fileName)
                    if (name.isNotBlank() && f.isFile) {
                        val tf = runCatching { Typeface.createFromFile(f) }.getOrNull() ?: continue
                        val ext = f.extension.uppercase().ifBlank { "TTF" }
                        customFontFiles[name] = f
                        rawCache["custom:$name"] = tf
                        customFontList.add(
                            BundledFontOption(
                                displayName = name,
                                familyKey = name,
                                description = "Imported .$ext font",
                                isCustom = true,
                            ),
                        )
                    }
                }
            }
            rebuildAvailableFontsLocked()
        }
    }

    private fun persistCustomFontsLocked(appContext: Context) {
        val arr = JSONArray()
        for (opt in customFontList) {
            val f = customFontFiles[opt.familyKey] ?: continue
            val obj = org.json.JSONObject()
            obj.put("name", opt.familyKey)
            obj.put("file", f.name)
            arr.put(obj)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREFS_CUSTOM_LIST, arr.toString())
            .apply()
    }

    private fun rebuildAvailableFontsLocked() {
        availableFonts = bundledFonts + customFontList.sortedBy { it.displayName.lowercase() }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    /** Map any AutoCAD SHX / TTF / MS Word / SlateCAD font name to a bundled or imported family key. */
    fun mapFontFamily(rawName: String?): String {
        val trimmed = rawName?.trim() ?: return "OSIFont"
        if (trimmed.isEmpty()) return "OSIFont"
        // Exact match on user-imported custom font first.
        customFontFiles.keys.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }

        val n = trimmed.lowercase().substringBeforeLast('.')
        return when {
            n.isEmpty() || n == "txt" || n == "simplex" || n == "romans" ||
                n.contains("isocp") || n.contains("osifont") || n == "iso" -> "OSIFont"
            n.contains("carlito") || n.contains("calibri") -> "Carlito"
            n.contains("caladea") || n.contains("cambria") -> "Caladea"
            n.contains("arial narrow") || n.contains("archivo narrow") || n.contains("archivonarrow") ||
                n.contains("narrow") -> "Archivo Narrow"
            n.contains("garamond") -> "EB Garamond"
            n.contains("merriweather") || n.contains("georgia") || n.contains("bookman") -> "Merriweather"
            n.contains("architect") || n.contains("cityblueprint") || n.contains("countryblueprint") ||
                n == "arch" || n.startsWith("arch_") || n.contains("stylus") -> "Architects Daughter"
            n.contains("open sans") || n.contains("opensans") -> "Open Sans"
            n.contains("arial") || n.contains("helvetica") || n.contains("swis721") ||
                n.contains("liberation sans") || n == "sans" -> "Liberation Sans"
            n.contains("times") || n == "romand" || n.contains("liberation serif") || n.contains("serif") -> "Liberation Serif"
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

        // Check custom imported font first
        rawCache["custom:$family"]?.let { base ->
            val tf = if (styleBits == 0) base else Typeface.create(base, styleBits)
            resolvedCache[cacheKey] = tf
            return tf
        }

        val tf = when (family) {
            "OSIFont" -> withStyle(rawCache["osifont-lgpl3fe.ttf"] ?: Typeface.MONOSPACE, styleBits)
            "Carlito" -> pickVariant(
                regular = rawCache["Carlito-Regular.ttf"] ?: Typeface.SANS_SERIF,
                boldTf = rawCache["Carlito-Bold.ttf"],
                italicTf = rawCache["Carlito-Italic.ttf"],
                bold = bold,
                italic = italic,
            )
            "Caladea" -> pickVariant(
                regular = rawCache["Caladea-Regular.ttf"] ?: Typeface.SERIF,
                boldTf = rawCache["Caladea-Bold.ttf"],
                italicTf = rawCache["Caladea-Italic.ttf"],
                bold = bold,
                italic = italic,
            )
            "Liberation Sans" -> pickVariant(
                regular = rawCache["LiberationSans-Regular.ttf"] ?: Typeface.SANS_SERIF,
                boldTf = rawCache["LiberationSans-Bold.ttf"],
                italicTf = rawCache["LiberationSans-Italic.ttf"],
                bold = bold,
                italic = italic,
            )
            "Liberation Serif" -> pickVariant(
                regular = rawCache["LiberationSerif-Regular.ttf"] ?: Typeface.SERIF,
                boldTf = rawCache["LiberationSerif-Bold.ttf"],
                italicTf = rawCache["LiberationSerif-Italic.ttf"],
                bold = bold,
                italic = italic,
            )
            "Liberation Mono" -> pickVariant(
                regular = rawCache["LiberationMono-Regular.ttf"] ?: Typeface.MONOSPACE,
                boldTf = rawCache["LiberationMono-Bold.ttf"],
                italicTf = rawCache["LiberationMono-Italic.ttf"],
                bold = bold,
                italic = italic,
            )
            "Roboto" -> pickVariant(
                regular = rawCache["Roboto-Regular.ttf"] ?: Typeface.SANS_SERIF,
                boldTf = rawCache["Roboto-Bold.ttf"],
                italicTf = null,
                bold = bold,
                italic = italic,
            )
            "Open Sans" -> pickVariant(
                regular = rawCache["OpenSans-Regular.ttf"] ?: Typeface.SANS_SERIF,
                boldTf = rawCache["OpenSans-Bold.ttf"],
                italicTf = null,
                bold = bold,
                italic = italic,
            )
            "Archivo Narrow" -> pickVariant(
                regular = rawCache["ArchivoNarrow-Regular.ttf"] ?: Typeface.SANS_SERIF,
                boldTf = rawCache["ArchivoNarrow-Bold.ttf"],
                italicTf = null,
                bold = bold,
                italic = italic,
            )
            "EB Garamond" -> pickVariant(
                regular = rawCache["EBGaramond-Regular.ttf"] ?: Typeface.SERIF,
                boldTf = rawCache["EBGaramond-Bold.ttf"],
                italicTf = null,
                bold = bold,
                italic = italic,
            )
            "Merriweather" -> pickVariant(
                regular = rawCache["Merriweather-Regular.ttf"] ?: Typeface.SERIF,
                boldTf = rawCache["Merriweather-Bold.ttf"],
                italicTf = null,
                bold = bold,
                italic = italic,
            )
            "Architects Daughter" -> withStyle(
                rawCache["ArchitectsDaughter-Regular.ttf"] ?: Typeface.SANS_SERIF,
                styleBits,
            )
            else -> withStyle(rawCache["osifont-lgpl3fe.ttf"] ?: Typeface.MONOSPACE, styleBits)
        }
        resolvedCache[cacheKey] = tf
        return tf
    }

    private fun withStyle(base: Typeface, styleBits: Int): Typeface =
        if (styleBits == 0) base else Typeface.create(base, styleBits)

    private fun pickVariant(
        regular: Typeface,
        boldTf: Typeface?,
        italicTf: Typeface?,
        bold: Boolean,
        italic: Boolean,
    ): Typeface = when {
        bold && italic -> Typeface.create(boldTf ?: regular, Typeface.BOLD_ITALIC)
        bold -> boldTf ?: Typeface.create(regular, Typeface.BOLD)
        italic -> italicTf ?: Typeface.create(regular, Typeface.ITALIC)
        else -> regular
    }
}
