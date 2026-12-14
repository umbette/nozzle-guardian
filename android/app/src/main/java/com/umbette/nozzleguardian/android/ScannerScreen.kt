package com.umbette.nozzleguardian.android

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.umbette.nozzleguardian.engine.ScanHistory
import com.umbette.nozzleguardian.engine.ScanHistoryEntry
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.umbette.nozzleguardian.R
import com.umbette.nozzleguardian.engine.HeadTechnology
import com.umbette.nozzleguardian.engine.NozzleChannel
import com.umbette.nozzleguardian.engine.PrinterKind
import com.umbette.nozzleguardian.engine.PrinterProfile
import com.umbette.nozzleguardian.engine.ProFeature
import java.io.File

/**
 * Step 2 of the unified maintenance workflow inside a Printer Hub:
 * Verify the printed sheet via Camera Scanner (Pro) or expand the manual 1-10 matrix.
 */
@Composable
fun PrinterScannerSection(
    profile: PrinterProfile,
    ui: MainUiState,
    viewModel: NozzleGuardianViewModel,
) {
    val context = LocalContext.current
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var showManualMatrix by remember { mutableStateOf(false) }
    val hasCameraAccess = ui.entitlement.hasAccess(ProFeature.CAMERA_SCANNER)
    val st = ui.printerStatuses[profile.id]
    val cfg = profile.state
    val isLaser = (st?.printerKind ?: cfg.lastPrinterKind) == PrinterKind.LASER
    if (isLaser) return

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) cameraUri?.let { viewModel.scanSheetUri(it, printerId = profile.id) }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.scanSheetUri(it, printerId = profile.id) }
    }

    ModernCard(borderColor = if (hasCameraAccess) CardBorder else ProGold.copy(alpha = 0.4f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.clean_step2_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            ProBadge(stringResource(R.string.badge_pro))
        }
        Text(stringResource(R.string.scanner_subtitle), style = MaterialTheme.typography.bodySmall, color = TextMuted)

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = AccentCyan.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.scanner_guide_steps),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AccentCyan,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }

        if (!hasCameraAccess) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ProGold.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, ProGold.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = ProGold, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.scanner_pro_locked),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (!hasCameraAccess) {
                        viewModel.requestPaywall(ProFeature.CAMERA_SCANNER)
                    } else {
                        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
                        val file = File(dir, "nozzle_capture.jpg")
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        cameraUri = uri
                        takePicture.launch(uri)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.scanner_take_photo), maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    if (!hasCameraAccess) {
                        viewModel.requestPaywall(ProFeature.CAMERA_SCANNER)
                    } else {
                        pickImage.launch("image/*")
                    }
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardBorder),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.scanner_gallery), maxLines = 1, softWrap = false)
            }
        }

        ui.scanReport?.let { rep ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardSurfaceAlt)
                    .padding(12.dp),
            ) {
                val healthInt = rep.overallHealthPct.toInt().coerceIn(0, 100)
                val gaugeColor = when {
                    healthInt >= 90 -> StatusGreen
                    healthInt >= 65 -> StatusAmber
                    else -> StatusRed
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp)) {
                    Canvas(modifier = Modifier.size(64.dp)) {
                        drawArc(
                            color = CardBorder,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 6.dp.toPx()),
                        )
                        drawArc(
                            color = gaugeColor,
                            startAngle = -90f,
                            sweepAngle = 360f * (healthInt / 100f),
                            useCenter = false,
                            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Text("${healthInt}%", style = MaterialTheme.typography.labelMedium, color = gaugeColor)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.scanner_health_label, rep.sheetMode.uppercase()),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                    rep.channels.forEach { (ch, info) ->
                        if (info.present) {
                            val missing = if (info.missingSteps.isEmpty()) {
                                stringResource(R.string.scanner_missing_none)
                            } else {
                                info.missingSteps.joinToString()
                            }
                            Text(
                                stringResource(R.string.scanner_channel_row, ch.uppercase(), (info.healthPct ?: 0.0).toInt(), missing),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }

            if (rep.targetChannel != null && rep.targetStep != null) {
                val chEnum = NozzleChannel.entries.firstOrNull { it.code == rep.targetChannel }
                if (chEnum != null) {
                    Button(
                        onClick = { viewModel.triggerSurgicalPurge(chEnum, rep.targetStep, printerId = profile.id) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        Text(
                            stringResource(R.string.scanner_fix_btn, stringResource(channelTitleRes(chEnum)), rep.targetStep),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (hasCameraAccess) {
            ScanHistoryPanel(ui.scanHistory[profile.id].orEmpty())
        }

        // Collapsible manual precision 2x5 surgical matrix for visual inspection without camera
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurfaceAlt)
                .clickable { showManualMatrix = !showManualMatrix }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                stringResource(R.string.clean_manual_toggle),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = AccentCyan,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (showManualMatrix) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = AccentCyan,
            )
        }

        AnimatedVisibility(visible = showManualMatrix) {
            var selectedTargets by remember(profile.id) { mutableStateOf<Set<Pair<NozzleChannel, Int>>>(emptySet()) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.surgical_multi_hint), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                if ((st?.headTechnology ?: cfg.lastHeadTechnology) == HeadTechnology.THERMAL) {
                    Text(stringResource(R.string.surgical_thermal_note), style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                }
                val isSixTankMatrix = cfg.inkProfile == "cmyk6" ||
                    st?.inkProfile == "cmyk6" ||
                    (st?.tankCount ?: 4) >= 6
                val visibleChannels = if (isSixTankMatrix) {
                    NozzleChannel.entries
                } else {
                    listOf(NozzleChannel.CYAN, NozzleChannel.MAGENTA, NozzleChannel.YELLOW, NozzleChannel.BLACK)
                }

                visibleChannels.forEach { channel ->
                    val accent = when (channel) {
                        NozzleChannel.CYAN -> Color(0xFF22D3EE)
                        NozzleChannel.MAGENTA -> Color(0xFFF472B6)
                        NozzleChannel.YELLOW -> Color(0xFFFACC15)
                        NozzleChannel.BLACK, NozzleChannel.PHOTO_BLACK -> Color(0xFF94A3B8)
                        NozzleChannel.GRAY -> Color(0xFFCBD5E1)
                    }
                    Text(stringResource(channelTitleRes(channel)), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = accent)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1..5, 6..10).forEach { range ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                for (step in range) {
                                    val key = channel to step
                                    val isChosen = key in selectedTargets
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isChosen) accent.copy(alpha = 0.42f) else CardSurfaceAlt)
                                            .border(
                                                width = if (isChosen) 2.dp else 1.dp,
                                                color = if (isChosen) accent else CardBorder,
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .clickable(enabled = !ui.isBusy) {
                                                selectedTargets = if (isChosen) selectedTargets - key else selectedTargets + key
                                            },
                                    ) {
                                        Text(
                                            "$step",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                            color = TextPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    if (selectedTargets.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { selectedTargets = emptySet() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.height(46.dp),
                        ) {
                            Text(stringResource(R.string.surgical_clear_btn), maxLines = 1)
                        }
                    }
                    Button(
                        onClick = {
                            if (selectedTargets.isNotEmpty()) {
                                viewModel.triggerSurgicalBatchPurge(selectedTargets.toList(), printerId = profile.id)
                                selectedTargets = emptySet()
                            }
                        },
                        enabled = !ui.isBusy && selectedTargets.isNotEmpty() && cfg.printerHost.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Text(
                            stringResource(R.string.surgical_clean_selected_btn, selectedTargets.size),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Health of the head over time from the camera checks: a single-series line (no legend),
 * recessive 0/50/100 guides, the latest point marked, and the numbers repeated as text.
 */
@Composable
private fun ScanHistoryPanel(history: List<ScanHistoryEntry>) {
    val dateFmt = remember { java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM) }
    fun dateOf(e: ScanHistoryEntry): String = runCatching {
        java.time.Instant.parse(e.iso).atZone(java.time.ZoneId.systemDefault()).format(dateFmt)
    }.getOrDefault("")

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurfaceAlt)
            .padding(12.dp),
    ) {
        Text(stringResource(R.string.scan_history_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        if (history.isEmpty()) {
            Text(stringResource(R.string.scan_history_empty), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            return@Column
        }
        val points = history.takeLast(20)
        if (points.size >= 2) {
            val desc = stringResource(R.string.scan_history_chart_desc)
            val measurer = rememberTextMeasurer()
            val labelStyle = TextStyle(color = TextMuted, fontSize = 10.sp)
            // Health rarely drops below 50%: start the scale there so real changes stay visible.
            val floor = if (points.minOf { it.healthPct } < 50.0) 0.0 else 50.0
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .semantics { contentDescription = desc },
            ) {
                val labelW = 34.dp.toPx()
                val pad = 6.dp.toPx()
                val left = labelW
                val w = size.width - left - pad
                val h = size.height - 2 * pad
                fun y(pct: Double) = pad + h * (1f - ((pct - floor) / (100.0 - floor)).toFloat().coerceIn(0f, 1f))
                listOf(floor, (floor + 100.0) / 2, 100.0).forEach { g ->
                    drawLine(CardBorder, Offset(left, y(g)), Offset(left + w, y(g)), strokeWidth = 1.dp.toPx())
                    if (g != (floor + 100.0) / 2) {
                        val layout = measurer.measure("${g.toInt()}%", labelStyle)
                        drawText(layout, topLeft = Offset(0f, y(g) - layout.size.height / 2f))
                    }
                }
                val step = w / (points.size - 1)
                val path = Path()
                points.forEachIndexed { i, e ->
                    val x = left + i * step
                    if (i == 0) path.moveTo(x, y(e.healthPct)) else path.lineTo(x, y(e.healthPct))
                }
                drawPath(path, AccentCyan, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                val last = points.last()
                val lx = left + (points.size - 1) * step
                drawCircle(CardSurfaceAlt, radius = 6.dp.toPx(), center = Offset(lx, y(last.healthPct)))
                drawCircle(AccentCyan, radius = 4.dp.toPx(), center = Offset(lx, y(last.healthPct)))
            }
        }
        val latest = history.last()
        Text(
            stringResource(R.string.scan_history_latest, dateOf(latest), latest.healthPct.toInt(), latest.missingNozzles),
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
        )
        val trend = ScanHistory.trendPoints(history)
        val trendText = when {
            trend == null -> stringResource(R.string.scan_history_count, history.size)
            trend > 0 -> stringResource(R.string.scan_history_trend_up, trend, history.size)
            trend < 0 -> stringResource(R.string.scan_history_trend_down, -trend, history.size)
            else -> stringResource(R.string.scan_history_trend_flat, history.size)
        }
        Text(trendText, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    }
}
