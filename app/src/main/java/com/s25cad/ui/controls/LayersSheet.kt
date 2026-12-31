package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.Layer
import com.s25cad.core.LineTypeKind
import com.s25cad.ui.theme.CadColors

// Standard AutoCAD ACI swatch palette: White/Black, Red, Yellow, Green, Cyan, Blue, Magenta, Gray, Orange
val AcadLayerSwatches: List<Pair<String, UInt>> = listOf(
    "White" to 0xFFEAEFF5u,
    "Red" to 0xFFFF3B30u,
    "Yellow" to 0xFFFFD60Au,
    "Green" to 0xFF34C759u,
    "Cyan" to 0xFF00D4FFu,
    "Blue" to 0xFF3B82F6u,
    "Magenta" to 0xFFE879F9u,
    "Gray" to 0xFF94A3B8u,
    "Orange" to 0xFFFF9500u,
)

val StandardLineweightsMm: List<Float> = listOf(
    0.09f, 0.15f, 0.25f, 0.35f, 0.50f, 0.70f, 1.00f,
)

fun LineTypeKind.displayName(): String = when (this) {
    LineTypeKind.CONTINUOUS -> "Continuous"
    LineTypeKind.DASHED -> "Dashed"
    LineTypeKind.CENTER -> "Center"
    LineTypeKind.HIDDEN -> "Hidden"
    LineTypeKind.DASH_DOT -> "DashDot"
}

