package com.sublivo.ai.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.data.model.CaptureMode
import com.sublivo.ai.data.model.RecognitionEngineType
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.service.FloatingOverlayService
import com.sublivo.ai.service.SubtitleForegroundService
import com.sublivo.ai.ui.components.LanguageDirectionBar
import com.sublivo.ai.ui.components.LanguageDirectionDialog
import com.sublivo.ai.ui.components.MascotMood
import com.sublivo.ai.ui.components.SublivoMascot
import com.sublivo.ai.viewmodel.LiveSubtitleViewModel

@Composable
fun LiveSubtitlesScreen(
    viewModel: LiveSubtitleViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val runState by viewModel.runState.collectAsState()
    val cues by viewModel.liveCues.collectAsState()
    val notice by viewModel.engineNotice.collectAsState()
    val dbfs by viewModel.audioLevelDbfs.collectAsState()
    val overlayState by viewModel.overlayState.collectAsState()
    val testResult by viewModel.testTranslationResult.collectAsState()
    val isAr = prefs.appLanguage == AppLanguage.ARABIC
    val isSpeech by viewModel.isSpeechDetected.collectAsState()
    var testText by remember { mutableStateOf("Hello, welcome to this video tutorial!") }
    var showLangDialog by remember { mutableStateOf(false) }
    val quickSwap = {
        val currentSrc = prefs.sourceLang
        val currentTgt = prefs.targetLang
        if (currentSrc == "auto") {
            viewModel.setTargetLang(if (currentTgt == "ar") "en" else "ar")
        } else {
            viewModel.setSourceLang(currentTgt)
            viewModel.setTargetLang(currentSrc)
        }
    }
    if (showLangDialog) {
        LanguageDirectionDialog(
            sourceLangCode = prefs.sourceLang,
            targetLangCode = prefs.targetLang,
            isArabic = isAr,
            onSelectSource = { viewModel.setSourceLang(it) },
            onSelectTarget = { viewModel.setTargetLang(it) },
            onQuickSwap = quickSwap,
            onDismiss = { showLangDialog = false }
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val intent = Intent(context, SubtitleForegroundService::class.java).apply {
                action = SubtitleForegroundService.ACTION_START_MIC
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val intent = Intent(context, SubtitleForegroundService::class.java).apply {
                action = SubtitleForegroundService.ACTION_START_PLAYBACK
                putExtra(SubtitleForegroundService.EXTRA_RESULT_CODE, res.resultCode)
                putExtra(SubtitleForegroundService.EXTRA_DATA_INTENT, res.data)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val mascotMood = when {
                !notice.isNullOrBlank() -> MascotMood.ALERT
                runState == SessionRunState.LISTENING && isSpeech -> MascotMood.TRANSLATING
                runState == SessionRunState.LISTENING -> MascotMood.LISTENING
                else -> MascotMood.SLEEPING
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SublivoMascot(mood = mascotMood, size = 76.dp, isArabic = isAr, showBubble = false, audioLevelDbfs = dbfs, skin = prefs.mascotSkin)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isAr) "الترجمة المباشرة" else "Live Subtitles",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (isAr) "شغّل يوتيوب أو أي تطبيق متوافق، ثم اضغط بدء الاستماع." else "Play YouTube or any compatible app, then tap Start Listening.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            LanguageDirectionBar(
                sourceLangCode = prefs.sourceLang,
                targetLangCode = prefs.targetLang,
                isArabic = isAr,
                onOpenPicker = { showLangDialog = true },
                onQuickSwap = quickSwap
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.captureMode == CaptureMode.PLAYBACK_CAPTURE,
                        onClick = { viewModel.setCaptureMode(CaptureMode.PLAYBACK_CAPTURE) },
                        label = { Text(if (isAr) "صوت التطبيقات" else "App Audio") }
                    )
                    FilterChip(
                        selected = prefs.captureMode == CaptureMode.MICROPHONE_FALLBACK,
                        onClick = { viewModel.setCaptureMode(CaptureMode.MICROPHONE_FALLBACK) },
                        label = { Text(if (isAr) "الميكروفون (بديل)" else "Mic Fallback") }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.recognitionEngine == RecognitionEngineType.ANDROID_SPEECH,
                        onClick = {
                            viewModel.setRecognitionEngine(RecognitionEngineType.ANDROID_SPEECH)
                            viewModel.setCaptureMode(CaptureMode.MICROPHONE_FALLBACK)
                        },
                        label = { Text(if (isAr) "Android مباشر (فوري)" else "Android Live") }
                    )
                    FilterChip(
                        selected = prefs.recognitionEngine == RecognitionEngineType.SHERPA_ONNX,
                        onClick = { viewModel.setRecognitionEngine(RecognitionEngineType.SHERPA_ONNX) },
                        label = { Text(if (isAr) "Sherpa-ONNX (أوفلاين)" else "Sherpa-ONNX") }
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (runState == SessionRunState.LISTENING) {
                                    context.startService(
                                        Intent(context, SubtitleForegroundService::class.java).apply {
                                            action = SubtitleForegroundService.ACTION_STOP
                                        }
                                    )
                                } else {
                                    if (prefs.captureMode == CaptureMode.PLAYBACK_CAPTURE && prefs.recognitionEngine != RecognitionEngineType.ANDROID_SPEECH) {
                                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                                    } else {
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (runState == SessionRunState.LISTENING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                if (runState == SessionRunState.LISTENING) Icons.Default.Stop
                                else if (prefs.captureMode == CaptureMode.MICROPHONE_FALLBACK) Icons.Default.Mic
                                else Icons.Default.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (runState == SessionRunState.LISTENING) {
                                    if (isAr) "إيقاف" else "Stop"
                                } else {
                                    if (isAr) "بدء الاستماع" else "Start"
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (!Settings.canDrawOverlays(context)) {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                } else {
                                    val action = if (overlayState.isVisible) FloatingOverlayService.ACTION_HIDE else FloatingOverlayService.ACTION_SHOW
                                    ContextCompat.startForegroundService(
                                        context,
                                        Intent(context, FloatingOverlayService::class.java).apply { this.action = action }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Layers, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (overlayState.isVisible) {
                                    if (isAr) "إخفاء العائمة" else "Hide Overlay"
                                } else {
                                    if (isAr) "إظهار العائمة" else "Show Overlay"
                                }
                            )
                        }
                    }

                    val level = ((dbfs + 96f) / 96f).coerceIn(0f, 1f)
                    Text(
                        text = if (isAr) "مستوى الصوت: \u2066${dbfs.toInt()} dBFS\u2069" else "Audio level: ${dbfs.toInt()} dBFS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth())

                    if (!notice.isNullOrBlank()) {
                        Text(
                            text = notice!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (notice!!.contains("AudioPlaybackCapture") || notice!!.contains("التقاط صوت")) {
                            OutlinedButton(onClick = { viewModel.setCaptureMode(CaptureMode.MICROPHONE_FALLBACK) }) {
                                Text(if (isAr) "التبديل لوضع الميكروفون البديل" else "Switch to Mic Fallback")
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (isAr) "مزامنة الترجمة: \u2066${prefs.syncDelayMs} ms\u2069" else "Sync delay: ${prefs.syncDelayMs} ms",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = prefs.syncDelayMs.toFloat(),
                        onValueChange = { viewModel.setSyncDelay(it.toLong()) },
                        valueRange = -3000f..3000f
                    )
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isAr) "اختبار سريع لمحرك الترجمة (ML Kit / Proxy)" else "Quick Translation Engine Test",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = testText,
                            onValueChange = { testText = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            textStyle = TextStyle(textDirection = TextDirection.Ltr)
                        )
                    }
                    Button(onClick = { viewModel.testQuickTranslation(testText) }) {
                        Icon(Icons.Default.Translate, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "ترجمة وإرسال للعائمة" else "Translate & Preview")
                    }
                    if (!testResult.isNullOrBlank()) {
                        Text(testResult!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Text(
                if (isAr) "النص المباشر (${cues.size})" else "Live Transcript (${cues.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        items(cues.reversed()) { cue ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp).fillMaxWidth()) {
                    Text(cue.translatedText, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(cue.originalText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
