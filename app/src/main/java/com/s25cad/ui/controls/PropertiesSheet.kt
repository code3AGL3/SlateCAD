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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.CadDimStyle
import com.s25cad.core.CadTextStyle
import com.s25cad.core.EntityProperties
import com.s25cad.core.HatchPattern
import com.s25cad.core.Layer
import com.s25cad.core.LineTypeKind
import com.s25cad.core.Point2D
import com.s25cad.ui.theme.CadColors

private val OverrideColors = AcadLayerSwatches.map { it.second }
private val LineWeights = StandardLineweightsMm

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesSheet(
    props: EntityProperties,
    layers: List<Layer>,
    textStyles: List<CadTextStyle> = emptyList(),
    dimStyles: List<CadDimStyle> = emptyList(),
    onUpdateStyle: (ULong, UInt, UInt?, Float?, LineTypeKind?) -> Unit,
    onUpdateGeometry: (ULong, Point2D, Point2D?, Double?, String?, Double?) -> Unit,
    onSetTextStyle: (ULong, String) -> Unit = { _, _ -> },
    onSetTextProps: (ULong, String?, Boolean?, Boolean?, Double, Double) -> Unit = { _, _, _, _, _, _ -> },
    onSetDimStyle: (ULong, String) -> Unit = { _, _ -> },
    onUpdateDimTextLayout: (ULong, com.s25cad.core.DimTextVertical?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateHatch: (ULong, HatchPattern, Double, Double) -> Unit = { _, _, _, _ -> },
    onUpdateBlock: (ULong, Point2D, Double, Double, Double) -> Unit = { _, _, _, _, _ -> },
    onUpdateLeader: (ULong, String, Double, com.s25cad.core.DimArrowType, Double, Double, String?, Boolean?, Boolean?, com.s25cad.core.LeaderTextPlacement) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateRasterImage: (ULong, Point2D, Double, Double, Double, Float, Boolean, Boolean, Int, String) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onRelinkImage: (ULong) -> Unit = {},
    onImportFont: () -> Unit = {},
    onExplode: (ULong) -> Unit = {},
    onErase: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDimension = props.kindName.contains("Dimension", ignoreCase = true)
    val isText = props.kindName.equals("Text", ignoreCase = true)
    val isHatch = props.hatchPattern != null
    val isBlock = props.blockName != null
    val showsTextField = isDimension || props.textContent != null
    val showsHeightField = isDimension || isText

    var x1 by remember(props.id) { mutableStateOf("%.2f".format(props.p1.x)) }
    var y1 by remember(props.id) { mutableStateOf("%.2f".format(props.p1.y)) }
    var x2 by remember(props.id) { mutableStateOf(props.p2?.let { "%.2f".format(it.x) } ?: "") }
    var y2 by remember(props.id) { mutableStateOf(props.p2?.let { "%.2f".format(it.y) } ?: "") }
    var radius by remember(props.id) { mutableStateOf(props.radius?.let { "%.2f".format(it) } ?: "") }
    var textVal by remember(props.id) { mutableStateOf(props.textContent ?: "") }
    var heightVal by remember(props.id) {
        mutableStateOf(
            props.textHeight?.takeIf { it > 0.0 }?.let { "%.3f".format(it).trimEnd('0').trimEnd('.') } ?: "",
        )
    }
    var hatchPat by remember(props.id) { mutableStateOf(props.hatchPattern ?: HatchPattern.ANSI31) }
    var hatchScaleVal by remember(props.id) { mutableStateOf("%.2f".format(props.hatchScale ?: 1.0)) }
    var hatchAngleVal by remember(props.id) { mutableStateOf("%.1f".format(props.hatchAngleDeg ?: 0.0)) }
    var blockScaleXVal by remember(props.id) { mutableStateOf("%.3f".format(props.scaleX ?: 1.0).trimEnd('0').trimEnd('.')) }
    var blockScaleYVal by remember(props.id) { mutableStateOf("%.3f".format(props.scaleY ?: 1.0).trimEnd('0').trimEnd('.')) }
    var blockRotVal by remember(props.id) { mutableStateOf("%.1f".format(props.startAngleDeg ?: 0.0)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceDark,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isAngularDim = props.kindName.contains("Angular", ignoreCase = true)
                Column {
                    Text(props.kindName, color = CadColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (isAngularDim) {
                            "ID #${props.id} · Angle: ${"%.1f".format(props.lengthOrArea).removeSuffix(".0")}°"
                        } else {
                            "ID #${props.id} · Measure: ${"%.2f".format(props.lengthOrArea)}"
                        },
                        color = CadColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Button(
                    onClick = onErase,
                    colors = ButtonDefaults.buttonColors(containerColor = CadColors.Danger.copy(alpha = 0.2f), contentColor = CadColors.Danger),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Erase", modifier = Modifier.size(16.dp))
                    Text(" Erase", fontSize = 12.sp)
                }
            }

            // Layer assignment
            Text("Layer", color = CadColors.TextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                layers.forEach { layer ->
                    FilterChip(
                        selected = layer.id == props.layerId,
                        onClick = { onUpdateStyle(props.id, layer.id, props.colorOverride, props.lineweightOverride, props.linetypeOverride) },
                        label = { Text(layer.name, fontSize = 12.sp) },
                    )
                }
            }

            // Color override
            Text("Color Override", color = CadColors.TextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = props.colorOverride == null,
                    onClick = { onUpdateStyle(props.id, props.layerId, null, props.lineweightOverride, props.linetypeOverride) },
                    label = { Text("ByLayer", fontSize = 11.sp) },
                )
                OverrideColors.forEach { argb ->
                    val sel = props.colorOverride == argb
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (sel) 2.5.dp else 1.dp, if (sel) CadColors.AccentCyan else CadColors.Hairline, CircleShape)
                            .clickable { onUpdateStyle(props.id, props.layerId, argb, props.lineweightOverride, props.linetypeOverride) },
                    )
                }
            }

            // Lineweight override
            Text("Lineweight (mm)", color = CadColors.TextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = props.lineweightOverride == null,
                    onClick = { onUpdateStyle(props.id, props.layerId, props.colorOverride, null, props.linetypeOverride) },
                    label = { Text("ByLayer", fontSize = 11.sp) },
                )
                LineWeights.forEach { w ->
                    FilterChip(
                        selected = props.lineweightOverride != null && kotlin.math.abs(props.lineweightOverride!! - w) < 0.005f,
                        onClick = { onUpdateStyle(props.id, props.layerId, props.colorOverride, w, props.linetypeOverride) },
                        label = { Text("%.2f".format(w), fontSize = 11.sp) },
                    )
                }
            }

            // Linetype override
            Text("Linetype Override", color = CadColors.TextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = props.linetypeOverride == null,
                    onClick = { onUpdateStyle(props.id, props.layerId, props.colorOverride, props.lineweightOverride, null) },
                    label = { Text("ByLayer", fontSize = 11.sp) },
                )
                LineTypeKind.entries.forEach { lt ->
                    FilterChip(
                        selected = props.linetypeOverride == lt,
                        onClick = { onUpdateStyle(props.id, props.layerId, props.colorOverride, props.lineweightOverride, lt) },
                        label = { Text(lt.displayName(), fontSize = 11.sp) },
                    )
                }
            }

            // Exact 2D coordinates
            Text("Coordinates (2D)", color = CadColors.TextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = x1,
                    onValueChange = { x1 = it },
                    label = { Text("X1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = y1,
                    onValueChange = { y1 = it },
                    label = { Text("Y1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            if (props.p2 != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = x2,
                        onValueChange = { x2 = it },
                        label = { Text("X2") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = y2,
                        onValueChange = { y2 = it },
                        label = { Text("Y2") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (props.radius != null && !showsHeightField) {
                OutlinedTextField(
                    value = radius,
                    onValueChange = { radius = it },
                    label = { Text("Radius") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (showsTextField || showsHeightField) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showsTextField) {
                        OutlinedTextField(
                            value = textVal,
                            onValueChange = { textVal = it },
                            label = { Text(if (isDimension) "Text Override" else "Text") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f),
                        )
                    }
                    if (showsHeightField) {
                        OutlinedTextField(
                            value = heightVal,
                            onValueChange = { heightVal = it },
                            label = { Text("Text Height") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (isText) {
                val activeLayer = layers.firstOrNull { it.id == props.layerId }
                val layerFont = activeLayer?.textFont?.ifBlank { "OSIFont" } ?: "OSIFont"
                var selFont by remember(props.id, props.textFontName) { mutableStateOf(props.textFontName) }
                var selBold by remember(props.id, props.textIsBold) { mutableStateOf(props.textIsBold) }
                var selItalic by remember(props.id, props.textIsItalic) { mutableStateOf(props.textIsItalic) }
                var wfVal by remember(props.id, props.textWidthFactor) {
                    mutableStateOf("%.2f".format(props.textWidthFactor ?: 1.0).trimEnd('0').trimEnd('.'))
                }
                var oblVal by remember(props.id, props.textObliqueAngleDeg) {
                    mutableStateOf("%.1f".format(props.textObliqueAngleDeg ?: 0.0).trimEnd('0').trimEnd('.'))
                }
                var showFontDrop by remember { mutableStateOf(false) }

                fun pushTextProps(
                    f: String? = selFont,
                    b: Boolean? = selBold,
                    i: Boolean? = selItalic,
                    wf: Double = wfVal.toDoubleOrNull() ?: (props.textWidthFactor ?: 1.0),
                    ob: Double = oblVal.toDoubleOrNull() ?: (props.textObliqueAngleDeg ?: 0.0),
                ) {
                    onSetTextProps(props.id, f, b, i, wf, ob)
                }

                Text("Font & Text Style", color = CadColors.TextSecondary, fontSize = 12.sp)
                Box {
                    val dispFont = selFont ?: "ByLayer ($layerFont)"
                    val dispFamily = remember(selFont, layerFont, selBold, selItalic) {
                        androidx.compose.ui.text.font.FontFamily(
                            com.s25cad.ui.viewport.CadFontManager.getTypeface(
                                selFont ?: layerFont,
                                selBold ?: (activeLayer?.textBold ?: false),
                                selItalic ?: (activeLayer?.textItalic ?: false),
                            ),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                            .background(CadColors.SurfaceElevated)
                            .border(1.dp, CadColors.Hairline, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                            .clickable { showFontDrop = true }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(dispFont, fontFamily = dispFamily, color = CadColors.TextPrimary, fontSize = 13.sp)
                        Text("▾", color = CadColors.AccentCyan, fontSize = 11.sp)
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = showFontDrop,
                        onDismissRequest = { showFontDrop = false },
                        modifier = Modifier.background(CadColors.SurfaceElevated),
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    "ByLayer ($layerFont)",
                                    color = if (selFont == null) CadColors.AccentCyan else CadColors.TextPrimary,
                                    fontSize = 13.sp,
                                )
                            },
                            onClick = {
                                selFont = null
                                selBold = null
                                selItalic = null
                                showFontDrop = false
                                pushTextProps(f = null, b = null, i = null)
                            },
                        )
                        com.s25cad.ui.viewport.CadFontManager.availableFonts.forEach { opt ->
                            val fam = remember(opt.familyKey) {
                                androidx.compose.ui.text.font.FontFamily(
                                    com.s25cad.ui.viewport.CadFontManager.getTypeface(opt.familyKey),
                                )
                            }
                            androidx.compose.material3.DropdownMenuItem(
                                text = {
                                    Text(
                                        opt.displayName,
                                        fontFamily = fam,
                                        color = if (selFont == opt.familyKey) CadColors.AccentCyan else CadColors.TextPrimary,
                                        fontSize = 13.sp,
                                    )
                                },
                                onClick = {
                                    selFont = opt.familyKey
                                    showFontDrop = false
                                    pushTextProps(f = opt.familyKey)
                                },
                            )
                        }
                        androidx.compose.material3.HorizontalDivider(color = CadColors.Hairline)
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    "Import Font (.ttf/.otf)...",
                                    color = CadColors.AccentCyan,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            onClick = {
                                showFontDrop = false
                                onImportFont()
                            },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = selBold == true,
                        onClick = {
                            val next = !(selBold ?: (activeLayer?.textBold ?: false))
                            selBold = next
                            pushTextProps(b = next)
                        },
                        label = { Text("Bold", fontWeight = FontWeight.Bold, fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = selItalic == true,
                        onClick = {
                            val next = !(selItalic ?: (activeLayer?.textItalic ?: false))
                            selItalic = next
                            pushTextProps(i = next)
                        },
                        label = { Text("Italic", fontSize = 11.sp) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = wfVal,
                        onValueChange = {
                            wfVal = it
                            it.toDoubleOrNull()?.takeIf { v -> v > 0.05 }?.let { v -> pushTextProps(wf = v) }
                        },
                        label = { Text("Width F.", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = oblVal,
                        onValueChange = {
                            oblVal = it
                            it.toDoubleOrNull()?.let { v -> pushTextProps(ob = v) }
                        },
                        label = { Text("Oblique°", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (isDimension) {
                if (dimStyles.isNotEmpty()) {
                    val curDimStyle = props.dimStyleName ?: "Standard"
                    Text("Dimension Style", color = CadColors.TextSecondary, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        dimStyles.forEach { ds ->
                            FilterChip(
                                selected = ds.name == curDimStyle,
                                onClick = { onSetDimStyle(props.id, ds.name) },
                                label = { Text(ds.name, fontSize = 11.sp) },
                            )
                        }
                    }
                }
                val curPosV = props.dimTextPlacementVOverride
                val curAligned = props.dimTextAlignedOverride
                Text("Text Position", color = CadColors.TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf<Pair<com.s25cad.core.DimTextVertical?, String>>(
                        null to "ByStyle",
                        com.s25cad.core.DimTextVertical.ABOVE to "Above",
                        com.s25cad.core.DimTextVertical.CENTERED to "Centered",
                        com.s25cad.core.DimTextVertical.BELOW to "Below",
                        com.s25cad.core.DimTextVertical.OUTSIDE to "Outside",
                    ).forEach { (mode, lbl) ->
                        FilterChip(
                            selected = curPosV == mode,
                            onClick = { onUpdateDimTextLayout(props.id, mode, curAligned) },
                            label = { Text(lbl, fontSize = 10.5.sp, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Text("Text Orientation", color = CadColors.TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf<Pair<Boolean?, String>>(
                        null to "ByStyle",
                        true to "Aligned",
                        false to "Horizontal",
                    ).forEach { (flag, lbl) ->
                        FilterChip(
                            selected = curAligned == flag,
                            onClick = { onUpdateDimTextLayout(props.id, curPosV, flag) },
                            label = { Text(lbl, fontSize = 10.5.sp, maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }

            if (isHatch) {
                Text("Hatch Pattern", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HatchPattern.entries.forEach { p ->
                        FilterChip(
                            selected = hatchPat == p,
                            onClick = {
                                hatchPat = p
                                onUpdateHatch(
                                    props.id,
                                    p,
                                    hatchScaleVal.toDoubleOrNull() ?: props.hatchScale ?: 1.0,
                                    hatchAngleVal.toDoubleOrNull() ?: props.hatchAngleDeg ?: 0.0,
                                )
                            },
                            label = { Text(p.shortLabel(), fontSize = 11.sp) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hatchScaleVal,
                        onValueChange = { hatchScaleVal = it },
                        label = { Text("Scale") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = hatchAngleVal,
                        onValueChange = { hatchAngleVal = it },
                        label = { Text("Angle (°)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (isBlock) {
                Text(
                    "Block: ${props.blockName}",
                    color = CadColors.AccentCyan,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = blockScaleXVal,
                        onValueChange = { blockScaleXVal = it },
                        label = { Text("Scale X") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = blockScaleYVal,
                        onValueChange = { blockScaleYVal = it },
                        label = { Text("Scale Y") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = blockRotVal,
                        onValueChange = { blockRotVal = it },
                        label = { Text("Rot (°)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = { onExplode(props.id) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CadColors.AccentAmber.copy(alpha = 0.2f),
                        contentColor = CadColors.AccentAmber,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Explode Block (X)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (props.kindName == "Leader") {
                var ldrText by remember(props.id) { mutableStateOf(props.textContent ?: "") }
                var ldrHeight by remember(props.id) { mutableStateOf((props.textHeight ?: 2.5).toString()) }
                var ldrArrowSz by remember(props.id) { mutableStateOf((props.leaderArrowSize ?: 1.25).toString()) }
                var ldrDogleg by remember(props.id) { mutableStateOf((props.leaderLandingLength ?: 3.75).toString()) }
                var ldrArrowType by remember(props.id) {
                    mutableStateOf(props.leaderArrowType ?: com.s25cad.core.DimArrowType.CLOSED_FILLED)
                }
                var ldrPlacement by remember(props.id) {
                    mutableStateOf(props.leaderTextPlacement ?: com.s25cad.core.LeaderTextPlacement.AT_END)
                }
                Text("Leader Properties", color = CadColors.AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = ldrText,
                    onValueChange = { ldrText = it },
                    label = { Text("Note Text") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Text Position", color = CadColors.TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf(
                        com.s25cad.core.LeaderTextPlacement.ABOVE to "Above",
                        com.s25cad.core.LeaderTextPlacement.BELOW to "Below",
                        com.s25cad.core.LeaderTextPlacement.AT_END to "At End",
                    ).forEach { (mode, lbl) ->
                        FilterChip(
                            selected = ldrPlacement == mode,
                            onClick = { ldrPlacement = mode },
                            label = { Text(lbl, fontSize = 10.5.sp, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ldrHeight,
                        onValueChange = { ldrHeight = it },
                        label = { Text("Text H") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = ldrArrowSz,
                        onValueChange = { ldrArrowSz = it },
                        label = { Text("Arrow Sz") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = ldrDogleg,
                        onValueChange = { ldrDogleg = it },
                        label = { Text("Dogleg") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    com.s25cad.core.DimArrowType.entries.forEach { at ->
                        FilterChip(
                            selected = ldrArrowType == at,
                            onClick = { ldrArrowType = at },
                            label = {
                                Text(
                                    at.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onUpdateLeader(
                                props.id,
                                ldrText,
                                ldrHeight.toDoubleOrNull()?.takeIf { it > 0.0 } ?: (props.textHeight ?: 2.5),
                                ldrArrowType,
                                ldrArrowSz.toDoubleOrNull()?.takeIf { it > 0.0 } ?: (props.leaderArrowSize ?: 1.25),
                                ldrDogleg.toDoubleOrNull()?.takeIf { it >= 0.0 } ?: (props.leaderLandingLength ?: 3.75),
                                props.textFontName,
                                props.textIsBold,
                                props.textIsItalic,
                                ldrPlacement,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Apply Leader", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onExplode(props.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentAmber.copy(alpha = 0.2f),
                            contentColor = CadColors.AccentAmber,
                        ),
                    ) {
                        Text("Explode (X)", fontSize = 12.sp)
                    }
                }
            }

            if (props.kindName == "RasterImage") {
                val origW = (props.imageWidth ?: 10.0).coerceAtLeast(1e-4)
                val origH = (props.imageHeight ?: 10.0).coerceAtLeast(1e-4)
                val aspect = remember(props.id, origW, origH) { origW / origH }
                fun fmtImg(v: Double): String =
                    String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }
                var imgX by remember(props.id, props.p1.x) { mutableStateOf(fmtImg(props.p1.x)) }
                var imgY by remember(props.id, props.p1.y) { mutableStateOf(fmtImg(props.p1.y)) }
                var imgW by remember(props.id, origW) { mutableStateOf(fmtImg(origW)) }
                var imgH by remember(props.id, origH) { mutableStateOf(fmtImg(origH)) }
                var imgRot by remember(props.id, props.imageRotationRad) {
                    mutableStateOf(fmtImg(Math.toDegrees(props.imageRotationRad ?: 0.0)))
                }
                var lockAspect by remember(props.id) { mutableStateOf(true) }
                var imgFade by remember(props.id, props.imageFade) { mutableStateOf(props.imageFade ?: 0f) }
                var showImg by remember(props.id, props.imageShowImage) { mutableStateOf(props.imageShowImage ?: true) }
                var showFrm by remember(props.id, props.imageShowBorder) { mutableStateOf(props.imageShowBorder ?: true) }
                var imgOrder by remember(props.id, props.imageDrawOrder) { mutableStateOf(props.imageDrawOrder ?: -10) }
                val rawPath = props.imagePath ?: ""

                androidx.compose.material3.HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = com.s25cad.image.CadImageMath.displayBasename(rawPath),
                            color = CadColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${props.imageWidthPx ?: 0} × ${props.imageHeightPx ?: 0} px · $rawPath",
                            color = CadColors.TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 2,
                        )
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onRelinkImage(props.id) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                    ) {
                        Text("Relink...", fontSize = 11.sp, color = CadColors.AccentCyan)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = imgX, onValueChange = { imgX = it }, label = { Text("X", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = imgY, onValueChange = { imgY = it }, label = { Text("Y", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = imgRot, onValueChange = { imgRot = it }, label = { Text("Rot°", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = imgW,
                        onValueChange = { s ->
                            imgW = s
                            if (lockAspect) {
                                s.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { imgH = fmtImg(it / aspect) }
                            }
                        },
                        label = { Text("Width", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = imgH,
                        onValueChange = { s ->
                            imgH = s
                            if (lockAspect) {
                                s.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { imgW = fmtImg(it * aspect) }
                            }
                        },
                        label = { Text("Height", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.FilterChip(
                        selected = lockAspect,
                        onClick = { lockAspect = !lockAspect },
                        label = { Text(if (lockAspect) "Lock" else "Free", fontSize = 10.sp) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Fade", color = CadColors.TextSecondary, fontSize = 11.sp)
                    Text("${(imgFade * 100f).toInt()}%", color = CadColors.AccentCyan, fontSize = 11.sp)
                }
                androidx.compose.material3.Slider(
                    value = imgFade,
                    onValueChange = { imgFade = it.coerceIn(0f, 0.9f) },
                    valueRange = 0f..0.9f,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Show Image", color = CadColors.TextPrimary, fontSize = 11.sp)
                        androidx.compose.material3.Switch(checked = showImg, onCheckedChange = { showImg = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Show Frame", color = CadColors.TextPrimary, fontSize = 11.sp)
                        androidx.compose.material3.Switch(checked = showFrm, onCheckedChange = { showFrm = it })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.FilterChip(
                        selected = imgOrder < 0,
                        onClick = { imgOrder = -10 },
                        label = { Text("Send to Back", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.FilterChip(
                        selected = imgOrder >= 0,
                        onClick = { imgOrder = 10 },
                        label = { Text("Bring to Front", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val ins = Point2D(imgX.toDoubleOrNull() ?: props.p1.x, imgY.toDoubleOrNull() ?: props.p1.y)
                            val w = imgW.toDoubleOrNull()?.takeIf { it > 0.0 } ?: origW
                            val h = imgH.toDoubleOrNull()?.takeIf { it > 0.0 } ?: origH
                            val rotRad = Math.toRadians(imgRot.toDoubleOrNull() ?: Math.toDegrees(props.imageRotationRad ?: 0.0))
                            onUpdateRasterImage(
                                props.id,
                                ins,
                                w,
                                h,
                                rotRad,
                                imgFade,
                                showImg,
                                showFrm,
                                imgOrder,
                                rawPath,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Apply Image", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onExplode(props.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentAmber.copy(alpha = 0.2f),
                            contentColor = CadColors.AccentAmber,
                        ),
                    ) {
                        Text("Explode (X)", fontSize = 12.sp)
                    }
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val np1 = Point2D(x1.toDoubleOrNull() ?: props.p1.x, y1.toDoubleOrNull() ?: props.p1.y)
                    val np2 = props.p2?.let {
                        Point2D(x2.toDoubleOrNull() ?: it.x, y2.toDoubleOrNull() ?: it.y)
                    }
                    val nr = if (!showsHeightField) props.radius?.let { radius.toDoubleOrNull() ?: it } else null
                    val nt = if (showsTextField) textVal else null
                    val nh = if (showsHeightField) heightVal.toDoubleOrNull()?.takeIf { it > 0.0 } else null
                    if (isHatch) {
                        onUpdateHatch(
                            props.id,
                            hatchPat,
                            hatchScaleVal.toDoubleOrNull()?.takeIf { it > 0.0 } ?: (props.hatchScale ?: 1.0),
                            hatchAngleVal.toDoubleOrNull() ?: (props.hatchAngleDeg ?: 0.0),
                        )
                    }
                    if (isBlock) {
                        val sx = blockScaleXVal.toDoubleOrNull()?.takeIf { kotlin.math.abs(it) > 1e-4 } ?: (props.scaleX ?: 1.0)
                        val sy = blockScaleYVal.toDoubleOrNull()?.takeIf { kotlin.math.abs(it) > 1e-4 } ?: (props.scaleY ?: 1.0)
                        val rotRad = (blockRotVal.toDoubleOrNull() ?: (props.startAngleDeg ?: 0.0)) * kotlin.math.PI / 180.0
                        onUpdateBlock(props.id, np1, sx, sy, rotRad)
                    } else {
                        onUpdateGeometry(props.id, np1, np2, nr, nt, nh)
                    }
                },
            ) {
                Text("Apply Geometry")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
