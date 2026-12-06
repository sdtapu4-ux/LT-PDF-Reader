package com.example.feature.settings

import android.text.format.Formatter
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.datastore.AppPreferences
import com.example.design.DevicePerformanceAdvisor
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.filemanagement.VaultStorageInfo
import com.example.ui.theme.AnimationProfile
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onManageFolders: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs by container.preferences.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val recommendedProfile = remember { DevicePerformanceAdvisor.recommendedProfile(context) }
    var storageInfo by remember { mutableStateOf(VaultStorageInfo(0, 0, 0, 0)) }

    LaunchedEffect(Unit) {
        storageInfo = container.fileManager.getStorageInfo()
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "Settings & Performance",
                    subtitle = "Liquid Glass Motion Profiles & Offline Privacy",
                    onBack = onBack
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(accentColor = CyanGlow) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Liquid Glass Animation Profile", style = MaterialTheme.typography.titleMedium)
                            GlassBadge(text = "Rec: ${recommendedProfile.label}", color = EmeraldSuccess)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        AnimationProfile.entries.forEach { profile ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = prefs.animationProfile == profile,
                                    onClick = {
                                        scope.launch { container.preferences.setAnimationProfile(profile) }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        profile.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    GlassCard(accentColor = ElectricBlue) {
                        Text("Appearance & Reader Preferences", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingSwitchRow(
                            title = "Midnight Liquid Glass Dark Theme",
                            checked = prefs.darkTheme,
                            onCheckedChange = { scope.launch { container.preferences.setDarkTheme(it) } }
                        )
                        SettingSwitchRow(
                            title = "Material You Dynamic Color",
                            checked = prefs.dynamicColor,
                            onCheckedChange = { scope.launch { container.preferences.setDynamicColor(it) } }
                        )
                        SettingSwitchRow(
                            title = "Continuous Vertical Scrolling Default",
                            checked = prefs.continuousReading,
                            onCheckedChange = { scope.launch { container.preferences.setContinuousReading(it) } }
                        )
                        SettingSwitchRow(
                            title = "Editor Autosave to Local Database",
                            checked = prefs.autosaveEnabled,
                            onCheckedChange = { scope.launch { container.preferences.setAutosaveEnabled(it) } }
                        )
                    }
                }

                item {
                    GlassCard(accentColor = CyanGlow) {
                        Text("Automatic PDF Discovery", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingSwitchRow(
                            title = "Background Library Sync (WorkManager)",
                            checked = prefs.autoBackgroundRefresh,
                            onCheckedChange = { enabled ->
                                scope.launch { container.preferences.setAutoBackgroundRefresh(enabled) }
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onManageFolders,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_manage_folders_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Text(" Folders")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val res = container.discoveryEngine.scanAllNow(inspectMetadataLimit = 80)
                                        storageInfo = container.fileManager.getStorageInfo()
                                        snackbarHostState.showSnackbar("Scanned library: ${res.pdfsDiscovered} PDFs indexed.")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_scan_now_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Text(" Scan Now")
                            }
                        }
                    }
                }

                item {
                    GlassCard(accentColor = VioletAccent) {
                        Text("Storage & Cache Management", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Vault Files: ${storageInfo.documentCount} (${Formatter.formatShortFileSize(context, storageInfo.usedBytes)})",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Temp Cache: ${Formatter.formatShortFileSize(context, storageInfo.cacheBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            scope.launch {
                                container.fileManager.cleanupTempFiles(maxAgeMs = 0L)
                                container.pageCache.evictAll()
                                storageInfo = container.fileManager.getStorageInfo()
                                snackbarHostState.showSnackbar("Cleared temporary cache & bitmap LRU cache.")
                            }
                        }) {
                            Icon(Icons.Default.CleaningServices, null)
                            Text(" Clean Temporary Cache")
                        }
                    }
                }

                item {
                    GlassCard(accentColor = EmeraldSuccess) {
                        Text("About LT PDF Reader", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Developer: LT Tapu Sutradhar", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Package: com.lt.pdfreader • Architecture: Offline-First MVVM + Clean Architecture + Room + DataStore + PDFBox-Android + ML Kit + Tesseract4Android.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Privacy Guarantee: No account required, no background analytics, no cloud uploads. Documents remain strictly on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldSuccess
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
