package com.innova.drive.ui.phone.keys

import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.TextActions
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.ui.phone.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.ListRow
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SectionHeader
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
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill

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
    var confirmClear by rememberSaveable { mutableStateOf<SecretKey?>(null) }
    PhoneScreen(title = stringResource(R.string.phone_keys_title), onBack = onBack) {
        val saved = state.lastSaved
        val cleared = state.lastCleared
        if (saved != null || cleared != null) {
            item(key = "banner") {
                MessageBanner(
                    if (saved != null) stringResource(R.string.phone_key_saved, keyTitle(saved)) else stringResource(R.string.phone_key_cleared, keyTitle(cleared!!)),
                    AlertTone.SUCCESS,
                    onMessageShown,
                )
            }
        }
        KeyOrder.forEach { key ->
            item(key = key.name) {
                KeyCard(
                    key = key,
                    status = state.status(key),
                    saving = key in state.saving,
                    loaded = state.loaded,
                    onSave = { onSave(key, it) },
                    onClear = { confirmClear = key },
                    spotify = if (key == SecretKey.SPOTIFY_CLIENT_ID) state else null,
                    onConnectSpotify = onConnectSpotify,
                )
            }
        }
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

@Composable
private fun KeyCard(
    key: SecretKey,
    status: KeyStatus,
    saving: Boolean,
    loaded: Boolean,
    onSave: (String) -> KeyValidation,
    onClear: () -> Unit,
    spotify: ApiKeysUiState?,
    onConnectSpotify: () -> Unit,
) {
    val colors = InnovaTheme.colors
    // Typed secrets are kept in memory only (never rememberSaveable → never written to the saved-state bundle).
    var input by remember(key) { mutableStateOf("") }
    var editing by remember(key, status.configured) { mutableStateOf(!status.configured) }
    var error by remember(key) { mutableStateOf<KeyValidation?>(null) }
    var showSteps by rememberSaveable(key.name) { mutableStateOf(false) }

    Panel(Modifier.fillMaxWidth().testTag("key_card_${key.name}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(keyIcon(key))
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(keyTitle(key), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary)
                Text(stringResource(keyPurpose(key)), style = PhoneTheme.typography.caption, color = colors.textSecondary)
            }
            if (loaded) {
                StatusPill(
                    stringResource(if (status.configured) R.string.phone_key_configured else R.string.phone_key_missing),
                    if (status.configured) AlertTone.SUCCESS else AlertTone.INFO,
                )
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        if (status.configured && !editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.phone_key_stored), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
                Spacer(Modifier.width(InnovaTheme.spacing.s))
                Text(
                    if (status.tail != null) "$MASK ${status.tail}" else MASK,
                    style = PhoneTheme.typography.numeric,
                    color = colors.textPrimary,
                    modifier = Modifier.testTag("masked_${key.name}"),
                )
            }
            Spacer(Modifier.height(InnovaTheme.spacing.xs))
            TextActions {
                GhostButton(stringResource(R.string.phone_key_change), { editing = true }, icon = InnovaIcons.Key)
                QuietButton(stringResource(R.string.phone_delete), onClear, icon = PhoneIcons.Delete, loading = saving, modifier = Modifier.testTag("clear_${key.name}"))
            }
            if (spotify != null) {
                SpotifyConnectRow(spotify, onConnectSpotify)
            }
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
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton(
                    stringResource(R.string.phone_save),
                    {
                        val v = onSave(input)
                        if (v == KeyValidation.OK) {
                            input = ""
                            editing = false
                        } else {
                            error = v
                        }
                    },
                    icon = PhoneIcons.Save,
                    loading = saving,
                    modifier = Modifier.testTag("save_${key.name}"),
                )
                if (status.configured) {
                    QuietButton(stringResource(R.string.phone_cancel), {
                        editing = false
                        input = ""
                        error = null
                    })
                }
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        TextActions {
            GhostButton(
                stringResource(if (showSteps) R.string.phone_key_hide_steps else R.string.phone_key_show_steps),
                { showSteps = !showSteps },
                icon = InnovaIcons.Info,
            )
        }
        if (showSteps) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            NumberedSteps(androidx.compose.ui.res.stringArrayResource(keySteps(key)).toList())
        }
    }
}

@Composable
private fun SpotifyConnectRow(state: ApiKeysUiState, onConnect: () -> Unit) {
    val colors = InnovaTheme.colors
    Spacer(Modifier.height(InnovaTheme.spacing.m))
    SectionHeader(stringResource(R.string.phone_spotify_connection), trailing = spotifyStateLabel(state.spotifyConnection))
    val test = state.spotifyTest
    if (test is ActionState.Failed) {
        Text(appErrorMessage(test.error), style = PhoneTheme.typography.caption, color = colors.warning, modifier = Modifier.padding(bottom = InnovaTheme.spacing.s))
    }
    if (state.spotifyConnection != SpotifyConnectionState.CONNECTED) {
        PrimaryButton(
            stringResource(R.string.phone_spotify_connect),
            onConnect,
            icon = InnovaIcons.Spotify,
            loading = test == ActionState.Running || state.spotifyConnection == SpotifyConnectionState.CONNECTING,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Text(stringResource(R.string.phone_spotify_connected_ok), style = PhoneTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = colors.success)
    }
}
