package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.Hairline
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.Monogram
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SegmentedTab
import com.innova.drive.core.design.components.SegmentedTabs
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.FuelScreenState

@Composable
internal fun FuelScreen(state: FuelScreenState) {
    val fuelType by state.fuelType.collectAsState()
    val sort by state.sort.collectAsState()
    val stations by state.stations.collectAsState()
    val selectedId by state.selectedId.collectAsState()
    val hasPreferred by state.hasPreferredBrands.collectAsState()
    val layout = LocalCarLayout.current
    val navigate = rememberNavigateAction()

    val tabs = FuelType.entries.map { SegmentedTab(it, fuelTypeLabel(it)) }
    val sorts = buildList {
        add(FuelSort.NEAREST to R.string.car_fuel_sort_nearest)
        add(FuelSort.CHEAPEST to R.string.car_fuel_sort_cheapest)
        if (hasPreferred) add(FuelSort.PREFERRED_BRAND to R.string.car_fuel_sort_brand)
        add(FuelSort.BALANCED to R.string.car_fuel_sort_balanced)
    }

    // One quiet header row: fuel type tabs, one sort chip that cycles (label = current order), refresh.
    val currentSort = sorts.firstOrNull { it.first == sort } ?: sorts.first()
    val sortLabel = stringResource(currentSort.second)
    val sortCd = stringResource(R.string.car_fuel_sort_cd, sortLabel)
    val compact = InnovaTheme.sizes.compact
    Column(Modifier.fillMaxSize().padding(ScreenPadding)) {
        // Compact tier: tighter gaps and a label-only sort chip, so the three fuel tabs stay fully visible.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m)) {
            SegmentedTabs(tabs, fuelType, state::selectFuelType, Modifier.weight(1f))
            InnovaChip(
                sortLabel,
                selected = false,
                onClick = {
                    val i = sorts.indexOfFirst { it.first == sort }
                    state.selectSort(sorts[(i + 1).mod(sorts.size)].first)
                },
                icon = if (compact) null else InnovaIcons.Sort,
                modifier = Modifier.semantics { contentDescription = sortCd },
            )
            InnovaIconButton(InnovaIcons.Refresh, stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = state::refresh, tint = InnovaTheme.colors.textSecondary)
        }
        Spacer(Modifier.height(if (compact) InnovaTheme.spacing.xs else InnovaTheme.spacing.m))
        UiStateView(stations, Modifier.weight(1f).fillMaxWidth(), onRetry = state::refresh) { list, _ ->
            if (list.isEmpty()) {
                EmptyView(stringResource(R.string.car_fuel_no_stations), icon = InnovaIcons.Fuel)
            } else {
                val selected = list.firstOrNull { it.id == selectedId }
                val route: (FuelStation) -> Unit = { st -> navigate(NavigationTarget(st.name, st.location, st.address)) }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    if (maxWidth >= SplitMinWidth) {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                            LazyColumn(Modifier.weight(0.58f).fillMaxHeight()) {
                                items(list, key = { it.id }) { station ->
                                    StationRow(station, fuelType, selected = station.id == selectedId) { state.select(station.id) }
                                }
                            }
                            Panel(Modifier.weight(0.42f).fillMaxHeight(), radius = InnovaTheme.shapes.large, contentPadding = PaddingValues(InnovaTheme.spacing.l)) {
                                if (selected == null) {
                                    EmptyView(stringResource(R.string.car_fuel_select_station), icon = InnovaIcons.Fuel)
                                } else {
                                    StationDetail(selected, onRoute = { route(selected) })
                                }
                            }
                        }
                    } else {
                        // 800×480 / CN7: one full-width list; the selected station opens in place (prices + route).
                        LazyColumn(Modifier.fillMaxSize()) {
                            list.forEach { station ->
                                item(key = station.id) {
                                    StationRow(station, fuelType, selected = station.id == selectedId) { state.select(station.id) }
                                }
                                if (station.id == selectedId) {
                                    item(key = "detail_" + station.id) { InlineDetail(station, fuelType, onRoute = { route(station) }) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SplitMinWidth = 720.dp

/** Selected station on narrow panels: every fuel's price in a row, then the update time and the route button. */
@Composable
private fun InlineDetail(station: FuelStation, fuelType: FuelType, onRoute: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Column(
        Modifier.fillMaxWidth().padding(start = InnovaTheme.spacing.l, end = InnovaTheme.spacing.l, top = InnovaTheme.spacing.s, bottom = InnovaTheme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl)) {
            FuelType.entries.forEach { t ->
                val price = station.priceFor(t)
                Column {
                    Text(fuelTypeLabel(t), style = type.bodySmall, color = colors.textSecondary, maxLines = 1, softWrap = false)
                    if (price != null) {
                        Text(priceText(price.pricePerLiter), style = type.numeric, color = if (t == fuelType) colors.textPrimary else colors.textSecondary, maxLines = 1, softWrap = false)
                    } else {
                        Text(stringResource(R.string.car_fuel_no_price), style = type.bodySmall, color = colors.textTertiary, maxLines = 2)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val price = station.priceFor(fuelType)
            Column(Modifier.weight(1f)) {
                if (price != null) {
                    if (price.kind != PriceKind.STATION) InfoPill(priceKindLabel(price.kind))
                    Text(stringResource(R.string.car_fuel_updated, updatedText(price.updatedAt)), style = type.caption, color = colors.textTertiary, maxLines = 2)
                }
            }
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            PrimaryButton(stringResource(R.string.car_fuel_route), onClick = onRoute, icon = InnovaIcons.Navigate)
        }
    }
}

@Composable
internal fun StationRow(station: FuelStation, fuelType: FuelType, selected: Boolean, onClick: () -> Unit) {
    val price = station.priceFor(fuelType)
    val zone = LocalCarZone.current
    val subtitle = listOfNotNull(distanceText(station.distanceMeters), station.address).joinToString(" • ")
    ListRow(
        title = station.name,
        subtitle = subtitle,
        leading = { Monogram(station.brandDisplayName ?: station.name) },
        trailingValue = price?.let { priceText(it.pricePerLiter) },
        // Station prices show their time; averages say so in two words (never passed off as this station's price).
        trailingCaption = if (price != null) {
            if (price.kind == PriceKind.STATION) updatedText(price.updatedAt) else priceKindLabel(price.kind)
        } else {
            stringResource(R.string.car_fuel_no_price)
        },
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun StationDetail(station: FuelStation, onRoute: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Monogram(station.brandDisplayName ?: station.name)
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Column(Modifier.weight(1f)) {
                    Text(station.name, style = type.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(distanceText(station.distanceMeters), station.address).joinToString(" • "),
                        style = type.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            FuelType.entries.forEachIndexed { i, t ->
                if (i > 0) Hairline()
                PriceLine(t, station.priceFor(t))
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        PrimaryButton(stringResource(R.string.car_fuel_route), onClick = onRoute, icon = InnovaIcons.Navigate, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PriceLine(type: FuelType, price: FuelPrice?) {
    val colors = InnovaTheme.colors
    val typo = InnovaTheme.typography
    val zone = LocalCarZone.current
    // Line 1: fuel + price; line 2: the price's kind (averages) or update time (station prices).
    Column(Modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fuelTypeLabel(type), style = typo.body, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
            if (price != null) {
                Text(priceText(price.pricePerLiter), style = typo.numeric, color = colors.textPrimary, maxLines = 1, softWrap = false)
            } else {
                Text(stringResource(R.string.car_fuel_no_price), style = typo.bodySmall, color = colors.textTertiary, maxLines = 1)
            }
        }
        if (price != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (price.kind != PriceKind.STATION) {
                    InfoPill(priceKindLabel(price.kind))
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                }
                Text(stringResource(R.string.car_fuel_updated, updatedText(price.updatedAt)), style = typo.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
