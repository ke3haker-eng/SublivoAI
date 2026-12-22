package com.sublivo.ai.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.sublivo.ai.data.model.ExportFormat
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.viewmodel.VideoPlayerViewModel
import kotlinx.coroutines.delay

@Composable
fun VideoPlayerScreen(
    viewModel: VideoPlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val videoUri by viewModel.selectedVideoUri.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val speed by viewModel.playbackSpeed.collectAsState()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsState()
    val displayMode by viewModel.displayMode.collectAsState()
    val cues by viewModel.generatedCues.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val progress by viewModel.processProgress.collectAsState()

    var currentPosMs by remember { mutableLongStateOf(0L) }
    var loopStartMs by remember { mutableStateOf<Long?>(null) }
    var loopEndMs by remember { mutableStateOf<Long?>(null) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.selectVideo(uri)
        }
    }

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importSubtitleFile(uri)
        }
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    LaunchedEffect(videoUri) {
        if (videoUri != null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(videoUri!!))
            exoPlayer.prepare()
            loopStartMs = null
            loopEndMs = null
        }
    }

    LaunchedEffect(speed) {
        exoPlayer.setPlaybackSpeed(speed)
    }

    // Track exact playback position (~80ms) for look-ahead synced subtitles & A-B loop
    LaunchedEffect(exoPlayer, loopStartMs, loopEndMs) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val a = loopStartMs
            val b = loopEndMs
            if (a != null && b != null && b > a && currentPosMs >= b) {
                exoPlayer.seekTo(a)
            }
            delay(80L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    val activeCue = remember(cues, currentPosMs, syncOffsetMs) {
        val t = currentPosMs + syncOffsetMs
        cues.firstOrNull { t in it.startMs..it.endMs }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "استوديو الفيديو والمزامنة المسبقة",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // Video player surface with crisp synced look-ahead subtitle overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (videoUri != null) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer } },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "اختر فيديو من المعرض لتشغيل المزامنة المسبقة",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (activeCue != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (displayMode) {
                        SubtitleDisplayMode.BILINGUAL -> {
                            Text(
                                text = activeCue.translatedText.ifBlank { activeCue.originalText },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeCue.originalText.isNotBlank() && activeCue.originalText != activeCue.translatedText) {
                                Text(
                                    text = activeCue.originalText,
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        SubtitleDisplayMode.TRANSLATION_ONLY -> {
                            Text(
                                text = activeCue.translatedText.ifBlank { activeCue.originalText },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        SubtitleDisplayMode.ORIGINAL_ONLY -> {
                            Text(
                                text = activeCue.originalText,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Source & Look-ahead actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { videoPicker.launch(arrayOf("video/*")) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.VideoFile, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("اختيار فيديو", maxLines = 1)
            }
            OutlinedButton(
                onClick = { subPicker.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("استيراد SRT/VTT", maxLines = 1)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.preTranslateVideo() },
                enabled = videoUri != null && !isProcessing,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("ترجمة مسبقة (Look-ahead)", maxLines = 1)
            }
            OutlinedButton(
                onClick = { viewModel.saveCurrentSession("جلسة فيديو ${formatMs(currentPosMs)}") },
                enabled = cues.isNotEmpty()
            ) {
                Icon(Icons.Default.Bookmark, contentDescription = null)
            }
        }

        // Progress / Status card
        if (isProcessing || !statusMsg.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isProcessing) {
                        if (progress > 0f) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Text(statusMsg.orEmpty(), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Quick transport + A-B loop for language learning
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                enabled = videoUri != null,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Replay10, contentDescription = "Back 10s")
            }
            OutlinedButton(
                onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                enabled = videoUri != null,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Forward10, contentDescription = "Forward 10s")
            }
            FilterChip(
                selected = loopStartMs != null && loopEndMs != null,
                onClick = {
                    when {
                        loopStartMs == null -> loopStartMs = currentPosMs
                        loopEndMs == null -> loopEndMs = (currentPosMs).coerceAtLeast(loopStartMs!! + 1000L)
                        else -> {
                            loopStartMs = null
                            loopEndMs = null
                        }
                    }
                },
                leadingIcon = { Icon(Icons.Default.Loop, contentDescription = null) },
                label = {
                    Text(
                        when {
                            loopStartMs == null -> "تكرار A-B"
                            loopEndMs == null -> "تحديد B"
                            else -> "إلغاء التكرار"
                        },
                        maxLines = 1
                    )
                }
            )
        }

        // Speed chips
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                FilterChip(
                    selected = speed == s,
                    onClick = { viewModel.setPlaybackSpeed(s) },
                    label = { Text("\u2066${s}x\u2069") }
                )
            }
        }

        // Display mode chips
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SubtitleDisplayMode.entries.forEach { mode ->
                FilterChip(
                    selected = displayMode == mode,
                    onClick = { viewModel.setDisplayMode(mode) },
                    label = { Text(mode.labelAr) }
                )
            }
        }

        // Look-ahead / Sync offset slider
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "تقديم / تأخير الترجمة: \u2066${syncOffsetMs} ms\u2069",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = syncOffsetMs.toFloat(),
                    onValueChange = { viewModel.setSyncOffsetMs(it.toLong()) },
                    valueRange = -5000f..5000f
                )
            }
        }

        // Interactive synced transcript (tap any line to jump video to that exact second)
        if (cues.isNotEmpty()) {
            Text(
                "النص المتزامن (\u2066${cues.size}\u2069) — اضغط أي جملة للانتقال لها",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            cues.take(80).forEach { cue ->
                val isCurrent = activeCue?.startMs == cue.startMs
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { exoPlayer.seekTo(cue.startMs) }
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            "\u2066${formatMs(cue.startMs)}\u2069",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (cue.translatedText.isNotBlank()) {
                            Text(cue.translatedText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(cue.originalText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Export 2x2 grid
        Text("تصدير الترجمات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        ExportFormat.entries.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { fmt ->
                    OutlinedButton(
                        onClick = {
                            viewModel.exportToFile(fmt) { file ->
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = fmt.mimeType
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Export ${fmt.label}"))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(fmt.label, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}
