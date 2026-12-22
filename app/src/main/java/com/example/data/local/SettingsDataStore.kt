package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.data.model.FontScaleOption
import com.example.data.model.OnlineModelCatalog
import com.example.data.model.ThemeMode
import com.example.data.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.loomDataStore: DataStore<Preferences> by preferencesDataStore(name = "loom_settings")

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SCALE = stringPreferencesKey("font_scale")
        val LANGUAGE = stringPreferencesKey("language_v2")
        val ENTER_TO_SEND = booleanPreferencesKey("enter_to_send")
        val AI_MODE = stringPreferencesKey("ai_mode")
        val SELECTED_MODEL_ID = stringPreferencesKey("online_model_id")
        val SAVE_HISTORY = booleanPreferencesKey("save_history_locally")
        val SHOW_STATS = booleanPreferencesKey("show_device_stats")
        val FREE_IMAGE_API_KEY = stringPreferencesKey("free_image_api_key")
    }

    val settings: Flow<UserSettings> = context.loomDataStore.data.map { prefs ->
        UserSettings(
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.id),
            fontScale = FontScaleOption.fromId(prefs[Keys.FONT_SCALE] ?: FontScaleOption.NORMAL.id),
            language = AppLanguage.fromId(prefs[Keys.LANGUAGE] ?: AppLanguage.AUTO.id),
            enterToSend = prefs[Keys.ENTER_TO_SEND] ?: true,
            aiMode = AiMode.fromId(prefs[Keys.AI_MODE] ?: AiMode.FAST.id),
            selectedModelId = OnlineModelCatalog.byId(
                prefs[Keys.SELECTED_MODEL_ID] ?: OnlineModelCatalog.hydrogen.id
            ).id,
            saveHistoryLocally = prefs[Keys.SAVE_HISTORY] ?: true,
            showDeviceStats = prefs[Keys.SHOW_STATS] ?: true,
            freeImageApiKey = prefs[Keys.FREE_IMAGE_API_KEY].orEmpty()
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.loomDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setFontScale(option: FontScaleOption) {
        context.loomDataStore.edit { it[Keys.FONT_SCALE] = option.id }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.loomDataStore.edit { it[Keys.LANGUAGE] = language.id }
    }

    suspend fun setEnterToSend(enabled: Boolean) {
        context.loomDataStore.edit { it[Keys.ENTER_TO_SEND] = enabled }
    }

    suspend fun setAiMode(mode: AiMode) {
        context.loomDataStore.edit { it[Keys.AI_MODE] = mode.id }
    }

    suspend fun setSelectedModelId(modelId: String) {
        context.loomDataStore.edit { it[Keys.SELECTED_MODEL_ID] = modelId }
    }

    suspend fun setSaveHistoryLocally(enabled: Boolean) {
        context.loomDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setShowDeviceStats(enabled: Boolean) {
        context.loomDataStore.edit { it[Keys.SHOW_STATS] = enabled }
    }

    suspend fun setFreeImageApiKey(key: String) {
        context.loomDataStore.edit { it[Keys.FREE_IMAGE_API_KEY] = key.trim() }
    }

    suspend fun clearAllSettings() {
        context.loomDataStore.edit { it.clear() }
    }
}
