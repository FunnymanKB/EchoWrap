package com.echowrap.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.echowrap.app.data.prefs.AccentPreset
import com.echowrap.app.data.prefs.ThemePreset
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.ui.SystemStatus
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    config: TrackerConfig,
    systemStatus: SystemStatus,
    installedMusicPackages: Set<String>,
    onUpdateDisplayName: (String) -> Unit,
    onSelectTheme: (ThemePreset) -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onToggleTracking: (Boolean) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onReconnectMonitor: () -> Unit,
    onChangeMinSeconds: (Int) -> Unit,
    onChangeMinPercent: (Int) -> Unit,
    onToggleWhitelistOnly: (Boolean) -> Unit,
    onTogglePackage: (String, Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearHistory: () -> Unit
) {
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }
    var nameDraft by remember(config.displayName) { mutableStateOf(config.displayName) }

    val allKnownPackages = remember(config, installedMusicPackages) {
        (installedMusicPackages + config.discoveredPackages + config.allowedPackages)
            .distinct()
            .sortedBy { FormatUtils.resolveAppLabel(context, it) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(EchoColors.BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = EchoColors.TextPrimary
            )
        }

        item {
            SettingsCard(title = "Your Profile Name") {
                Text(
                    text = "Used on your greeting and Wrapped opener (\"Buckle up, ${nameDraft.trim().ifEmpty { "Listener" }}\")",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { if (it.length <= 40) nameDraft = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Your name") },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EchoColors.AccentGreen,
                            unfocusedBorderColor = EchoColors.BorderSubtle
                        )
                    )
                    Button(
                        onClick = { onUpdateDisplayName(nameDraft.trim()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EchoColors.AccentGreen,
                            contentColor = EchoColors.OnAccent
                        )
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Theme & Color Studio") {
                Text(
                    text = "Background Theme",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.TextSecondary
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = config.themePreset == preset,
                            onClick = { onSelectTheme(preset) },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EchoColors.AccentGreen,
                                selectedLabelColor = EchoColors.OnAccent
                            )
                        )
                    }
                }

                Text(
                    text = "Accent Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccentPreset.entries.forEach { preset ->
                        val isSelected = config.accentPreset == preset
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(preset.hex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 0.dp,
                                    color = if (isSelected) EchoColors.TextPrimary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onSelectAccent(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = preset.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsCard(title = "24/7 Huawei Background Monitor") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Music Monitoring", style = MaterialTheme.typography.titleMedium, color = EchoColors.TextPrimary)
                        Text(
                            "Event-driven MediaSession listener (zero polling)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EchoColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.trackingEnabled,
                        onCheckedChange = onToggleTracking,
                        colors = SwitchDefaults.colors(checkedTrackColor = EchoColors.AccentGreen)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Silent Keep-Alive Notification", style = MaterialTheme.typography.titleMedium, color = EchoColors.TextPrimary)
                        Text(
                            "Prevents Huawei EMUI from killing the monitor overnight",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EchoColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.keepAliveMonitor,
                        onCheckedChange = onToggleKeepAlive,
                        colors = SwitchDefaults.colors(checkedTrackColor = EchoColors.AccentGreen)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (systemStatus.listenerConnected) "Listener Status: Connected" else "Listener Status: Disconnected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (systemStatus.listenerConnected) EchoColors.AccentMint else EchoColors.AccentCoral
                    )
                    TextButton(onClick = onReconnectMonitor) {
                        Text("Reconnect Now")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Minimum Length Rule") {
                Text(
                    text = "Songs are only recorded once you listen past ${config.minPlaySeconds}s OR ${config.minPlayPercent}% of their length (whichever comes first). Pausing never resets progress.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary
                )

                Text(
                    text = "Minimum Seconds: ${config.minPlaySeconds}s",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentMint
                )
                Slider(
                    value = config.minPlaySeconds.toFloat(),
                    onValueChange = { onChangeMinSeconds(it.roundToInt()) },
                    valueRange = 10f..90f,
                    colors = SliderDefaults.colors(
                        thumbColor = EchoColors.AccentGreen,
                        activeTrackColor = EchoColors.AccentGreen
                    )
                )

                Text(
                    text = "Minimum Track %: ${config.minPlayPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentCyan
                )
                Slider(
                    value = config.minPlayPercent.toFloat(),
                    onValueChange = { onChangeMinPercent(it.roundToInt()) },
                    valueRange = 25f..80f,
                    colors = SliderDefaults.colors(
                        thumbColor = EchoColors.AccentCyan,
                        activeTrackColor = EchoColors.AccentCyan
                    )
                )
            }
        }

        item {
            SettingsCard(title = "Music Players Filter") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Strict Whitelist Mode", style = MaterialTheme.typography.titleMedium, color = EchoColors.TextPrimary)
                        Text(
                            "Only monitor apps toggled ON below",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EchoColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.whitelistOnly,
                        onCheckedChange = onToggleWhitelistOnly,
                        colors = SwitchDefaults.colors(checkedTrackColor = EchoColors.AccentGreen)
                    )
                }

                if (allKnownPackages.isEmpty()) {
                    Text(
                        text = "Play a song in your music app and it will appear here so you can toggle it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EchoColors.TextSecondary
                    )
                } else {
                    allKnownPackages.forEach { pkg ->
                        val label = remember(pkg) { FormatUtils.resolveAppLabel(context, pkg) }
                        val tracked = config.shouldTrackPackage(pkg)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = EchoColors.TextPrimary)
                                Text(
                                    pkg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EchoColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = tracked,
                                onCheckedChange = { onTogglePackage(pkg, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = EchoColors.AccentGreen)
                            )
                        }
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Permissions & Battery") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (systemStatus.notificationAccessGranted) "Notification Access: Granted" else "Notification Access: Missing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (systemStatus.notificationAccessGranted) EchoColors.AccentMint else EchoColors.AccentAmber
                    )
                    TextButton(onClick = onOpenNotificationSettings) {
                        Text("Open")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (systemStatus.ignoringBatteryOptimizations) "Battery Optimization: Unrestricted" else "Battery Optimization: Restricted",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (systemStatus.ignoringBatteryOptimizations) EchoColors.AccentMint else EchoColors.AccentAmber
                    )
                    TextButton(onClick = onRequestBatteryOptimization) {
                        Text("Configure")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Offline Backup & Data") {
                Text(
                    text = "Export your entire listening history to a local JSON file, or import & merge from another device — 100% offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onExportBackup,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EchoColors.AccentGreen,
                            contentColor = EchoColors.OnAccent
                        )
                    ) {
                        Text("Export JSON", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onImportBackup) {
                        Text("Import & Merge")
                    }
                }

                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { showClearDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EchoColors.AccentCoral)
                ) {
                    Text("Clear All History")
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Listening History?") },
            text = { Text("This deletes all local tracks and play counts from EchoWrap. Export a JSON backup first if you want a copy.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    }
                ) {
                    Text("Delete", color = EchoColors.AccentCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .border(1.dp, EchoColors.BorderSubtle, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = EchoColors.TextPrimary
        )
        content()
    }
}
