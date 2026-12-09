package com.innova.drive.ui.phone.keys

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
import com.innova.drive.core.design.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SectionHeader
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
}

private fun keyPurpose(key: SecretKey): Int = when (key) {
    SecretKey.TOMTOM_API_KEY -> R.string.phone_key_tomtom_purpose
    SecretKey.YOUTUBE_API_KEY -> R.string.phone_key_youtube_purpose
    SecretKey.SPOTIFY_CLIENT_ID -> R.string.phone_key_spotify_purpose
}

private fun keySteps(key: SecretKey): Int = when (key) {
    SecretKey.TOMTOM_API_KEY -> R.array.phone_steps_tomtom
    SecretKey.YOUTUBE_API_KEY -> R.array.phone_steps_youtube
    SecretKey.SPOTIFY_CLIENT_ID -> R.array.phone_steps_spotify
}

/** Display order: Spotify, YouTube, TomTom. */
val KeyOrder = listOf(SecretKey.SPOTIFY_CLIENT_ID, SecretKey.YOUTUBE_API_KEY, SecretKey.TOMTOM_API_KEY)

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
        item(key = "optional") {
            AlertCard(
                icon = InnovaIcons.Success,
                title = stringResource(R.string.phone_keys_optional_title),
                body = stringResource(R.string.phone_keys_optional_body),
                tone = AlertTone.SUCCESS,
                modifier = Modifier.testTag("keys_optional"),
            )
        }
        item(key = "intro") {
            AlertCard(
                icon = PhoneIcons.Security,
                title = stringResource(R.string.phone_keys_intro_title),
                body = stringResource(R.string.phone_keys_intro_body),
                tone = AlertTone.INFO,
            )
        }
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
        item(key = "free") {
            SettingsGroup(stringResource(R.string.phone_keys_free_title), footer = stringResource(R.string.phone_keys_free_footer)) {
                FreeServiceRow(InnovaIcons.Weather, stringResource(com.innova.drive.core.design.R.string.innova_service_open_meteo), stringResource(R.string.phone_keys_free_weather))
                GroupDivider()
                FreeServiceRow(InnovaIcons.Radio, stringResource(com.innova.drive.core.design.R.string.innova_service_radio_browser), stringResource(R.string.phone_keys_free_radio))
                GroupDivider()
                FreeServiceRow(InnovaIcons.Places, stringResource(com.innova.drive.core.design.R.string.innova_service_overpass), stringResource(R.string.phone_keys_free_places))
                GroupDivider()
                FreeServiceRow(InnovaIcons.Traffic, stringResource(R.string.phone_app_google_maps), stringResource(R.string.phone_keys_free_traffic))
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
private fun FreeServiceRow(icon: ImageVector, name: String, use: String) {
    ListRow(
        title = name,
        subtitle = use,
        leading = { RowIcon(icon) },
        trailingContent = { StatusPill(stringResource(R.string.phone_no_key_needed), AlertTone.SUCCESS) },
    )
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
                Text(keyTitle(key), style = InnovaTheme.typography.titleSmall, color = colors.textPrimary)
                Text(stringResource(keyPurpose(key)), style = InnovaTheme.typography.caption, color = colors.textSecondary)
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
                Text(stringResource(R.string.phone_key_stored), style = InnovaTheme.typography.bodySmall, color = colors.textSecondary)
                Spacer(Modifier.width(InnovaTheme.spacing.s))
                Text(
                    if (status.tail != null) "$MASK ${status.tail}" else MASK,
                    style = InnovaTheme.typography.numeric,
                    color = colors.textPrimary,
                    modifier = Modifier.testTag("masked_${key.name}"),
                )
            }
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                SecondaryButton(stringResource(R.string.phone_key_change), { editing = true }, icon = InnovaIcons.Key, modifier = Modifier.weight(1f))
                SecondaryButton(stringResource(R.string.phone_delete), onClear, icon = PhoneIcons.Delete, loading = saving, modifier = Modifier.weight(1f).testTag("clear_${key.name}"))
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
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                if (status.configured) {
                    SecondaryButton(stringResource(R.string.phone_cancel), {
                        editing = false
                        input = ""
                        error = null
                    }, modifier = Modifier.weight(1f))
                }
                PrimaryButton(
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
                    modifier = Modifier.weight(1f).testTag("save_${key.name}"),
                )
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        GhostButton(
            stringResource(if (showSteps) R.string.phone_key_hide_steps else R.string.phone_key_show_steps),
            { showSteps = !showSteps },
            icon = InnovaIcons.Info,
        )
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
        Text(appErrorMessage(test.error), style = InnovaTheme.typography.caption, color = colors.warning, modifier = Modifier.padding(bottom = InnovaTheme.spacing.s))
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
        Text(stringResource(R.string.phone_spotify_connected_ok), style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = colors.success)
    }
}
