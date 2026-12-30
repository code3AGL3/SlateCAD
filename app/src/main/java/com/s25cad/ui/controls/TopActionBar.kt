package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.UnitSystem
import com.s25cad.ui.theme.CadColors
import com.s25cad.ui.viewport.DraftingOverlays

@Composable
fun TopActionBar(
    documentName: String,
    dirty: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    units: UnitSystem,
    onNew: () -> Unit,
    onOpen: () -> Unit,
    onSaveDxf: () -> Unit,
    onSaveDwg: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenLayers: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var fileMenuOpen by remember { mutableStateOf(false) }

    Surface(
        color = CadColors.SurfaceDark.copy(alpha = 0.92f),
        shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box {
                    IconButton(onClick = { fileMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "File", tint = CadColors.TextPrimary)
                    }
                    DropdownMenu(
                        expanded = fileMenuOpen,
                        onDismissRequest = { fileMenuOpen = false },
                        modifier = Modifier.background(CadColors.SurfaceElevated),
                    ) {
                        DropdownMenuItem(text = { Text("New Drawing") }, onClick = { fileMenuOpen = false; onNew() })
                        DropdownMenuItem(text = { Text("Open DXF / DWG...") }, onClick = { fileMenuOpen = false; onOpen() })
                        DropdownMenuItem(text = { Text("Save As DXF (Safe Fallback)") }, onClick = { fileMenuOpen = false; onSaveDxf() })
                        DropdownMenuItem(text = { Text("Export As DWG...") }, onClick = { fileMenuOpen = false; onSaveDwg() })
                    }
                }
                Spacer(Modifier.width(2.dp))
                Text(
                    text = if (dirty) "$documentName*" else documentName,
                    color = CadColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSaveDxf, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Save, contentDescription = "Save As DXF", tint = CadColors.AccentCyan)
                }
                IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) CadColors.TextPrimary else CadColors.Hairline,
                    )
                }
                IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) CadColors.TextPrimary else CadColors.Hairline,
                    )
                }
                IconButton(onClick = onOpenLayers, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Layers, contentDescription = "Layers", tint = CadColors.TextPrimary)
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings (${DraftingOverlays.unitsSuffix(units)})", tint = CadColors.TextPrimary)
                }
            }
        }
    }
}
