package com.s25cad.ui.controls

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s25cad.BuildConfig
import com.s25cad.R
import com.s25cad.ui.theme.CadColors

/**
 * Launch flash card summarizing new features and fixes for the installed SlateCAD version.
 * Shown once automatically when `BuildConfig.VERSION_CODE > last_seen_version_code`,
 * and reopenable anytime via `Help → What's New...` or command `whatsnew`.
 */
@Composable
fun WhatsNewDialog(
    onDismiss: () -> Unit,
) {
    val isTestBuild = BuildConfig.DEBUG
    val channelLabel = if (isTestBuild) "TEST BUILD" else "RELEASE"
    val channelColor = if (isTestBuild) Color(0xFFFF9800) else CadColors.AccentCyan

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CadColors.SurfaceChrome,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .heightIn(max = 680.dp)
                .border(1.dp, CadColors.Hairline, RoundedCornerShape(12.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "SlateCAD Logo",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isTestBuild) "SlateCAD Test" else "SlateCAD",
                            color = CadColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = CadColors.TextSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(channelColor.copy(alpha = 0.18f))
                                    .border(1.dp, channelColor, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = channelLabel,
                                    color = channelColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Scrollable Highlights
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HighlightSection(
                        title = "✨ What's New",
                        accent = CadColors.AccentCyan,
                        items = listOf(
                            "AutoCAD 2024-Style Icons" to "Crisp custom vector icons across Draw & Modify rails, top toolbar, dimensions, and manager buttons.",
                            "Raster Image Attach (IMAGEATTACH)" to "Attach PNG/JPG/WebP/BMP plans as underlays or overlays with fade, frame toggle, draw order, OSNAP, relinking, and PDF plotting.",
                            "Leader (LE / MLEADER)" to "AutoCAD-style callout tool with 10 arrowheads, automatic horizontal dogleg, and custom font styling.",
                            "12 Bundled Fonts + Importer" to "Metric equivalents for Calibri (Carlito), Cambria (Caladea), Arial, Times, and Courier, plus custom .ttf/.otf import.",
                            "Page Setup & Vector Plot (PLOT)" to "ISO A4–A0 & Letter vector PDF export, engineering scales, CTB plot styles, and Android system printing.",
                        ),
                    )
                    HighlightSection(
                        title = "🛠️ What's Fixed",
                        accent = Color(0xFFFFB74D),
                        items = listOf(
                            "Imported Leader Underlines & 3:1 Arrows" to "Restored proportional underline bars beneath imported DWG/DXF callouts while keeping multi-shaft arrowheads crisp at 3:1.",
                            "Plot Window Clipping" to "Geometry outside a picked Plot Window is now strictly clipped on both Portrait and Landscape sheets.",
                            "Angular Dimension & OTRACK" to "Non-clipping angular labels, off-angle Ext/Perp/Par OTRACK alignment, and scrollable DimStyle precision chips.",
                        ),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = CadColors.Hairline)

                // Action footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CadColors.SurfaceBar)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.AccentCyan,
                            contentColor = CadColors.VoidBlack,
                        ),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "Got It",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightSection(
    title: String,
    accent: Color,
    items: List<Pair<String, String>>,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(CadColors.SurfaceBar.copy(alpha = 0.65f))
            .border(1.dp, CadColors.Hairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
        items.forEach { (heading, detail) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "• $heading",
                    color = CadColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = detail,
                    color = CadColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}
