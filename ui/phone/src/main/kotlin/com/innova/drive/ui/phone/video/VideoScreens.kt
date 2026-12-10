package com.innova.drive.ui.phone.video

import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.MessageView
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.SettingsGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.ui.phone.components.EmptyView
import com.innova.drive.ui.phone.components.ErrorView
import com.innova.drive.ui.phone.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.ui.phone.components.ListRow
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Monogram
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.core.design.components.RowThumb
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.StaleDataCaption
import com.innova.drive.core.design.components.formatDuration
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneTopBar

/** Top bar + optional fixed player area + scrolling list, centred and width-limited. */
@Composable
private fun VideoFrame(
    title: String,
    onBack: () -> Unit,
    player: (@Composable () -> Unit)?,
    fullscreen: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    // The player keeps the same position in the composition in both modes, so toggling fullscreen does not
    // recreate (and rebuffer) it; only modifiers change and the surrounding chrome leaves composition.
    Column(Modifier.fillMaxSize().background(if (fullscreen) VideoCanvas else InnovaTheme.colors.background)) {
        if (!fullscreen) PhoneTopBar(title, onBack = onBack)
        Box(Modifier.fillMaxWidth().weight(1f).then(if (fullscreen) Modifier else Modifier.imePadding()), contentAlignment = Alignment.TopCenter) {
            Column((if (fullscreen) Modifier else Modifier.widthIn(max = PhoneContentMaxWidth)).fillMaxSize()) {
                if (player != null) {
                    Column(
                        if (fullscreen) {
                            Modifier.fillMaxSize().testTag("tv_fullscreen_frame")
                        } else {
                            Modifier.padding(horizontal = PhoneTheme.gutter).padding(bottom = InnovaTheme.spacing.m)
                        },
                    ) { player() }
                }
                if (!fullscreen) {
                    LazyColumn(
                        Modifier.fillMaxSize().testTag("video_list"),
                        contentPadding = PaddingValues(start = PhoneTheme.gutter, end = PhoneTheme.gutter, bottom = InnovaTheme.spacing.xxl),
                        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs),
                        content = content,
                    )
                }
            }
        }
    }
}

// ---------------- TV ----------------

/** What the TV screen can ask for; the route binds these to [TvViewModel]. */
class TvActions(
    val select: (TvChannel?) -> Unit,
    val setQuery: (String) -> Unit,
    val setFavoritesOnly: (Boolean) -> Unit,
    val toggleFavorite: (TvChannel) -> Unit,
    val ensureDefaultSource: () -> Unit,
)

/** Draws the video for a channel; the route passes the ExoPlayer, tests a stand-in. */
typealias TvPlayerSlot = @Composable (channel: TvChannel, fullscreen: Boolean, onToggleFullscreen: () -> Unit, modifier: Modifier) -> Unit

@Composable
fun TvRoute(playback: CarPlayback, onBack: () -> Unit, onOpenSources: () -> Unit, viewModel: TvViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    TvScreen(
        state = state,
        fullscreen = fullscreen,
        onFullscreenChange = { fullscreen = it },
        onBack = onBack,
        onOpenSources = onOpenSources,
        actions = TvActions(viewModel::select, viewModel::setQuery, viewModel::setFavoritesOnly, viewModel::toggleFavorite, viewModel::ensureDefaultSource),
        player = { ch, fs, toggle, modifier ->
            PhoneStreamPlayer(
                url = ch.streamUrl,
                headers = ch.httpHeaders,
                live = true,
                onStart = playback::pause,
                fullscreen = fs,
                onToggleFullscreen = toggle,
                modifier = modifier,
            )
        },
    )
}

/**
 * Live TV: channel list with the player on top. The player has a fullscreen button: landscape, immersive (system
 * bars and bottom navigation hidden), tap for exit + play/pause, back leaves fullscreen first. Fullscreen ends by
 * itself when the video gate closes (connected car starts moving) or the channel is closed; the gate is never
 * bypassed — while it is closed only [VideoLockedPanel] is composed.
 */
