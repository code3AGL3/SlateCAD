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
import com.s25cad.core.HatchPattern
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.AngularDimMode
import com.s25cad.state.ArrayMode
import com.s25cad.state.DraftingTool
import com.s25cad.state.HatchPickMode
import com.s25cad.state.NumericInputMode
import com.s25cad.state.ScaleRefStage
import com.s25cad.state.XLineMode
import com.s25cad.ui.theme.CadColors

fun HatchPattern.shortLabel(): String = when (this) {
    HatchPattern.SOLID -> "SOLID"
    HatchPattern.ANSI31 -> "ANSI31"
    HatchPattern.ANSI37 -> "ANSI37"
    HatchPattern.CROSS -> "CROSS"
    HatchPattern.DASH -> "DASH"
    HatchPattern.DOTS -> "DOTS"
    HatchPattern.BRICK -> "BRICK"
    HatchPattern.CONCRETE -> "CONCRETE"
}

@Composable
fun NumericInputChipBar(
    command: ActiveCommandState,
    selectedCount: UInt,
    onOpenMode: (NumericInputMode) -> Unit,
    onSetXLineMode: (XLineMode) -> Unit,
    onSetPolygonSides: (Int) -> Unit,
    onTogglePolygonCircumscribed: () -> Unit,
    onSetHatchPickMode: (HatchPickMode) -> Unit,
    onUndoHatchPick: () -> Unit = {},
    onOpenHatchDialog: () -> Unit = {},
    onApplyHatch: () -> Unit,
    onCancelHatch: () -> Unit,
    onOpenBlockDialog: () -> Unit = {},
    onFinishBlockSelect: () -> Unit = {},
    onCancelBlockAction: () -> Unit = {},
    onToggleBreakAtSinglePoint: () -> Unit,
    onToggleScaleRefMode: () -> Unit,
    onScaleRefPointsMode: () -> Unit = {},
    onScaleRefUndoPoint: () -> Unit = {},
    onScaleRefBack: () -> Unit = {},
    onApplyScale: () -> Unit,
    onSetArrayMode: (ArrayMode) -> Unit,
    onToggleArrayPolarRotate: () -> Unit,
    onApplyArray: () -> Unit,
    onApplyJoin: () -> Unit,
    onClearStretch: () -> Unit,
    onSetAngularDimMode: (AngularDimMode) -> Unit = {},
    onToggleMatchFilter: (String) -> Unit = {},
    onMatchNewSource: () -> Unit = {},
    onMatchDone: () -> Unit = {},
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
        DraftingTool.CHAMFER,
        DraftingTool.BREAK,
        DraftingTool.SCALE,
        DraftingTool.STRETCH,
        DraftingTool.ARRAY,
        DraftingTool.JOIN,
        DraftingTool.ROTATE,
        DraftingTool.XLINE,
        DraftingTool.POLYGON,
        DraftingTool.ELLIPSE,
        DraftingTool.SPLINE,
        DraftingTool.REVCLOUD,
        DraftingTool.HATCH,
        DraftingTool.BLOCK_INSERT,
        DraftingTool.BLOCK_PICK_BASE,
        DraftingTool.BLOCK_SELECT,
        DraftingTool.DIM_ANGULAR,
        DraftingTool.LEADER,
        DraftingTool.MATCH_PROPERTIES,
        DraftingTool.PLOT_WINDOW,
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
                DraftingTool.PLOT_WINDOW -> {
                    val msg = if (command.points.isEmpty()) "Pick Window: Tap 1st corner" else "Pick Window: Tap opposite corner"
                    QuickChip(msg, selected = true) {}
                    QuickChip("Back to Plot", onClick = onCancelBlockAction)
                    QuickChip("Cancel", onClick = onCancelBlockAction)
                }
                DraftingTool.LEADER -> {
                    QuickChip("Points: ${command.points.size}", selected = command.points.isNotEmpty()) {}
                    if (command.points.size >= 2) {
                        QuickChip("Done / Add Text", selected = true, onClick = onConfirmCommand)
                    }
                    if (command.points.isNotEmpty()) {
                        QuickChip("Undo Pt", onClick = onUndoHatchPick)
                    }
                    QuickChip("Cancel", onClick = onCancelBlockAction)
                }
                DraftingTool.MATCH_PROPERTIES -> {
                    val srcLabel = command.matchSourceSummary?.let { "Src: $it" } ?: "Pick Source"
                    QuickChip(srcLabel, selected = command.matchSourceId != null) {}
                    QuickChip("Layer", selected = command.matchFilters.layer) { onToggleMatchFilter("layer") }
                    QuickChip("Color", selected = command.matchFilters.color) { onToggleMatchFilter("color") }
                    QuickChip("LW", selected = command.matchFilters.lineweight) { onToggleMatchFilter("lw") }
                    QuickChip("LT", selected = command.matchFilters.linetype) { onToggleMatchFilter("lt") }
                    QuickChip("Style", selected = command.matchFilters.style) { onToggleMatchFilter("style") }
                    if (command.matchSourceId != null) {
                        QuickChip("New Source", onClick = onMatchNewSource)
                    }
                    QuickChip("Done", selected = true, onClick = onMatchDone)
                }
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
                DraftingTool.HATCH -> {
                    QuickChip("Picked: ${command.pickedHatchBoundaries.size}", selected = command.pickedHatchBoundaries.isNotEmpty()) {}
                    HatchPickMode.entries.forEach { m ->
                        QuickChip(m.shortLabel, selected = command.hatchPickMode == m) {
                            onSetHatchPickMode(m)
                        }
                    }
                    if (command.pickedHatchBoundaries.isNotEmpty()) {
                        QuickChip("Undo Pick", onClick = onUndoHatchPick)
                    }
                    QuickChip("Options", onClick = onOpenHatchDialog)
                    if (command.pickedHatchBoundaries.isNotEmpty()) {
                        QuickChip("Apply", selected = true, onClick = onApplyHatch)
                    }
                    QuickChip("Cancel", onClick = onCancelHatch)
                }
                DraftingTool.BLOCK_PICK_BASE -> {
                    QuickChip("Tap Base Point", selected = true) {}
                    QuickChip("Back", onClick = onOpenBlockDialog)
                    QuickChip("Cancel", onClick = onCancelBlockAction)
                }
                DraftingTool.BLOCK_SELECT -> {
                    QuickChip("Selected: $selectedCount", selected = selectedCount > 0u) {}
                    QuickChip("Done", selected = true, onClick = onFinishBlockSelect)
                    QuickChip("Cancel", onClick = onCancelBlockAction)
                }
                DraftingTool.BLOCK_INSERT -> {
                    QuickChip("Tap Insert Point", selected = true) {}
                    QuickChip("Options", onClick = onOpenBlockDialog)
                    QuickChip("Cancel", onClick = onCancelBlockAction)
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
                DraftingTool.CHAMFER -> {
                    QuickChip("D1: ${"%.2f".format(command.chamferDist1)}") {
                        onOpenMode(NumericInputMode.CHAMFER_DIST1)
                    }
                    QuickChip("D2: ${"%.2f".format(command.chamferDist2)}") {
                        onOpenMode(NumericInputMode.CHAMFER_DIST2)
                    }
                }
                DraftingTool.BREAK -> {
                    QuickChip(
                        if (command.breakAtSinglePoint) "Mode: At Pt" else "Mode: 2-Pt",
                        selected = true,
                        onClick = onToggleBreakAtSinglePoint,
                    )
                }
                DraftingTool.SCALE -> {
                    when (command.scaleRefStage) {
                        ScaleRefStage.NONE -> {
                            QuickChip("Factor: ${"%.2f".format(command.scaleFactor)}×") {
                                onOpenMode(NumericInputMode.SCALE_FACTOR)
                            }
                            QuickChip("Ref (R)", selected = false, onClick = onToggleScaleRefMode)
                            if (selectedCount > 0u && command.points.isNotEmpty()) {
                                QuickChip("Apply", selected = true, onClick = onApplyScale)
                            }
                        }
                        ScaleRefStage.REF_P1 -> {
                            QuickChip("Type Len") { onOpenMode(NumericInputMode.SCALE_REF_LEN) }
                            QuickChip("Cancel Ref", onClick = onToggleScaleRefMode)
                        }
                        ScaleRefStage.REF_P2 -> {
                            QuickChip("Undo Pt", onClick = onScaleRefUndoPoint)
                            QuickChip("Cancel Ref", onClick = onToggleScaleRefMode)
                        }
                        ScaleRefStage.REF_NEW -> {
                            command.scaleRefLength?.let { rl ->
                                QuickChip("Ref: ${"%.3f".format(rl)}", onClick = onScaleRefBack)
                            }
                            QuickChip("New Len") { onOpenMode(NumericInputMode.SCALE_REF_LEN) }
                            QuickChip("Points (P)", selected = true, onClick = onScaleRefPointsMode)
                            QuickChip("Back", onClick = onScaleRefBack)
                            QuickChip("Cancel", onClick = onToggleScaleRefMode)
                        }
                        ScaleRefStage.NEW_P1 -> {
                            command.scaleRefLength?.let { rl ->
                                QuickChip("Ref: ${"%.3f".format(rl)}", onClick = onScaleRefBack)
                            }
                            QuickChip("Back", onClick = onScaleRefBack)
                            QuickChip("Cancel", onClick = onToggleScaleRefMode)
                        }
                        ScaleRefStage.NEW_P2 -> {
                            QuickChip("Undo Pt", onClick = onScaleRefUndoPoint)
                            QuickChip("Back", onClick = onScaleRefBack)
                            QuickChip("Cancel", onClick = onToggleScaleRefMode)
                        }
                    }
                }
                DraftingTool.STRETCH -> {
                    QuickChip(
                        if (command.stretchCorner2 != null) "Box Ready" else "Crossing Box",
                        selected = command.stretchCorner2 != null,
                    ) { }
                    if (command.stretchCorner1 != null) {
                        QuickChip("Reset Box", onClick = onClearStretch)
                    }
                }
                DraftingTool.ARRAY -> {
                    ArrayMode.entries.forEach { m ->
                        QuickChip(m.shortLabel, selected = command.arrayMode == m) {
                            onSetArrayMode(m)
                        }
                    }
                    if (command.arrayMode == ArrayMode.RECTANGULAR) {
                        QuickChip("R:${command.arrayRows}") { onOpenMode(NumericInputMode.ARRAY_ROWS) }
                        QuickChip("C:${command.arrayCols}") { onOpenMode(NumericInputMode.ARRAY_COLS) }
                        QuickChip("dY:${"%.1f".format(command.arrayRowSpacing)}") { onOpenMode(NumericInputMode.ARRAY_ROW_SPACING) }
                        QuickChip("dX:${"%.1f".format(command.arrayColSpacing)}") { onOpenMode(NumericInputMode.ARRAY_COL_SPACING) }
                    } else {
                        QuickChip("Items:${command.arrayPolarItems}") { onOpenMode(NumericInputMode.ARRAY_ITEMS) }
                        QuickChip("Fill:${"%.0f".format(command.arrayPolarFillDeg)}°") { onOpenMode(NumericInputMode.ARRAY_FILL_ANGLE) }
                        QuickChip(if (command.arrayPolarRotate) "Rot: ON" else "Rot: OFF", selected = command.arrayPolarRotate, onClick = onToggleArrayPolarRotate)
                    }
                    if (selectedCount > 0u) {
                        QuickChip("Apply", selected = true, onClick = onApplyArray)
                    }
                }
                DraftingTool.JOIN -> {
                    QuickChip("Selected: $selectedCount") { }
                    if (selectedCount >= 2u) {
                        QuickChip("Join", selected = true, onClick = onApplyJoin)
                    }
                }
                DraftingTool.ROTATE -> {
                    QuickChip("Angle: ${command.lockedAngleDeg?.let { "${"%.1f".format(it)}°" } ?: "free"}") {
                        onOpenMode(NumericInputMode.ANGLE)
                    }
                }
                DraftingTool.DIM_ANGULAR -> {
                    AngularDimMode.entries.forEach { m ->
                        QuickChip(m.shortLabel, selected = command.angularDimMode == m) {
                            onSetAngularDimMode(m)
                        }
                    }
                    command.angularPreview?.let { prev ->
                        QuickChip("∠ ${prev.label}", selected = true) { }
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
    labelOverride: String? = null,
    confirmLabel: String = "Lock",
) {
    var text by remember(mode, labelOverride) { mutableStateOf(initialValue) }
    val parsed = text.toDoubleOrNull()
    val effectiveLabel = labelOverride ?: mode.label

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceElevated,
        title = { Text("Enter $effectiveLabel", color = CadColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { if (mode.unitSuffix.isNotEmpty()) Text(mode.unitSuffix) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(effectiveLabel) },
            )
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed.isFinite(),
                onClick = { parsed?.let(onConfirm) },
            ) {
                Text(confirmLabel, color = CadColors.AccentCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CadColors.TextSecondary)
            }
        },
    )
}
