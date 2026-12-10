package com.innova.drive.ui.phone.sources

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.RowThumb
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SwitchRow
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.RadioStation
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.formatDateTime
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup

@Composable
fun MediaSourcesRoute(onBack: () -> Unit, viewModel: MediaSourcesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = DocumentFile.fromSingleUri(context, uri)?.name?.substringBeforeLast('.').orEmpty()
            viewModel.importFile(name, uri.toString())
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            viewModel.addFolder(uri.toString())
        }
    }
    MediaSourcesScreen(
        state = state,
        actions = MediaSourcesActions(
            importUrl = viewModel::importUrl,
            // M3U files are often labelled with odd MIME types; the repository validates the content.
            // No document picker (rare OEM builds) must not crash the screen.
            pickFile = { runCatching { pickFile.launch(arrayOf("*/*")) } },
            refresh = viewModel::refreshPlaylist,
            refreshEpg = viewModel::refreshEpg,
            delete = viewModel::deletePlaylist,
            pickFolder = { runCatching { pickFolder.launch(null) } },
            removeFolder = viewModel::removeFolder,
            rescan = viewModel::rescan,
            removeFavorite = viewModel::removeFavorite,
            messageShown = viewModel::messageShown,
            setDefaultSource = viewModel::setDefaultSource,
        ),
        onBack = onBack,
    )
}

class MediaSourcesActions(
    val importUrl: (String, String, String) -> Set<PlaylistFormError>,
    val pickFile: () -> Unit,
    val refresh: (Playlist) -> Unit,
    val refreshEpg: (Playlist) -> Unit,
    val delete: (Playlist) -> Unit,
    val pickFolder: () -> Unit,
    val removeFolder: (LocalFolder) -> Unit,
    val rescan: () -> Unit,
    val removeFavorite: (RadioStation) -> Unit,
    val messageShown: () -> Unit,
    /** Shows/hides the built-in "Türkiye ücretsiz kanallar" list. */
    val setDefaultSource: (Boolean) -> Unit = {},
)

@Composable
private fun sourceMessageText(m: SourceMessage): String = when (m) {
    is SourceMessage.PlaylistImported -> stringResource(R.string.phone_src_imported, m.name, m.channels)
    is SourceMessage.PlaylistRefreshed -> stringResource(R.string.phone_src_refreshed, m.name, m.channels)
    is SourceMessage.EpgRefreshed -> stringResource(R.string.phone_src_epg_refreshed, m.programs)
    is SourceMessage.PlaylistDeleted -> stringResource(R.string.phone_src_deleted, m.name)
    is SourceMessage.FolderAdded -> stringResource(R.string.phone_src_folder_added, m.name, m.items)
    is SourceMessage.FolderRemoved -> stringResource(R.string.phone_src_folder_removed, m.name)
    is SourceMessage.Rescanned -> stringResource(R.string.phone_src_rescanned, m.items)
    is SourceMessage.FavoriteRemoved -> stringResource(R.string.phone_src_fav_removed, m.name)
    is SourceMessage.Failed -> appErrorMessage(m.error)
}