@Composable
fun TvScreen(
    state: TvUiState,
    fullscreen: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    actions: TvActions,
    player: TvPlayerSlot,
) {
    val selected = state.selected
    val isFullscreen = fullscreen && selected != null && state.gate.allowed
    LaunchedEffect(fullscreen, selected, state.gate.allowed) {
        if (fullscreen && (selected == null || !state.gate.allowed)) onFullscreenChange(false)
    }
    ImmersiveFullscreen(isFullscreen)
    BackHandler(enabled = selected != null && !isFullscreen) { actions.select(null) }
    BackHandler(enabled = isFullscreen) { onFullscreenChange(false) }
    VideoFrame(
        title = selected?.name ?: stringResource(R.string.phone_video_tv),
        onBack = { if (selected != null) actions.select(null) else onBack() },
        fullscreen = isFullscreen,
        player = selected?.let { ch ->
            {
                if (state.gate.allowed) {
                    player(ch, isFullscreen, { onFullscreenChange(!isFullscreen) }, if (isFullscreen) Modifier.fillMaxSize() else Modifier.videoBox())
                } else {
                    VideoLockedPanel(Modifier.videoBox())
                }
                if (!isFullscreen) ChannelInfo(ch, state.nowNext, onToggleFavorite = { actions.toggleFavorite(ch) })
            }
        },
    ) {
        val defaultFailed = state.defaultState as? DefaultSourceState.Failed
        if (state.communityPlaylistId != null && defaultFailed != null) {
            item(key = "community") {
                Text(
                    stringResource(R.string.phone_tv_free_failed_cached),
                    style = PhoneTheme.typography.caption,
                    color = InnovaTheme.colors.warning,
                )
            }
        }
        item(key = "search") {
            InnovaTextField(
                state.query,
                actions.setQuery,
                label = stringResource(R.string.phone_tv_search),
                placeholder = stringResource(R.string.phone_tv_search_hint),
                leadingIcon = InnovaIcons.Search,
                imeAction = ImeAction.Search,
            )
        }
        item(key = "filter") {
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                InnovaChip(stringResource(R.string.phone_tv_all), selected = !state.favoritesOnly, onClick = { actions.setFavoritesOnly(false) })
                InnovaChip(stringResource(R.string.phone_tv_favorites), selected = state.favoritesOnly, onClick = { actions.setFavoritesOnly(true) }, icon = InnovaIcons.Star)
            }
        }
        val channels = state.channels
        when {
            !state.hasPlaylists && state.defaultEnabled && state.defaultState == DefaultSourceState.Loading -> item(key = "free_loading") {
                Column {
                    InlineLoading(text = stringResource(R.string.phone_tv_free_loading))
                    LoadingSkeleton(rows = 5)
                }
            }
            !state.hasPlaylists && state.defaultEnabled && defaultFailed != null -> item(key = "free_failed") {
                MessageView(
                    InnovaIcons.Warning,
                    stringResource(R.string.phone_tv_free_failed),
                    body = appErrorMessage(defaultFailed.error),
                    tone = AlertTone.WARNING,
                    modifier = Modifier.height(260.dp),
                    action = { SecondaryButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), actions.ensureDefaultSource, icon = InnovaIcons.Refresh) },
                )
            }
            !state.hasPlaylists -> item(key = "no_pl") {
                EmptyView(
                    stringResource(R.string.phone_tv_no_playlists),
                    body = stringResource(if (state.defaultEnabled) R.string.phone_tv_no_playlists_body else R.string.phone_tv_free_hidden_body),
                    icon = InnovaIcons.LiveTv,
                    modifier = Modifier.height(260.dp),
                    action = { PrimaryButton(stringResource(R.string.phone_sources_title), onOpenSources, icon = InnovaIcons.Settings) },
                )
            }
            channels == null -> item(key = "loading") { LoadingSkeleton(rows = 5) }
            channels.isEmpty() -> item(key = "empty") {
                EmptyView(stringResource(R.string.phone_tv_no_match), modifier = Modifier.height(200.dp))
            }
            else -> items(channels, key = { it.id }) { ch ->
                ListRow(
                    title = ch.name,
                    subtitle = ch.groupTitle,
                    leading = {
                        if (ch.logoUrl != null && !state.lowData) RowThumb(ch.logoUrl, InnovaIcons.LiveTv) else Monogram(ch.name)
                    },
                    trailingContent = if (ch.isFavorite) {
                        { RowIcon(InnovaIcons.Star) }
                    } else {
                        null
                    },
                    playing = ch.id == selected?.id,
                    onClick = { actions.select(ch) },
                )
            }
        }
    }
}

