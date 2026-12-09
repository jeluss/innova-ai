package com.innova.drive.ui.phone.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.secretTail
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Display state of one stored secret. The secret itself never leaves the ViewModel; only its last 4 chars. */
data class KeyStatus(val configured: Boolean, val tail: String?)

/** Why a typed key was rejected before saving. */
enum class KeyValidation { OK, EMPTY, WHITESPACE, TOO_SHORT, SPOTIFY_FORMAT }

data class ApiKeysUiState(
    val loaded: Boolean = false,
    val keys: Map<SecretKey, KeyStatus> = emptyMap(),
    val saving: Set<SecretKey> = emptySet(),
    val lastSaved: SecretKey? = null,
    val lastCleared: SecretKey? = null,
    val spotifyConnection: SpotifyConnectionState = SpotifyConnectionState.NOT_CONFIGURED,
    val spotifyTest: ActionState = ActionState.Idle,
) {
    fun status(key: SecretKey): KeyStatus = keys[key] ?: KeyStatus(false, null)
}

/** Pure validation, shared with onboarding. */
object KeyValidator {
    private val SpotifyClientId = Regex("^[0-9a-fA-F]{32}$")

    fun validate(key: SecretKey, raw: String): KeyValidation {
        val v = raw.trim()
        return when {
            v.isEmpty() -> KeyValidation.EMPTY
            v.any { it.isWhitespace() } -> KeyValidation.WHITESPACE
            key == SecretKey.SPOTIFY_CLIENT_ID && !SpotifyClientId.matches(v) -> KeyValidation.SPOTIFY_FORMAT
            v.length < 16 -> KeyValidation.TOO_SHORT
            else -> KeyValidation.OK
        }
    }
}

@HiltViewModel
class ApiKeysViewModel @Inject constructor(
    private val secrets: SecretStore,
    private val spotify: SpotifyController,
) : ViewModel() {

    private val local = MutableStateFlow(ApiKeysUiState())
    private val tails = MutableStateFlow<Map<SecretKey, String?>>(emptyMap())

    val state: StateFlow<ApiKeysUiState> = combine(
        local,
        secrets.observeConfigured(),
        tails,
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
    ) { l, configured, t, conn ->
        l.copy(
            loaded = true,
            keys = SecretKey.entries.associateWith { k -> KeyStatus(k in configured, if (k in configured) t[k] else null) },
            spotifyConnection = conn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ApiKeysUiState())

    init {
        // Read each configured secret once to derive its last 4 characters; the full value is not kept.
        viewModelScope.launch {
            secrets.observeConfigured().map { it }.collect { configured ->
                tails.value = configured.associateWith { k -> secrets.get(k)?.let(::secretTail) }
            }
        }
    }

    /** Returns the validation result; saves only when OK. */
    fun save(key: SecretKey, raw: String): KeyValidation {
        val result = KeyValidator.validate(key, raw)
        if (result != KeyValidation.OK) return result
        val value = raw.trim()
        local.value = local.value.copy(saving = local.value.saving + key, lastSaved = null, lastCleared = null)
        viewModelScope.launch {
            secrets.put(key, value)
            tails.value = tails.value + (key to secretTail(value))
            local.value = local.value.copy(saving = local.value.saving - key, lastSaved = key)
        }
        return result
    }

    fun clear(key: SecretKey) {
        local.value = local.value.copy(saving = local.value.saving + key, lastSaved = null, lastCleared = null)
        viewModelScope.launch {
            secrets.put(key, null)
            tails.value = tails.value - key
            local.value = local.value.copy(saving = local.value.saving - key, lastCleared = key)
            if (key == SecretKey.SPOTIFY_CLIENT_ID) spotify.disconnect()
        }
    }

    fun messageShown() {
        local.value = local.value.copy(lastSaved = null, lastCleared = null)
    }

    /** "Bağlan": App Remote connect with the stored client id. Spotify shows its own consent screen. */
    fun connectSpotify() {
        if (local.value.spotifyTest == ActionState.Running) return
        local.value = local.value.copy(spotifyTest = ActionState.Running)
        viewModelScope.launch {
            val r = safeCall { spotify.connect() }
            local.value = local.value.copy(
                spotifyTest = when (r) {
                    is DataResult.Success -> ActionState.Done
                    is DataResult.Error -> ActionState.Failed(r.error)
                },
            )
        }
    }
}