@Composable
fun MediaSourcesScreen(state: MediaSourcesUiState, actions: MediaSourcesActions, onBack: (() -> Unit)?) {
    var addUrl by rememberSaveable { mutableStateOf(false) }
    var deletePlaylist by remember { mutableStateOf<Playlist?>(null) }
    var removeFolder by remember { mutableStateOf<LocalFolder?>(null) }
    val zone = LocalPhoneZone.current

    val listState = rememberLazyListState()
    // The result banner is inserted above the first item; LazyColumn keeps its key-anchored position, so bring it into view.
    LaunchedEffect(state.message) { if (state.message != null) listState.animateScrollToItem(0) }
    PhoneScreen(title = stringResource(R.string.phone_sources_title), onBack = onBack, listState = listState) {
        state.message?.let { m ->
            item(key = "msg") {
                MessageBanner(sourceMessageText(m), if (m is SourceMessage.Failed) AlertTone.WARNING else AlertTone.SUCCESS, actions.messageShown)
            }
        }

        // ---- IPTV ----
        item(key = "tv") {
            SettingsGroup(stringResource(R.string.phone_src_tv_title), footer = stringResource(R.string.phone_src_tv_footer_keyless)) {
                val defaultEnabled = state.defaultSourceEnabled
                if (defaultEnabled != null) {
                    SwitchRow(
                        title = stringResource(R.string.phone_src_tv_free_switch),
                        subtitle = stringResource(R.string.phone_tv_community_label),
                        checked = defaultEnabled,
                        onCheckedChange = actions.setDefaultSource,
                        icon = InnovaIcons.LiveTv,
                        enabled = MediaSourcesViewModel.KEY_DEFAULT !in state.busy,
                        modifier = Modifier.testTag("tv_free_switch"),
                    )
                    GroupDivider()
                }
                val playlists = state.playlists
                when {
                    playlists == null -> LoadingSkeleton(Modifier.padding(InnovaTheme.spacing.s), rows = 2)
                    playlists.isEmpty() -> EmptyRow(stringResource(R.string.phone_src_tv_empty))
                    else -> playlists.forEachIndexed { i, p ->
                        if (i > 0) GroupDivider()
                        PlaylistRow(p, state.busy, zone, actions, onDelete = { deletePlaylist = p })
                    }
                }
                ActionsRow {
                    SecondaryButton(stringResource(R.string.phone_src_add_url), { addUrl = true }, icon = PhoneIcons.Link, modifier = Modifier.weight(1f).testTag("add_url"))
                    SecondaryButton(
                        stringResource(R.string.phone_src_add_file),
                        actions.pickFile,
                        icon = PhoneIcons.File,
                        loading = MediaSourcesViewModel.KEY_IMPORT in state.busy,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // ---- Local folders ----
        item(key = "folders") {
            SettingsGroup(stringResource(R.string.phone_src_folders_title), footer = stringResource(R.string.phone_src_folders_footer)) {
                val folders = state.folders
                when {
                    folders == null -> LoadingSkeleton(Modifier.padding(InnovaTheme.spacing.s), rows = 2)
                    folders.isEmpty() -> EmptyRow(stringResource(R.string.phone_src_folders_empty))
                    else -> folders.forEachIndexed { i, f ->
                        if (i > 0) GroupDivider()
                        ListRow(
                            title = f.name,
                            subtitle = pluralStringResource(R.plurals.phone_items, f.itemCount, f.itemCount),
                            leading = { RowIcon(InnovaIcons.Folder) },
                            trailingContent = {
                                InnovaIconButton(PhoneIcons.Delete, stringResource(R.string.phone_src_remove_folder_cd, f.name), { removeFolder = f }, modifier = Modifier.testTag("remove_folder_${f.name}"))
                            },
                        )
                    }
                }
                ActionsRow {
                    SecondaryButton(
                        stringResource(R.string.phone_src_add_folder),
                        actions.pickFolder,
                        icon = PhoneIcons.AddFolder,
                        loading = MediaSourcesViewModel.KEY_FOLDER_ADD in state.busy,
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton(
                        stringResource(R.string.phone_src_rescan),
                        actions.rescan,
                        icon = InnovaIcons.Refresh,
                        enabled = !state.folders.isNullOrEmpty(),
                        loading = MediaSourcesViewModel.KEY_RESCAN in state.busy,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // ---- Radio favourites ----
        item(key = "radio") {
            SettingsGroup(stringResource(R.string.phone_src_radio_title), footer = stringResource(R.string.phone_src_radio_footer)) {
                val favs = state.favorites
                when {
                    favs == null -> LoadingSkeleton(Modifier.padding(InnovaTheme.spacing.s), rows = 2)
                    favs.isEmpty() -> EmptyRow(stringResource(R.string.phone_src_radio_empty))
                    else -> favs.forEachIndexed { i, st ->
                        if (i > 0) GroupDivider()
                        ListRow(
                            title = st.name,
                            subtitle = listOfNotNull(st.countryCode, st.codec, st.bitrateKbps?.let { stringResource(R.string.phone_kbps, it) }).joinToString(" • ").ifBlank { null },
                            leading = { RowThumb(st.faviconUrl, InnovaIcons.Radio) },
                            trailingContent = {
                                InnovaIconButton(InnovaIcons.Favorite, stringResource(R.string.phone_src_fav_remove_cd, st.name), { actions.removeFavorite(st) }, tint = InnovaTheme.colors.primary)
                            },
                        )
                    }
                }
            }
        }
    }

    if (addUrl) AddUrlDialog(onDismiss = { addUrl = false }, onSubmit = actions.importUrl)
    deletePlaylist?.let { p ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_src_delete_title),
            body = stringResource(R.string.phone_src_delete_body, p.name),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                actions.delete(p)
                deletePlaylist = null
            },
            onDismiss = { deletePlaylist = null },
        )
    }
    removeFolder?.let { f ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_src_remove_folder_title),
            body = stringResource(R.string.phone_src_remove_folder_body, f.name),
            confirmText = stringResource(R.string.phone_remove),
            onConfirm = {
                actions.removeFolder(f)
                removeFolder = null
            },
            onDismiss = { removeFolder = null },
        )
    }
}

@Composable
private fun PlaylistRow(p: Playlist, busy: Set<String>, zone: java.time.ZoneId, actions: MediaSourcesActions, onDelete: () -> Unit) {
    val refreshing = "playlist:${p.id}" in busy
    val epgBusy = "epg:${p.id}" in busy
    val subtitle = listOfNotNull(
        pluralStringResource(R.plurals.phone_channels, p.channelCount, p.channelCount),
        if (p.epgUrl != null) stringResource(R.string.phone_src_epg_yes) else null,
    ).joinToString(" • ")
    Column(Modifier.fillMaxWidth()) {
        ListRow(
            title = p.name,
            subtitle = subtitle,
            leading = { RowIcon(InnovaIcons.LiveTv) },
            trailingContent = {
                InnovaIconButton(PhoneIcons.Delete, stringResource(R.string.phone_src_delete_cd, p.name), onDelete, modifier = Modifier.testTag("delete_playlist_${p.id}"))
            },
        )
        // Secondary line aligned with the row text (row padding + 40 dp icon + gap): last update + refresh actions.
        Row(
            Modifier.fillMaxWidth().padding(start = InnovaTheme.spacing.m * 2 + 40.dp, end = InnovaTheme.spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.phone_src_updated, formatDateTime(p.updatedAt, zone)),
                style = InnovaTheme.typography.caption,
                color = InnovaTheme.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (p.epgUrl != null) {
                BusyIconButton(epgBusy) {
                    InnovaIconButton(InnovaIcons.Clock, stringResource(R.string.phone_src_refresh_epg_cd, p.name), { actions.refreshEpg(p) })
                }
            }
            BusyIconButton(refreshing) {
                InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_src_refresh_cd, p.name), { actions.refresh(p) })
            }
        }
    }
}

@Composable
private fun BusyIconButton(busy: Boolean, button: @Composable () -> Unit) {
    if (busy) {
        Box(Modifier.size(InnovaTheme.sizes.minTouch), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(20.dp), color = InnovaTheme.colors.primary, strokeWidth = 2.dp, trackColor = Color.Transparent)
        }
    } else {
        button()
    }
}

@Composable
private fun EmptyRow(text: String) {
    Text(
        text,
        style = InnovaTheme.typography.bodySmall,
        color = InnovaTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.m),
    )
}

