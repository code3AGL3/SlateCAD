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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
 * AutoCAD 2007 Classic bottom command line (1-2 lines with prompt + quick value/command entry)
 * and scrollable status bar (live world coords `X, Y, 0.0000` + drafting toggles).
 */
@Composable
fun ClassicCommandAndStatus(
    command: ActiveCommandState,
    commandHistory: String,
    hoverWorldCoords: Point2D?,
    showGrid: Boolean,
    orthoEnabled: Boolean,
    osnapEnabled: Boolean,
    onSubmitCommand: (String) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleOrtho: () -> Unit,
    onToggleOsnap: () -> Unit,
    onComingSoon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var inputText by remember { mutableStateOf("") }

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
            .background(CadColors.SurfaceDark)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

        // Command Line History (1 line)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CadColors.VoidBlack.copy(alpha = 0.7f))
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

        // Active Command Prompt + Input Field (1 line)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(CadColors.VoidBlack)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$activePrompt ",
                color = CadColors.AccentCyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.58f, fill = false),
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

        // Status Bar (AutoCAD 2007 order, horizontally scrollable)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(CadColors.SurfaceElevated)
                .horizontalScroll(rememberScrollState())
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

            StatusToggleButton("SNAP", active = false, placeholder = true) { onComingSoon("SNAP") }
            StatusToggleButton("GRID", active = showGrid, placeholder = false, onClick = onToggleGrid)
            StatusToggleButton("ORTHO", active = orthoEnabled, placeholder = false, onClick = onToggleOrtho)
            StatusToggleButton("POLAR", active = false, placeholder = true) { onComingSoon("POLAR") }
            StatusToggleButton("OSNAP", active = osnapEnabled, placeholder = false, onClick = onToggleOsnap)
            StatusToggleButton("OTRACK", active = false, placeholder = true) { onComingSoon("OTRACK") }
            StatusToggleButton("DYN", active = false, placeholder = true) { onComingSoon("DYN") }
            StatusToggleButton("LWT", active = false, placeholder = true) { onComingSoon("LWT") }
        }
    }
}

@Composable
private fun StatusToggleButton(
    label: String,
    active: Boolean,
    placeholder: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(
                when {
                    active -> CadColors.AccentCyan.copy(alpha = 0.24f)
                    else -> CadColors.VoidBlack.copy(alpha = 0.55f)
                },
            )
            .border(
                width = 0.75.dp,
                color = if (active) CadColors.AccentCyan else CadColors.Hairline,
                shape = RoundedCornerShape(2.dp),
            )
            .alpha(if (placeholder) 0.45f else 1f)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
    ) {
        Text(
            text = label,
            color = if (active) CadColors.AccentCyan else CadColors.TextPrimary,
            fontSize = 9.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}