fun LineTypeKind.previewGlyph(): String = when (this) {
    LineTypeKind.CONTINUOUS -> "────"
    LineTypeKind.DASHED -> "── ──"
    LineTypeKind.CENTER -> "── · ──"
    LineTypeKind.HIDDEN -> "- - -"
    LineTypeKind.DASH_DOT -> "─ · ─"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(
    layers: List<Layer>,
    activeLayerId: UInt,
    entityCountOnLayer: (UInt) -> UInt,
    onSelectActive: (UInt) -> Unit,
    onToggleVisible: (Layer) -> Unit,
    onToggleLocked: (Layer) -> Unit,
    onAddLayer: (String, UInt, Float, LineTypeKind) -> Unit,
    onEditLayer: (oldName: String, newName: String, colorArgb: UInt, lwMm: Float, lt: LineTypeKind, visible: Boolean, locked: Boolean) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(AcadLayerSwatches[4].second) }
    var selectedLw by remember { mutableStateOf(0.25f) }
    var selectedLt by remember { mutableStateOf(LineTypeKind.CONTINUOUS) }
    var editingLayer by remember { mutableStateOf<Layer?>(null) }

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
            Text("Layers", color = CadColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)

            // Add new layer row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New layer name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onAddLayer(newName.trim(), selectedColor, selectedLw, selectedLt)
                        newName = ""
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add layer")
                }
            }

            // Quick color swatches for new layer
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AcadLayerSwatches.forEach { (label, argb) ->
                    val isSel = argb == selectedColor
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(
                                if (isSel) 2.5.dp else 1.dp,
                                if (isSel) CadColors.AccentCyan else CadColors.Hairline,
                                CircleShape,
                            )
                            .clickable { selectedColor = argb },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(layers, key = { it.id.toInt() }) { layer ->
                    val isActive = layer.id == activeLayerId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isActive) CadColors.AccentCyan.copy(alpha = 0.14f) else CadColors.SurfaceElevated)
                            .border(
                                1.dp,
                                if (isActive) CadColors.AccentCyan else CadColors.Hairline,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { onSelectActive(layer.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(layer.colorArgb.toInt()))
                                .border(0.75.dp, CadColors.Hairline, CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                layer.name,
                                color = CadColors.TextPrimary,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp,
                            )
                            Text(
                                "${"%.2f".format(layer.lineweightMm)} mm · ${layer.linetype.displayName()}${if (isActive) " · ACTIVE" else ""}",
                                color = CadColors.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        IconButton(onClick = { onToggleVisible(layer) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Toggle visibility",
                                tint = if (layer.visible) CadColors.TextPrimary else CadColors.TextSecondary,
                            )
                        }
                        IconButton(onClick = { onToggleLocked(layer) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Toggle lock",
                                tint = if (layer.locked) CadColors.AccentAmber else CadColors.TextSecondary,
                            )
                        }
                        IconButton(onClick = { editingLayer = layer }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit layer",
                                tint = CadColors.AccentCyan,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    val target = editingLayer
    if (target != null) {
        EditLayerDialog(
            layer = target,
            entityCount = entityCountOnLayer(target.id),
            onSave = { newNm, col, lw, lt, vis, lock ->
                onEditLayer(target.name, newNm, col, lw, lt, vis, lock)
                editingLayer = null
            },
            onDelete = {
                onDeleteLayer(target.name)
                editingLayer = null
            },
            onDismiss = { editingLayer = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditLayerDialog(
    layer: Layer,
    entityCount: UInt,
    onSave: (String, UInt, Float, LineTypeKind, Boolean, Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isLayerZero = layer.id == 0u || layer.name == "0"
    var name by remember(layer.id) { mutableStateOf(layer.name) }
    var colorArgb by remember(layer.id) { mutableStateOf(layer.colorArgb) }
    var lineweightMm by remember(layer.id) { mutableStateOf(layer.lineweightMm) }
    var linetype by remember(layer.id) { mutableStateOf(layer.linetype) }
    var visible by remember(layer.id) { mutableStateOf(layer.visible) }
    var locked by remember(layer.id) { mutableStateOf(layer.locked) }
    var confirmDelete by remember(layer.id) { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = CadColors.SurfaceElevated,
            title = { Text("Delete Layer '${layer.name}'?", color = CadColors.TextPrimary) },
            text = {
                Text(
                    if (entityCount > 0u) {
                        "$entityCount entity/entities on '${layer.name}' will be moved to layer '0'."
                    } else {
                        "Delete empty layer '${layer.name}'?"
                    },
                    color = CadColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) {
                    Text("Delete", color = CadColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = CadColors.TextSecondary)
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceElevated,
        title = { Text("Edit Layer", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (!isLayerZero) name = it },
                    enabled = !isLayerZero,
                    label = { Text(if (isLayerZero) "Layer Name (protected)" else "Layer Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Color ACI swatch grid + hex preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Color", color = CadColors.TextSecondary, fontSize = 12.sp)
                    Text(
                        "#%06X".format(colorArgb.toInt() and 0xFFFFFF),
                        color = CadColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AcadLayerSwatches.forEach { (_, argb) ->
                        val isSel = argb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(
                                    if (isSel) 2.5.dp else 1.dp,
                                    if (isSel) CadColors.AccentCyan else CadColors.Hairline,
                                    CircleShape,
                                )
                                .clickable { colorArgb = argb },
                        )
                    }
                }

                // Lineweight chips
                Text("Lineweight (mm)", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StandardLineweightsMm.forEach { lw ->
                        val isSel = kotlin.math.abs(lineweightMm - lw) < 0.01f
                        FilterChip(
                            selected = isSel,
                            onClick = { lineweightMm = lw },
                            label = { Text("%.2f".format(lw), fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                        )
                    }
                }

                // Linetype chips
                Text("Linetype", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LineTypeKind.entries.forEach { lt ->
                        FilterChip(
                            selected = linetype == lt,
                            onClick = { linetype = lt },
                            label = { Text(lt.displayName(), fontSize = 11.sp) },
                        )
                    }
                }

                // Visible / Locked toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = visible,
                        onClick = { visible = !visible },
                        label = { Text(if (visible) "Visible" else "Hidden", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    FilterChip(
                        selected = locked,
                        onClick = { locked = !locked },
                        label = { Text(if (locked) "Locked" else "Unlocked", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }

                if (!isLayerZero) {
                    TextButton(onClick = {
                        if (entityCount > 0u) confirmDelete = true else onDelete()
                    }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = CadColors.Danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Delete Layer", color = CadColors.Danger, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = isLayerZero || name.isNotBlank(),
                onClick = {
                    val finalName = if (isLayerZero) "0" else name.trim()
                    onSave(finalName, colorArgb, lineweightMm, linetype, visible, locked)
                },
            ) {
                Text("Save", color = CadColors.AccentCyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CadColors.TextSecondary)
            }
        },
    )
}
