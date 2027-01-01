package com.s25cad.ui.controls

import android.graphics.Paint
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
import androidx.compose.material3.OutlinedButton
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
import com.s25cad.core.CadTextStyle
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadFontManager
import kotlin.math.PI
import kotlin.math.tan

@Composable
fun TextStyleDialog(
    styles: List<CadTextStyle>,
    activeStyleName: String,
    onUpsertStyle: (CadTextStyle) -> Unit,
    onSetActiveStyle: (String) -> Unit,
    onDeleteStyle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedName by remember(styles.map { it.name }) {
        mutableStateOf(
            if (styles.any { it.name == activeStyleName }) activeStyleName
            else styles.firstOrNull()?.name ?: "Standard",
        )
    }
    val current = styles.find { it.name == selectedName } ?: CadTextStyle(
        name = "Standard",
        fontName = "OSIFont",
        isBold = false,
        isItalic = false,
        fixedHeight = 0.0,
        widthFactor = 1.0,
        obliqueAngleDeg = 0.0,
    )

    var fontName by remember(current) { mutableStateOf(CadFontManager.mapFontFamily(current.fontName)) }
    var isBold by remember(current) { mutableStateOf(current.isBold) }
    var isItalic by remember(current) { mutableStateOf(current.isItalic) }
    var heightText by remember(current) { mutableStateOf(current.fixedHeight.toString()) }
    var widthFactorText by remember(current) { mutableStateOf(current.widthFactor.toString()) }
    var obliqueText by remember(current) { mutableStateOf(current.obliqueAngleDeg.toString()) }

    var showFontMenu by remember { mutableStateOf(false) }
    var showNewDialog by remember { mutableStateOf(false) }
    var newStyleName by remember { mutableStateOf("") }

    val previewPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8F0F8.toInt()
            textAlign = Paint.Align.CENTER
            textSize = 40f
        }
    }

    val isStandard = current.name.equals("Standard", ignoreCase = true)

    fun buildEdited(): CadTextStyle = CadTextStyle(
        name = current.name,
        fontName = fontName,
        isBold = isBold,
        isItalic = isItalic,
        fixedHeight = (heightText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
        widthFactor = (widthFactorText.toDoubleOrNull() ?: 1.0).coerceIn(0.1, 10.0),
        obliqueAngleDeg = (obliqueText.toDoubleOrNull() ?: 0.0).coerceIn(-85.0, 85.0),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceChrome,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Text Style Manager (ST)", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "Active: $activeStyleName",
                    color = CadColors.AccentCyan,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Style selector strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    styles.forEach { st ->
                        FilterChip(
                            selected = st.name == selectedName,
                            onClick = { selectedName = st.name },
                            label = {
                                Text(
                                    if (st.name == activeStyleName) "★ ${st.name}" else st.name,
                                    fontSize = 11.sp,
                                )
                            },
                        )
                    }
                }

                // New / Set Current / Delete actions
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { newStyleName = ""; showNewDialog = true }) {
                        Text("New", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        enabled = selectedName != activeStyleName,
                        onClick = {
                            onUpsertStyle(buildEdited())
                            onSetActiveStyle(current.name)
                        },
                    ) {
                        Text("Set Current", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        enabled = !isStandard,
                        onClick = {
                            onDeleteStyle(current.name)
                            selectedName = "Standard"
                        },
                    ) {
                        Text("Delete", fontSize = 11.sp, color = if (isStandard) CadColors.TextSecondary else CadColors.Danger)
                    }
                }

                // Live Preview Box
                val wf = (widthFactorText.toDoubleOrNull() ?: 1.0).coerceIn(0.1, 10.0).toFloat()
                val oblDeg = (obliqueText.toDoubleOrNull() ?: 0.0).coerceIn(-85.0, 85.0)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(CadColors.VoidBlack)
                        .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        previewPaint.typeface = CadFontManager.getTypeface(fontName, isBold, isItalic)
                        previewPaint.textScaleX = wf
                        previewPaint.textSkewX = -tan(oblDeg * PI / 180.0).toFloat()
                        previewPaint.textSize = (size.height * 0.44f).coerceIn(20f, 38f)
                        val fm = previewPaint.fontMetrics
                        val baseY = size.height * 0.5f - (fm.ascent + fm.descent) * 0.5f
                        drawContext.canvas.nativeCanvas.drawText(
                            "AaBbCc 12345 Ø25 ±0.5 45°",
                            size.width * 0.5f,
                            baseY,
                            previewPaint,
                        )
                    }
                }

                // Font Dropdown (each item rendered in its bundled typeface!)
                Text("Font Name", color = CadColors.TextSecondary, fontSize = 11.5.sp)
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(CadColors.SurfaceElevated)
                            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                            .clickable { showFontMenu = true }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(fontName, color = CadColors.TextPrimary, fontSize = 13.sp)
                        Text("▾", color = CadColors.AccentCyan, fontSize = 12.sp)
                    }
                    DropdownMenu(
                        expanded = showFontMenu,
                        onDismissRequest = { showFontMenu = false },
                        modifier = Modifier.background(CadColors.SurfaceElevated),
                    ) {
                        CadFontManager.availableFonts.forEach { opt ->
                            val previewFamily = remember(opt.familyKey) {
                                FontFamily(CadFontManager.getTypeface(opt.familyKey))
                            }
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = opt.displayName,
                                            fontFamily = previewFamily,
                                            color = if (opt.familyKey == fontName) CadColors.AccentCyan else CadColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                        )
                                        Text(
                                            text = "${opt.description} · Aa123 Ø±",
                                            fontFamily = previewFamily,
                                            color = CadColors.TextSecondary,
                                            fontSize = 10.5.sp,
                                        )
                                    }
                                },
                                onClick = {
                                    fontName = opt.familyKey
                                    showFontMenu = false
                                },
                            )
                        }
                    }
                }

                // Bold / Italic
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isBold,
                        onClick = { isBold = !isBold },
                        label = { Text("Bold", fontWeight = FontWeight.Bold, fontSize = 11.5.sp) },
                    )
                    FilterChip(
                        selected = isItalic,
                        onClick = { isItalic = !isItalic },
                        label = { Text("Italic", fontSize = 11.5.sp) },
                    )
                }

                // Height / Width Factor / Oblique Angle
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Height", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = widthFactorText,
                        onValueChange = { widthFactorText = it },
                        label = { Text("Width F.", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = obliqueText,
                        onValueChange = { obliqueText = it },
                        label = { Text("Oblique°", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "Height = 0.0 uses placement height. Width/Oblique update live.",
                    color = CadColors.TextSecondary,
                    fontSize = 10.sp,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onUpsertStyle(buildEdited())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = CadColors.AccentCyan, contentColor = CadColors.VoidBlack),
            ) {
                Text("Apply", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CadColors.TextSecondary)
            }
        },
    )

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            containerColor = CadColors.SurfaceElevated,
            title = { Text("New Text Style", color = CadColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newStyleName,
                    onValueChange = { newStyleName = it },
                    singleLine = true,
                    label = { Text("Style Name") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newStyleName.trim().isNotEmpty(),
                    onClick = {
                        val trimmed = newStyleName.trim()
                        onUpsertStyle(buildEdited().copy(name = trimmed))
                        selectedName = trimmed
                        showNewDialog = false
                    },
                ) {
                    Text("Create", color = CadColors.AccentCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text("Cancel", color = CadColors.TextSecondary)
                }
            },
        )
    }
}
