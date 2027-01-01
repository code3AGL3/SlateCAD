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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.core.Point2D
import com.s25cad.state.ActiveCommandState
import com.s25cad.state.DraftingTool
import com.s25cad.ui.theme.CadColors

/**
 * AutoCAD 2007 Classic bottom command line & status bar:
 * - Portrait: 1-line history + `26.dp` active prompt + `26.dp` status bar.
 * - Landscape: history line collapsed by default into a single `28.dp` command row with expand chevron above a slim `26.dp` status bar.
 */
@Composable
fun ClassicCommandAndStatus(
    command: ActiveCommandState,
    commandHistory: String,
    hoverWorldCoords: Point2D?,
    isLandscape: Boolean,
    showGrid: Boolean,
    gridSnapEnabled: Boolean = false,
    gridSnapSpacing: Double = 1.0,
    orthoEnabled: Boolean,
    polarEnabled: Boolean = false,
    polarIncrementDeg: Double = 45.0,
    osnapEnabled: Boolean,
    otrackEnabled: Boolean = false,
    dynInputEnabled: Boolean = true,
    showLineweights: Boolean = false,
    fingerDrawEnabled: Boolean,
    isSPenOut: Boolean,
    onSubmitCommand: (String) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleGridSnap: () -> Unit = {},
    onSetGridSnapSpacing: (Double) -> Unit = {},
    onToggleOrtho: () -> Unit,
    onTogglePolar: () -> Unit = {},
    onSetPolarIncrementDeg: (Double) -> Unit = {},
    onToggleOsnap: () -> Unit,
    onToggleOtrack: () -> Unit = {},
    onToggleDynInput: () -> Unit = {},
    onToggleLineweights: () -> Unit = {},
    onToggleFingerDraw: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var inputText by remember { mutableStateOf("") }
    var historyExpanded by remember(isLandscape) { mutableStateOf(!isLandscape) }
    var showSnapMenu by remember { mutableStateOf(false) }
    var showPolarMenu by remember { mutableStateOf(false) }
    val statusScroll = rememberScrollState()

    val activePrompt = when {
        command.tool == DraftingTool.SELECT -> "Command:"
        command.points.isEmpty() -> "${command.tool.label.uppercase()} · ${command.statusPrompt}:"
        else -> "${command.tool.label.uppercase()} · Specify next point (${command.statusPrompt}):"
    }

    val coordText = if (hoverWorldCoords != null) {
        "${"%.4f".format(hoverWorldCoords.x)}, ${"%.4f".format(hoverWorldCoords.y)}, 0.0000"
    } else {
        "0.0000, 0.0000, 0.0000"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CadColors.SurfaceBar)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

        // Command Line History (collapsed by default in landscape)
        if (historyExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CadColors.VoidBlack.copy(alpha = 0.85f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = commandHistory,
                    color = CadColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Active Command Prompt + Input Field (28.dp in landscape, 26.dp in portrait)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 28.dp else 26.dp)
                .background(CadColors.VoidBlack)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HoverableToolButton(
                tooltip = if (historyExpanded) "Collapse History" else "Expand History",
                placement = TooltipPlacement.ABOVE,
                onClick = { historyExpanded = !historyExpanded },
                modifier = Modifier.size(22.dp),
            ) {
                Icon(
                    imageVector = if (historyExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                    contentDescription = "Toggle command history",
                    tint = CadColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(3.dp))
            Text(
                text = "$activePrompt ",
                color = CadColors.AccentCyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.55f, fill = false),
            )
            BasicTextField(
                value = inputText,
                onValueChange = { inputText = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = CadColors.TextPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(CadColors.AccentCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        onSubmitCommand(inputText)
                        inputText = ""
                    },
                ),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "x,y · value · cmd",
                                color = CadColors.TextSecondary.copy(alpha = 0.4f),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "↵",
                color = CadColors.AccentCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable {
                        onSubmitCommand(inputText)
                        inputText = ""
                    }
                    .padding(horizontal = 6.dp),
            )
        }

        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

        // Status Bar (26.dp, AutoCAD 2007 order, horizontally scrollable with edge fade)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(CadColors.SurfaceBar)
                .horizontalEdgeFade(statusScroll, edgeColor = CadColors.SurfaceBar, fadeWidthDp = 14f)
                .horizontalScroll(statusScroll)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Live world coordinates (X, Y, 0.0000)
            Text(
                text = coordText,
                color = CadColors.TextPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(end = 6.dp),
            )

            val snapStepStr = if (gridSnapSpacing >= 1.0 && gridSnapSpacing % 1.0 == 0.0) {
                gridSnapSpacing.toInt().toString()
            } else {
                gridSnapSpacing.toString()
            }
            Box {
                StatusToggleButton(
                    label = "SNAP",
                    tooltip = "Grid Snap ($snapStepStr) · Long-press for spacing",
                    active = gridSnapEnabled,
                    placeholder = false,
                    onClick = onToggleGridSnap,
                    onLongClick = { showSnapMenu = true },
                )
                DropdownMenu(
                    expanded = showSnapMenu,
                    onDismissRequest = { showSnapMenu = false },
                    modifier = Modifier.background(CadColors.SurfaceElevated),
                ) {
                    GridSnapPresets.forEach { step ->
                        val stepLabel = if (step >= 1.0 && step % 1.0 == 0.0) step.toInt().toString() else step.toString()
                        val selected = kotlin.math.abs(gridSnapSpacing - step) < 1e-6
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (selected) "✓  $stepLabel" else "    $stepLabel",
                                    color = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            },
                            onClick = {
                                onSetGridSnapSpacing(step)
                                showSnapMenu = false
                            },
                        )
                    }
                }
            }
            StatusToggleButton("GRID", "Toggle Grid Display (GRID)", active = showGrid, placeholder = false, onClick = onToggleGrid)
            StatusToggleButton("ORTHO", "Toggle Ortho Mode (ORTHO)", active = orthoEnabled, placeholder = false, onClick = onToggleOrtho)
            Box {
                StatusToggleButton(
                    label = "POLAR",
                    tooltip = "Polar Tracking (${polarIncrementDeg.toInt()}°) · Long-press for angle",
                    active = polarEnabled,
                    placeholder = false,
                    onClick = onTogglePolar,
                    onLongClick = { showPolarMenu = true },
                )
                DropdownMenu(
                    expanded = showPolarMenu,
                    onDismissRequest = { showPolarMenu = false },
                    modifier = Modifier.background(CadColors.SurfaceElevated),
                ) {
                    PolarAnglePresets.forEach { deg ->
                        val selected = kotlin.math.abs(polarIncrementDeg - deg) < 1e-6
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (selected) "✓  ${deg.toInt()}°" else "    ${deg.toInt()}°",
                                    color = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            },
                            onClick = {
                                onSetPolarIncrementDeg(deg)
                                showPolarMenu = false
                            },
                        )
                    }
                }
            }
            StatusToggleButton("OSNAP", "Toggle Object Snap (OSNAP)", active = osnapEnabled, placeholder = false, onClick = onToggleOsnap)
            StatusToggleButton(
                label = "OTRACK",
                tooltip = if (otrackEnabled && !osnapEnabled) "Object Snap Tracking (turn ON OSNAP)" else "Toggle Object Snap Tracking (OTRACK)",
                active = otrackEnabled && osnapEnabled,
                placeholder = false,
                amberLocked = otrackEnabled && !osnapEnabled,
                onClick = onToggleOtrack,
            )
            StatusToggleButton("DYN", "Toggle Dynamic Input HUD (DYN)", active = dynInputEnabled, placeholder = false, onClick = onToggleDynInput)
            StatusToggleButton("LWT", "Show/Hide Lineweight (LWT)", active = showLineweights, placeholder = false, onClick = onToggleLineweights)
            val fingerLocked = fingerDrawEnabled && isSPenOut
            val fingerActive = fingerDrawEnabled && !isSPenOut
            val fingerLabel = when {
                fingerLocked -> "PEN OUT"
                fingerActive -> "FINGER ON"
                else -> "FINGER"
            }
            val fingerTooltip = when {
                fingerLocked -> "S Pen detached — dock pen to draw with finger"
                fingerActive -> "Finger Drawing ON (2-finger pan/zoom)"
                else -> "Enable Finger Drawing Mode"
            }
            StatusToggleButton(
                label = fingerLabel,
                tooltip = fingerTooltip,
                active = fingerActive,
                placeholder = false,
                amberLocked = fingerLocked,
                onClick = onToggleFingerDraw,
            )
        }
    }
}

@Composable
private fun StatusToggleButton(
    label: String,
    tooltip: String,
    active: Boolean,
    placeholder: Boolean,
    amberLocked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val fgColor = when {
        amberLocked -> CadColors.AccentAmber
        active -> CadColors.AccentCyan
        else -> CadColors.TextPrimary
    }
    val borderColor = when {
        amberLocked -> CadColors.AccentAmber.copy(alpha = 0.7f)
        active -> CadColors.AccentCyan
        else -> CadColors.Hairline
    }
    HoverableToolButton(
        tooltip = tooltip,
        placement = TooltipPlacement.ABOVE,
        active = active,
        dimmed = placeholder || amberLocked,
        cornerRadiusDp = 2,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier
            .height(20.dp)
            .background(
                when {
                    amberLocked -> CadColors.AccentAmber.copy(alpha = 0.14f)
                    active -> Color.Transparent
                    else -> CadColors.VoidBlack.copy(alpha = 0.55f)
                },
            )
            .border(0.75.dp, borderColor),
    ) {
        Text(
            text = label,
            color = fgColor,
            fontSize = 9.5.sp,
            fontWeight = if (active || amberLocked) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}
