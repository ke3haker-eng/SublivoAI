package com.sublivo.ai.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("الإعدادات واستوديو الترجمة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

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
                if (vocab.isNotEmpty()) {
                    Text("بطاقات المفردات المحفوظة: ${vocab.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
