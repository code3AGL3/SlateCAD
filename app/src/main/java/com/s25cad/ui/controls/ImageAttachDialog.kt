package com.s25cad.ui.controls

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.core.Layer
import com.s25cad.image.CadImageManager
import com.s25cad.image.ImportedImageInfo
import com.s25cad.ui.theme.CadColors
import kotlin.math.roundToInt

/** Configuration returned when the user confirms AutoCAD-style `IMAGEATTACH`. */
data class ImageAttachRequest(
    val imageInfo: ImportedImageInfo,
    val specifyInsertionOnScreen: Boolean,
    val insertionX: Double,
    val insertionY: Double,
    val specifyScaleOnScreen: Boolean,
    val worldWidth: Double,
    val worldHeight: Double,
    val specifyRotationOnScreen: Boolean,
    val rotationDeg: Double,
    val fade: Float,
    val showBorder: Boolean,
    val drawOrder: Int,
    val layerId: UInt,
)

@Composable
fun ImageAttachDialog(
    imageInfo: ImportedImageInfo,
    defaultWorldWidth: Double,
    layers: List<Layer>,
    activeLayerId: UInt,
    onAttach: (ImageAttachRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val thumb = remember(imageInfo.storedName) {
        CadImageManager.loadThumbnail(context, imageInfo.storedName, 320)?.asImageBitmap()
    }
    val aspect = remember(imageInfo.widthPx, imageInfo.heightPx) {
        if (imageInfo.heightPx > 0) imageInfo.widthPx.toDouble() / imageInfo.heightPx.toDouble() else 1.0
    }
    val safeInitW = defaultWorldWidth.coerceAtLeast(0.01)
    val safeInitH = (safeInitW / aspect).coerceAtLeast(0.01)

    var specifyInsert by remember { mutableStateOf(true) }
    var insXStr by remember { mutableStateOf("0") }
    var insYStr by remember { mutableStateOf("0") }

    var specifyScale by remember { mutableStateOf(true) }
    var widthStr by remember { mutableStateOf(fmtAttachNum(safeInitW)) }
    var heightStr by remember { mutableStateOf(fmtAttachNum(safeInitH)) }
    var scaleStr by remember { mutableStateOf(fmtAttachNum(safeInitW / imageInfo.widthPx.coerceAtLeast(1))) }

    var specifyRotation by remember { mutableStateOf(false) }
    var rotStr by remember { mutableStateOf("0") }

    var fade by remember { mutableFloatStateOf(0f) }
    var showBorder by remember { mutableStateOf(true) }
    var drawOrder by remember { mutableIntStateOf(-10) }
    var selectedLayerId by remember { mutableStateOf(activeLayerId) }
    var showLayerMenu by remember { mutableStateOf(false) }

    val selectedLayer = layers.find { it.id == selectedLayerId } ?: layers.firstOrNull()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 460.dp)
                .heightIn(max = 720.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AutoCadIconView(AutoCadIcon.IMAGE_ATTACH, size = 20.dp)
                    Text(
                        text = "Attach Image (IMAGEATTACH)",
                        color = CadColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Thumbnail preview + file info
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CadColors.VoidBlack, RoundedCornerShape(6.dp))
                            .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(CadColors.SurfaceElevated)
                                .border(1.dp, CadColors.Hairline, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb,
                                    contentDescription = imageInfo.displayName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(72.dp),
                                )
                            } else {
                                AutoCadIconView(AutoCadIcon.IMAGE_ATTACH, size = 28.dp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = imageInfo.displayName,
                                color = CadColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${imageInfo.widthPx} × ${imageInfo.heightPx} px",
                                color = CadColors.AccentCyan,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "Copied to app-local storage",
                                color = CadColors.TextSecondary,
                                fontSize = 10.sp,
                            )
                        }
                    }

                    // Insertion Point
                    AttachSectionHeader("Insertion Point")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Specify on-screen", color = CadColors.TextPrimary, fontSize = 12.sp)
                        Switch(
                            checked = specifyInsert,
                            onCheckedChange = { specifyInsert = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = CadColors.AccentCyan),
                        )
                    }
                    if (!specifyInsert) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AttachNumField("X", insXStr, { insXStr = it }, Modifier.weight(1f))
                            AttachNumField("Y", insYStr, { insYStr = it }, Modifier.weight(1f))
                        }
                    }

                    // Scale / World Size
                    AttachSectionHeader("Scale & World Size")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Specify on-screen", color = CadColors.TextPrimary, fontSize = 12.sp)
                        Switch(
                            checked = specifyScale,
                            onCheckedChange = { specifyScale = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = CadColors.AccentCyan),
                        )
                    }
                    if (!specifyScale) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AttachNumField(
                                label = "Scale",
                                value = scaleStr,
                                onValueChange = { s ->
                                    scaleStr = s
                                    val sf = s.toDoubleOrNull()
                                    if (sf != null && sf > 0.0) {
                                        val w = sf * imageInfo.widthPx
                                        widthStr = fmtAttachNum(w)
                                        heightStr = fmtAttachNum(sf * imageInfo.heightPx)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            AttachNumField(
                                label = "Width",
                                value = widthStr,
                                onValueChange = { s ->
                                    widthStr = s
                                    val w = s.toDoubleOrNull()
                                    if (w != null && w > 0.0) {
                                        heightStr = fmtAttachNum(w / aspect)
                                        scaleStr = fmtAttachNum(w / imageInfo.widthPx.coerceAtLeast(1))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            AttachNumField(
                                label = "Height",
                                value = heightStr,
                                onValueChange = { s ->
                                    heightStr = s
                                    val h = s.toDoubleOrNull()
                                    if (h != null && h > 0.0) {
                                        val w = h * aspect
                                        widthStr = fmtAttachNum(w)
                                        scaleStr = fmtAttachNum(w / imageInfo.widthPx.coerceAtLeast(1))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Rotation
                    AttachSectionHeader("Rotation")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Specify on-screen", color = CadColors.TextPrimary, fontSize = 12.sp)
                        Switch(
                            checked = specifyRotation,
                            onCheckedChange = { specifyRotation = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = CadColors.AccentCyan),
                        )
                    }
                    if (!specifyRotation) {
                        AttachNumField("Angle (°)", rotStr, { rotStr = it }, Modifier.fillMaxWidth())
                    }

                    // Fade slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Fade", color = CadColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${(fade * 100f).roundToInt()}%",
                            color = CadColors.AccentCyan,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Slider(
                        value = fade,
                        onValueChange = { fade = it.coerceIn(0f, 0.9f) },
                        valueRange = 0f..0.9f,
                        colors = SliderDefaults.colors(
                            thumbColor = CadColors.AccentCyan,
                            activeTrackColor = CadColors.AccentCyan,
                        ),
                    )

                    // Draw Order
                    AttachSectionHeader("Draw Order")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AttachOrderChip(
                            label = "Send to Back",
                            selected = drawOrder < 0,
                            onClick = { drawOrder = -10 },
                            modifier = Modifier.weight(1f),
                        )
                        AttachOrderChip(
                            label = "Bring to Front",
                            selected = drawOrder >= 0,
                            onClick = { drawOrder = 10 },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Show Frame + Layer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show Frame (IMAGEFRAME)", color = CadColors.TextPrimary, fontSize = 12.sp)
                        Switch(
                            checked = showBorder,
                            onCheckedChange = { showBorder = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = CadColors.AccentCyan),
                        )
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(CadColors.VoidBlack)
                                .border(1.dp, CadColors.Hairline, RoundedCornerShape(6.dp))
                                .clickable { showLayerMenu = true }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Layer", color = CadColors.TextSecondary, fontSize = 11.sp)
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color((selectedLayer?.colorArgb ?: 0xFFE8F0F8u).toInt()))
                                    .border(0.75.dp, CadColors.Hairline),
                            )
                            Text(
                                text = selectedLayer?.name ?: "0",
                                color = CadColors.TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text("▾", color = CadColors.TextSecondary, fontSize = 12.sp)
                        }
                        DropdownMenu(
                            expanded = showLayerMenu,
                            onDismissRequest = { showLayerMenu = false },
                            modifier = Modifier.background(CadColors.SurfaceElevated),
                        ) {
                            layers.forEach { layer ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .background(Color(layer.colorArgb.toInt()))
                                                    .border(0.5.dp, CadColors.Hairline),
                                            )
                                            Text(layer.name, color = CadColors.TextPrimary, fontSize = 12.sp)
                                        }
                                    },
                                    onClick = {
                                        selectedLayerId = layer.id
                                        showLayerMenu = false
                                    },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(6.dp)) {
                        Text("Cancel", color = CadColors.TextPrimary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val w = widthStr.toDoubleOrNull()?.takeIf { it > 0.0 } ?: safeInitW
                            val h = heightStr.toDoubleOrNull()?.takeIf { it > 0.0 } ?: (w / aspect)
                            onAttach(
                                ImageAttachRequest(
                                    imageInfo = imageInfo,
                                    specifyInsertionOnScreen = specifyInsert,
                                    insertionX = insXStr.toDoubleOrNull() ?: 0.0,
                                    insertionY = insYStr.toDoubleOrNull() ?: 0.0,
                                    specifyScaleOnScreen = specifyScale,
                                    worldWidth = w,
                                    worldHeight = h,
                                    specifyRotationOnScreen = specifyRotation,
                                    rotationDeg = rotStr.toDoubleOrNull() ?: 0.0,
                                    fade = fade,
                                    showBorder = showBorder,
                                    drawOrder = drawOrder,
                                    layerId = selectedLayerId,
                                ),
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentCyan,
                            contentColor = CadColors.VoidBlack,
                        ),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            if (specifyInsert || specifyScale || specifyRotation) "Place on Screen" else "Attach",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        color = CadColors.TextSecondary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.7.sp,
    )
}

@Composable
private fun AttachOrderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) CadColors.AccentCyan.copy(alpha = 0.2f) else CadColors.VoidBlack)
            .border(1.dp, if (selected) CadColors.AccentCyan else CadColors.Hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun AttachNumField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CadColors.AccentCyan,
            unfocusedBorderColor = CadColors.Hairline,
            focusedTextColor = CadColors.TextPrimary,
            unfocusedTextColor = CadColors.TextPrimary,
            focusedLabelColor = CadColors.AccentCyan,
            unfocusedLabelColor = CadColors.TextSecondary,
        ),
        modifier = modifier,
    )
}

private fun fmtAttachNum(v: Double): String {
    if (!v.isFinite()) return "1"
    return String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }
}
