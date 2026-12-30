package com.s25cad.ui.controls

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.Layer
import com.s25cad.ui.theme.CadColors

private val LayerColorPalette: List<UInt> = listOf(
    0xFFEAEFF5u, // White
    0xFF38BDF8u, // Cyan
    0xFF22C55Eu, // Green
    0xFFF59E0Bu, // Amber
    0xFFF43F5Eu, // Red
    0xFFA78BFAu, // Violet
    0xFF94A3B8u, // Slate
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(
    layers: List<Layer>,
    activeLayerId: UInt,
    onSelectActive: (UInt) -> Unit,
    onToggleVisible: (Layer) -> Unit,
    onToggleLocked: (Layer) -> Unit,
    onAddLayer: (String, UInt, Float) -> Unit,
    onDeleteLayer: (UInt) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(LayerColorPalette[1]) }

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
                        onAddLayer(newName.trim(), selectedColor, 0.25f)
                        newName = ""
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add layer")
                }
            }

            // Palette swatches
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerColorPalette.forEach { argb ->
                    val isSel = argb == selectedColor
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (isSel) 2.5.dp else 1.dp, if (isSel) CadColors.AccentCyan else CadColors.Hairline, CircleShape)
                            .clickable { selectedColor = argb },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(layers, key = { it.id.toInt() }) { layer ->
                    val isActive = layer.id == activeLayerId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isActive) CadColors.AccentCyan.copy(alpha = 0.14f) else CadColors.SurfaceElevated)
                            .border(1.dp, if (isActive) CadColors.AccentCyan else CadColors.Hairline, RoundedCornerShape(10.dp))
                            .clickable { onSelectActive(layer.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(layer.colorArgb.toInt())),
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
                                "${"%.2f".format(layer.lineweightMm)} mm${if (isActive) " · ACTIVE" else ""}",
                                color = CadColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                        IconButton(onClick = { onToggleVisible(layer) }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Toggle visibility",
                                tint = if (layer.visible) CadColors.TextPrimary else CadColors.TextSecondary,
                            )
                        }
                        IconButton(onClick = { onToggleLocked(layer) }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Toggle lock",
                                tint = if (layer.locked) CadColors.AccentAmber else CadColors.TextSecondary,
                            )
                        }
                        if (layer.id != 0u) {
                            IconButton(onClick = { onDeleteLayer(layer.id) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete layer", tint = CadColors.Danger)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
