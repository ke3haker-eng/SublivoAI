package com.sublivo.ai.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.sublivo.ai.BuildConfig
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.data.model.AppThemeMode
import com.sublivo.ai.data.model.MascotDoubleTapAction
import com.sublivo.ai.data.model.MascotSkin
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.ui.components.SubtitlePreviewCard
import com.sublivo.ai.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by viewModel.preferences.collectAsState()
    val presets by viewModel.presets.collectAsState()
    val style = prefs.subtitleStyle
    val mascot = prefs.mascotSettings
    var presetName by remember { mutableStateOf("") }
    var proxyUrl by remember(prefs.onlineProxyUrl) { mutableStateOf(prefs.onlineProxyUrl) }
    val vocab by viewModel.vocabularyList.collectAsState()
    val glossary by viewModel.glossaryList.collectAsState()
    var gTerm by remember { mutableStateOf("") }
    var gPref by remember { mutableStateOf("") }
    var vocabQuery by remember { mutableStateOf("") }
    var revealedWordId by remember { mutableStateOf<Long?>(null) }

    // Refresh permission statuses automatically whenever user returns from Android Settings
    var permTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permTick++ }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permTick++ }

    val overlayGranted = remember(permTick) { Settings.canDrawOverlays(context) }
    val micGranted = remember(permTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(permTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val batteryIgnored = remember(permTick) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("الإعدادات واستوديو الترجمة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        // Direct Permissions & Background Stability Center
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الصلاحيات واستقرار الخلفية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "اضغط على أي صلاحية للانتقال مباشرة إلى شاشتها في النظام وتفعيلها.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PermissionActionRow(
                    title = "الظهور فوق التطبيقات الأخرى",
                    subtitle = "مطلوبة لعرض الترجمة العائمة فوق يوتيوب",
                    granted = overlayGranted,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }
                )
                PermissionActionRow(
                    title = "إذن الميكروفون",
                    subtitle = "مطلوب لالتقاط الصوت بالوضع البديل",
                    granted = micGranted,
                    onClick = {
                        if (!micGranted) micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        else openAppDetails(context)
                    }
                )
                PermissionActionRow(
                    title = "إذن الإشعارات",
                    subtitle = "مطلوب لبقاء خدمة الترجمة شغّالة بالخلفية",
                    granted = notifGranted,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                )
                            }
                        }
                    }
                )
                PermissionActionRow(
                    title = "استثناء من توفير البطارية",
                    subtitle = "يمنع Xiaomi/Samsung من إيقاف العائمة تلقائياً",
                    granted = batteryIgnored,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }.onFailure {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    }
                )
                OutlinedButton(
                    onClick = { openAppDetails(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("فتح إعدادات التطبيق الكاملة (التشغيل التلقائي)")
                }
            }
        }

        // Speech Recognition Speed & Accuracy Controls
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("دقة وسرعة استقبال الصوت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("اللهجة العربية لمحرك Android:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "ar-SA" to "السعودية",
                        "ar-EG" to "المصرية",
                        "ar-JO" to "الشامية",
                        "ar-AE" to "الإماراتية",
                        "ar-MA" to "المغربية"
                    ).forEach { (tag, label) ->
                        FilterChip(
                            selected = prefs.arabicDialectTag == tag,
                            onClick = { viewModel.setArabicDialect(tag) },
                            label = { Text(label) }
                        )
                    }
                }
                SettingSwitchRow(
                    label = "تفضيل التعرف الصوتي المحلي (Offline) في Android",
                    checked = prefs.preferOfflineSpeech,
                    onCheckedChange = { viewModel.setPreferOfflineSpeech(it) }
                )
                OutlinedButton(
                    onClick = { openOfflineSpeechSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تنزيل حزم الكلام الأوفلاين (Google Speech)")
                }
                SettingSwitchRow(
                    label = "تنظيف الكلمات المكررة تلقائياً قبل الترجمة",
                    checked = prefs.cleanDuplicateWords,
                    onCheckedChange = { viewModel.setCleanDuplicateWords(it) }
                )
            }
        }

        // Live Subtitle Preview Studio
        SubtitlePreviewCard(style = style)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تخصيص مظهر الترجمة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Text("حجم الخط المترجم: ${style.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.fontSizeSp,
                    onValueChange = { viewModel.updateStyle(style.copy(fontSizeSp = it)) },
                    valueRange = 12f..34f
                )

                Text("عدد الأسطر المعروضة: ${style.maxLines}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.maxLines.toFloat(),
                    onValueChange = { viewModel.updateStyle(style.copy(maxLines = it.roundToInt().coerceIn(2, 5))) },
                    valueRange = 2f..5f,
                    steps = 2
                )

                Text("شفافية الخلفية: ${(style.backgroundOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.backgroundOpacity,
                    onValueChange = { viewModel.updateStyle(style.copy(backgroundOpacity = it)) },
                    valueRange = 0f..1f
                )

                Text("عرض النافذة: ${(style.widthFraction * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.widthFraction,
                    onValueChange = { viewModel.updateStyle(style.copy(widthFraction = it)) },
                    valueRange = 0.6f..1.0f
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtitleDisplayMode.entries.forEach { m ->
                        FilterChip(
                            selected = style.displayMode == m,
                            onClick = { viewModel.updateStyle(style.copy(displayMode = m)) },
                            label = { Text(m.labelAr) }
                        )
                    }
                }

                SettingSwitchRow(
                    label = "خط عريض (Bold)",
                    checked = style.isBold,
                    onCheckedChange = { viewModel.updateStyle(style.copy(isBold = it)) }
                )

                SettingSwitchRow(
                    label = "عرض آخر الكلام تلقائياً (منع نقاط الاختصار في النهاية)",
                    checked = mascot.rollingTextEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(rollingTextEnabled = it)) }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("اسم النمط") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Button(onClick = {
                        viewModel.savePreset(presetName, style)
                        presetName = ""
                    }) { Text("حفظ") }
                }

                if (presets.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.take(3).forEach { p ->
                            OutlinedButton(onClick = { viewModel.applyPreset(p) }) {
                                Text(p.name)
                            }
                        }
                    }
                }
            }
        }

        // Interactive Mascot Companion Settings
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تخصيص وتفاعل الشخصية (سوبليفو)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Text("مظهر هالة الشخصية", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MascotSkin.entries.forEach { skin ->
                        FilterChip(
                            selected = prefs.mascotSkin == skin,
                            onClick = { viewModel.setMascotSkin(skin) },
                            label = { Text(skin.labelAr) }
                        )
                    }
                }

                Text("حجم الشخصية العائمة: ${(mascot.sizeScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = mascot.sizeScale,
                    onValueChange = { viewModel.updateMascotSettings(mascot.copy(sizeScale = it)) },
                    valueRange = 0.75f..1.5f
                )

                Text("إجراء النقرة المزدوجة على الشخصية", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MascotDoubleTapAction.entries.forEach { action ->
                        FilterChip(
                            selected = mascot.doubleTapAction == action,
                            onClick = { viewModel.updateMascotSettings(mascot.copy(doubleTapAction = action)) },
                            label = { Text(action.labelAr) }
                        )
                    }
                }

                SettingSwitchRow(
                    label = "الالتصاق المغناطيسي بالحواف عند الإفلات",
                    checked = mascot.edgeSnapEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(edgeSnapEnabled = it)) }
                )
                SettingSwitchRow(
                    label = "حركة التنفّس والطفو الهادئة",
                    checked = mascot.idleBreathingEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(idleBreathingEnabled = it)) }
                )
                SettingSwitchRow(
                    label = "تأثير «حمل الشخصية» عند الضغط والسحب",
                    checked = mascot.liftEffectEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(liftEffectEnabled = it)) }
                )
                SettingSwitchRow(
                    label = "فقاعات التلميح القصيرة فوق الشخصية",
                    checked = mascot.bubbleTipsEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(bubbleTipsEnabled = it)) }
                )
                SettingSwitchRow(
                    label = "وضع النعاس (zZz) بعد السكون الطويل",
                    checked = mascot.sleepModeEnabled,
                    onCheckedChange = { viewModel.updateMascotSettings(mascot.copy(sleepModeEnabled = it)) }
                )
            }
        }

        // Saved Vocabulary Flashcards Manager
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("بطاقات المفردات المحفوظة (${vocab.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (vocab.isEmpty()) {
                    Text(
                        "انقر على أي كلمة داخل الترجمة في تبويب (فيديو) لحفظها هنا ومراجعتها كبطاقات تعليمية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    OutlinedTextField(
                        value = vocabQuery,
                        onValueChange = { vocabQuery = it },
                        label = { Text("ابحث في مفرداتك...") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    val filtered = vocab.filter {
                        vocabQuery.isBlank() ||
                            it.sourceWord.contains(vocabQuery, ignoreCase = true) ||
                            it.translatedWord.contains(vocabQuery, ignoreCase = true)
                    }
                    filtered.take(20).forEach { entry ->
                        val isRevealed = revealedWordId == entry.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { revealedWordId = if (isRevealed) null else entry.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.sourceWord, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (isRevealed) entry.translatedWord else "اضغط لإظهار المعنى",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isRevealed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(onClick = { viewModel.deleteVocabulary(entry.id) }) {
                                    Text("حذف")
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val text = vocab.joinToString("\n") { "${it.sourceWord} = ${it.translatedWord}" }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, "تصدير مفردات سوبليفو"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("تصدير ومشاركة كل المفردات (TXT)")
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("اللغة والمظهر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = prefs.appLanguage == lang,
                            onClick = { viewModel.setAppLanguage(lang) },
                            label = { Text(lang.displayNameAr) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.labelAr) }
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الترجمة السحابية (HTTPS Proxy آمن)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = proxyUrl,
                    onValueChange = { proxyUrl = it },
                    label = { Text("https://your-proxy.example/translate") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(onClick = { viewModel.setOnlineProxyUrl(proxyUrl) }) { Text("حفظ الرابط") }
                Text(
                    "لا تُحفظ أي مفاتيح API خاصة داخل التطبيق (APK). استخدم Proxy آمن أو اعتمد على ML Kit المحلي.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("قاموس المصطلحات المخصص (${glossary.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = gTerm, onValueChange = { gTerm = it }, label = { Text("الكلمة الأصلية") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = gPref, onValueChange = { gPref = it }, label = { Text("الترجمة المعتمدة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { viewModel.addGlossary(gTerm, gPref); gTerm = ""; gPref = "" }) { Text("إضافة للقاموس") }
                glossary.take(5).forEach { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("${entry.sourceTerm} → ${entry.preferredTranslation}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { viewModel.deleteGlossary(entry.id) }) { Text("حذف") }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الخصوصية والبيانات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                SettingSwitchRow(
                    label = "حفظ سجل الترجمات محلياً",
                    checked = prefs.saveHistoryLocally,
                    onCheckedChange = { viewModel.setSaveHistory(it) }
                )
                OutlinedButton(onClick = { viewModel.setMascotGuideSeen(false) }) {
                    Text("إعادة الجولة التفاعلية مع سوبليفو")
                }
                OutlinedButton(onClick = { viewModel.clearAllHistory() }) {
                    Text("حذف جميع الجلسات المحفوظة", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Sublivo AI v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) — Understand Every Video.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onClick) {
            Text(
                text = if (granted) "مفعّلة ✓" else "تفعيل الآن",
                color = if (granted) Color(0xFF00D4AA) else MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun openOfflineSpeechSettings(context: Context) {
    val intents = listOf(
        Intent("com.android.settings.VOICE_INPUT_SETTINGS"),
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
        Intent(Settings.ACTION_LOCALE_SETTINGS)
    )
    for (intent in intents) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}

private fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
