package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.SourceAttribution
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.PlacesScreenState

/** Category order on the grid: most useful while driving first. */
private val CategoryOrder = listOf(
    PlaceCategory.FUEL, PlaceCategory.PARKING, PlaceCategory.REST_AREA, PlaceCategory.RESTAURANT,
    PlaceCategory.CAFE, PlaceCategory.SUPERMARKET, PlaceCategory.PHARMACY, PlaceCategory.HOSPITAL,
    PlaceCategory.EV_CHARGING, PlaceCategory.CAR_REPAIR, PlaceCategory.TIRE_SHOP,
)

@Composable
internal fun PlacesScreen(state: PlacesScreenState) {
    val category by state.category.collectAsState()
    val places by state.places.collectAsState()
    val navigate = rememberNavigateAction()
    val c = category
    Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
        if (c == null) {
            val compact = LocalCarLayout.current.compact
            LazyVerticalGrid(
                columns = GridCells.Fixed(
                    when {
                        LocalCarLayout.current.ultraWide -> 6
                        compact -> 3
                        else -> 4
                    },
                ),
                horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
                verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(CategoryOrder) { cat ->
                    Tile(placeCategoryIcon(cat), placeCategoryLabel(cat), onClick = { state.open(cat) }, compact = true)
                }
            }
        } else {
            UiStateView(places, onRetry = state::refresh) { list, _ ->
                if (list.isEmpty()) {
                    EmptyView(stringResource(R.string.car_place_none), icon = placeCategoryIcon(c))
                } else {
                    Column(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(list, key = { it.id }) { place -> PlaceRow(place) { navigate(NavigationTarget(place.name, place.location, place.address)) } }
                        }
                        SourceAttribution(stringResource(com.innova.drive.core.design.R.string.innova_attribution_osm), Modifier.padding(top = InnovaTheme.spacing.xs))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(place: Place, onNavigate: () -> Unit) {
    val colors = InnovaTheme.colors
    // Open/closed only when the repository computed it from reliable opening hours.
    val open = place.isOpenNow
    ListRow(
        title = place.name,
        subtitle = place.address,
        leading = { RowIcon(placeCategoryIcon(place.category)) },
        trailingValue = distanceText(place.distanceMeters),
        trailingCaption = open?.let { stringResource(if (it) R.string.car_place_open else R.string.car_place_closed) },
        trailingCaptionColor = open?.let { if (it) colors.success else colors.danger },
        onClick = onNavigate,
        trailingContent = {
            InnovaIconButton(InnovaIcons.Navigate, stringResource(R.string.car_navigate), onClick = onNavigate, tint = colors.primary)
        },
    )
}
