package com.piyushdoorwar.ahaarly.data.secure

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.TinkProtoKeysetFormat
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val Context.secrets by preferencesDataStore("secrets")

/** ST-02: no fallback to an unencrypted keyset when Android Keystore is unavailable. */
class ApiKeyStore internal constructor(
    private val preferences: DataStore<Preferences>,
    private val createWrappingKey: () -> Aead,
    private val readWrappingKey: () -> Aead,
) {
    constructor(context: Context) : this(context.secrets,
        { AndroidKeystoreKmsClient.getOrGenerateNewAeadKey(MASTER_URI) },
        { AndroidKeystoreKmsClient().getAead(MASTER_URI) })

    internal constructor(context: Context, createWrappingKey: () -> Aead, readWrappingKey: () -> Aead) :
        this(context.secrets, createWrappingKey, readWrappingKey)

    private val ciphertext = stringPreferencesKey("key_ciphertext")
    private val keyset = stringPreferencesKey("keyset_ciphertext")
    private val aad = "com.piyushdoorwar.ahaarly:anthropic".encodeToByteArray()

    suspend fun useSaved(): String? = withContext(Dispatchers.IO) {
        val stored = preferences.data.first()
        val encrypted = stored[ciphertext] ?: return@withContext null
        val aead = primitive(requireNotNull(stored[keyset]))
        aead.decrypt(Base64.getDecoder().decode(encrypted), aad).decodeToString()
    }

    suspend fun ending(): String? = useSaved()?.takeLast(4)

    suspend fun save(value: String) = withContext(Dispatchers.IO) {
        require(value.isNotBlank())
        preferences.edit { prefs ->
            val encryptedKeyset = prefs[keyset] ?: makeKeyset().also { prefs[keyset] = it }
            val encrypted = primitive(encryptedKeyset).encrypt(value.encodeToByteArray(), aad)
            prefs[ciphertext] = Base64.getEncoder().encodeToString(encrypted)
        }
    }

    suspend fun clear() = preferences.edit {
        it.remove(ciphertext)
        it.remove(keyset)
    }

    private fun primitive(encryptedKeyset: String): Aead {
        AeadConfig.register()
        return TinkProtoKeysetFormat.parseEncryptedKeyset(
            Base64.getDecoder().decode(encryptedKeyset), masterKey(), aad, RegistryConfiguration.get(),
        )
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun makeKeyset(): String {
        AeadConfig.register()
        val wrappingKey = createWrappingKey()
        val handle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
        val serialized = TinkProtoKeysetFormat.serializeEncryptedKeyset(handle, wrappingKey, aad)
        return Base64.getEncoder().encodeToString(serialized)
    }

    private fun masterKey(): Aead = readWrappingKey()

    private companion object {
        const val MASTER_URI = "android-keystore://ahaarly-claude-key"
    }
}
