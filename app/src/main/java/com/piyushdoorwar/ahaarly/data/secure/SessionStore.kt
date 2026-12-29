package com.piyushdoorwar.ahaarly.data.secure

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import java.security.GeneralSecurityException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val Context.authSessionStore by preferencesDataStore(
    name = "auth_session",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
private val Context.legacySecretsStore by preferencesDataStore(
    name = "secrets",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** GA-05: Tink-encrypted Ahaarly bearer session token wrapped by Android Keystore; excluded from backups. */
class SessionStore internal constructor(
    private val preferences: DataStore<Preferences>,
    private val createWrappingKey: () -> Aead,
    private val readWrappingKey: () -> Aead,
    private val beforeRetry: suspend () -> Unit = { delay(1_000) },
) {
    constructor(context: Context) : this(context.authSessionStore,
        { AndroidKeystoreKmsClient.getOrGenerateNewAeadKey(MASTER_URI) },
        { AndroidKeystoreKmsClient().getAead(MASTER_URI) })

    internal constructor(context: Context, createWrappingKey: () -> Aead, readWrappingKey: () -> Aead) :
        this(context.authSessionStore, createWrappingKey, readWrappingKey)

    private val _sessionLost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val sessionLost = _sessionLost.asSharedFlow()

    private val ciphertext = stringPreferencesKey("session_ciphertext")
    private val keyset = stringPreferencesKey("session_keyset")
    private val aad = "com.piyushdoorwar.ahaarly:session".encodeToByteArray()

    suspend fun useSaved(): String? = withContext(Dispatchers.IO) {
        val stored = preferences.data.first()
        val encrypted = stored[ciphertext] ?: return@withContext null
        val savedKeyset = stored[keyset] ?: return@withContext null
        fun read() = primitive(savedKeyset).decrypt(Base64.getDecoder().decode(encrypted), aad).decodeToString()
        try {
            try {
                read()
            } catch (_: GeneralSecurityException) {
                // GA-06: the phone's key store can fail for a moment, such as right after a restart.
                beforeRetry()
                read()
            }
        } catch (_: GeneralSecurityException) {
            clear()
            _sessionLost.tryEmit(Unit)
            null
        } catch (_: IllegalArgumentException) {
            clear()
            _sessionLost.tryEmit(Unit)
            null
        }
    }

    suspend fun save(token: String) = withContext(Dispatchers.IO) {
        require(token.isNotBlank())
        preferences.edit { prefs ->
            val encryptedKeyset = prefs[keyset] ?: makeKeyset().also { prefs[keyset] = it }
            val encrypted = primitive(encryptedKeyset).encrypt(token.encodeToByteArray(), aad)
            prefs[ciphertext] = Base64.getEncoder().encodeToString(encrypted)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        preferences.edit {
            it.remove(ciphertext)
            it.remove(keyset)
        }
    }

    private fun primitive(encryptedKeyset: String): Aead {
        ensureAeadRegistered()
        return TinkProtoKeysetFormat.parseEncryptedKeyset(
            Base64.getDecoder().decode(encryptedKeyset), masterKey(), aad, RegistryConfiguration.get(),
        ).getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun makeKeyset(): String {
        ensureAeadRegistered()
        val wrappingKey = createWrappingKey()
        val handle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
        val serialized = TinkProtoKeysetFormat.serializeEncryptedKeyset(handle, wrappingKey, aad)
        return Base64.getEncoder().encodeToString(serialized)
    }

    private fun masterKey(): Aead = readWrappingKey()

    internal companion object {
        const val MASTER_URI = "android-keystore://ahaarly-session-key"
        private val aeadRegistered: Unit by lazy { AeadConfig.register() }
        private fun ensureAeadRegistered() = aeadRegistered

        suspend fun clearLegacyApiKey(context: Context) {
            clearLegacyApiKey(context.legacySecretsStore)
        }

        internal suspend fun clearLegacyApiKey(preferences: DataStore<Preferences>) {
            val ciphertext = stringPreferencesKey("key_ciphertext")
            val keyset = stringPreferencesKey("keyset_ciphertext")
            preferences.edit {
                it.remove(ciphertext)
                it.remove(keyset)
            }
        }
    }
}
