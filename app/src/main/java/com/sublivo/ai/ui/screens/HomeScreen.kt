package com.sublivo.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import android.content.Intent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.sublivo.ai.data.local.SubtitleSessionEntity
import com.sublivo.ai.data.model.ExportFormat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.data.model.LanguageCatalog
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.ui.components.LanguageDirectionDialog
import com.sublivo.ai.ui.components.MascotMood
import com.sublivo.ai.ui.components.SublivoMascot
import com.sublivo.ai.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    onOpenLive: () -> Unit,
    onOpenPacks: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsState()
    val sessions by viewModel.recentSessions.collectAsState()
    val installedCount by viewModel.installedPacksCount.collectAsState()
    val runState by viewModel.runState.collectAsState()
    val isAr = prefs.appLanguage == AppLanguage.ARABIC
    val srcLang = LanguageCatalog.findByCode(prefs.sourceLang)
    val tgtLang = LanguageCatalog.findByCode(prefs.targetLang)
    val context = LocalContext.current
    val selectedCues by viewModel.selectedSessionCues.collectAsState()
    var activeSession by remember { mutableStateOf<SubtitleSessionEntity?>(null) }
    var showLangDialog by remember { mutableStateOf(false) }

    val quickSwap = {
        val currentSrc = prefs.sourceLang
        val currentTgt = prefs.targetLang
        if (currentSrc == "auto") {
            val nextTgt = if (currentTgt == "ar") "en" else "ar"
            viewModel.updateTargetLang(nextTgt)
        } else {
            viewModel.updateSourceLang(currentTgt)
            viewModel.updateTargetLang(currentSrc)
        }
    }

    activeSession?.let { s ->
        AlertDialog(
            onDismissRequest = {
                activeSession = null
                viewModel.clearSelectedSessionCues()
            },
            title = { Text(s.title, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (selectedCues.isEmpty()) {
                        Text("لا توجد جمل محفوظة في هذه الجلسة.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        selectedCues.forEach { cue ->
                            Text(cue.translatedText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            if (cue.originalText.isNotBlank() && cue.originalText != cue.translatedText) {
                                Text(cue.originalText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        viewModel.exportSession(s.id, ExportFormat.SRT) { file ->
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/x-subrip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "مشاركة SRT"))
                            }
                        }
                    }) { Text("SRT") }
                    TextButton(onClick = {
                        viewModel.deleteSession(s.id)
                        activeSession = null
                    }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    activeSession = null
                    viewModel.clearSelectedSessionCues()
                }) { Text("إغلاق") }
            }
        )
    }

    if (showLangDialog) {
        LanguageDirectionDialog(
            sourceLangCode = prefs.sourceLang,
            targetLangCode = prefs.targetLang,
            isArabic = isAr,
            onSelectSource = { viewModel.updateSourceLang(it) },
            onSelectTarget = { viewModel.updateTargetLang(it) },
            onQuickSwap = quickSwap,
            onDismiss = { showLangDialog = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SublivoMascot(
                        mood = if (runState == SessionRunState.LISTENING) MascotMood.LISTENING else MascotMood.HAPPY,
                        size = 104.dp,
                        isArabic = isAr,
                        showBubble = true,
                        skin = prefs.mascotSkin
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isAr) "سوبليفو AI" else "Sublivo AI",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isAr) "افهم كل فيديو — ترجمة فورية فوق يوتيوب والتطبيقات" else "Understand Every Video — Live Floating Subtitles",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onOpenLive,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (runState == SessionRunState.LISTENING) {
                                if (isAr) "الجلسة المباشرة نشطة الآن" else "Live Session Active"
                            } else {
                                if (isAr) "بدء الترجمة المباشرة" else "Start Live Subtitles"
                            }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showLangDialog = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isAr) "اتجاه الترجمة (تغيير)" else "Languages (tap)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${if (isAr) srcLang.nameAr else srcLang.nameEn} → ${if (isAr) tgtLang.nameAr else tgtLang.nameEn}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = quickSwap) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = if (isAr) "عكس اتجاه الترجمة" else "Swap languages",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenPacks() },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (isAr) "الحزم المثبّتة" else "Installed Packs", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isAr) "$installedCount حزمة محلية" else "$installedCount offline packs",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onOpenPacks, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "حزم اللغات" else "Packs")
                }
                OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Tune, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "تخصيص الخط" else "Customize")
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (isAr) "تحليل قدرات الجهاز التلقائي" else "Device AI Tier",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    val p = viewModel.deviceProfile
                    Text(
                        text = if (isAr) {
                            "الذاكرة: ${p.totalRamMb}MB • الأنوية: ${p.cpuCores} • المساحة المتاحة: ${p.freeStorageMb}MB • الوضع المقترح: ${p.recommendedMode.labelAr}"
                        } else {
                            "RAM: ${p.totalRamMb}MB • Cores: ${p.cpuCores} • Free: ${p.freeStorageMb}MB • Recommended: ${p.recommendedMode.labelEn}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Text(
                text = if (isAr) "الجلسات الأخيرة" else "Recent Sessions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (sessions.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (isAr) "لا توجد جلسات محفوظة بعد. ابدأ الترجمة المباشرة أو اختر فيديو من المعرض." else "No saved sessions yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(sessions.take(8), key = { it.id }) { session ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            activeSession = session
                            viewModel.loadSessionCues(session.id)
                        }
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(session.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${session.sourceLang} → ${session.targetLang} • ${session.cueCount} cues",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
