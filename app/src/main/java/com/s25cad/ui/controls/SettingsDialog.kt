package com.s25cad.ui.controls

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.CadFileVersion
import com.s25cad.core.UnitSystem
import com.s25cad.state.RadialAction
import com.s25cad.ui.theme.CadColors

private val OsnapItems = listOf(
    (1u shl 0) to "END",
    (1u shl 1) to "MID",
    (1u shl 2) to "CEN",
    (1u shl 3) to "INT",
    (1u shl 4) to "PER",
    (1u shl 5) to "NODE",
    (1u shl 6) to "QUAD",
    (1u shl 7) to "NEAR",
    (1u shl 8) to "INS",
)

val GridSnapPresets = listOf(0.1, 0.25, 0.5, 1.0, 5.0, 10.0)
val PolarAnglePresets = listOf(15.0, 30.0, 45.0, 90.0)

@Composable
fun SettingsDialog(
    units: UnitSystem,
    osnapMask: UInt,
    exportVersion: CadFileVersion,
    radialPrimaryAction: RadialAction?,
    fingerDrawEnabled: Boolean,
    isSPenOut: Boolean,
    gridSnapEnabled: Boolean = false,
    gridSnapSpacing: Double = 1.0,
    polarEnabled: Boolean = false,
    polarIncrementDeg: Double = 45.0,
    otrackEnabled: Boolean = false,
    dynInputEnabled: Boolean = true,
    showLineweights: Boolean = false,
    onSetUnits: (UnitSystem) -> Unit,
    onToggleOsnapBit: (UInt) -> Unit,
    onSetExportVersion: (CadFileVersion) -> Unit,
    onSetRadialPrimaryAction: (RadialAction?) -> Unit,
    onToggleFingerDraw: () -> Unit,
    onToggleGridSnap: () -> Unit = {},
    onSetGridSnapSpacing: (Double) -> Unit = {},
    onTogglePolar: () -> Unit = {},
    onSetPolarIncrementDeg: (Double) -> Unit = {},
    onToggleOtrack: () -> Unit = {},
    onToggleDynInput: () -> Unit = {},
    onToggleLineweights: () -> Unit = {},
    onImportFont: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.SurfaceElevated,
        title = { Text("Drafting Settings", color = CadColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Display Units", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        UnitSystem.MILLIMETERS to "mm",
                        UnitSystem.METERS to "m",
                        UnitSystem.FEET_INCHES to "ft/in",
                    ).forEach { (u, label) ->
                        FilterChip(
                            selected = units == u,
                            onClick = { onSetUnits(u) },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                Text("Drafting Aids", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = gridSnapEnabled,
                        onClick = onToggleGridSnap,
                        label = { Text("SNAP", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = polarEnabled,
                        onClick = onTogglePolar,
                        label = { Text("POLAR", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = otrackEnabled,
                        onClick = onToggleOtrack,
                        label = { Text("OTRACK", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = dynInputEnabled,
                        onClick = onToggleDynInput,
                        label = { Text("DYN", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = showLineweights,
                        onClick = onToggleLineweights,
                        label = { Text("LWT", fontSize = 11.sp) },
                    )
                }

                Text("Grid Snap Spacing", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GridSnapPresets.forEach { step ->
                        val label = if (step >= 1.0 && step % 1.0 == 0.0) step.toInt().toString() else step.toString()
                        FilterChip(
                            selected = kotlin.math.abs(gridSnapSpacing - step) < 1e-6,
                            onClick = { onSetGridSnapSpacing(step) },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                Text("Polar Tracking Increment", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PolarAnglePresets.forEach { deg ->
                        FilterChip(
                            selected = kotlin.math.abs(polarIncrementDeg - deg) < 1e-6,
                            onClick = { onSetPolarIncrementDeg(deg) },
                            label = { Text("${deg.toInt()}°", fontSize = 11.sp) },
                        )
                    }
                }

                Text("Active OSNAP Modes", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OsnapItems.forEach { (bit, label) ->
                        val active = (osnapMask and bit) != 0u
                        FilterChip(
                            selected = active,
                            onClick = { onToggleOsnapBit(bit) },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                Text("DXF / DWG Export Version", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CadFileVersion.entries.forEach { v ->
                        FilterChip(
                            selected = exportVersion == v,
                            onClick = { onSetExportVersion(v) },
                            label = { Text(v.name, fontSize = 11.sp) },
                        )
                    }
                }

                Text("S Pen Side Button", color = CadColors.TextSecondary, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = radialPrimaryAction == null,
                        onClick = { onSetRadialPrimaryAction(null) },
                        label = { Text("Radial Menu", fontSize = 11.sp) },
                    )
                    listOf(RadialAction.TOGGLE_ORTHO, RadialAction.TOGGLE_OSNAP, RadialAction.UNDO, RadialAction.CANCEL).forEach { a ->
                        FilterChip(
                            selected = radialPrimaryAction == a,
                            onClick = { onSetRadialPrimaryAction(a) },
                            label = { Text(a.label, fontSize = 11.sp) },
                        )
                    }
                }

                Text("Touch Drafting", color = CadColors.TextSecondary, fontSize = 12.sp)
                FilterChip(
                    selected = fingerDrawEnabled && !isSPenOut,
                    onClick = onToggleFingerDraw,
                    label = {
                        Text(
                            when {
                                fingerDrawEnabled && isSPenOut -> "Finger Draw (Paused — S Pen Out)"
                                fingerDrawEnabled -> "Finger Draw: ON (2-finger pan/zoom)"
                                else -> "Finger Draw: OFF (S Pen only)"
                            },
                            fontSize = 11.sp,
                        )
                    },
                )

                Text("Fonts", color = CadColors.TextSecondary, fontSize = 12.sp)
                FilterChip(
                    selected = false,
                    onClick = onImportFont,
                    label = {
                        Text(
                            "Import Font (.ttf/.otf)...",
                            color = CadColors.AccentCyan,
                            fontSize = 11.sp,
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = CadColors.AccentCyan)
            }
        },
    )
}