@Composable
private fun ActionsRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(InnovaTheme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
        content = content,
    )
}

@Composable
private fun AddUrlDialog(onDismiss: () -> Unit, onSubmit: (String, String, String) -> Set<PlaylistFormError>) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var epg by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf(emptySet<PlaylistFormError>()) }
    InnovaDialog(
        title = stringResource(R.string.phone_src_add_url_title),
        body = stringResource(R.string.phone_src_add_url_body),
        onDismiss = onDismiss,
        buttons = {
            SecondaryButton(stringResource(R.string.phone_cancel), onDismiss)
            PrimaryButton(stringResource(R.string.phone_src_import), {
                errors = onSubmit(name, url, epg)
                if (errors.isEmpty()) onDismiss()
            }, icon = PhoneIcons.AddPlaylist, modifier = Modifier.testTag("import_confirm"))
        },
    ) {
        InnovaTextField(
            name, { name = it; errors = errors - PlaylistFormError.NAME_EMPTY },
            label = stringResource(R.string.phone_src_field_name),
            error = if (PlaylistFormError.NAME_EMPTY in errors) stringResource(R.string.phone_src_err_name) else null,
            imeAction = ImeAction.Next,
            testTag = "field_name",
        )
        InnovaTextField(
            url, { url = it; errors = errors - PlaylistFormError.URL_INVALID },
            label = stringResource(R.string.phone_src_field_url),
            placeholder = stringResource(R.string.phone_url_placeholder),
            keyboardType = KeyboardType.Uri,
            error = if (PlaylistFormError.URL_INVALID in errors) stringResource(R.string.phone_src_err_url) else null,
            imeAction = ImeAction.Next,
            testTag = "field_url",
        )
        InnovaTextField(
            epg, { epg = it; errors = errors - PlaylistFormError.EPG_INVALID },
            label = stringResource(R.string.phone_src_field_epg),
            placeholder = stringResource(R.string.phone_url_placeholder),
            helper = stringResource(R.string.phone_optional),
            keyboardType = KeyboardType.Uri,
            error = if (PlaylistFormError.EPG_INVALID in errors) stringResource(R.string.phone_src_err_url) else null,
            testTag = "field_epg",
        )
    }
}