@Composable
private fun ChannelInfo(ch: TvChannel, nowNext: Pair<EpgProgram?, EpgProgram?>?, onToggleFavorite: () -> Unit) {
    val colors = InnovaTheme.colors
    val zone = LocalPhoneZone.current
    Row(Modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val now = nowNext?.first
            val next = nowNext?.second
            if (now == null && next == null) {
                Text(stringResource(R.string.phone_tv_no_epg), style = PhoneTheme.typography.caption, color = colors.textTertiary)
            }
            now?.let {
                Text(
                    stringResource(R.string.phone_tv_now, formatTime(it.start, zone), it.title),
                    style = PhoneTheme.typography.body,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            next?.let {
                Text(
                    stringResource(R.string.phone_tv_next, formatTime(it.start, zone), it.title),
                    style = PhoneTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        InnovaIconButton(
            if (ch.isFavorite) InnovaIcons.Star else InnovaIcons.StarBorder,
            stringResource(if (ch.isFavorite) R.string.phone_tv_unfavorite else R.string.phone_tv_favorite),
            onToggleFavorite,
            selected = ch.isFavorite,
        )
    }
}

// ---------------- YouTube ----------------

@Composable
private fun linkErrorText(error: AppError): String = when {
    error is AppError.Parse && error.detail == YouTubeLinks.NOT_A_LINK -> stringResource(R.string.phone_yt_link_invalid)
    error is AppError.Unsupported && error.reason == NOT_EMBEDDABLE -> stringResource(R.string.phone_yt_not_embeddable)
    else -> appErrorMessage(error)
}

@Composable
private fun channelErrorText(error: AppError): String = when {
    error is AppError.Unsupported && error.reason == YouTubeLinks.HANDLE_NEEDS_KEY -> stringResource(R.string.phone_yt_handle_needs_key)
    error is AppError.Parse && error.detail == YouTubeLinks.NOT_A_LINK -> stringResource(R.string.phone_yt_channel_invalid)
    error == AppError.NoData -> stringResource(R.string.phone_yt_channel_not_found)
    else -> appErrorMessage(error)
}

/** Same reason string as `YouTubePublicClient.NOT_EMBEDDABLE` in `:data:youtube` (UI does not depend on data modules). */
private const val NOT_EMBEDDABLE = "not_embeddable"

/**
 * YouTube without any key: pasted/shared links, channels via the public RSS feed, search handed to the official
 * YouTube app. With the optional user key the search box searches in-app (YouTube Data API).
 */
@Composable
fun YouTubeRoute(playback: CarPlayback, onBack: () -> Unit, onOpenKeys: () -> Unit, viewModel: YouTubeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.selected != null) { viewModel.select(null) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshKey()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    var playerError by remember { mutableStateOf(false) }
    var searchFailed by remember { mutableStateOf(false) }
    val selected = state.selected
    VideoFrame(
        title = stringResource(R.string.phone_video_youtube),
        onBack = { if (selected != null) viewModel.select(null) else onBack() },
        player = selected?.let { v ->
            {
                if (state.gate.allowed) {
                    PhoneYouTubePlayer(
                        videoId = v.videoId,
                        startSeconds = state.startSeconds,
                        onStart = {
                            playerError = false
                            playback.pause()
                        },
                        onProgress = { viewModel.onProgress(v, it) },
                        onError = { playerError = true },
                        modifier = Modifier.videoBox(),
                    )
                } else {
                    VideoLockedPanel(Modifier.videoBox())
                }
                Text(v.title, style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = InnovaTheme.spacing.s))
                Text(v.channelTitle, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textSecondary)
                if (playerError) {
                    Text(stringResource(R.string.phone_yt_player_error), style = PhoneTheme.typography.caption, color = InnovaTheme.colors.warning)
                }
            }
        },
    ) {
        // ---- paste a link ----
        item(key = "link") {
            val linkError = (state.linkAction as? ActionState.Failed)?.error
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    InnovaTextField(
                        state.link,
                        viewModel::setLink,
                        label = stringResource(R.string.phone_yt_link_label),
                        placeholder = stringResource(R.string.phone_yt_link_hint),
                        leadingIcon = PhoneIcons.Link,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        modifier = Modifier.weight(1f),
                        testTag = "yt_link",
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    PrimaryButton(
                        stringResource(R.string.phone_yt_link_play),
                        { viewModel.playLink() },
                        icon = InnovaIcons.Play,
                        enabled = state.link.isNotBlank(),
                        loading = state.linkAction == ActionState.Running,
                    )
                }
                if (linkError != null) {
                    Text(linkErrorText(linkError), style = PhoneTheme.typography.caption, color = InnovaTheme.colors.warning, modifier = Modifier.padding(top = InnovaTheme.spacing.xs))
                }
            }
        }

        // ---- search: YouTube app without key, in-app with the optional key ----
        item(key = "search") {
            Column(Modifier.padding(top = InnovaTheme.spacing.s)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    InnovaTextField(
                        state.query,
                        viewModel::setQuery,
                        label = stringResource(R.string.phone_yt_search),
                        placeholder = stringResource(R.string.phone_yt_search_hint),
                        leadingIcon = InnovaIcons.Search,
                        imeAction = ImeAction.Search,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    if (state.hasKey) {
                        PrimaryButton(stringResource(R.string.phone_search), viewModel::search, enabled = state.query.isNotBlank(), loading = state.results == UiState.Loading)
                    } else {
                        SecondaryButton(
                            stringResource(R.string.phone_search),
                            { searchFailed = !MediaIntents.youTubeSearch(context, state.query) },
                            icon = InnovaIcons.OpenExternal,
                            enabled = state.query.isNotBlank(),
                        )
                    }
                }
                if (!state.hasKey && searchFailed) {
                    Text(
                        stringResource(R.string.phone_yt_search_external_failed),
                        style = PhoneTheme.typography.caption,
                        color = InnovaTheme.colors.warning,
                        modifier = Modifier.padding(top = InnovaTheme.spacing.xs),
                    )
                }
            }
        }
        when (val r = state.results) {
            null -> Unit
            UiState.Loading -> item(key = "loading") { LoadingSkeleton(rows = 5) }
            is UiState.Failed -> item(key = "error") {
                Box(Modifier.fillMaxWidth().height(220.dp)) { ErrorView(r.error, onRetry = viewModel::search) }
            }
            is UiState.Ready -> {
                val prov = r.provenance
                if (r.staleError != null && prov != null) item(key = "stale") { StaleDataCaption(prov.fetchedAt) }
                if (r.data.isEmpty()) item(key = "none") { EmptyView(stringResource(R.string.phone_yt_no_results), modifier = Modifier.height(160.dp)) }
                items(r.data, key = { "s_" + it.videoId }) { v -> VideoRow(v, state.lowData) { viewModel.select(v) } }
            }
        }

        // ---- channels (public RSS) ----
        item(key = "channels") {
            SettingsGroup(stringResource(R.string.phone_yt_channels_title)) {
                if (state.subscriptions.isEmpty()) {
                    Text(
                        stringResource(R.string.phone_yt_channels_empty),
                        style = PhoneTheme.typography.bodySmall,
                        color = InnovaTheme.colors.textSecondary,
                        modifier = Modifier.padding(vertical = InnovaTheme.spacing.s),
                    )
                }
                state.subscriptions.forEachIndexed { i, c ->
                    if (i > 0) GroupDivider()
                    ListRow(
                        title = c.title,
                        leading = { Monogram(c.title) },
                        trailingContent = {
                            InnovaIconButton(PhoneIcons.Delete, stringResource(R.string.phone_yt_remove_channel_cd, c.title), { viewModel.removeChannel(c) })
                        },
                    )
                }
                GroupDivider()
                val channelError = (state.channelAction as? ActionState.Failed)?.error
                Column(Modifier.padding(vertical = InnovaTheme.spacing.m)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        InnovaTextField(
                            state.channelInput,
                            viewModel::setChannelInput,
                            label = stringResource(R.string.phone_yt_add_channel_label),
                            placeholder = stringResource(R.string.phone_yt_add_channel_hint),
                            keyboardType = KeyboardType.Uri,
                            modifier = Modifier.weight(1f),
                            testTag = "yt_channel_input",
                        )
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                        SecondaryButton(
                            stringResource(R.string.phone_yt_add),
                            { viewModel.addChannel() },
                            icon = PhoneIcons.Add,
                            enabled = state.channelInput.isNotBlank(),
                            loading = state.channelAction == ActionState.Running,
                        )
                    }
                    val added = state.channelAdded
                    if (channelError != null || added != null) {
                        Text(
                            if (channelError != null) channelErrorText(channelError) else stringResource(R.string.phone_yt_channel_added, added!!),
                            style = PhoneTheme.typography.caption,
                            color = if (channelError != null) InnovaTheme.colors.warning else InnovaTheme.colors.success,
                            modifier = Modifier.padding(top = InnovaTheme.spacing.xs),
                        )
                    }
                }
            }
        }
        if (state.suggested.isNotEmpty()) {
            item(key = "suggested") {
                SettingsGroup(stringResource(R.string.phone_yt_suggested)) {
                    state.suggested.forEachIndexed { i, c ->
                        if (i > 0) GroupDivider()
                        ListRow(
                            title = c.title,
                            leading = { Monogram(c.title) },
                            trailingContent = { RowIcon(PhoneIcons.Add) },
                            enabled = state.channelAction != ActionState.Running,
                            onClick = { viewModel.addChannel(c.channelId) },
                        )
                    }
                }
            }
        }

        // ---- latest uploads of followed channels ----
        when (val f = state.feed) {
            null -> Unit
            UiState.Loading -> item(key = "feed_loading") { LoadingSkeleton(rows = 4) }
            is UiState.Failed -> item(key = "feed_error") {
                Box(Modifier.fillMaxWidth().height(200.dp)) { ErrorView(f.error, onRetry = viewModel::refreshFeed) }
            }
            is UiState.Ready -> {
                item(key = "feed_h") {
                    com.innova.drive.ui.phone.components.SectionTitle(stringResource(R.string.phone_yt_feed_title))
                }
                val prov = f.provenance
                if (f.staleError != null && prov != null) item(key = "feed_stale") { StaleDataCaption(prov.fetchedAt) }
                if (f.data.isEmpty()) item(key = "feed_none") { EmptyView(stringResource(R.string.phone_yt_feed_empty), modifier = Modifier.height(140.dp)) }
                items(f.data, key = { "f_" + it.videoId }) { v -> VideoRow(v, state.lowData) { viewModel.select(v) } }
            }
        }

        // ---- recents ----
        if (state.recents.isNotEmpty()) {
            item(key = "recent_h") {
                com.innova.drive.ui.phone.components.SectionTitle(stringResource(R.string.phone_yt_recents_keyless))
            }
            items(state.recents, key = { "r_" + it.videoId }) { v -> VideoRow(v, state.lowData) { viewModel.select(v) } }
        }
    }
}

@Composable
private fun VideoRow(v: com.innova.drive.core.model.YouTubeVideo, lowData: Boolean, onClick: () -> Unit) {
    ListRow(
        title = v.title,
        subtitle = v.channelTitle,
        leading = { RowThumb(if (lowData) null else v.thumbnailUrl, InnovaIcons.YouTube) },
        trailingContent = if (v.isLive) {
            { LiveBadge() }
        } else {
            null
        },
        trailingValue = if (!v.isLive) v.durationSeconds?.let { formatDuration(it * 1000) } else null,
        onClick = onClick,
    )
}

// ---------------- Local video ----------------

@Composable
fun LocalVideoRoute(playback: CarPlayback, onBack: () -> Unit, onOpenSources: () -> Unit, viewModel: LocalVideoViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.selected != null || state.folder != null) {
        if (state.selected != null) viewModel.select(null) else viewModel.openFolder(null)
    }
    val selected = state.selected
    VideoFrame(
        title = state.folder?.name ?: stringResource(R.string.phone_video_local),
        onBack = {
            when {
                selected != null -> viewModel.select(null)
                state.folder != null -> viewModel.openFolder(null)
                else -> onBack()
            }
        },
        player = selected?.let { item ->
            {
                if (state.gate.allowed) {
                    PhoneStreamPlayer(
                        url = item.uri,
                        live = false,
                        startPositionMs = state.startPositionMs,
                        onStart = playback::pause,
                        onPosition = { viewModel.savePosition(item, it) },
                        modifier = Modifier.videoBox(),
                    )
                } else {
                    VideoLockedPanel(Modifier.videoBox())
                }
                Text(item.title, style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = InnovaTheme.spacing.s))
            }
        },
    ) {
        val folder = state.folder
        if (folder == null) {
            val folders = state.folders
            when {
                folders == null -> item(key = "loading") { LoadingSkeleton(rows = 3) }
                folders.isEmpty() -> item(key = "empty") {
                    EmptyView(
                        stringResource(R.string.phone_local_no_folders),
                        body = stringResource(R.string.phone_local_no_folders_body),
                        icon = InnovaIcons.Folder,
                        modifier = Modifier.height(260.dp),
                        action = { PrimaryButton(stringResource(R.string.phone_sources_title), onOpenSources, icon = InnovaIcons.Settings) },
                    )
                }
                else -> items(folders, key = { it.uri }) { f ->
                    ListRow(f.name, leading = { RowIcon(InnovaIcons.Folder) }, showChevron = true, onClick = { viewModel.openFolder(f) })
                }
            }
        } else {
            when (val r = state.items) {
                null, UiState.Loading -> item(key = "loading") { LoadingSkeleton(rows = 4) }
                is UiState.Failed -> item(key = "error") {
                    Box(Modifier.fillMaxWidth().height(260.dp)) { ErrorView(r.error, onRetry = viewModel::retry) }
                }
                is UiState.Ready -> {
                    if (r.data.isEmpty()) {
                        item(key = "none") { EmptyView(stringResource(R.string.phone_local_no_videos), modifier = Modifier.height(200.dp)) }
                    }
                    items(r.data, key = { it.uri }) { v ->
                        ListRow(
                            title = v.title,
                            subtitle = v.mimeType,
                            leading = { RowIcon(InnovaIcons.VideoFile) },
                            trailingValue = v.durationMs?.let(::formatDuration),
                            playing = v.uri == selected?.uri,
                            onClick = { viewModel.select(v) },
                        )
                    }
                }
            }
        }
    }
}
