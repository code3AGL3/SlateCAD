package com.s25cad.ui.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import com.s25cad.ui.theme.CadColors

@Composable
fun NumericInputChipBar(
    command: ActiveCommandState,
    onOpenMode: (NumericInputMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = when (command.tool) {
        DraftingTool.LINE, DraftingTool.POLYLINE -> listOf(
            NumericInputMode.LENGTH to (command.lockedLength?.let { "%.2f".format(it) } ?: "auto"),
            NumericInputMode.ANGLE to (command.lockedAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "free"),
        )
        DraftingTool.CIRCLE -> listOf(
            NumericInputMode.RADIUS to (command.lockedLength?.let { "R=${"%.2f".format(it)}" } ?: "R: tap"),
        )
        DraftingTool.OFFSET -> listOf(
            NumericInputMode.OFFSET_DIST to "D=${"%.2f".format(command.offsetDistance)}",
        )
        DraftingTool.FILLET -> listOf(
            NumericInputMode.FILLET_RADIUS to "R=${"%.2f".format(command.filletRadius)}",
        )
        DraftingTool.ROTATE -> listOf(
            NumericInputMode.ANGLE to (command.lockedAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "angle"),
        )
        else -> emptyList()
    }
    if (chips.isEmpty()) return

    Surface(
        color = CadColors.SurfaceDark.copy(alpha = 0.88f),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((mode, valueText) in chips) {
                AssistChip(
                    onClick = { onOpenMode(mode) },
                    label = {
                        Text(
                            "${mode.label}: $valueText",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = CadColors.SurfaceElevated,
                        labelColor = CadColors.AccentCyan,
                    ),
                )
            }
        }
    }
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
