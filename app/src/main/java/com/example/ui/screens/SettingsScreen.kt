package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.DeviceInfo
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.data.model.FontScaleOption
import com.example.data.model.ThemeMode
import com.example.data.model.UserSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    selectedModelName: String,
    conversationCount: Int,
    messageCount: Int,
    cacheBytes: Long,
    legacyModelsBytes: Long,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectFontScale: (FontScaleOption) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleEnterToSend: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleShowStats: (Boolean) -> Unit,
    onSaveFreeImageKey: (String) -> Unit,
    onClearMediaCache: () -> Unit,
    onClearLegacyModels: () -> Unit,
    onClearChatHistory: () -> Unit,
    onClearAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    var confirmClearChats by remember { mutableStateOf(false) }
    var confirmWipeAll by remember { mutableStateOf(false) }
    var keyDraft by remember(settings.freeImageApiKey) { mutableStateOf(settings.freeImageApiKey) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Appearance
                item {
                    SettingsSectionCard(title = "Appearance", icon = Icons.Outlined.Palette) {
                        Text("Theme", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSelectTheme(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Reading size", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FontScaleOption.entries.forEach { option ->
                                FilterChip(
                                    selected = settings.fontScale == option,
                                    onClick = { onSelectFontScale(option) },
                                    label = { Text(option.label) }
                                )
                            }
                        }
                    }
                }

                // Language & Chat
                item {
                    SettingsSectionCard(title = "Chat preferences", icon = Icons.Outlined.Tune) {
                        Text("Response language preference", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = settings.language == lang,
                                    onClick = { onSelectLanguage(lang) },
                                    label = { Text(lang.label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsSwitchRow(
                            title = "Enter to send",
                            subtitle = "On hardware keyboards, Enter sends and Shift+Enter adds a newline.",
                            checked = settings.enterToSend,
                            onCheckedChange = onToggleEnterToSend
                        )
                        SettingsSwitchRow(
                            title = "Show model & speed stats",
                            subtitle = "Display which Gemini model answered and response time under replies.",
                            checked = settings.showDeviceStats,
                            onCheckedChange = onToggleShowStats
                        )
                    }
                }

                // AI Modes explanation
                item {
                    SettingsSectionCard(title = "About AI modes", icon = Icons.Outlined.Memory) {
                        Text(
                            text = stringResource(R.string.mode_disclaimer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AiMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${mode.label} Mode",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "temp ${mode.temperature} · topK ${mode.topK}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = mode.shortDescription,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(onClick = onOpenModels, modifier = Modifier.fillMaxWidth()) {
                            Text("Choose AI model ($selectedModelName)")
                        }
                    }
                }

                // Optional free photo boost key
                item {
                    SettingsSectionCard(title = "Free photo boost (optional)", icon = Icons.Outlined.Key) {
                        Text(
                            text = "Photo generation works free without any key. To unlock more instant FLUX.1 runs or skip community queues, optionally paste a free Hugging Face token (hf_…) or AI Horde key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            label = { Text("HF token or AI Horde key (optional)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("free_image_key_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onSaveFreeImageKey(keyDraft.trim()) },
                                enabled = keyDraft.trim() != settings.freeImageApiKey,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_free_image_key_button")
                            ) {
                                Text("Save key")
                            }
                            if (settings.freeImageApiKey.isNotBlank() || keyDraft.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        keyDraft = ""
                                        onSaveFreeImageKey("")
                                    },
                                    modifier = Modifier.testTag("clear_free_image_key_button")
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }

                // Privacy & Local Data
                item {
                    SettingsSectionCard(title = "Privacy & storage", icon = Icons.Outlined.Shield) {
                        Text(
                            text = stringResource(R.string.privacy_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SettingsSwitchRow(
                            title = "Save chat history locally",
                            subtitle = "Keep conversations on-device across app restarts (tiny KB footprint).",
                            checked = settings.saveHistoryLocally,
                            onCheckedChange = onToggleSaveHistory
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Saved chats / messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$conversationCount chats · $messageCount msgs", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Temporary media cache", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(DeviceInfo.formatBytes(cacheBytes), style = MaterialTheme.typography.labelSmall)
                        }
                        if (cacheBytes > 0L) {
                            OutlinedButton(
                                onClick = onClearMediaCache,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Clear temporary media cache")
                            }
                        }
                        if (legacyModelsBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Old offline model files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                Text(DeviceInfo.formatBytes(legacyModelsBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                            OutlinedButton(
                                onClick = onClearLegacyModels,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Free ${DeviceInfo.formatBytes(legacyModelsBytes)} of old model files")
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { confirmClearChats = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_clear_history_button")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Clear all chat history")
                        }
                        OutlinedButton(
                            onClick = { confirmWipeAll = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_wipe_all_button")
                        ) {
                            Icon(Icons.Outlined.DeleteForever, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Erase all local data & cache")
                        }
                    }
                }

                item {
                    Text(
                        text = "Responses require an active internet connection and use zero on-device model storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    if (confirmClearChats) {
        AlertDialog(
            onDismissRequest = { confirmClearChats = false },
            title = { Text("Clear all chat history?") },
            text = { Text("This deletes every saved conversation on this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearChats = false
                        onClearChatHistory()
                    }
                ) {
                    Text("Clear history", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearChats = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (confirmWipeAll) {
        AlertDialog(
            onDismissRequest = { confirmWipeAll = false },
            title = { Text("Erase all local data?") },
            text = { Text("This permanently deletes all saved chats, resets settings, and clears any cached media or old model files.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmWipeAll = false
                        onClearAllData()
                    }
                ) {
                    Text("Erase everything", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipeAll = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
