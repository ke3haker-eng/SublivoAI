package com.sublivo.ai.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.util.Rational
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerScreen(
    viewModel: VideoPlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val videoUri by viewModel.selectedVideoUri.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val speed by viewModel.playbackSpeed.collectAsState()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsState()
    val displayMode by viewModel.displayMode.collectAsState()
    val cues by viewModel.generatedCues.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val progress by viewModel.processProgress.collectAsState()
    val wordCard by viewModel.wordCard.collectAsState()

    var currentPosMs by remember { mutableLongStateOf(0L) }
    var loopStartMs by remember { mutableStateOf<Long?>(null) }
    var loopEndMs by remember { mutableStateOf<Long?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var hudToken by remember { mutableLongStateOf(0L) }
    var playerSize by remember { mutableStateOf(IntSize.Zero) }
    var showMp4InfoDialog by remember { mutableStateOf(false) }
    var accumulatedDragX by remember { mutableFloatStateOf(0f) }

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

    LaunchedEffect(hudToken) {
        if (gestureHudText != null) {
            delay(900L)
            gestureHudText = null
        }
    }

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
        onDispose {
            if (isFullscreen) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            exoPlayer.release()
        }
    }

    val activeCue = remember(cues, currentPosMs, syncOffsetMs) {
        val t = currentPosMs + syncOffsetMs
        cues.firstOrNull { t in it.startMs..it.endMs }
    }

    fun showHud(msg: String) {
        gestureHudText = msg
        hudToken = System.currentTimeMillis()
    }

    // Tap-a-word vocabulary lookup dialog
    if (wordCard != null) {
        val card = wordCard!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissWordCard() },
            title = { Text(card.word, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "المعنى (أوفلاين عبر ML Kit):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        card.translation,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.saveWordCardToVocabulary() },
                    enabled = !card.saved
                ) {
                    Text(if (card.saved) "محفوظة ✓" else "حفظ في قاموسي")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissWordCard() }) {
                    Text("إغلاق")
                }
            }
        )
    }

    // Honest Hardcoded MP4 export dialog
    if (showMp4InfoDialog) {
        AlertDialog(
            onDismissRequest = { showMp4InfoDialog = false },
            title = { Text("دمج الترجمة داخل فيديو MP4", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "حرق/تضمين الترجمة داخل ملف فيديو جديد (Hardcoded MP4) يتطلب إضافة محرك تحويل فيديو ثقيل مثل Media3 Transformer Overlay أو FFmpeg (الذي يزيد حجم التطبيق كثيراً).\n\nحالياً يمكنك تصدير ملف الترجمة المتزامن بصيغة SRT أو VTT ومشاركته مع الفيديو مباشرة (يعمل تلقائياً في VLC وMX Player وتيليجرام).",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMp4InfoDialog = false
                        viewModel.exportToFile(ExportFormat.SRT) { file ->
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = ExportFormat.SRT.mimeType
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(share, "Share SRT"))
                        }
                    },
                    enabled = cues.isNotEmpty()
                ) {
                    Text("مشاركة SRT الآن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMp4InfoDialog = false }) {
                    Text("إغلاق")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(if (isFullscreen) 4.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isFullscreen) {
            Text(
                "استوديو الفيديو والمزامنة المسبقة",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Video player surface with gestures (double-tap seek, horizontal seek, vertical brightness/volume), PiP & Fullscreen
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFullscreen) 320.dp else 230.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .onSizeChanged { playerSize = it }
                .pointerInput(videoUri) {
                    if (videoUri == null) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            val isLeft = offset.x < playerSize.width / 2f
                            val delta = if (isLeft) -10_000L else 10_000L
                            val target = (exoPlayer.currentPosition + delta).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            showHud(if (isLeft) "⏪ -10s" else "⏩ +10s")
                        }
                    )
                }
                .pointerInput(videoUri) {
                    if (videoUri == null) return@pointerInput
                    detectDragGestures(
                        onDragStart = { accumulatedDragX = 0f },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val w = playerSize.width.coerceAtLeast(1)
                            val h = playerSize.height.coerceAtLeast(1)
                            if (abs(dragAmount.x) > abs(dragAmount.y)) {
                                // Horizontal swipe: seek
                                accumulatedDragX += dragAmount.x
                                val deltaMs = (dragAmount.x / w * 40_000f).toLong()
                                val next = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
                                exoPlayer.seekTo(next)
                                showHud("⏱ \u2066${formatMs(next)}\u2069")
                            } else {
                                // Vertical swipe: left=brightness, right=volume
                                val isLeft = change.position.x < w / 2f
                                if (isLeft && activity != null) {
                                    val lp = activity.window.attributes
                                    val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                    val next = (current - dragAmount.y / h).coerceIn(0.05f, 1.0f)
                                    lp.screenBrightness = next
                                    activity.window.attributes = lp
                                    showHud("☀️ \u2066${(next * 100).roundToInt()}%\u2069")
                                } else {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    val deltaStep = if (dragAmount.y < -12f) 1 else if (dragAmount.y > 12f) -1 else 0
                                    if (deltaStep != 0) {
                                        val nextVol = (curVol + deltaStep).coerceIn(0, maxVol)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                        val pct = (nextVol * 100f / maxVol).roundToInt()
                                        showHud("🔊 \u2066$pct%\u2069")
                                    }
                                }
                            }
                        }
                    )
                }
        ) {
            if (videoUri != null) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer } },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "اختر فيديو لتفعيل الإيماءات والمزامنة المسبقة",
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Fullscreen & PiP overlay controls (top-end)
            if (videoUri != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    IconButton(onClick = {
                        runCatching {
                            val pipParams = PictureInPictureParams.Builder()
                                .setAspectRatio(Rational(16, 9))
                                .build()
                            activity?.enterPictureInPictureMode(pipParams)
                        }
                    }) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                    }
                    IconButton(onClick = {
                        isFullscreen = !isFullscreen
                        activity?.requestedOrientation = if (isFullscreen) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }) {
                        Icon(
                            if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = Color.White
                        )
                    }
                }
            }

            // Live Gesture HUD badge
            if (gestureHudText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(gestureHudText!!, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }

            // Synced bilingual subtitle overlay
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

        if (!isFullscreen) {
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

            if (isProcessing || !statusMsg.isNullOrBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isProcessing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (progress > 0f) "التقدّم: ⁦${(progress * 100).toInt()}%⁩" else "جاري التحضير...",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = { viewModel.cancelPreTranslation() }) {
                                    Text("إيقاف")
                                }
                            }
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

            // Quick transport + A-B loop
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
                            loopEndMs == null -> loopEndMs = currentPosMs.coerceAtLeast(loopStartMs!! + 1000L)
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

            // Speed chips (wrapped cleanly so no chip gets clipped on narrow screens)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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

            // Sync offset slider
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

            // Interactive synced transcript with TAP-A-WORD vocabulary cards
            if (cues.isNotEmpty()) {
                Text(
                    "النص المتزامن (\u2066${cues.size}\u2069) — اضغط أي كلمة إنجليزية لحفظها في قاموسك",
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
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "\u2066${formatMs(cue.startMs)}\u2069",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (cue.translatedText.isNotBlank()) {
                                Text(cue.translatedText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                cue.originalText.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { word ->
                                    Text(
                                        text = word,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDecoration = TextDecoration.Underline
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { viewModel.lookupWord(word) }
                                            .padding(horizontal = 2.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Export section (2x2 grid + MP4 burn-in info button)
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
            OutlinedButton(
                onClick = { showMp4InfoDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.MovieCreation, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("دمج الترجمة داخل فيديو MP4", maxLines = 1)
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
