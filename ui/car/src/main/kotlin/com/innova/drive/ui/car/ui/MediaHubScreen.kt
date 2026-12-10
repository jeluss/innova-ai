package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SegmentedTab
import com.innova.drive.core.design.components.SegmentedTabs
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SafetyController
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.state.VideoLockReason
import com.innova.drive.ui.car.state.videoLockReason

@Composable
internal fun MediaHubScreen(holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    if (nav.nowPlayingOpen) {
        NowPlayingScreen(holders, playback)
        return
    }
    val safety by holders.safety.collectAsState()
    val lock = videoLockReason(safety, LocalDisplayTarget.current)
    // Six tabs: icons only where there is room for them next to the label.
    val withIcons = !LocalCarLayout.current.compact
    fun icon(i: androidx.compose.ui.graphics.vector.ImageVector) = i.takeIf { withIcons }
    val lockBadge = if (lock != null) InnovaIcons.Lock else null
    val tabs = listOf(
        SegmentedTab(MediaTab.RADIO, stringResource(R.string.car_media_tab_radio), icon(InnovaIcons.Radio)),
        SegmentedTab(MediaTab.SPOTIFY, stringResource(R.string.car_media_tab_spotify), icon(InnovaIcons.Spotify)),
        SegmentedTab(MediaTab.LOCAL, stringResource(R.string.car_media_tab_local), icon(InnovaIcons.Folder)),
        SegmentedTab(MediaTab.TV, stringResource(R.string.car_media_tab_tv), icon(InnovaIcons.LiveTv), badge = lockBadge),
        SegmentedTab(MediaTab.YOUTUBE, stringResource(R.string.car_media_tab_youtube), icon(InnovaIcons.YouTube), badge = lockBadge),
        SegmentedTab(MediaTab.BROWSER, stringResource(R.string.car_media_tab_browser), icon(InnovaIcons.Browser), badge = lockBadge),
    )
    Column(Modifier.fillMaxSize().padding(ScreenPadding)) {
        SegmentedTabs(tabs, nav.mediaTab, onSelect = { nav.mediaTab = it })
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (nav.mediaTab) {
                MediaTab.RADIO -> RadioScreen(holders.radio, playback, searchAllowed = lock == null)
                MediaTab.SPOTIFY -> SpotifyScreen(holders.spotify)
                MediaTab.LOCAL -> LocalMediaScreen(holders.local, playback, holders.deps.safety)
                MediaTab.TV -> TvScreen(holders.tv, holders.deps.safety, playback)
                MediaTab.YOUTUBE -> YouTubeScreen(holders.youtube, holders.deps.safety, playback, onOpenHome = {
                    holders.browser.open(com.innova.drive.ui.car.state.BrowserDefaults.YOUTUBE_HOME)
                    nav.mediaTab = MediaTab.BROWSER
                })
                MediaTab.BROWSER -> BrowserScreen(holders.browser, holders.deps.safety)
            }
        }
    }
}

/**
 * Shows [content] only while video is allowed on the current display. When the safety state turns
 * disallowed, [content] leaves composition immediately: players inside it are paused/released and hidden.
 */
@Composable
internal fun VideoGate(safety: SafetyController, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state by safety.state.collectAsState()
    val reason = videoLockReason(state, LocalDisplayTarget.current)
    if (reason != null) {
        LockedVideoPanel(reason, onConfirm = { safety.confirmParked() }, modifier = modifier)
    } else {
        Box(modifier) { content() }
    }
}

/** Calm locked state: lock icon, "Video yalnızca park halindeyken", reason, optional confirm button. */
@Composable
internal fun LockedVideoPanel(reason: VideoLockReason, onConfirm: () -> Boolean, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    var rejected by remember(reason) { mutableStateOf(false) }
    val title = stringResource(R.string.car_video_locked_title)
    Panel(modifier.fillMaxSize().semantics { contentDescription = title }, verticalArrangement = Arrangement.Center) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TintedIconCircle(InnovaIcons.Lock, AlertTone.INFO, size = 56.dp)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(title, style = type.title, color = colors.textPrimary, textAlign = TextAlign.Center, maxLines = 2)
            Spacer(Modifier.height(InnovaTheme.spacing.xs))
            Text(
                stringResource(
                    when (reason) {
                        VideoLockReason.NOT_CONNECTED -> R.string.car_video_reason_not_connected
                        VideoLockReason.NO_SPEED_SIGNAL -> R.string.car_video_reason_no_speed
                        VideoLockReason.MOVING -> R.string.car_video_reason_moving
                        VideoLockReason.NEEDS_CONFIRMATION -> R.string.car_video_reason_confirm
                        VideoLockReason.VERIFYING -> R.string.car_video_reason_verifying
                    },
                ),
                style = type.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 3,
                modifier = Modifier.widthIn(max = 380.dp),
            )
            if (reason.canConfirm) {
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                PrimaryButton(
                    stringResource(R.string.car_video_confirm_parked),
                    onClick = { rejected = !onConfirm() },
                    icon = InnovaIcons.Parking,
                )
                if (rejected) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    Text(stringResource(R.string.car_video_confirm_rejected), style = type.caption, color = colors.warning)
                }
            }
        }
    }
}
