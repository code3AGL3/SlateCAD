package com.s25cad.ui.controls

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.DraftingTool
import com.s25cad.state.NumericInputMode
import com.s25cad.state.XLineMode
import com.s25cad.ui.theme.CadColors

@Composable
fun NumericInputChipBar(
    command: ActiveCommandState,
    onOpenMode: (NumericInputMode) -> Unit,
    onSetXLineMode: (XLineMode) -> Unit,
    onSetPolygonSides: (Int) -> Unit,
    onTogglePolygonCircumscribed: () -> Unit,
    onConfirmCommand: () -> Unit,
    onCloseCurve: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasContent = command.tool in setOf(
        DraftingTool.LINE,
        DraftingTool.POLYLINE,
        DraftingTool.CIRCLE,
        DraftingTool.OFFSET,
        DraftingTool.FILLET,
        DraftingTool.ROTATE,
        DraftingTool.XLINE,
        DraftingTool.POLYGON,
        DraftingTool.ELLIPSE,
        DraftingTool.SPLINE,
        DraftingTool.REVCLOUD,
    )
    if (!hasContent) return

    Surface(
        color = CadColors.SurfaceDark.copy(alpha = 0.90f),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (command.tool) {
                DraftingTool.LINE, DraftingTool.POLYLINE -> {
                    QuickChip("Length: ${command.lockedLength?.let { "%.2f".format(it) } ?: "auto"}") {
                        onOpenMode(NumericInputMode.LENGTH)
                    }
                    QuickChip("Angle: ${command.lockedAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "free"}") {
                        onOpenMode(NumericInputMode.ANGLE)
                    }
                    if (command.tool == DraftingTool.POLYLINE && command.points.size >= 2) {
                        QuickChip("Done", selected = true, onClick = onConfirmCommand)
                    }
                    if (command.tool == DraftingTool.POLYLINE && command.points.size >= 3) {
                        QuickChip("Close", onClick = onCloseCurve)
                    }
                }
                DraftingTool.XLINE -> {
                    XLineMode.entries.forEach { m ->
                        QuickChip(m.shortLabel, selected = command.xlineMode == m) {
                            onSetXLineMode(m)
                        }
                    }
                    if (command.xlineMode == XLineMode.ANGLE) {
                        QuickChip("${"%.1f".format(command.xlineAngleDeg)}°") {
                            onOpenMode(NumericInputMode.ANGLE)
                        }
                    }
                }
                DraftingTool.POLYGON -> {
                    listOf(3, 4, 5, 6, 8).forEach { n ->
                        QuickChip("$n", selected = command.polygonSides == n) {
                            onSetPolygonSides(n)
                        }
                    }
                    QuickChip("Custom (${command.polygonSides})") {
                        onOpenMode(NumericInputMode.POLYGON_SIDES)
                    }
                    QuickChip(
                        if (command.polygonCircumscribed) "C: Circ" else "I: Insc",
                        selected = true,
                        onClick = onTogglePolygonCircumscribed,
                    )
                    if (command.points.isNotEmpty()) {
                        QuickChip("R: ${command.lockedLength?.let { "%.2f".format(it) } ?: "tap"}") {
                            onOpenMode(NumericInputMode.RADIUS)
                        }
                    }
                }
                DraftingTool.CIRCLE -> {
                    QuickChip("Radius: ${command.lockedLength?.let { "%.2f".format(it) } ?: "tap"}") {
                        onOpenMode(NumericInputMode.RADIUS)
                    }
                }
                DraftingTool.ELLIPSE -> {
                    if (command.points.size == 1) {
                        QuickChip("Major R") { onOpenMode(NumericInputMode.RADIUS) }
                    } else if (command.points.size >= 2) {
                        QuickChip("Minor R") { onOpenMode(NumericInputMode.MINOR_RADIUS) }
                    } else {
                        QuickChip("Center: tap") { }
                    }
                }
                DraftingTool.SPLINE -> {
                    if (command.points.size >= 2) {
                        QuickChip("Done", selected = true, onClick = onConfirmCommand)
                    }
                    if (command.points.size >= 3) {
                        QuickChip("Close", onClick = onCloseCurve)
                    }
                }
                DraftingTool.REVCLOUD -> {
                    QuickChip("Arc: ${command.revcloudArcLength?.let { "%.2f".format(it) } ?: "auto"}") {
                        onOpenMode(NumericInputMode.REVCLOUD_ARC_LEN)
                    }
                    if (command.points.size >= 2) {
                        QuickChip("Done", selected = true, onClick = onConfirmCommand)
                    }
                }
                DraftingTool.OFFSET -> {
                    QuickChip("Offset: ${"%.2f".format(command.offsetDistance)}") {
                        onOpenMode(NumericInputMode.OFFSET_DIST)
                    }
                }
                DraftingTool.FILLET -> {
                    QuickChip("Fillet R: ${"%.2f".format(command.filletRadius)}") {
                        onOpenMode(NumericInputMode.FILLET_RADIUS)
                    }
                }
                DraftingTool.ROTATE -> {
                    QuickChip("Angle: ${command.lockedAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "free"}") {
                        onOpenMode(NumericInputMode.ANGLE)
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun QuickChip(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (selected) CadColors.AccentCyan.copy(alpha = 0.22f) else CadColors.SurfaceElevated,
            labelColor = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
        ),
    )
}

@Composable
fun NumericInputDialog(
    mode: NumericInputMode,
    initialValue: String,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(mode) { mutableStateOf(initialValue) }
    val parsed = text.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceElevated,
        title = { Text("Enter ${mode.label}", color = CadColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { if (mode.unitSuffix.isNotEmpty()) Text(mode.unitSuffix) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(mode.label) },
            )
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed.isFinite(),
                onClick = { parsed?.let(onConfirm) },
            ) {
                Text("Lock", color = CadColors.AccentCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CadColors.TextSecondary)
            }
        },
    )
}
