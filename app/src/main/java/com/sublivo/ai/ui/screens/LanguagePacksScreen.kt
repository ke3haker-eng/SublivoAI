package com.sublivo.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.sublivo.ai.data.model.PackCategory
import com.sublivo.ai.data.model.PackInstallStatus
import com.sublivo.ai.ui.components.MascotMood
import com.sublivo.ai.ui.components.SublivoMascot
import com.sublivo.ai.viewmodel.LanguagePackViewModel

@Composable
fun LanguagePacksScreen(
    viewModel: LanguagePackViewModel = hiltViewModel()
) {
    val packs by viewModel.packs.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val category by viewModel.selectedCategory.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val previouslyInstalled = remember { mutableStateOf(packs.filter { it.status == PackInstallStatus.INSTALLED }.map { it.id }.toSet()) }

    LaunchedEffect(packs) {
        val currentInstalled = packs.filter { it.status == PackInstallStatus.INSTALLED }
        val newlyInstalled = currentInstalled.firstOrNull { it.id !in previouslyInstalled.value }
        if (newlyInstalled != null && previouslyInstalled.value.isNotEmpty()) {
            snackbarHostState.showSnackbar("تم تنزيل وتثبيت: ${newlyInstalled.nameAr} ✓")
        }
        previouslyInstalled.value = currentInstalled.map { it.id }.toSet()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val anyDownloading = packs.any { it.status == PackInstallStatus.DOWNLOADING || it.status == PackInstallStatus.VERIFYING }
                val anyError = packs.any { !it.errorMessage.isNullOrBlank() }
                val headerMood = when {
                    anyError -> MascotMood.ALERT
                    anyDownloading -> MascotMood.SCANNING
                    else -> MascotMood.HAPPY
                }
                SublivoMascot(mood = headerMood, size = 68.dp, isArabic = true)
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text("حزم اللغات ونماذج الذكاء الاصطناعي", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "المساحة المتاحة: \u2066${viewModel.freeStorageMb} MB\u2069",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("ابحث عن لغة أو نموذج...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PackCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { viewModel.setCategory(cat) },
                        label = { Text(cat.labelAr) }
                    )
                }
            }
        }

        if (packs.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (category == PackCategory.LANGUAGE_DETECTION && query.isBlank()) {
                            Text(
                                "أداة كشف اللغة مدمجة تلقائياً",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "التطبيق يحتوي مسبقاً على محرك Google ML Kit Language ID المدمج ولا يحتاج إلى تنزيل حزمة منفصلة لكشف لغة النص أو الترجمة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "لا توجد حزم مطابقة للبحث",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "جرّب مسح نص البحث أو اختيار تبويب الكل.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        items(packs, key = { it.id }) { pack ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(pack.nameAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${pack.category.labelAr} • \u2066${pack.fileSizeMb} MB\u2069 • \u2066${if (pack.version.firstOrNull()?.isDigit() == true) "v${pack.version}" else pack.version}\u2069",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        when (pack.status) {
                            PackInstallStatus.INSTALLED -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("✓ مثبّت وجاهز", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    IconButton(onClick = { viewModel.removePack(pack) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                                    }
                                }
                            }
                            PackInstallStatus.DOWNLOADING, PackInstallStatus.VERIFYING -> {
                                IconButton(onClick = { viewModel.cancelDownload(pack) }) {
                                    Icon(Icons.Default.Pause, contentDescription = "Pause")
                                }
                            }
                            else -> {
                                Button(onClick = { viewModel.downloadPack(pack) }) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Text("تنزيل")
                                }
                            }
                        }
                    }

                    if (pack.status == PackInstallStatus.DOWNLOADING || pack.status == PackInstallStatus.VERIFYING) {
                        Spacer(Modifier.height(8.dp))
                        if (pack.isMlKitManaged) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "جاري التنزيل من Google ML Kit... قد يستغرق دقيقة حسب سرعة الإنترنت",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { (pack.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (pack.status == PackInstallStatus.VERIFYING) (pack.errorMessage ?: "جاري التحقق وفك الضغط...") else "جاري التنزيل: \u2066${pack.progressPercent}%\u2069 (يدعم الإيقاف والاستئناف)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (!pack.errorMessage.isNullOrBlank() && pack.status != PackInstallStatus.VERIFYING) {
                        Spacer(Modifier.height(6.dp))
                        Text(pack.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    }
}
