package com.nightly.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.Dark,
    val dynamicColor: Boolean = false,
    val pitchBlack: Boolean = false,
    val blur: Boolean = true,
    val haptics: Boolean = true,
    val goalMinutes: Int = 480,
    val onboarded: Boolean = false,
    val garminConnected: Boolean = false,
    val lastSyncMillis: Long = 0,
)

private val Context.store by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val pitchBlack = booleanPreferencesKey("pitch_black")
        val blur = booleanPreferencesKey("blur")
        val haptics = booleanPreferencesKey("haptics")
        val goal = intPreferencesKey("goal_minutes")
        val onboarded = booleanPreferencesKey("onboarded")
        val garminKey = stringPreferencesKey("garmin_key")
        val lastSync = longPreferencesKey("last_sync")
    }

    val settings: Flow<AppSettings> = context.store.data.map { it.toSettings() }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            theme = ThemeMode.entries.firstOrNull { it.name == this[Keys.theme] } ?: defaults.theme,
            dynamicColor = this[Keys.dynamicColor] ?: defaults.dynamicColor,
            pitchBlack = this[Keys.pitchBlack] ?: defaults.pitchBlack,
            blur = this[Keys.blur] ?: defaults.blur,
            haptics = this[Keys.haptics] ?: defaults.haptics,
            goalMinutes = this[Keys.goal] ?: defaults.goalMinutes,
            onboarded = this[Keys.onboarded] ?: defaults.onboarded,
            garminConnected = this[Keys.garminKey] != null,
            lastSyncMillis = this[Keys.lastSync] ?: defaults.lastSyncMillis,
        )
    }

    suspend fun setTheme(value: ThemeMode) = set(Keys.theme, value.name)
    suspend fun setDynamicColor(value: Boolean) = set(Keys.dynamicColor, value)
    suspend fun setPitchBlack(value: Boolean) = set(Keys.pitchBlack, value)
    suspend fun setBlur(value: Boolean) = set(Keys.blur, value)
    suspend fun setHaptics(value: Boolean) = set(Keys.haptics, value)
    suspend fun setGoalMinutes(value: Int) = set(Keys.goal, value)
    suspend fun setOnboarded(value: Boolean) = set(Keys.onboarded, value)
    suspend fun setLastSync(millis: Long) = set(Keys.lastSync, millis)

    suspend fun garminKey(): String? = context.store.data.first()[Keys.garminKey]?.let(SecretBox::open)

    suspend fun setGarminKey(key: String?) {
        context.store.edit { if (key == null) it.remove(Keys.garminKey) else it[Keys.garminKey] = SecretBox.seal(key) }
    }

    /** Forgets everything tied to an account. Look-and-feel settings stay. */
    suspend fun clearAccount() {
        context.store.edit {
            it.remove(Keys.garminKey)
            it.remove(Keys.onboarded)
            it.remove(Keys.lastSync)
        }
    }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.store.edit { it[key] = value }
    }
}

/** AES-GCM with a key that lives in the Android Keystore and cannot leave the phone. */
private object SecretBox {
    private const val ALIAS = "nightly_secrets"
    private const val IV_BYTES = 12

    fun seal(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** Null when the text can no longer be decrypted, for example after a restore to another phone. */
    fun open(sealed: String): String? = try {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
}
