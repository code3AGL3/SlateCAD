package com.s25cad.ui.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.core.DimArrowType
import com.s25cad.core.Layer
import com.s25cad.core.LeaderTextPlacement
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadFontManager
import kotlin.math.PI
import kotlin.math.atan2

/**
 * AutoCAD-style Leader / MultiLeader annotation dialog for specifying callout text,
 * font styling (`ByLayer` + 12 bundled + imported custom fonts), Bold/Italic,
 * text height, arrowhead style (all 10 CAD styles), horizontal landing dogleg length,
 * text placement (`Above`, `Below`, `At End`), and a live mini preview.
 */
@Composable
fun LeaderDialog(
    activeLayer: Layer?,
    initialText: String = "",
    initialHeight: Double = 2.5,
    initialArrowType: DimArrowType = DimArrowType.CLOSED_FILLED,
    initialArrowSize: Double = 1.25,
    initialLandingLength: Double = 3.75,
    initialFontName: String? = null,
    initialBold: Boolean? = null,
    initialItalic: Boolean? = null,
    initialTextPlacement: LeaderTextPlacement = LeaderTextPlacement.AT_END,
    approachFromLeft: Boolean = true,
    fontRevision: Int = 0,
    confirmLabel: String = "Place",
    onImportFont: () -> Unit = {},
    onConfirm: (
        text: String,
        height: Double,
        arrowType: DimArrowType,
        arrowSize: Double,
        landingLength: Double,
        fontName: String?,
        isBold: Boolean?,
        isItalic: Boolean?,
        textPlacement: LeaderTextPlacement,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    var heightText by remember(initialHeight) { mutableStateOf(formatCleanDim(initialHeight)) }
    var arrowSizeText by remember(initialArrowSize) { mutableStateOf(formatCleanDim(initialArrowSize)) }
    var landingText by remember(initialLandingLength) { mutableStateOf(formatCleanDim(initialLandingLength)) }
    var arrowManuallyEdited by remember(initialArrowSize) { mutableStateOf(false) }
    var landingManuallyEdited by remember(initialLandingLength) { mutableStateOf(false) }
    var arrowType by remember(initialArrowType) { mutableStateOf(initialArrowType) }
    var textPlacement by remember(initialTextPlacement) { mutableStateOf(initialTextPlacement) }
    var fontName by remember(initialFontName) { mutableStateOf(initialFontName) }
    var isBold by remember(initialBold) { mutableStateOf(initialBold) }
    var isItalic by remember(initialItalic) { mutableStateOf(initialItalic) }
    var showFontMenu by remember { mutableStateOf(false) }

    val availableFonts = remember(fontRevision) { CadFontManager.availableFontsList() }
    val effFontName = fontName ?: activeLayer?.textFont ?: "OSIFont"
    val effBold = isBold ?: activeLayer?.textBold ?: false
    val effItalic = isItalic ?: activeLayer?.textItalic ?: false
    val previewTypeface = remember(effFontName, effBold, effItalic, fontRevision) {
        CadFontManager.getTypeface(effFontName, effBold, effItalic)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 500.dp)
                .heightIn(max = 760.dp)
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(10.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Leader Annotation (LE)",
                        color = CadColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Live Mini Preview Box
                    LeaderMiniPreviewBox(
                        noteText = text.ifBlank { "SAMPLE NOTE" },
                        arrowType = arrowType,
                        textPlacement = textPlacement,
                        typeface = previewTypeface,
                        approachFromLeft = approachFromLeft,
                    )

                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Note / Callout Text", fontSize = 11.sp) },
                        placeholder = { Text("e.g. BOLT M12\nTYP. 4 PLACES", fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 4,
                        textStyle = TextStyle(
                            color = CadColors.TextPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily(previewTypeface),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Text Position selector
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Position:",
                            color = CadColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        listOf(
                            LeaderTextPlacement.ABOVE to "Above",
                            LeaderTextPlacement.BELOW to "Below",
                            LeaderTextPlacement.AT_END to "At End",
                        ).forEach { (mode, label) ->
                            LeaderToggleChip(
                                label = label,
                                selected = textPlacement == mode,
                                onClick = { textPlacement = mode },
                            )
                        }
                    }

                    // Font picker (ByLayer + 12 bundled + imported custom + Import action)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(CadColors.VoidBlack)
                                .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                                .clickable { showFontMenu = true }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = fontName?.let { "Font: $it" }
                                    ?: "Font: ByLayer (${activeLayer?.textFont ?: "OSIFont"})",
                                color = CadColors.TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily(previewTypeface),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Default.ArrowDropDown, null, tint = CadColors.TextSecondary)
                        }
                        DropdownMenu(
                            expanded = showFontMenu,
                            onDismissRequest = { showFontMenu = false },
                            modifier = Modifier
                                .background(CadColors.SurfaceElevated)
                                .heightIn(max = 320.dp),
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "ByLayer (${activeLayer?.textFont ?: "OSIFont"})",
                                        color = if (fontName == null) CadColors.AccentCyan else CadColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                    )
                                },
                                onClick = {
                                    fontName = null
                                    showFontMenu = false
                                },
                            )
                            HorizontalDivider(color = CadColors.Hairline)
                            availableFonts.forEach { opt ->
                                val tf = remember(opt.familyKey, fontRevision) {
                                    CadFontManager.getTypeface(opt.familyKey)
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (opt.isCustom) "${opt.displayName} (Custom)" else opt.displayName,
                                            color = if (fontName == opt.familyKey) CadColors.AccentCyan else CadColors.TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontFamily = FontFamily(tf),
                                        )
                                    },
                                    onClick = {
                                        fontName = opt.familyKey
                                        showFontMenu = false
                                    },
                                )
                            }
                            HorizontalDivider(color = CadColors.Hairline)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Import Font (.ttf/.otf)...",
                                        color = CadColors.AccentCyan,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                onClick = {
                                    showFontMenu = false
                                    onImportFont()
                                },
                            )
                        }
                    }

                    // Bold / Italic chips
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LeaderToggleChip(
                            label = "Bold",
                            selected = effBold,
                            onClick = { isBold = !effBold },
                        )
                        LeaderToggleChip(
                            label = "Italic",
                            selected = effItalic,
                            onClick = { isItalic = !effItalic },
                        )
                    }

                    // Numeric dimensions: Text Height, Arrow Size, Landing Length
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = heightText,
                            onValueChange = { next ->
                                heightText = next
                                val h = next.toDoubleOrNull()
                                if (h != null && h > 0.0) {
                                    if (!arrowManuallyEdited) {
                                        arrowSizeText = formatCleanDim(h * 0.5)
                                    }
                                    if (!landingManuallyEdited) {
                                        landingText = formatCleanDim(h * 1.5)
                                    }
                                }
                            },
                            label = { Text("Text H", fontSize = 10.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            textStyle = TextStyle(color = CadColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        )
                        OutlinedTextField(
                            value = arrowSizeText,
                            onValueChange = {
                                arrowManuallyEdited = true
                                arrowSizeText = it
                            },
                            label = { Text("Arrow Sz", fontSize = 10.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            textStyle = TextStyle(color = CadColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        )
                        OutlinedTextField(
                            value = landingText,
                            onValueChange = {
                                landingManuallyEdited = true
                                landingText = it
                            },
                            label = { Text("Dogleg", fontSize = 10.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            textStyle = TextStyle(color = CadColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        )
                    }

                    // Arrowhead Style selector (all 10 standard CAD styles)
                    Text(
                        text = "Arrowhead Style",
                        color = CadColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        DimArrowType.entries.forEach { at ->
                            LeaderToggleChip(
                                label = arrowShortLabel(at),
                                selected = arrowType == at,
                                onClick = { arrowType = at },
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = CadColors.TextSecondary, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val h = heightText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: initialHeight
                            val asz = arrowSizeText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: initialArrowSize
                            val ll = landingText.toDoubleOrNull()?.takeIf { it >= 0.0 } ?: initialLandingLength
                            onConfirm(text, h, arrowType, asz, ll, fontName, isBold, isItalic, textPlacement)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentCyan,
                            contentColor = CadColors.VoidBlack,
                        ),
                    ) {
                        Text(confirmLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderMiniPreviewBox(
    noteText: String,
    arrowType: DimArrowType,
    textPlacement: LeaderTextPlacement,
    typeface: android.graphics.Typeface,
    approachFromLeft: Boolean,
) {
    val paint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(94.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0D1218))
            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeCol = Color(0xFFE8F0F8)
            val txtCol = 0xFF00D4FF.toInt()
            val dirX = if (approachFromLeft) 1f else -1f

            val lines = noteText.lines().take(3).ifEmpty { listOf("SAMPLE NOTE") }
            paint.typeface = typeface
            paint.color = txtCol
            paint.textSize = (size.height * 0.17f).coerceIn(18f, 28f)
            paint.textAlign = if (dirX >= 0f) android.graphics.Paint.Align.LEFT else android.graphics.Paint.Align.RIGHT
            val fm = paint.fontMetrics
            val lineStep = paint.textSize * 1.2f
            val maxW = lines.maxOfOrNull { paint.measureText(it) } ?: 60f

            val tip = if (dirX >= 0f) {
                Offset(size.width * 0.10f, size.height * 0.78f)
            } else {
                Offset(size.width * 0.90f, size.height * 0.78f)
            }
            val elbowY = when (textPlacement) {
                LeaderTextPlacement.ABOVE -> size.height * 0.62f
                LeaderTextPlacement.BELOW -> size.height * 0.30f
                LeaderTextPlacement.AT_END -> size.height * 0.44f
            }
            val elbow = if (dirX >= 0f) {
                Offset(size.width * 0.30f, elbowY)
            } else {
                Offset(size.width * 0.70f, elbowY)
            }
            val dogLen = when (textPlacement) {
                LeaderTextPlacement.AT_END -> (size.width * 0.10f).coerceIn(28f, 48f)
                else -> maxW.coerceIn(size.width * 0.18f, size.width * 0.56f) + 18f
            }
            val dogEnd = Offset((elbow.x + dirX * dogLen).coerceIn(16f, size.width - 16f), elbow.y)

            // Slanted shaft & horizontal landing dogleg
            drawLine(strokeCol, tip, elbow, strokeWidth = 2.0f)
            drawLine(strokeCol, elbow, dogEnd, strokeWidth = 2.0f)

            // Rotated arrowhead at tip pointing along shaft into elbow
            val shaftAngleDeg = (atan2(elbow.y - tip.y, elbow.x - tip.x) * 180.0 / PI).toFloat()
            val asz = 16f
            withTransform({
                rotate(degrees = shaftAngleDeg, pivot = tip)
            }) {
                drawArrowheadPreview(arrowType, tip, 1f, asz, strokeCol)
            }

            // Text positioned according to Above / Below / At End
            val nc = drawContext.canvas.nativeCanvas
            val tx: Float
            val startY: Float
            when (textPlacement) {
                LeaderTextPlacement.ABOVE -> {
                    tx = elbow.x + dirX * 8f
                    startY = elbow.y - 6f - fm.descent - (lines.size - 1) * lineStep
                }
                LeaderTextPlacement.BELOW -> {
                    tx = elbow.x + dirX * 8f
                    startY = elbow.y + 6f - fm.ascent
                }
                LeaderTextPlacement.AT_END -> {
                    tx = dogEnd.x + dirX * 10f
                    val totalH = (lines.size - 1) * lineStep + (fm.descent - fm.ascent)
                    startY = dogEnd.y - totalH * 0.5f - fm.ascent
                }
            }
            for (i in lines.indices) {
                nc.drawText(lines[i], tx, startY + i * lineStep, paint)
            }
        }
    }
}

@Composable
private fun LeaderToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (selected) CadColors.AccentCyan.copy(alpha = 0.18f) else CadColors.VoidBlack)
            .border(
                width = 1.dp,
                color = if (selected) CadColors.AccentCyan else CadColors.Hairline,
                shape = RoundedCornerShape(5.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun arrowShortLabel(t: DimArrowType): String = when (t) {
    DimArrowType.CLOSED_FILLED -> "Closed Filled"
    DimArrowType.CLOSED_BLANK -> "Closed Blank"
    DimArrowType.OPEN30 -> "Open 30°"
    DimArrowType.OPEN90 -> "Open 90°"
    DimArrowType.ARCHITECTURAL_TICK -> "Arch Tick"
    DimArrowType.OBLIQUE -> "Oblique"
    DimArrowType.DOT -> "Dot"
    DimArrowType.DOT_BLANK -> "Dot Blank"
    DimArrowType.ORIGIN_INDICATOR -> "Origin"
    DimArrowType.NONE -> "None"
}

private fun formatCleanDim(v: Double): String {
    if (!v.isFinite()) return "2.5"
    val r = kotlin.math.round(v)
    return if (kotlin.math.abs(v - r) < 1e-4) r.toInt().toString() else "%.3f".format(v).trimEnd('0').trimEnd('.')
}
