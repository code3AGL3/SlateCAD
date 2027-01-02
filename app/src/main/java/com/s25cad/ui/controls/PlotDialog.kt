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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.core.Bounds2D
import com.s25cad.core.DrawingUnit
import com.s25cad.core.PageSetup
import com.s25cad.core.PaperSize
import com.s25cad.core.PlotArea
import com.s25cad.core.PlotOrientation
import com.s25cad.core.PlotStyle
import com.s25cad.core.RenderBuffer
import com.s25cad.plot.CadPlotMath
import com.s25cad.plot.CadPlotRenderer
import com.s25cad.ui.theme.CadColors

private val QuickScaleDenominators = listOf(1.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)

/**
 * AutoCAD-style Page Setup & Plot dialog with a live vector white-sheet preview,
 * physical ISO/Letter paper sizing, exact engineering scales, plot styles,
 * PDF export, and Android system printing.
 */
@Composable
fun PlotDialog(
    initialSetup: PageSetup,
    extentsBounds: Bounds2D?,
    displayBounds: Bounds2D?,
    previewBufferProvider: (PageSetup) -> RenderBuffer?,
    onSetupChanged: (PageSetup) -> Unit,
    onPickWindow: (PageSetup) -> Unit,
    onSaveSetup: (PageSetup) -> Unit,
    onExportPdf: (PageSetup) -> Unit,
    onPrint: (PageSetup) -> Unit,
    onDismiss: () -> Unit,
) {
    val plotContext = androidx.compose.ui.platform.LocalContext.current
    var setup by remember(initialSetup) { mutableStateOf(initialSetup) }
    var marginText by remember(initialSetup.marginMm) {
        mutableStateOf(formatCleanNumber(initialSetup.marginMm))
    }
    var scaleNumText by remember(initialSetup.scaleNumeratorMm) {
        mutableStateOf(formatCleanNumber(initialSetup.scaleNumeratorMm))
    }
    var scaleDenText by remember(initialSetup.scaleDenominatorUnits) {
        mutableStateOf(formatCleanNumber(initialSetup.scaleDenominatorUnits))
    }

    val previewBuffer = remember(
        setup.paperSize,
        setup.orientation,
        setup.plotArea,
        setup.windowMin,
        setup.windowMax,
        setup.fitToPaper,
        setup.drawingUnit,
        setup.scaleNumeratorMm,
        setup.scaleDenominatorUnits,
        setup.marginMm,
        extentsBounds,
        displayBounds,
    ) {
        previewBufferProvider(setup)
    }

    val transform = remember(setup, extentsBounds, displayBounds) {
        CadPlotMath.computePlotTransform(setup, extentsBounds, displayBounds)
    }
    val summaryChip = remember(setup, transform) {
        CadPlotMath.formatScaleSummary(setup, transform)
    }

    fun applyUpdate(updated: PageSetup) {
        setup = updated
        onSetupChanged(updated)
    }

    LaunchedEffect(setup.marginMm) {
        val parsed = marginText.toDoubleOrNull()
        if (parsed == null || kotlin.math.abs(parsed - setup.marginMm) > 1e-4) {
            marginText = formatCleanNumber(setup.marginMm)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 560.dp)
                .heightIn(max = 760.dp)
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(10.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Print,
                            contentDescription = null,
                            tint = CadColors.AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Page Setup / Plot",
                            color = CadColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = CadColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Live White-Sheet Preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0A0F14))
                            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            CadPlotRenderer.renderSheet(
                                canvas = drawContext.canvas.nativeCanvas,
                                buffer = previewBuffer,
                                setup = setup,
                                extentsBounds = extentsBounds,
                                displayBounds = displayBounds,
                                targetWidthPx = size.width,
                                targetHeightPx = size.height,
                                drawPreviewMarginGuides = true,
                                context = plotContext,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xDD11161D))
                                .border(1.dp, CadColors.AccentCyan.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = summaryChip,
                                color = CadColors.AccentCyan,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Paper Size & Orientation
                    PlotSection("Paper Size & Orientation") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            PaperSize.entries.forEach { ps ->
                                PlotChoiceChip(
                                    label = CadPlotMath.paperShortLabel(ps),
                                    selected = setup.paperSize == ps,
                                ) {
                                    applyUpdate(setup.copy(paperSize = ps))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlotOrientation.entries.forEach { ori ->
                                PlotChoiceChip(
                                    label = CadPlotMath.orientationLabel(ori),
                                    selected = setup.orientation == ori,
                                ) {
                                    applyUpdate(setup.copy(orientation = ori))
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text("Margin (mm)", color = CadColors.TextSecondary, fontSize = 11.sp)
                            OutlinedTextField(
                                value = marginText,
                                onValueChange = { raw ->
                                    marginText = raw
                                    val v = raw.toDoubleOrNull()
                                    if (v != null && v.isFinite() && v >= 0.0 && v <= 100.0) {
                                        applyUpdate(setup.copy(marginMm = v))
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(74.dp),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = CadColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                            )
                        }
                    }

                    // Plot Area
                    PlotSection("Plot Area") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlotArea.entries.forEach { area ->
                                val label = when (area) {
                                    PlotArea.EXTENTS -> "Extents"
                                    PlotArea.DISPLAY -> "Display"
                                    PlotArea.WINDOW -> "Window"
                                }
                                PlotChoiceChip(
                                    label = label,
                                    selected = setup.plotArea == area,
                                ) {
                                    applyUpdate(setup.copy(plotArea = area))
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(
                                onClick = { onPickWindow(setup) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 4.dp,
                                ),
                                modifier = Modifier.height(30.dp),
                            ) {
                                Icon(Icons.Default.CropFree, null, modifier = Modifier.size(14.dp), tint = CadColors.AccentCyan)
                                Spacer(Modifier.width(4.dp))
                                Text("Pick Window", fontSize = 11.sp, color = CadColors.AccentCyan)
                            }
                        }
                        if (setup.plotArea == PlotArea.WINDOW) {
                            val w = kotlin.math.abs(setup.windowMax.x - setup.windowMin.x)
                            val h = kotlin.math.abs(setup.windowMax.y - setup.windowMin.y)
                            Text(
                                text = if (w > 1e-6 && h > 1e-6) {
                                    "Window: (${formatCleanNumber(setup.windowMin.x)}, ${formatCleanNumber(setup.windowMin.y)}) → " +
                                        "(${formatCleanNumber(setup.windowMax.x)}, ${formatCleanNumber(setup.windowMax.y)})"
                                } else {
                                    "No window picked yet — tap Pick Window to select two corners on canvas."
                                },
                                color = CadColors.TextSecondary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    // Plot Scale
                    PlotSection("Plot Scale & Units") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Fit to Paper", color = CadColors.TextPrimary, fontSize = 12.sp)
                            Switch(
                                checked = setup.fitToPaper,
                                onCheckedChange = { applyUpdate(setup.copy(fitToPaper = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = CadColors.VoidBlack,
                                    checkedTrackColor = CadColors.AccentCyan,
                                ),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Units:", color = CadColors.TextSecondary, fontSize = 11.sp)
                            DrawingUnit.entries.forEach { u ->
                                PlotChoiceChip(
                                    label = CadPlotMath.unitShortSuffix(u),
                                    selected = setup.drawingUnit == u,
                                ) {
                                    applyUpdate(setup.copy(drawingUnit = u))
                                }
                            }
                        }
                        if (!setup.fitToPaper) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                QuickScaleDenominators.forEach { den ->
                                    val selected = kotlin.math.abs(setup.scaleNumeratorMm - 1.0) < 1e-4 &&
                                        kotlin.math.abs(setup.scaleDenominatorUnits - den) < 1e-4
                                    PlotChoiceChip(
                                        label = "1:${den.toInt()}",
                                        selected = selected,
                                    ) {
                                        scaleNumText = "1"
                                        scaleDenText = den.toInt().toString()
                                        applyUpdate(
                                            setup.copy(
                                                scaleNumeratorMm = 1.0,
                                                scaleDenominatorUnits = den,
                                            ),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("Scale:", color = CadColors.TextSecondary, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = scaleNumText,
                                    onValueChange = { raw ->
                                        scaleNumText = raw
                                        val v = raw.toDoubleOrNull()
                                        if (v != null && v.isFinite() && v > 0.0) {
                                            applyUpdate(setup.copy(scaleNumeratorMm = v))
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(68.dp),
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        color = CadColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                )
                                Text(":", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = scaleDenText,
                                    onValueChange = { raw ->
                                        scaleDenText = raw
                                        val v = raw.toDoubleOrNull()
                                        if (v != null && v.isFinite() && v > 0.0) {
                                            applyUpdate(setup.copy(scaleDenominatorUnits = v))
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(84.dp),
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        color = CadColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                )
                                Text(
                                    text = CadPlotMath.unitShortSuffix(setup.drawingUnit),
                                    color = CadColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    // Plot Style & Output Options
                    PlotSection("Plot Style & Options") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PlotStyle.entries.forEach { st ->
                                val label = when (st) {
                                    PlotStyle.MONOCHROME -> "Monochrome"
                                    PlotStyle.GRAYSCALE -> "Grayscale"
                                    PlotStyle.COLOR -> "Color"
                                }
                                PlotChoiceChip(
                                    label = label,
                                    selected = setup.plotStyle == st,
                                ) {
                                    applyUpdate(setup.copy(plotStyle = st))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PlotChoiceChip(
                                label = "Center Plot",
                                selected = setup.centerPlot,
                            ) {
                                applyUpdate(setup.copy(centerPlot = !setup.centerPlot))
                            }
                            PlotChoiceChip(
                                label = "Lineweights",
                                selected = setup.plotLineweights,
                            ) {
                                applyUpdate(setup.copy(plotLineweights = !setup.plotLineweights))
                            }
                            PlotChoiceChip(
                                label = "Sheet Border",
                                selected = setup.plotSheetBorder,
                            ) {
                                applyUpdate(setup.copy(plotSheetBorder = !setup.plotSheetBorder))
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Footer action buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { onExportPdf(setup) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentCyan,
                            contentColor = CadColors.VoidBlack,
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Default.PictureAsPdf, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { onPrint(setup) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Default.Print, null, modifier = Modifier.size(15.dp), tint = CadColors.TextPrimary)
                        Spacer(Modifier.width(5.dp))
                        Text("Print", fontSize = 12.sp, color = CadColors.TextPrimary, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { onSaveSetup(setup) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Default.Save, null, modifier = Modifier.size(14.dp), tint = CadColors.TextSecondary)
                        Spacer(Modifier.width(4.dp))
                        Text("Save Setup", fontSize = 11.5.sp, color = CadColors.TextPrimary, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlotSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(CadColors.SurfaceBar.copy(alpha = 0.6f))
            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            color = CadColors.TextSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        content()
    }
}

@Composable
private fun PlotChoiceChip(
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
        contentAlignment = Alignment.Center,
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

private fun formatCleanNumber(v: Double): String {
    if (!v.isFinite()) return "0"
    val r = kotlin.math.round(v)
    return if (kotlin.math.abs(v - r) < 1e-4) r.toInt().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')
}
