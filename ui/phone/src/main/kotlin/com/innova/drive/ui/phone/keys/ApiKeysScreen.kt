package com.innova.drive.ui.phone.keys

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.MASK
import com.innova.drive.ui.phone.common.spotifyStateLabel
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.RowTextInset
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.TextActions
import com.innova.drive.ui.phone.settings.SettingsRow

@Composable
fun ApiKeysRoute(onBack: () -> Unit, viewModel: ApiKeysViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ApiKeysScreen(state, viewModel::save, viewModel::clear, viewModel::connectSpotify, viewModel::messageShown, onBack)
}

@Composable
fun keyTitle(key: SecretKey): String = stringResource(
    when (key) {
        SecretKey.TOMTOM_API_KEY -> R.string.phone_key_tomtom
        SecretKey.YOUTUBE_API_KEY -> R.string.phone_key_youtube
        SecretKey.SPOTIFY_CLIENT_ID -> R.string.phone_key_spotify
        SecretKey.YANDEX_API_KEY -> R.string.phone_key_yandex
    },
)

@Composable
fun validationMessage(v: KeyValidation): String? = when (v) {
    KeyValidation.OK -> null
    KeyValidation.EMPTY -> stringResource(R.string.phone_key_err_empty)
    KeyValidation.WHITESPACE -> stringResource(R.string.phone_key_err_space)
    KeyValidation.TOO_SHORT -> stringResource(R.string.phone_key_err_short)
    KeyValidation.SPOTIFY_FORMAT -> stringResource(R.string.phone_key_err_spotify)
}

private fun keyIcon(key: SecretKey): ImageVector = when (key) {
    SecretKey.TOMTOM_API_KEY -> InnovaIcons.Traffic
    SecretKey.YOUTUBE_API_KEY -> InnovaIcons.YouTube
    SecretKey.SPOTIFY_CLIENT_ID -> InnovaIcons.Spotify
    SecretKey.YANDEX_API_KEY -> InnovaIcons.Search
}

private fun keyPurpose(key: SecretKey): Int = when (key) {
    SecretKey.TOMTOM_API_KEY -> R.string.phone_key_tomtom_purpose
    SecretKey.YOUTUBE_API_KEY -> R.string.phone_key_youtube_purpose
    SecretKey.SPOTIFY_CLIENT_ID -> R.string.phone_key_spotify_purpose
    SecretKey.YANDEX_API_KEY -> R.string.phone_key_yandex_purpose
}

private fun keySteps(key: SecretKey): Int = when (key) {
    SecretKey.TOMTOM_API_KEY -> R.array.phone_steps_tomtom
    SecretKey.YOUTUBE_API_KEY -> R.array.phone_steps_youtube
    SecretKey.SPOTIFY_CLIENT_ID -> R.array.phone_steps_spotify
    SecretKey.YANDEX_API_KEY -> R.array.phone_steps_yandex
}

/** Display order: Spotify, YouTube, TomTom, Yandex. */
val KeyOrder = listOf(SecretKey.SPOTIFY_CLIENT_ID, SecretKey.YOUTUBE_API_KEY, SecretKey.TOMTOM_API_KEY, SecretKey.YANDEX_API_KEY)

@Composable
fun ApiKeysScreen(
    state: ApiKeysUiState,
    onSave: (SecretKey, String) -> KeyValidation,
    onClear: (SecretKey) -> Unit,
    onConnectSpotify: () -> Unit,
    onMessageShown: () -> Unit,
    onBack: (() -> Unit)?,
) {
    var openKey by rememberSaveable { mutableStateOf<SecretKey?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf<SecretKey?>(null) }
    PhoneScreen(title = stringResource(R.string.phone_keys_title), onBack = onBack) {
        val saved = state.lastSaved
        val cleared = state.lastCleared
        if (saved != null || cleared != null) {
            item(key = "banner") {
                MessageBanner(
                    if (saved != null) stringResource(R.string.phone_key_saved, keyTitle(saved)) else stringResource(R.string.phone_key_cleared, keyTitle(requireNotNull(cleared) { "saved or cleared" })),
                    AlertTone.SUCCESS,
                    onMessageShown,
                )
            }
        }
        item(key = "keys") {
            SettingsGroup(null) {
                KeyOrder.forEachIndexed { i, key ->
                    if (i > 0) GroupDivider()
                    KeyRow(key, state.status(key), state.loaded, onClick = { openKey = key })
                    if (key == SecretKey.SPOTIFY_CLIENT_ID && state.status(key).configured) {
                        GroupDivider()
                        SpotifyConnectRow(state, onConnectSpotify)
                    }
                }
            }
        }
    }
    openKey?.let { key ->
        KeySheet(
            key = key,
            status = state.status(key),
            saving = key in state.saving,
            onSave = { onSave(key, it) },
            onClear = {
                openKey = null
                confirmClear = key
            },
            onDismiss = { openKey = null },
        )
    }
    confirmClear?.let { key ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_key_clear_title, keyTitle(key)),
            body = stringResource(R.string.phone_key_clear_body),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                onClear(key)
                confirmClear = null
            },
            onDismiss = { confirmClear = null },
        )
    }
}

