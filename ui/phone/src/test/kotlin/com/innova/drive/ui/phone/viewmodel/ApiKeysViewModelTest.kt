package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.maskSecret
import com.innova.drive.ui.phone.common.secretTail
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSpotifyController
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.keys.ApiKeysViewModel
import com.innova.drive.ui.phone.keys.KeyValidation
import com.innova.drive.ui.phone.keys.KeyValidator
import com.innova.drive.ui.phone.keys.KeyStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ApiKeysViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val secrets = FakeSecretStore(mapOf(SecretKey.YOUTUBE_API_KEY to TestData.YOUTUBE_KEY))
    private val spotify = FakeSpotifyController()
    private val vm by lazy { ApiKeysViewModel(secrets, spotify) }

    @Test
    fun `configured keys expose only the last four characters`() = runTest {
        vm.state.test {
            var s = awaitItem()
            while (!s.loaded || s.status(SecretKey.YOUTUBE_API_KEY).tail == null) s = awaitItem()
            assertEquals(KeyStatus(true, "wxyz"), s.status(SecretKey.YOUTUBE_API_KEY))
            assertEquals(KeyStatus(false, null), s.status(SecretKey.TOMTOM_API_KEY))
            assertFalse("full secret must never be in UI state", s.toString().contains(TestData.YOUTUBE_KEY))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `invalid spotify client id is rejected without touching the store`() = runTest {
        assertEquals(KeyValidation.SPOTIFY_FORMAT, vm.save(SecretKey.SPOTIFY_CLIENT_ID, "not-a-client-id"))
        assertEquals(KeyValidation.EMPTY, vm.save(SecretKey.TOMTOM_API_KEY, "   "))
        assertEquals(KeyValidation.WHITESPACE, vm.save(SecretKey.TOMTOM_API_KEY, "abc def ghi jkl mno"))
        assertFalse(SecretKey.SPOTIFY_CLIENT_ID in secrets.values.value)
        assertFalse(SecretKey.TOMTOM_API_KEY in secrets.values.value)
    }

    @Test
    fun `valid key is trimmed, saved and reported`() = runTest {
        vm.state.test {
            awaitItem()
            assertEquals(KeyValidation.OK, vm.save(SecretKey.SPOTIFY_CLIENT_ID, "  ${TestData.SPOTIFY_ID}  "))
            assertEquals(TestData.SPOTIFY_ID, secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
            var s = awaitItem()
            while (s.lastSaved == null || s.status(SecretKey.SPOTIFY_CLIENT_ID).tail == null) s = awaitItem()
            assertEquals(SecretKey.SPOTIFY_CLIENT_ID, s.lastSaved)
            assertEquals("cd9f", s.status(SecretKey.SPOTIFY_CLIENT_ID).tail)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `clearing the spotify id removes it and disconnects`() = runTest {
        secrets.put(SecretKey.SPOTIFY_CLIENT_ID, TestData.SPOTIFY_ID)
        vm.clear(SecretKey.SPOTIFY_CLIENT_ID)
        assertNull(secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
        assertEquals(1, spotify.disconnectCalls)
    }

    @Test
    fun `spotify connect failure is surfaced`() = runTest {
        spotify.connectResult = DataResult.Error(AppError.InvalidApiKey(com.innova.drive.core.model.ApiService.SPOTIFY))
        vm.state.test {
            awaitItem()
            vm.connectSpotify()
            var s = awaitItem()
            while (s.spotifyTest !is ActionState.Failed) s = awaitItem()
            assertEquals(ActionState.Failed(AppError.InvalidApiKey(com.innova.drive.core.model.ApiService.SPOTIFY)), s.spotifyTest)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, spotify.connectCalls)
    }

    @Test
    fun `mask helpers never reveal more than four characters`() {
        assertEquals("•••• wxyz", maskSecret(TestData.YOUTUBE_KEY))
        assertEquals("••••", maskSecret("short"))
        assertNull(secretTail("12345678"))
        assertEquals("6789", secretTail("123456789"))
    }

    @Test
    fun `validator rules`() {
        assertEquals(KeyValidation.OK, KeyValidator.validate(SecretKey.SPOTIFY_CLIENT_ID, TestData.SPOTIFY_ID.uppercase()))
        assertEquals(KeyValidation.TOO_SHORT, KeyValidator.validate(SecretKey.YOUTUBE_API_KEY, "AIza123"))
        assertTrue(KeyValidator.validate(SecretKey.TOMTOM_API_KEY, "abcdefghijklmnopqrstuvwxyz012345") == KeyValidation.OK)
    }
}
