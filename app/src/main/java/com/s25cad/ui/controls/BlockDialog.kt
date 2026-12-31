package com.s25cad.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.core.BlockCreateMode
import com.s25cad.core.BlockSummary
import com.s25cad.core.Point2D
import com.s25cad.state.BlockDialogTab
import com.s25cad.ui.theme.CadColors

/**
 * Tabbed Make Block (`B`) / Insert Block (`I`) dialog matching SlateCAD's AMOLED drafting UI.
 */
@Composable
fun BlockDialog(
    activeTab: BlockDialogTab,
    blocks: List<BlockSummary>,
    blockName: String,
    basePoint: Point2D,
    selectedEntityCount: Int,
    createMode: BlockCreateMode,
    insertBlockName: String?,
    insertScaleX: Double,
    insertScaleY: Double,
    insertRotationDeg: Double,
    onSelectTab: (BlockDialogTab) -> Unit,
    onSetBlockName: (String) -> Unit,
    onPickBasePoint: () -> Unit,
    onSelectObjects: () -> Unit,
    onSetCreateMode: (BlockCreateMode) -> Unit,
    onCreateBlock: () -> Unit,
    onSelectInsertBlock: (String) -> Unit,
    onDeleteBlockDefinition: (String) -> Unit,
    onSetInsertParams: (Double, Double, Double) -> Unit,
    onStartInsertPlacement: () -> Unit,
    onDismiss: () -> Unit,
) {
    var scaleXText by remember(insertScaleX) { mutableStateOf(formatNum(insertScaleX)) }
    var scaleYText by remember(insertScaleY) { mutableStateOf(formatNum(insertScaleY)) }
    var rotText by remember(insertRotationDeg) { mutableStateOf(formatNum(insertRotationDeg)) }
    var uniformScale by remember { mutableStateOf(kotlin.math.abs(insertScaleX - insertScaleY) < 1e-4) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(10.dp)),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val tabIdx = if (activeTab == BlockDialogTab.MAKE) 0 else 1
                TabRow(
                    selectedTabIndex = tabIdx,
                    containerColor = CadColors.SurfaceBar,
                    contentColor = CadColors.AccentCyan,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[tabIdx]),
                            color = CadColors.AccentCyan,
                        )
                    },
                ) {
                    Tab(
                        selected = tabIdx == 0,
                        onClick = { onSelectTab(BlockDialogTab.MAKE) },
                        text = {
                            Text(
                                "Make Block (B)",
                                fontSize = 12.5.sp,
                                fontWeight = if (tabIdx == 0) FontWeight.Bold else FontWeight.Medium,
                                color = if (tabIdx == 0) CadColors.AccentCyan else CadColors.TextSecondary,
                            )
                        },
                    )
                    Tab(
                        selected = tabIdx == 1,
                        onClick = { onSelectTab(BlockDialogTab.INSERT) },
                        text = {
                            Text(
                                "Insert Block (I)",
                                fontSize = 12.5.sp,
                                fontWeight = if (tabIdx == 1) FontWeight.Bold else FontWeight.Medium,
                                color = if (tabIdx == 1) CadColors.AccentCyan else CadColors.TextSecondary,
                            )
                        },
                    )
                }

                Column(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activeTab == BlockDialogTab.MAKE) {
                        OutlinedTextField(
                            value = blockName,
                            onValueChange = onSetBlockName,
                            label = { Text("Block Name", fontSize = 11.5.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Base Point", color = CadColors.TextSecondary, fontSize = 11.sp)
                                Text(
                                    "(${"%.2f".format(basePoint.x)}, ${"%.2f".format(basePoint.y)})",
                                    color = CadColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            OutlinedButton(onClick = onPickBasePoint) {
                                Text("Pick Base Point", fontSize = 11.sp, color = CadColors.AccentCyan)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Objects", color = CadColors.TextSecondary, fontSize = 11.sp)
                                Text(
                                    "$selectedEntityCount selected",
                                    color = if (selectedEntityCount > 0) CadColors.AccentCyan else CadColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            OutlinedButton(onClick = onSelectObjects) {
                                Text("Select Objects", fontSize = 11.sp, color = CadColors.AccentCyan)
                            }
                        }

                        Text("Source Objects", color = CadColors.TextSecondary, fontSize = 11.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                BlockCreateMode.CONVERT_TO_BLOCK to "Convert",
                                BlockCreateMode.RETAIN to "Retain",
                                BlockCreateMode.DELETE to "Delete",
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = createMode == mode,
                                    onClick = { onSetCreateMode(mode) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CadColors.AccentCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = CadColors.AccentCyan,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("Cancel", color = CadColors.TextSecondary)
                            }
                            Spacer(Modifier.size(6.dp))
                            val canCreate = blockName.isNotBlank() && selectedEntityCount > 0
                            Button(
                                onClick = onCreateBlock,
                                enabled = canCreate,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CadColors.AccentCyan,
                                    contentColor = CadColors.VoidBlack,
                                    disabledContainerColor = CadColors.SurfaceElevated,
                                    disabledContentColor = CadColors.TextSecondary,
                                ),
                            ) {
                                Text("Create Block", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    } else {
                        // INSERT BLOCK TAB
                        Text("Blocks in Drawing (${blocks.size})", color = CadColors.TextSecondary, fontSize = 11.sp)
                        if (blocks.isEmpty()) {
                            Surface(
                                color = CadColors.SurfaceElevated,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "No blocks defined yet. Use 'Make Block (B)' to create one.",
                                    color = CadColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                blocks.forEach { b ->
                                    val selected = insertBlockName == b.name
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (selected) CadColors.AccentCyan.copy(alpha = 0.16f) else CadColors.SurfaceElevated)
                                            .border(
                                                if (selected) 1.5.dp else 1.dp,
                                                if (selected) CadColors.AccentCyan else CadColors.Hairline,
                                                RoundedCornerShape(6.dp),
                                            )
                                            .clickable { onSelectInsertBlock(b.name) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                b.name,
                                                color = if (selected) CadColors.AccentCyan else CadColors.TextPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                "${b.entityCount} entit${if (b.entityCount == 1u) "y" else "ies"}",
                                                color = CadColors.TextSecondary,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteBlockDefinition(b.name) },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete block",
                                                tint = CadColors.Danger.copy(alpha = 0.85f),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                uniformScale = !uniformScale
                                if (uniformScale) {
                                    scaleYText = scaleXText
                                    val sx = scaleXText.toDoubleOrNull()?.takeIf { it != 0.0 } ?: 1.0
                                    val r = rotText.toDoubleOrNull() ?: 0.0
                                    onSetInsertParams(sx, sx, r)
                                }
                            },
                        ) {
                            Checkbox(
                                checked = uniformScale,
                                onCheckedChange = { checked ->
                                    uniformScale = checked
                                    if (checked) {
                                        scaleYText = scaleXText
                                        val sx = scaleXText.toDoubleOrNull()?.takeIf { it != 0.0 } ?: 1.0
                                        val r = rotText.toDoubleOrNull() ?: 0.0
                                        onSetInsertParams(sx, sx, r)
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = CadColors.AccentCyan),
                            )
                            Text("Uniform Scale", color = CadColors.TextPrimary, fontSize = 12.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = scaleXText,
                                onValueChange = { raw ->
                                    scaleXText = raw
                                    val sx = raw.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: return@OutlinedTextField
                                    val sy = if (uniformScale) {
                                        scaleYText = raw
                                        sx
                                    } else {
                                        scaleYText.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: 1.0
                                    }
                                    val r = rotText.toDoubleOrNull() ?: 0.0
                                    onSetInsertParams(sx, sy, r)
                                },
                                label = { Text("Scale X", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = scaleYText,
                                enabled = !uniformScale,
                                onValueChange = { raw ->
                                    scaleYText = raw
                                    val sy = raw.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: return@OutlinedTextField
                                    val sx = scaleXText.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: 1.0
                                    val r = rotText.toDoubleOrNull() ?: 0.0
                                    onSetInsertParams(sx, sy, r)
                                },
                                label = { Text("Scale Y", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = rotText,
                                onValueChange = { raw ->
                                    rotText = raw
                                    val r = raw.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@OutlinedTextField
                                    val sx = scaleXText.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: 1.0
                                    val sy = scaleYText.toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-4 } ?: 1.0
                                    onSetInsertParams(sx, sy, r)
                                },
                                label = { Text("Rot (°)", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("Cancel", color = CadColors.TextSecondary)
                            }
                            Spacer(Modifier.size(6.dp))
                            val canInsert = !insertBlockName.isNullOrBlank() && blocks.any { it.name == insertBlockName }
                            Button(
                                onClick = onStartInsertPlacement,
                                enabled = canInsert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CadColors.AccentCyan,
                                    contentColor = CadColors.VoidBlack,
                                    disabledContainerColor = CadColors.SurfaceElevated,
                                    disabledContentColor = CadColors.TextSecondary,
                                ),
                            ) {
                                Text("Pick Insertion Point", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatNum(v: Double): String {
    val s = "%.3f".format(v).trimEnd('0').trimEnd('.')
    return if (s == "-0" || s.isEmpty()) "0" else s
}
