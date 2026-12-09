package com.innova.drive.core.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Ciphertext plus the GCM nonce it was produced with. */
class EncryptedValue(val iv: ByteArray, val ciphertext: ByteArray)

/**
 * Symmetric authenticated encryption used by [SecretStoreImpl]. The production implementation keeps the
 * key inside AndroidKeyStore; tests use a software fake (Robolectric has no AndroidKeyStore).
 */
interface SecretCipher {
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray): EncryptedValue
    /** Throws if the key is gone or the data was tampered with. */
    fun decrypt(value: EncryptedValue, associatedData: ByteArray): ByteArray
}

/** AES-256-GCM with a non-exportable key in AndroidKeyStore. */
@Singleton
class KeystoreSecretCipher @Inject constructor() : SecretCipher {
    private fun key(): javax.crypto.SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): EncryptedValue {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(associatedData)
        return EncryptedValue(cipher.iv, cipher.doFinal(plaintext))
    }

    override fun decrypt(value: EncryptedValue, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, value.iv))
        cipher.updateAAD(associatedData)
        return cipher.doFinal(value.ciphertext)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "innova_secret_store_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * [SecretStore] keeping user API keys encrypted (AES-256-GCM, key in AndroidKeyStore). Ciphertext and IV are
 * stored base64-encoded in a dedicated DataStore file, separate from normal settings. Values are never logged
 * and never included in exceptions. If a value cannot be decrypted (e.g. key lost after restore from backup)
 * it is deleted and reported as not configured, so the user is asked to enter it again.
 */
@Singleton
class SecretStoreImpl @Inject constructor(
    @SecretsDataStore private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) : SecretStore {

    override suspend fun get(key: SecretKey): String? {
        val prefs = safeData().first()
        val iv = prefs[ivKey(key)] ?: return null
        val ct = prefs[ctKey(key)] ?: return null
        return try {
            val plain = cipher.decrypt(EncryptedValue(decode(iv), decode(ct)), aad(key))
            String(plain, Charsets.UTF_8)
        } catch (e: Exception) {
            // Only a permanently undecryptable value (tampered / key invalidated) is dropped. Transient
            // Keystore errors keep the stored value so the user's key is not lost. Never surface the cause.
            if (e.isPermanentDecryptFailure()) put(key, null)
            null
        }
    }

    override suspend fun put(key: SecretKey, value: String?) {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            dataStore.edit { it.remove(ivKey(key)); it.remove(ctKey(key)) }
            return
        }
        val encrypted = cipher.encrypt(clean.toByteArray(Charsets.UTF_8), aad(key))
        dataStore.edit {
            it[ivKey(key)] = encode(encrypted.iv)
            it[ctKey(key)] = encode(encrypted.ciphertext)
        }
    }

    override fun observeConfigured(): Flow<Set<SecretKey>> = safeData()
        .map { prefs -> SecretKey.entries.filter { prefs[ivKey(it)] != null && prefs[ctKey(it)] != null }.toSet() }
        .distinctUntilChanged()

    private fun safeData(): Flow<Preferences> =
        dataStore.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    private fun aad(key: SecretKey) = "innova:${key.name}".toByteArray(Charsets.UTF_8)
    private fun ivKey(key: SecretKey) = stringPreferencesKey("${key.name.lowercase()}_iv")
    private fun ctKey(key: SecretKey) = stringPreferencesKey("${key.name.lowercase()}_ct")
    private fun encode(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun decode(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}

private fun Throwable.isPermanentDecryptFailure(): Boolean {
    var t: Throwable? = this
    while (t != null) {
        if (t is javax.crypto.AEADBadTagException || t is android.security.keystore.KeyPermanentlyInvalidatedException ||
            t is java.security.UnrecoverableKeyException || t is IllegalArgumentException
        ) return true
        t = t.cause
    }
    return false
}
