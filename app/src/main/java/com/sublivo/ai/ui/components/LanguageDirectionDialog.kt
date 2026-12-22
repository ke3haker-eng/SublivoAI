package com.sublivo.ai.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sublivo.ai.data.model.LanguageCatalog

/**
 * Compact interactive bar showing current source -> target language with a 1-tap swap button
 * and tap-to-open full language selector dialog (including Auto-Detect).
 */
@Composable
fun LanguageDirectionBar(
    sourceLangCode: String,
    targetLangCode: String,
    isArabic: Boolean,
    onOpenPicker: () -> Unit,
    onQuickSwap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val src = LanguageCatalog.findByCode(sourceLangCode)
    val tgt = LanguageCatalog.findByCode(targetLangCode)
    val srcLabel = if (isArabic) src.nameAr else src.nameEn
    val tgtLabel = if (isArabic) tgt.nameAr else tgt.nameEn

    Surface(
        onClick = onOpenPicker,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isArabic) "اتجاه الترجمة (اضغط للتغيير)" else "Languages (tap to change)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$srcLabel ← $tgtLabel",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onQuickSwap) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = if (isArabic) "عكس اتجاه الترجمة" else "Swap languages",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Full language selector dialog supporting Auto-Detect (auto), Arabic, English,
 * and all supported target languages plus 1-tap swap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageDirectionDialog(
    sourceLangCode: String,
    targetLangCode: String,
    isArabic: Boolean,
    onSelectSource: (String) -> Unit,
    onSelectTarget: (String) -> Unit,
    onQuickSwap: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isArabic) "لغة الكلام والترجمة" else "Speech & Translation Languages",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onQuickSwap) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = if (isArabic) "تبديل" else "Swap",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isArabic) "لغة الكلام (المصدر):" else "Spoken Language (Source):",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LanguageCatalog.ALL.forEach { lang ->
                        FilterChip(
                            selected = sourceLangCode.equals(lang.code, ignoreCase = true),
                            onClick = { onSelectSource(lang.code) },
                            label = { Text(if (isArabic) lang.nameAr else lang.nameEn) }
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isArabic) "لغة الترجمة (الهدف):" else "Subtitle Language (Target):",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LanguageCatalog.TARGET_LANGUAGES.forEach { lang ->
                        FilterChip(
                            selected = targetLangCode.equals(lang.code, ignoreCase = true),
                            onClick = { onSelectTarget(lang.code) },
                            label = { Text(if (isArabic) lang.nameAr else lang.nameEn) }
                        )
                    }
                }

                if (sourceLangCode == "ar" && targetLangCode == "en") {
                    Text(
                        text = if (isArabic) {
                            "نصيحة: للترجمة الفورية من العربية إلى الإنجليزية، استخدم محرك «Android مباشر (فوري)»."
                        } else {
                            "Tip: For Arabic → English live speech, use the Android Live engine."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(if (isArabic) "تم" else "Done")
            }
        },
        dismissButton = {
            TextButton(onClick = onQuickSwap) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (isArabic) "عكس الاتجاه" else "Swap")
            }
        }
    )
}
