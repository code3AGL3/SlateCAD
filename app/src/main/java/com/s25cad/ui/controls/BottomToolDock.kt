package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s25cad.state.DraftingTool
import com.s25cad.state.ToolGroup
import com.s25cad.ui.theme.CadColors

@Composable
fun BottomToolDock(
    activeTool: DraftingTool,
    orthoEnabled: Boolean,
    osnapEnabled: Boolean,
    onSelectTool: (DraftingTool) -> Unit,
    onToggleOrtho: () -> Unit,
    onToggleOsnap: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeGroup by remember { mutableStateOf(activeTool.group) }

    Surface(
        color = CadColors.SurfaceDark.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Sub-tool strip when Draw / Modify / Annotate is active
            val subTools = DraftingTool.entries.filter { it.group == activeGroup }
            if (activeGroup != ToolGroup.SELECT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (tool in subTools) {
                        val selected = tool == activeTool
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTool(tool) },
                            label = {
                                Text(
                                    tool.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = CadColors.SurfaceElevated,
                                labelColor = CadColors.TextSecondary,
                                selectedContainerColor = CadColors.AccentCyan.copy(alpha = 0.22f),
                                selectedLabelColor = CadColors.AccentCyan,
                            ),
                        )
                    }
                }
            }

            // Primary compact dock row: tool groups + quick drafting toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (group in ToolGroup.entries) {
                    val selected = activeGroup == group
                    FilterChip(
                        selected = selected,
                        onClick = {
                            activeGroup = group
                            if (group == ToolGroup.SELECT) onSelectTool(DraftingTool.SELECT)
                        },
                        label = { Text(group.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = CadColors.VoidBlack,
                            labelColor = CadColors.TextPrimary,
                            selectedContainerColor = CadColors.AccentCyan,
                            selectedLabelColor = CadColors.VoidBlack,
                        ),
                    )
                }

                FilterChip(
                    selected = orthoEnabled,
                    onClick = onToggleOrtho,
                    label = { Text("ORTHO", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = CadColors.SurfaceElevated,
                        labelColor = CadColors.TextSecondary,
                        selectedContainerColor = CadColors.AccentAmber.copy(alpha = 0.25f),
                        selectedLabelColor = CadColors.AccentAmber,
                    ),
                )
                FilterChip(
                    selected = osnapEnabled,
                    onClick = onToggleOsnap,
                    label = { Text("SNAP", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = CadColors.SurfaceElevated,
                        labelColor = CadColors.TextSecondary,
                        selectedContainerColor = CadColors.SnapEndpoint.copy(alpha = 0.22f),
                        selectedLabelColor = CadColors.SnapEndpoint,
                    ),
                )
                if (activeTool == DraftingTool.POLYLINE) {
                    FilterChip(
                        selected = true,
                        onClick = onConfirm,
                        label = { Text("Done", fontSize = 11.sp) },
                    )
                }
                if (activeTool != DraftingTool.SELECT) {
                    FilterChip(
                        selected = false,
                        onClick = onCancel,
                        label = { Text("Esc", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = CadColors.SurfaceElevated.copy(alpha = 0.8f),
                            labelColor = CadColors.Danger,
                        ),
                    )
                }
            }
        }
    }
}
