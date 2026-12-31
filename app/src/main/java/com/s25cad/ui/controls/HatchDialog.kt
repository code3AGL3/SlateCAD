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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.core.HatchPattern
import com.s25cad.ui.theme.CadColors

private val ScalePresets = listOf(0.25, 0.5, 1.0, 2.0)
private val AnglePresets = listOf(0.0, 45.0, 90.0, 135.0)

/**
 * AutoCAD-style Hatch & Gradient modal dialog styled for SlateCAD AMOLED dark UI.
 * Supports visual pattern swatch selection, Scale/Angle inputs + presets,
 * multi-region Pick Points / Select Objects workflows, live Preview, and atomic OK commit.
 */
@Composable
fun HatchDialog(
    selectedPattern: HatchPattern,
    scale: Double,
    angleDeg: Double,
    pickedCount: Int,
    onSelectPattern: (HatchPattern) -> Unit,
    onSetScale: (Double) -> Unit,
    onSetAngle: (Double) -> Unit,
    onAddPickPoints: () -> Unit,
    onAddSelectObjects: () -> Unit,
    onClearSelection: () -> Unit,
    onPreview: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    var scaleText by remember(scale) { mutableStateOf(formatCompactDouble(scale)) }
    var angleText by remember(angleDeg) { mutableStateOf(formatCompactDouble(angleDeg)) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(10.dp)),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Hatch (H)",
                        color = CadColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "$pickedCount area${if (pickedCount == 1) "" else "s"} selected",
                        color = if (pickedCount > 0) CadColors.AccentCyan else CadColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Pattern Selector Grid (2 rows x 4 mini-swatch cards)
                Text(
                    text = "Pattern",
                    color = CadColors.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HatchPattern.entries.chunked(4).forEach { rowPatterns ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowPatterns.forEach { pat ->
                                HatchPatternSwatchCard(
                                    pattern = pat,
                                    selected = pat == selectedPattern,
                                    onClick = { onSelectPattern(pat) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Scale & Angle Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = scaleText,
                            onValueChange = { raw ->
                                scaleText = raw
                                raw.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.001 }?.let(onSetScale)
                            },
                            label = { Text("Scale", fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ScalePresets.forEach { preset ->
                                val active = kotlin.math.abs(scale - preset) < 0.001
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        scaleText = formatCompactDouble(preset)
                                        onSetScale(preset)
                                    },
                                    label = { Text(formatCompactDouble(preset), fontSize = 10.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CadColors.AccentCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = CadColors.AccentCyan,
                                    ),
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = angleText,
                            onValueChange = { raw ->
                                angleText = raw
                                raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.let(onSetAngle)
                            },
                            label = { Text("Angle (°)", fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AnglePresets.forEach { preset ->
                                val active = kotlin.math.abs(((angleDeg % 360.0) + 360.0) % 360.0 - preset) < 0.5
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        angleText = formatCompactDouble(preset)
                                        onSetAngle(preset)
                                    },
                                    label = { Text("${preset.toInt()}°", fontSize = 10.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CadColors.AccentCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = CadColors.AccentCyan,
                                    ),
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Boundaries Section
                Text(
                    text = "Boundaries",
                    color = CadColors.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onAddPickPoints,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add: Pick Points", fontSize = 11.sp, color = CadColors.AccentCyan, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onAddSelectObjects,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add: Select Objects", fontSize = 11.sp, color = CadColors.AccentCyan, maxLines = 1)
                    }
                }
                if (pickedCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Ready to hatch $pickedCount region${if (pickedCount == 1) "" else "s"}",
                            color = CadColors.TextSecondary,
                            fontSize = 11.sp,
                        )
                        TextButton(onClick = onClearSelection) {
                            Text("Clear Selection", color = CadColors.Danger, fontSize = 11.sp)
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Action Row: Preview | Cancel | OK
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onPreview,
                        enabled = pickedCount > 0,
                    ) {
                        Text("Preview", fontSize = 12.sp, color = if (pickedCount > 0) CadColors.TextPrimary else CadColors.TextSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onCancel) {
                            Text("Cancel", color = CadColors.TextSecondary, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onConfirm,
                            enabled = pickedCount > 0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CadColors.AccentCyan,
                                contentColor = CadColors.VoidBlack,
                                disabledContainerColor = CadColors.SurfaceElevated,
                                disabledContentColor = CadColors.TextSecondary,
                            ),
                        ) {
                            Text("OK", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HatchPatternSwatchCard(
    pattern: HatchPattern,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (selected) CadColors.AccentCyan else CadColors.Hairline
    val bgColor = if (selected) CadColors.AccentCyan.copy(alpha = 0.14f) else CadColors.SurfaceElevated
    val fgColor = if (selected) CadColors.AccentCyan else CadColors.TextPrimary

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CadColors.VoidBlack)
                .clipToBounds(),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawPatternSwatch(pattern, fgColor)
            }
        }
        Text(
            text = pattern.shortLabel(),
            color = fgColor,
            fontSize = 9.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

private fun DrawScope.drawPatternSwatch(pattern: HatchPattern, color: Color) {
    val w = size.width
    val h = size.height
    when (pattern) {
        HatchPattern.SOLID -> {
            drawRect(color.copy(alpha = 0.85f))
        }
        HatchPattern.ANSI31 -> {
            val step = 11f
            var x = -h
            while (x < w + h) {
                drawLine(color, Offset(x, h), Offset(x + h, 0f), strokeWidth = 1.5f)
                x += step
            }
        }
        HatchPattern.ANSI37 -> {
            val step = 12f
            var x = -h
            while (x < w + h) {
                drawLine(color, Offset(x, h), Offset(x + h, 0f), strokeWidth = 1.2f)
                drawLine(color, Offset(x, 0f), Offset(x + h, h), strokeWidth = 1.2f)
                x += step
            }
        }
        HatchPattern.CROSS -> {
            val step = 12f
            var x = 6f
            while (x < w) {
                drawLine(color, Offset(x, 0f), Offset(x, h), strokeWidth = 1.2f)
                x += step
            }
            var y = 6f
            while (y < h) {
                drawLine(color, Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
                y += step
            }
        }
        HatchPattern.DASH -> {
            val rowStep = 10f
            val dashW = 12f
            val gapW = 8f
            var r = 0
            var y = 6f
            while (y < h) {
                var x = if (r % 2 == 0) 2f else -6f
                while (x < w) {
                    drawLine(color, Offset(x, y), Offset(x + dashW, y), strokeWidth = 1.5f, cap = StrokeCap.Round)
                    x += dashW + gapW
                }
                y += rowStep
                r++
            }
        }
        HatchPattern.DOTS -> {
            val step = 10f
            var y = 6f
            var r = 0
            while (y < h) {
                var x = if (r % 2 == 0) 6f else 11f
                while (x < w) {
                    drawCircle(color, radius = 1.8f, center = Offset(x, y))
                    x += step
                }
                y += step
                r++
            }
        }
        HatchPattern.BRICK -> {
            val rowH = 11f
            val colW = 22f
            var r = 0
            var y = 0f
            while (y <= h) {
                drawLine(color, Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
                var x = if (r % 2 == 0) 0f else colW * 0.5f
                while (x <= w) {
                    drawLine(color, Offset(x, y), Offset(x, y + rowH), strokeWidth = 1.2f)
                    x += colW
                }
                y += rowH
                r++
            }
        }
        HatchPattern.CONCRETE -> {
            val tri1 = Path().apply {
                moveTo(w * 0.14f, h * 0.25f)
                lineTo(w * 0.30f, h * 0.35f)
                lineTo(w * 0.19f, h * 0.62f)
                close()
            }
            val tri2 = Path().apply {
                moveTo(w * 0.60f, h * 0.45f)
                lineTo(w * 0.80f, h * 0.30f)
                lineTo(w * 0.74f, h * 0.76f)
                close()
            }
            drawPath(tri1, color, style = Stroke(width = 1.3f))
            drawPath(tri2, color, style = Stroke(width = 1.3f))
            listOf(
                Offset(w * 0.45f, h * 0.24f),
                Offset(w * 0.40f, h * 0.75f),
                Offset(w * 0.88f, h * 0.62f),
                Offset(w * 0.12f, h * 0.82f),
                Offset(w * 0.52f, h * 0.55f),
            ).forEach { pt ->
                drawCircle(color, radius = 1.6f, center = pt)
            }
        }
    }
}

private fun formatCompactDouble(v: Double): String {
    val s = "%.3f".format(v).trimEnd('0').trimEnd('.')
    return if (s == "-0" || s.isEmpty()) "0" else s
}
