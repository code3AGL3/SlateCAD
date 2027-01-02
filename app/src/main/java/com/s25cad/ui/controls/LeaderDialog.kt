package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadFontManager

/**
 * AutoCAD-style Leader / MultiLeader annotation dialog for specifying callout text,
 * font styling (`ByLayer` + 12 bundled + imported custom fonts), Bold/Italic,
 * text height, arrowhead style (all 10 CAD styles), and horizontal landing dogleg length.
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
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    var heightText by remember(initialHeight) { mutableStateOf(formatCleanDim(initialHeight)) }
    var arrowSizeText by remember(initialArrowSize) { mutableStateOf(formatCleanDim(initialArrowSize)) }
    var landingText by remember(initialLandingLength) { mutableStateOf(formatCleanDim(initialLandingLength)) }
    var arrowType by remember(initialArrowType) { mutableStateOf(initialArrowType) }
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
                .heightIn(max = 720.dp)
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(10.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Leader Annotation (LE)",
                        color = CadColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = CadColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
                            onValueChange = { heightText = it },
                            label = { Text("Text H", fontSize = 10.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            textStyle = TextStyle(color = CadColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        )
                        OutlinedTextField(
                            value = arrowSizeText,
                            onValueChange = { arrowSizeText = it },
                            label = { Text("Arrow Sz", fontSize = 10.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            textStyle = TextStyle(color = CadColors.TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        )
                        OutlinedTextField(
                            value = landingText,
                            onValueChange = { landingText = it },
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
                            onConfirm(text, h, arrowType, asz, ll, fontName, isBold, isItalic)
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
    return if (kotlin.math.abs(v - r) < 1e-4) r.toInt().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')
}
