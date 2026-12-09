package com.innova.drive.ui.car.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.Monogram
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.TvChannel
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.TvFilter
import com.innova.drive.ui.car.state.TvScreenState

@Composable
private fun groupLabel(g: ChannelGroup): String = stringResource(
    when (g) {
        ChannelGroup.NEWS -> R.string.car_tv_group_news
        ChannelGroup.SPORTS -> R.string.car_tv_group_sports
        ChannelGroup.MUSIC -> R.string.car_tv_group_music
        ChannelGroup.GENERAL -> R.string.car_tv_group_general
        ChannelGroup.KIDS -> R.string.car_tv_group_kids
        ChannelGroup.DOCUMENTARY -> R.string.car_tv_group_documentary
        ChannelGroup.OTHER -> R.string.car_tv_group_other
    },
)

/** TV: channel list 35 % left, player 65 % right with now/next EPG underneath. */
@Composable
internal fun TvScreen(state: TvScreenState, safety: SafetyController, playback: CarPlayback) {
    val playlists by state.playlists.collectAsState()
    val channels by state.channels.collectAsState()
    val filter by state.filter.collectAsState()
    val selected by state.selected.collectAsState()
    val nowNext by state.nowNext.collectAsState()
    val communityId by state.communityPlaylistId.collectAsState()
    val defaultLoading by state.defaultLoading.collectAsState()
    val defaultError by state.defaultError.collectAsState()
    val lowData = LocalLowDataMode.current

    if (playlists?.isEmpty() == true) {
        val err = defaultError
        when {
            defaultLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                InlineLoading(text = stringResource(R.string.car_tv_free_loading))
            }
            err != null -> MessageView(
                InnovaIcons.Offline,
                stringResource(R.string.car_tv_free_failed),
                body = appErrorMessage(err),
                tone = AlertTone.WARNING,
                action = { SecondaryButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), state::ensureDefaultSource, icon = InnovaIcons.Refresh) },
            )
            else -> EmptyView(stringResource(R.string.car_tv_no_playlist), body = stringResource(R.string.car_tv_no_playlist_body), icon = InnovaIcons.LiveTv)
        }
        return
    }
    // 800 px screens need a wider list so channel names stay readable; 1280 px keeps the 35/65 board split.
    val listWeight = if (LocalCarLayout.current.compact) 0.42f else 0.35f
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
        Column(Modifier.weight(listWeight).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
                InnovaChip(stringResource(R.string.car_tv_all), filter == TvFilter.All, { state.setFilter(TvFilter.All) })
                InnovaChip(stringResource(R.string.car_tv_favorites), filter == TvFilter.Favorites, { state.setFilter(TvFilter.Favorites) }, icon = InnovaIcons.Star)
                ChannelGroup.entries.forEach { g ->
                    InnovaChip(groupLabel(g), filter == TvFilter.Group(g), { state.setFilter(TvFilter.Group(g)) })
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val list = channels
                when {
                    list == null || playlists == null -> LoadingSkeleton(rows = 5)
                    list.isEmpty() -> EmptyView(stringResource(R.string.car_tv_no_channels), icon = InnovaIcons.Tv)
                    else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(list, key = { it.id }) { ch ->
                            ListRow(
                                title = ch.name,
                                subtitle = ch.groupTitle,
                                leading = { ChannelLogo(ch, lowData) },
                                selected = selected?.id == ch.id,
                                onClick = { state.select(ch) },
                                trailingContent = {
                                    InnovaIconButton(
                                        icon = if (ch.isFavorite) InnovaIcons.Star else InnovaIcons.StarBorder,
                                        contentDescription = stringResource(if (ch.isFavorite) R.string.car_favorite_remove else R.string.car_favorite_add),
                                        onClick = { state.toggleFavorite(ch) },
                                        selected = ch.isFavorite,
                                        tint = if (ch.isFavorite) InnovaTheme.colors.primary else InnovaTheme.colors.textTertiary,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f - listWeight).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
            val ch = selected
            VideoGate(safety, Modifier.fillMaxWidth().weight(1f, fill = true)) {
                if (ch == null) {
                    EmptyView(stringResource(R.string.car_tv_pick_channel), icon = InnovaIcons.LiveTv)
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StreamVideoPlayer(
                            url = ch.streamUrl,
                            headers = ch.httpHeaders,
                            live = true,
                            onStart = playback::pause,
                            modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true),
                        )
                    }
                }
            }
            if (ch != null) EpgPanel(ch, nowNext, community = ch.playlistId == communityId)
        }
    }
}

@Composable
private fun ChannelLogo(ch: TvChannel, lowData: Boolean) {
    if (ch.logoUrl != null && !lowData) {
        Artwork(ch.logoUrl, null, InnovaIcons.Tv, Modifier.width(48.dp).height(40.dp), cornerRadius = InnovaTheme.shapes.small, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    } else {
        Monogram(ch.name)
    }
}

@Composable
private fun EpgPanel(channel: TvChannel, nowNext: Pair<EpgProgram?, EpgProgram?>?, community: Boolean) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    Panel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = InnovaTheme.spacing.l, vertical = InnovaTheme.spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(channel.name, style = type.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            LiveBadge()
        }
        val now = nowNext?.first
        val next = nowNext?.second
        if (now == null && next == null) {
            Text(stringResource(R.string.car_tv_no_epg), style = type.bodySmall, color = colors.textTertiary)
        } else {
            now?.let { EpgLine(stringResource(R.string.car_tv_now), stringResource(R.string.car_time_range, formatClock(it.start, zone), formatClock(it.end, zone)), it.title, highlight = true) }
            next?.let { EpgLine(stringResource(R.string.car_tv_next), formatClock(it.start, zone), it.title, highlight = false) }
        }
        if (community) {
            Text(
                stringResource(R.string.car_tv_community_label),
                style = type.caption,
                color = colors.textTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("tv_community_label"),
            )
        }
    }
}

@Composable
private fun EpgLine(label: String, time: String, title: String, highlight: Boolean) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = type.caption, color = if (highlight) colors.primary else colors.textTertiary, modifier = Modifier.width(48.dp))
        Text(time, style = type.caption.copy(fontFeatureSettings = "tnum"), color = colors.textSecondary, modifier = Modifier.width(92.dp))
        Text(title, style = type.bodySmall, color = if (highlight) colors.textPrimary else colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
