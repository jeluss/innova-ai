package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.SourceAttribution
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.RowThumb
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioStation
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaIds
import com.innova.drive.ui.car.state.RadioScreenState
import com.innova.drive.ui.car.state.RadioSection

@Composable
private fun radioCategoryLabel(c: RadioCategory): String = stringResource(
    when (c) {
        RadioCategory.POPULAR_TR -> R.string.car_radio_cat_popular
        RadioCategory.POP -> R.string.car_radio_cat_pop
        RadioCategory.ROCK -> R.string.car_radio_cat_rock
        RadioCategory.NEWS -> R.string.car_radio_cat_news
        RadioCategory.TURKISH -> R.string.car_radio_cat_turkish
        RadioCategory.FOREIGN -> R.string.car_radio_cat_foreign
        RadioCategory.CLASSICAL -> R.string.car_radio_cat_classical
        RadioCategory.JAZZ -> R.string.car_radio_cat_jazz
    },
)

@Composable
internal fun RadioScreen(state: RadioScreenState, playback: CarPlayback, searchAllowed: Boolean) {
    val section by state.section.collectAsState()
    val favorites by state.favorites.collectAsState()
    val recents by state.recents.collectAsState()
    val favoriteIds by state.favoriteIds.collectAsState()
    val stations by state.stations.collectAsState()
    val playing by playback.state.collectAsState()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf((section as? RadioSection.Search)?.query.orEmpty()) }

    // InnovaMediaService records recents (markPlayed) and the Radio Browser click when playback starts.
    val play: (RadioStation, List<RadioStation>) -> Unit = { station, queue -> playback.playRadio(station, queue) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
        ) {
            InnovaChip(
                stringResource(R.string.car_radio_search),
                selected = section is RadioSection.Search || searching,
                onClick = { searching = true },
                icon = if (searchAllowed) InnovaIcons.Search else InnovaIcons.Lock,
                enabled = searchAllowed,
            )
            InnovaChip(stringResource(R.string.car_radio_favorites), section == RadioSection.Favorites, { searching = false; state.select(RadioSection.Favorites) }, icon = InnovaIcons.Star)
            InnovaChip(stringResource(R.string.car_radio_recents), section == RadioSection.Recents, { searching = false; state.select(RadioSection.Recents) }, icon = InnovaIcons.Recent)
            RadioCategory.entries.forEach { c ->
                InnovaChip(radioCategoryLabel(c), section == RadioSection.Category(c), { searching = false; state.select(RadioSection.Category(c)) })
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (searching && searchAllowed) {
                Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                    CarSearchField(query, stringResource(R.string.car_radio_search_hint), onClick = {}, active = true, onClear = { query = "" })
                    CarKeyboard(
                        onText = { query += it },
                        onBackspace = { query = query.dropLast(1) },
                        onSubmit = {
                            searching = false
                            state.search(query)
                        },
                        onHide = { searching = false },
                        submitLabel = stringResource(R.string.car_radio_search),
                    )
                }
            } else {
                val currentId = MediaIds.radioStationId(playing.mediaId)
                when (val s = section) {
                    RadioSection.Favorites -> {
                        val list = favorites
                        when {
                            list == null -> LoadingSkeleton()
                            list.isEmpty() -> EmptyView(stringResource(R.string.car_radio_no_favorites), body = stringResource(R.string.car_radio_no_favorites_body), icon = InnovaIcons.StarBorder)
                            else -> StationList(list, currentId, favoriteIds, onPlay = { play(it, list) }, onFavorite = state::toggleFavorite)
                        }
                    }
                    RadioSection.Recents -> {
                        val list = recents
                        when {
                            list == null -> LoadingSkeleton()
                            list.isEmpty() -> EmptyView(stringResource(R.string.car_radio_no_recents), icon = InnovaIcons.Recent)
                            else -> StationList(list, currentId, favoriteIds, onPlay = { play(it, list) }, onFavorite = state::toggleFavorite)
                        }
                    }
                    is RadioSection.Category, is RadioSection.Search -> UiStateView(stations, onRetry = state::refresh) { list, _ ->
                        if (list.isEmpty()) {
                            EmptyView(stringResource(R.string.car_radio_no_results), icon = InnovaIcons.Radio)
                        } else {
                            Column {
                                if (s is RadioSection.Search) {
                                    com.innova.drive.core.design.components.SectionHeader(stringResource(R.string.car_radio_search_results, s.query))
                                }
                                Box(Modifier.weight(1f)) {
                                    StationList(list, currentId, favoriteIds, onPlay = { play(it, list) }, onFavorite = state::toggleFavorite)
                                }
                                SourceAttribution(stringResource(com.innova.drive.core.design.R.string.innova_attribution_radio_browser), Modifier.padding(top = InnovaTheme.spacing.xs))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationList(
    stations: List<RadioStation>,
    currentId: String?,
    favoriteIds: Set<String>,
    onPlay: (RadioStation) -> Unit,
    onFavorite: (RadioStation) -> Unit,
) {
    val lowData = LocalLowDataMode.current
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(stations, key = { it.id }) { station ->
            val fav = station.id in favoriteIds
            ListRow(
                title = station.name,
                subtitle = stationSubtitle(station),
                leading = { RowThumb(if (lowData) null else station.faviconUrl, InnovaIcons.Radio) },
                playing = station.id == currentId,
                onClick = { onPlay(station) },
                trailingContent = {
                    InnovaIconButton(
                        icon = if (fav) InnovaIcons.Star else InnovaIcons.StarBorder,
                        contentDescription = stringResource(if (fav) R.string.car_favorite_remove else R.string.car_favorite_add),
                        onClick = { onFavorite(station) },
                        selected = fav,
                        tint = if (fav) InnovaTheme.colors.primary else InnovaTheme.colors.textTertiary,
                    )
                },
            )
        }
    }
}

@Composable
private fun stationSubtitle(station: RadioStation): String {
    if (!station.lastCheckOk) return stringResource(R.string.car_radio_offline_station)
    val bitrate = station.bitrateKbps?.takeIf { it > 0 }?.let { stringResource(R.string.car_radio_bitrate, it) }
    val parts = station.tags.take(2).map { it.replaceFirstChar { c -> c.titlecase(TurkishLocale) } } + listOfNotNull(bitrate)
    return parts.joinToString(" • ")
}
