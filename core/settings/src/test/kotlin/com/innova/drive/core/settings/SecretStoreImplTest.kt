package com.innova.drive.core.settings

import app.cash.turbine.test
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.innova.drive.core.model.SecretKey
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Software AES-GCM stand-in for AndroidKeyStore (not available under Robolectric). */
class FakeCipher : SecretCipher {
    var key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): EncryptedValue {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        c.updateAAD(associatedData)
        return EncryptedValue(iv, c.doFinal(plaintext))
    }

    override fun decrypt(value: EncryptedValue, associatedData: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, value.iv))
        c.updateAAD(associatedData)
        return c.doFinal(value.ciphertext)
    }
}

@RunWith(RobolectricTestRunner::class)
class SecretStoreImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file by lazy { File(tmp.root, "secrets.preferences_pb") }

    private fun TestScope.store(): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        produceFile = { file },
    )

    @Test fun putGetAndRemove() = runTest {
        val s = SecretStoreImpl(store(), FakeCipher())
        assertNull(s.get(SecretKey.TOMTOM_API_KEY))
        s.put(SecretKey.TOMTOM_API_KEY, "  abc123SECRET  ")
        assertEquals("abc123SECRET", s.get(SecretKey.TOMTOM_API_KEY))
        assertNull(s.get(SecretKey.YOUTUBE_API_KEY))
        s.put(SecretKey.TOMTOM_API_KEY, null)
        assertNull(s.get(SecretKey.TOMTOM_API_KEY))
    }

    @Test fun blankValueRemoves() = runTest {
        val s = SecretStoreImpl(store(), FakeCipher())
        s.put(SecretKey.YOUTUBE_API_KEY, "k")
        s.put(SecretKey.YOUTUBE_API_KEY, "   ")
        assertNull(s.get(SecretKey.YOUTUBE_API_KEY))
    }

    @Test fun plaintextNeverWrittenToDisk() = runTest {
        val s = SecretStoreImpl(store(), FakeCipher())
        s.put(SecretKey.SPOTIFY_CLIENT_ID, "very-secret-client-id-0001")
        val bytes = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(bytes.contains("very-secret-client-id-0001"))
    }

    @Test fun observeConfiguredTracksKeys() = runTest {
        val s = SecretStoreImpl(store(), FakeCipher())
        s.observeConfigured().test {
            assertEquals(emptySet<SecretKey>(), awaitItem())
            s.put(SecretKey.TOMTOM_API_KEY, "x")
            assertEquals(setOf(SecretKey.TOMTOM_API_KEY), awaitItem())
            s.put(SecretKey.YOUTUBE_API_KEY, "y")
            assertEquals(setOf(SecretKey.TOMTOM_API_KEY, SecretKey.YOUTUBE_API_KEY), awaitItem())
            s.put(SecretKey.TOMTOM_API_KEY, null)
            assertEquals(setOf(SecretKey.YOUTUBE_API_KEY), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun undecryptableValueIsDroppedNotThrown() = runTest {
        val cipher = FakeCipher()
        val s = SecretStoreImpl(store(), cipher)
        s.put(SecretKey.TOMTOM_API_KEY, "abc")
        cipher.key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() // key lost (e.g. restore)
        assertNull(s.get(SecretKey.TOMTOM_API_KEY))
        assertEquals(emptySet<SecretKey>(), s.observeConfigured().first())
    }

    @Test fun valueBoundToItsSlot() = runTest {
        // AAD binds ciphertext to the key name: copying TOMTOM's ciphertext into YOUTUBE's slot must not decrypt.
        val cipher = FakeCipher()
        val enc = cipher.encrypt("abc".toByteArray(), "innova:TOMTOM_API_KEY".toByteArray())
        val ok = runCatching { cipher.decrypt(enc, "innova:YOUTUBE_API_KEY".toByteArray()) }
        assert(ok.isFailure)
    }
}