/** List row: key name, masked tail when stored ("•••• wxyz") or "Girilmedi". Opens [KeySheet]. */
@Composable
private fun KeyRow(key: SecretKey, status: KeyStatus, loaded: Boolean, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    SettingsRow(
        keyTitle(key),
        icon = keyIcon(key),
        trailing = if (!loaded) {
            null
        } else {
            {
                if (status.configured) {
                    Text(
                        if (status.tail != null) "$MASK ${status.tail}" else MASK,
                        style = PhoneTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier.testTag("masked_${key.name}"),
                    )
                } else {
                    Text(stringResource(R.string.phone_key_missing), style = PhoneTheme.typography.bodySmall, color = colors.textTertiary, maxLines = 1)
                }
            }
        },
        onClick = onClick,
        modifier = Modifier.testTag("key_row_${key.name}"),
    )
}

/**
 * One key's sheet: what it is for, the stored (masked) value, entry field, and the setup steps behind
 * "Nasıl alınır?". Typed secrets live in memory only (never rememberSaveable → never in the saved-state bundle).
 * Shared with the onboarding wizard (Medya step) so both places enter keys the same way.
 */
@Composable
internal fun KeySheet(
    key: SecretKey,
    status: KeyStatus,
    saving: Boolean,
    onSave: (String) -> KeyValidation,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = InnovaTheme.colors
    var input by remember(key) { mutableStateOf("") }
    var editing by remember(key) { mutableStateOf(!status.configured) }
    var error by remember(key) { mutableStateOf<KeyValidation?>(null) }
    var showSteps by rememberSaveable(key.name) { mutableStateOf(false) }
    InnovaDialog(
        title = keyTitle(key),
        body = stringResource(keyPurpose(key)),
        onDismiss = onDismiss,
        modifier = Modifier.testTag("key_sheet_${key.name}"),
        buttons = {
            if (status.configured && !editing) {
                QuietButton(stringResource(R.string.phone_delete), onClear, icon = PhoneIcons.Delete, loading = saving, modifier = Modifier.testTag("clear_${key.name}"))
                PrimaryButton(stringResource(R.string.phone_key_change), { editing = true }, modifier = Modifier.testTag("change_${key.name}"))
            } else {
                QuietButton(stringResource(R.string.phone_cancel), {
                    if (status.configured) {
                        editing = false
                        input = ""
                        error = null
                    } else {
                        onDismiss()
                    }
                })
                PrimaryButton(
                    stringResource(R.string.phone_save),
                    {
                        val v = onSave(input)
                        if (v == KeyValidation.OK) {
                            input = ""
                            onDismiss()
                        } else {
                            error = v
                        }
                    },
                    loading = saving,
                    modifier = Modifier.testTag("save_${key.name}"),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            if (status.configured && !editing) {
                SettingsRow(
                    stringResource(R.string.phone_set_key_saved_value),
                    trailing = {
                        Text(
                            if (status.tail != null) "$MASK ${status.tail}" else MASK,
                            style = PhoneTheme.typography.numeric,
                            color = colors.textPrimary,
                            modifier = Modifier.testTag("sheet_masked_${key.name}"),
                        )
                    },
                )
            } else {
                InnovaTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        error = null
                    },
                    label = stringResource(R.string.phone_key_input_label, keyTitle(key)),
                    placeholder = stringResource(R.string.phone_key_input_placeholder),
                    masked = true,
                    error = error?.let { validationMessage(it) },
                    testTag = "input_${key.name}",
                )
            }
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            TextActions {
                GhostButton(
                    stringResource(if (showSteps) R.string.phone_key_hide_steps else R.string.phone_key_show_steps),
                    { showSteps = !showSteps },
                    modifier = Modifier.testTag("steps_${key.name}"),
                )
            }
            if (showSteps) {
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                NumberedSteps(stringArrayResource(keySteps(key)).toList())
            }
        }
    }
}

/** "Spotify bağlantısı": live state on the right; tap connects when not connected. */
@Composable
private fun SpotifyConnectRow(state: ApiKeysUiState, onConnect: () -> Unit) {
    val colors = InnovaTheme.colors
    val test = state.spotifyTest
    val connected = state.spotifyConnection == SpotifyConnectionState.CONNECTED
    val busy = test == ActionState.Running || state.spotifyConnection == SpotifyConnectionState.CONNECTING
    SettingsRow(
        stringResource(R.string.phone_set_spotify_connection),
        value = spotifyStateLabel(state.spotifyConnection),
        valueColor = if (connected) colors.success else null,
        icon = InnovaIcons.Spotify,
        trailing = if (busy) {
            { CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp, trackColor = Color.Transparent) }
        } else {
            null
        },
        enabled = !busy,
        onClick = if (connected) null else onConnect,
        modifier = Modifier.testTag("spotify_connect"),
    )
    if (test is ActionState.Failed) {
        Text(
            appErrorMessage(test.error),
            style = PhoneTheme.typography.caption,
            color = colors.warning,
            modifier = Modifier.padding(start = RowTextInset, bottom = InnovaTheme.spacing.s),
        )
    }
}
