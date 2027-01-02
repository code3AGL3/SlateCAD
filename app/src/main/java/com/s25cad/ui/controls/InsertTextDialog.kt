package com.s25cad.ui.controls

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.Layer
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadFontManager
import kotlin.math.PI
import kotlin.math.tan

@Composable
fun InsertTextDialog(
    activeLayer: Layer?,
    lastUsedHeight: Double,
    onConfirm: (content: String, height: Double, fontName: String?, isBold: Boolean?, isItalic: Boolean?, widthFactor: Double, obliqueDeg: Double) -> Unit,
    onImportFont: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val layerFont = activeLayer?.textFont?.ifBlank { "OSIFont" } ?: "OSIFont"
    val layerBold = activeLayer?.textBold ?: false
    val layerItalic = activeLayer?.textItalic ?: false
    val defaultHeight = activeLayer?.textHeight?.takeIf { it > 0.0 } ?: lastUsedHeight.takeIf { it > 0.0 } ?: 10.0

    var textContent by remember { mutableStateOf("") }
    var textHeight by remember { mutableStateOf("%.3f".format(defaultHeight).trimEnd('0').trimEnd('.')) }
    var selectedFont by remember { mutableStateOf<String?>(null) } // null = ByLayer
    var isBold by remember { mutableStateOf<Boolean?>(null) }
    var isItalic by remember { mutableStateOf<Boolean?>(null) }
    var widthFactorStr by remember { mutableStateOf("1") }
    var obliqueStr by remember { mutableStateOf("0") }
    var showFontMenu by remember { mutableStateOf(false) }

    val effFont = selectedFont ?: layerFont
    val effBold = isBold ?: layerBold
    val effItalic = isItalic ?: layerItalic
    val effWf = (widthFactorStr.toDoubleOrNull() ?: 1.0).coerceIn(0.1, 10.0)
    val effObl = (obliqueStr.toDoubleOrNull() ?: 0.0).coerceIn(-85.0, 85.0)

    val previewPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8F0F8.toInt()
            textAlign = Paint.Align.CENTER
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceChrome,
        title = { Text("Insert Text / MText", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = textContent,
                    onValueChange = { textContent = it },
                    label = { Text("Text") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Live Font Preview Strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(CadColors.VoidBlack)
                        .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                        previewPaint.typeface = CadFontManager.getTypeface(effFont, effBold, effItalic)
                        previewPaint.textScaleX = effWf.toFloat()
                        previewPaint.textSkewX = -tan(effObl * PI / 180.0).toFloat()
                        previewPaint.textSize = (size.height * 0.46f).coerceIn(18f, 34f)
                        val sample = textContent.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: "AaBbCc 123 Ø25 ±0.5"
                        val fm = previewPaint.fontMetrics
                        val baseY = size.height * 0.5f - (fm.ascent + fm.descent) * 0.5f
                        drawContext.canvas.nativeCanvas.drawText(sample, size.width * 0.5f, baseY, previewPaint)
                    }
                }

                // Font Dropdown: ByLayer (<active layer font>) + bundled open-source fonts
                Text("Font", color = CadColors.TextSecondary, fontSize = 11.5.sp)
                Box {
                    val curFamily = remember(effFont, effBold, effItalic) {
                        FontFamily(CadFontManager.getTypeface(effFont, effBold, effItalic))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(CadColors.SurfaceElevated)
                            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                            .clickable { showFontMenu = true }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            selectedFont ?: "ByLayer ($layerFont)",
                            fontFamily = curFamily,
                            color = CadColors.TextPrimary,
                            fontSize = 13.sp,
                        )
                        Text("▾", color = CadColors.AccentCyan, fontSize = 11.sp)
                    }
                    DropdownMenu(
                        expanded = showFontMenu,
                        onDismissRequest = { showFontMenu = false },
                        modifier = Modifier.background(CadColors.SurfaceElevated),
                    ) {
                        DropdownMenuItem(
                            text = {
                                val blFam = remember(layerFont, layerBold, layerItalic) {
                                    FontFamily(CadFontManager.getTypeface(layerFont, layerBold, layerItalic))
                                }
                                Text(
                                    "ByLayer ($layerFont)",
                                    fontFamily = blFam,
                                    color = if (selectedFont == null) CadColors.AccentCyan else CadColors.TextPrimary,
                                    fontSize = 13.sp,
                                )
                            },
                            onClick = {
                                selectedFont = null
                                isBold = null
                                isItalic = null
                                showFontMenu = false
                            },
                        )
                        CadFontManager.availableFonts.forEach { opt ->
                            val fam = remember(opt.familyKey) {
                                FontFamily(CadFontManager.getTypeface(opt.familyKey))
                            }
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            opt.displayName,
                                            fontFamily = fam,
                                            color = if (selectedFont == opt.familyKey) CadColors.AccentCyan else CadColors.TextPrimary,
                                            fontSize = 13.sp,
                                        )
                                        Text(
                                            "${opt.description} · Aa123 Ø25",
                                            fontFamily = fam,
                                            color = CadColors.TextSecondary,
                                            fontSize = 10.sp,
                                        )
                                    }
                                },
                                onClick = {
                                    selectedFont = opt.familyKey
                                    showFontMenu = false
                                },
                            )
                        }
                        androidx.compose.material3.HorizontalDivider(color = CadColors.Hairline)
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

                // Bold / Italic toggle chips
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = effBold,
                        onClick = { isBold = !effBold },
                        label = { Text("Bold", fontWeight = FontWeight.Bold, fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = effItalic,
                        onClick = { isItalic = !effItalic },
                        label = { Text("Italic", fontSize = 11.sp) },
                    )
                }

                // Height / Width Factor / Oblique (°)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = textHeight,
                        onValueChange = { textHeight = it },
                        label = { Text("Height", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = widthFactorStr,
                        onValueChange = { widthFactorStr = it },
                        label = { Text("Width F.", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = obliqueStr,
                        onValueChange = { obliqueStr = it },
                        label = { Text("Oblique°", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = textContent.isNotBlank(),
                onClick = {
                    val h = textHeight.toDoubleOrNull()?.takeIf { it > 0.0 } ?: defaultHeight
                    onConfirm(textContent, h, selectedFont, isBold, isItalic, effWf, effObl)
                },
                colors = ButtonDefaults.buttonColors(containerColor = CadColors.AccentCyan, contentColor = CadColors.VoidBlack),
            ) {
                Text("Place", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CadColors.TextSecondary)
            }
        },
    )
}
