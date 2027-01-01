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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.CadDimStyle
import com.s25cad.core.CadTextStyle
import com.s25cad.core.DimArrowType
import com.s25cad.core.DimTextVertical
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.CadFontManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

private val DimStyleTabs = listOf("Lines", "Arrows", "Text", "Fit", "Units")

private fun DimArrowType.label(): String = when (this) {
    DimArrowType.CLOSED_FILLED -> "Closed"
    DimArrowType.ARCHITECTURAL_TICK -> "Tick"
    DimArrowType.OPEN30 -> "Open 30°"
    DimArrowType.DOT -> "Dot"
    DimArrowType.NONE -> "None"
}

@Composable
fun DimStyleDialog(
    dimStyles: List<CadDimStyle>,
    activeDimStyleName: String,
    textStyles: List<CadTextStyle>,
    onUpsertDimStyle: (CadDimStyle) -> Unit,
    onSetActiveDimStyle: (String) -> Unit,
    onDeleteDimStyle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedName by remember(dimStyles.map { it.name }) {
        mutableStateOf(
            if (dimStyles.any { it.name == activeDimStyleName }) activeDimStyleName
            else dimStyles.firstOrNull()?.name ?: "Standard",
        )
    }
    val current = dimStyles.find { it.name == selectedName } ?: CadDimStyle(
        name = "Standard",
        dimLineColor = null,
        extLineColor = null,
        extLineExtend = 0.625,
        extLineOffset = 0.625,
        suppressExt1 = false,
        suppressExt2 = false,
        arrowType = DimArrowType.CLOSED_FILLED,
        arrowSize = 1.25,
        textStyle = "Standard",
        textColor = null,
        textHeight = 2.5,
        textPlacementV = DimTextVertical.ABOVE,
        textAligned = true,
        textGap = 0.625,
        overallScale = 1.0,
        precision = 2u,
        prefix = "",
        suffix = "",
        scaleFactor = 1.0,
        suppressTrailingZeros = true,
        angularPrecision = 1u,
    )

    var draft by remember(current) { mutableStateOf(current) }
    var activeTab by remember { mutableStateOf(0) }
    var showStyleDropdown by remember { mutableStateOf(false) }
    var showNewDialog by remember { mutableStateOf(false) }
    var newStyleName by remember { mutableStateOf("") }

    val isStandard = draft.name.equals("Standard", ignoreCase = true)
    val linkedTextStyle = textStyles.find { it.name == draft.textStyle }
        ?: textStyles.firstOrNull()
        ?: CadTextStyle("Standard", "OSIFont", false, false, 0.0, 1.0, 0.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceChrome,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dimension Style Manager (D)", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .background(CadColors.SurfaceElevated)
                                .border(1.dp, CadColors.Hairline, RoundedCornerShape(5.dp))
                                .clickable { showStyleDropdown = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (draft.name == activeDimStyleName) "★ ${draft.name}" else draft.name,
                                color = CadColors.TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                            Text("▾", color = CadColors.AccentCyan, fontSize = 11.sp)
                        }
                        DropdownMenu(
                            expanded = showStyleDropdown,
                            onDismissRequest = { showStyleDropdown = false },
                            modifier = Modifier.background(CadColors.SurfaceElevated),
                        ) {
                            dimStyles.forEach { ds ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (ds.name == activeDimStyleName) "★ ${ds.name}" else ds.name,
                                            color = if (ds.name == draft.name) CadColors.AccentCyan else CadColors.TextPrimary,
                                            fontSize = 12.sp,
                                        )
                                    },
                                    onClick = {
                                        selectedName = ds.name
                                        showStyleDropdown = false
                                    },
                                )
                            }
                        }
                    }
                    TextButton(onClick = { newStyleName = ""; showNewDialog = true }) { Text("New", fontSize = 11.sp) }
                    TextButton(
                        enabled = draft.name != activeDimStyleName,
                        onClick = {
                            onUpsertDimStyle(draft)
                            onSetActiveDimStyle(draft.name)
                        },
                    ) { Text("Current", fontSize = 11.sp) }
                    TextButton(
                        enabled = !isStandard,
                        onClick = {
                            onDeleteDimStyle(draft.name)
                            selectedName = "Standard"
                        },
                    ) { Text("Del", fontSize = 11.sp, color = if (isStandard) CadColors.TextSecondary else CadColors.Danger) }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Live Mini Dimension Preview Canvas (Linear + Angular sample)
                DimStylePreviewCanvas(style = draft, textStyle = linkedTextStyle)

                // 5 Compact Tabs
                TabRow(
                    selectedTabIndex = activeTab,
                    containerColor = CadColors.SurfaceBar,
                    contentColor = CadColors.AccentCyan,
                ) {
                    DimStyleTabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = activeTab == idx,
                            onClick = { activeTab = idx },
                            text = { Text(title, fontSize = 10.sp, maxLines = 1) },
                        )
                    }
                }

                when (activeTab) {
                    0 -> { // LINES
                        MiniColorRow("Dim Line Color", draft.dimLineColor) { draft = draft.copy(dimLineColor = it) }
                        MiniColorRow("Ext Line Color", draft.extLineColor) { draft = draft.copy(extLineColor = it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NumEditField("Extend (exe)", draft.extLineExtend, Modifier.weight(1f)) {
                                draft = draft.copy(extLineExtend = it.coerceAtLeast(0.0))
                            }
                            NumEditField("Offset (exo)", draft.extLineOffset, Modifier.weight(1f)) {
                                draft = draft.copy(extLineOffset = it.coerceAtLeast(0.0))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = draft.suppressExt1, onCheckedChange = { draft = draft.copy(suppressExt1 = it) })
                            Text("Suppress Ext 1", color = CadColors.TextPrimary, fontSize = 11.sp)
                            Spacer(Modifier.width(8.dp))
                            Checkbox(checked = draft.suppressExt2, onCheckedChange = { draft = draft.copy(suppressExt2 = it) })
                            Text("Suppress Ext 2", color = CadColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                    1 -> { // ARROWS
                        Text("Arrowhead Type", color = CadColors.TextSecondary, fontSize = 11.sp)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DimArrowType.entries.forEach { at ->
                                FilterChip(
                                    selected = draft.arrowType == at,
                                    onClick = { draft = draft.copy(arrowType = at) },
                                    label = { Text(at.label(), fontSize = 10.5.sp) },
                                )
                            }
                        }
                        NumEditField("Arrow Size (DIMASZ)", draft.arrowSize, Modifier.fillMaxWidth()) {
                            draft = draft.copy(arrowSize = it.coerceAtLeast(0.0))
                        }
                    }
                    2 -> { // TEXT
                        Text("Text Style", color = CadColors.TextSecondary, fontSize = 11.sp)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            textStyles.forEach { ts ->
                                FilterChip(
                                    selected = draft.textStyle == ts.name,
                                    onClick = { draft = draft.copy(textStyle = ts.name) },
                                    label = { Text(ts.name, fontSize = 10.5.sp) },
                                )
                            }
                        }
                        MiniColorRow("Text Color", draft.textColor) { draft = draft.copy(textColor = it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NumEditField("Height (txt)", draft.textHeight, Modifier.weight(1f)) {
                                draft = draft.copy(textHeight = it.coerceAtLeast(0.001))
                            }
                            NumEditField("Gap (dimgap)", draft.textGap, Modifier.weight(1f)) {
                                draft = draft.copy(textGap = it.coerceAtLeast(0.0))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = draft.textPlacementV == DimTextVertical.ABOVE,
                                onClick = { draft = draft.copy(textPlacementV = DimTextVertical.ABOVE) },
                                label = { Text("Above", fontSize = 10.5.sp) },
                            )
                            FilterChip(
                                selected = draft.textPlacementV == DimTextVertical.CENTERED,
                                onClick = { draft = draft.copy(textPlacementV = DimTextVertical.CENTERED) },
                                label = { Text("Centered", fontSize = 10.5.sp) },
                            )
                            FilterChip(
                                selected = draft.textAligned,
                                onClick = { draft = draft.copy(textAligned = !draft.textAligned) },
                                label = { Text(if (draft.textAligned) "Aligned" else "Horiz", fontSize = 10.5.sp) },
                            )
                        }
                    }
                    3 -> { // FIT / SCALE
                        Text(
                            "Overall Scale (DIMSCALE) multiplies Text Height, Arrow Size, Ext Offset/Extend, and Gap together.",
                            color = CadColors.TextSecondary,
                            fontSize = 10.5.sp,
                        )
                        NumEditField("Overall Scale (DIMSCALE)", draft.overallScale, Modifier.fillMaxWidth()) {
                            draft = draft.copy(overallScale = it.coerceAtLeast(0.001))
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0.1, 0.25, 0.5, 1.0, 2.0, 5.0, 10.0, 25.0).forEach { s ->
                                FilterChip(
                                    selected = kotlin.math.abs(draft.overallScale - s) < 1e-4,
                                    onClick = { draft = draft.copy(overallScale = s) },
                                    label = { Text("${s}×", fontSize = 10.sp) },
                                )
                            }
                        }
                    }
                    4 -> { // PRIMARY UNITS
                        Text("Linear Precision", color = CadColors.TextSecondary, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 1, 2, 3, 4).forEach { p ->
                                FilterChip(
                                    selected = draft.precision.toInt() == p,
                                    onClick = { draft = draft.copy(precision = p.toUByte()) },
                                    label = { Text("0" + if (p > 0) "." + "0".repeat(p) else "", fontSize = 10.sp) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = draft.prefix,
                                onValueChange = { draft = draft.copy(prefix = it) },
                                label = { Text("Prefix", fontSize = 10.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = draft.suffix,
                                onValueChange = { draft = draft.copy(suffix = it) },
                                label = { Text("Suffix", fontSize = 10.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NumEditField("Scale F. (lfac)", draft.scaleFactor, Modifier.weight(1f)) {
                                if (kotlin.math.abs(it) > 1e-5) draft = draft.copy(scaleFactor = it)
                            }
                            NumEditField("Ang Dec", draft.angularPrecision.toDouble(), Modifier.weight(1f)) {
                                draft = draft.copy(angularPrecision = it.toInt().coerceIn(0, 4).toUByte())
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = draft.suppressTrailingZeros,
                                onCheckedChange = { draft = draft.copy(suppressTrailingZeros = it) },
                            )
                            Text("Suppress trailing zeros", color = CadColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onUpsertDimStyle(draft)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = CadColors.AccentCyan, contentColor = CadColors.VoidBlack),
            ) {
                Text("Save", fontWeight = FontWeight.SemiBold)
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
            title = { Text("New Dimension Style", color = CadColors.TextPrimary) },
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
                        onUpsertDimStyle(draft.copy(name = trimmed))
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

@Composable
private fun MiniColorRow(label: String, current: UInt?, onPick: (UInt?) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = CadColors.TextSecondary, fontSize = 10.5.sp)
        FilterChip(
            selected = current == null,
            onClick = { onPick(null) },
            label = { Text("ByBlk", fontSize = 9.5.sp) },
        )
        AcadLayerSwatches.take(7).forEach { (_, argb) ->
            val sel = current == argb
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(argb.toInt()))
                    .border(if (sel) 2.dp else 1.dp, if (sel) CadColors.AccentCyan else CadColors.Hairline, CircleShape)
                    .clickable { onPick(argb) },
            )
        }
    }
}

@Composable
private fun NumEditField(label: String, value: Double, modifier: Modifier = Modifier, onChange: (Double) -> Unit) {
    var txt by remember(value) { mutableStateOf("%.3f".format(value).trimEnd('0').trimEnd('.')) }
    OutlinedTextField(
        value = txt,
        onValueChange = {
            txt = it
            it.toDoubleOrNull()?.let { d -> if (d.isFinite()) onChange(d) }
        },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
private fun DimStylePreviewCanvas(style: CadDimStyle, textStyle: CadTextStyle) {
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 24f
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(CadColors.VoidBlack)
            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp)),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(82.dp)) {
            val dimCol = style.dimLineColor?.let { Color(it.toInt()) } ?: Color(0xFFE8F0F8)
            val extCol = style.extLineColor?.let { Color(it.toInt()) } ?: Color(0xFF9FB2C8)
            val txtArgb = style.textColor?.toInt() ?: 0xFF00D4FF.toInt()

            val x1 = size.width * 0.10f
            val x2 = size.width * 0.54f
            val baseY = size.height * 0.78f
            val dimY = size.height * 0.36f
            val exo = (style.extLineOffset * style.overallScale * 4.0).toFloat().coerceIn(0f, 14f)
            val exe = (style.extLineExtend * style.overallScale * 4.0).toFloat().coerceIn(2f, 14f)
            val asz = (style.arrowSize * style.overallScale * 4.5).toFloat().coerceIn(4f, 16f)

            // Sample linear dimension
            if (!style.suppressExt1) {
                drawLine(extCol, Offset(x1, baseY - exo), Offset(x1, dimY - exe), strokeWidth = 1.6f)
            }
            if (!style.suppressExt2) {
                drawLine(extCol, Offset(x2, baseY - exo), Offset(x2, dimY - exe), strokeWidth = 1.6f)
            }
            drawLine(dimCol, Offset(x1, dimY), Offset(x2, dimY), strokeWidth = 1.8f)

            fun drawPreviewArrow(tip: Offset, dirX: Float) {
                when (style.arrowType) {
                    DimArrowType.CLOSED_FILLED -> {
                        val p = Path().apply {
                            moveTo(tip.x, tip.y)
                            lineTo(tip.x + dirX * asz, tip.y - asz * 0.25f)
                            lineTo(tip.x + dirX * asz, tip.y + asz * 0.25f)
                            close()
                        }
                        drawPath(p, color = dimCol)
                    }
                    DimArrowType.ARCHITECTURAL_TICK -> {
                        val h = asz * 0.5f
                        drawLine(dimCol, Offset(tip.x - h, tip.y + h), Offset(tip.x + h, tip.y - h), strokeWidth = 2.2f)
                    }
                    DimArrowType.OPEN30 -> {
                        drawLine(dimCol, tip, Offset(tip.x + dirX * asz, tip.y - asz * 0.28f), strokeWidth = 1.6f)
                        drawLine(dimCol, tip, Offset(tip.x + dirX * asz, tip.y + asz * 0.28f), strokeWidth = 1.6f)
                    }
                    DimArrowType.DOT -> drawCircle(dimCol, radius = (asz * 0.28f).coerceAtLeast(3f), center = tip)
                    DimArrowType.NONE -> Unit
                }
            }
            drawPreviewArrow(Offset(x1, dimY), 1f)
            drawPreviewArrow(Offset(x2, dimY), -1f)

            val raw = 25.5 * style.scaleFactor
            val prec = style.precision.toInt().coerceIn(0, 4)
            var num = "%.${prec}f".format(raw)
            if (style.suppressTrailingZeros && prec > 0 && num.contains('.')) {
                num = num.trimEnd('0').trimEnd('.')
            }
            val label = "${style.prefix}$num${style.suffix}"

            textPaint.typeface = CadFontManager.getTypeface(textStyle.fontName, textStyle.isBold, textStyle.isItalic)
            textPaint.color = txtArgb
            textPaint.textScaleX = textStyle.widthFactor.toFloat().coerceIn(0.4f, 2.5f)
            textPaint.textSkewX = -tan(textStyle.obliqueAngleDeg * PI / 180.0).toFloat()
            textPaint.textSize = (style.textHeight * style.overallScale * 5.0).toFloat().coerceIn(16f, 30f)
            val txtY = if (style.textPlacementV == DimTextVertical.CENTERED) dimY + 8f else dimY - (style.textGap * 4.0).toFloat().coerceIn(3f, 12f) - 4f
            drawContext.canvas.nativeCanvas.drawText(label, (x1 + x2) * 0.5f, txtY, textPaint)

            // Sample angular arc preview on right side
            val vx = size.width * 0.68f
            val vy = size.height * 0.78f
            val ar = size.height * 0.50f
            drawLine(extCol, Offset(vx, vy), Offset(vx + ar * 1.15f, vy), strokeWidth = 1.4f)
            drawLine(extCol, Offset(vx, vy), Offset(vx + ar * 0.85f, vy - ar * 0.85f), strokeWidth = 1.4f)
            drawArc(
                color = dimCol,
                startAngle = -45f,
                sweepAngle = 45f,
                useCenter = false,
                topLeft = Offset(vx - ar, vy - ar),
                size = Size(ar * 2f, ar * 2f),
                style = Stroke(width = 1.6f),
            )
            val ap = style.angularPrecision.toInt().coerceIn(0, 4)
            var aStr = "%.${ap}f".format(45.0)
            if (style.suppressTrailingZeros && ap > 0 && aStr.contains('.')) {
                aStr = aStr.trimEnd('0').trimEnd('.')
            }
            val midA = -22.5 * PI / 180.0
            val lx = vx + (ar + 24f) * cos(midA).toFloat()
            val ly = vy + (ar + 24f) * sin(midA).toFloat()
            drawContext.canvas.nativeCanvas.drawText("$aStr°", lx, ly, textPaint)
        }
    }
}
