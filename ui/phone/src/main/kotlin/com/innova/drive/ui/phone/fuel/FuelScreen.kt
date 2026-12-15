package com.innova.drive.ui.phone.fuel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.VehicleRepository
import com.innova.drive.core.model.map
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.TurkishLocale
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.formatMoney
import com.innova.drive.ui.phone.common.formatPriceNumber
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.priceText
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.PhoneCard
import com.innova.drive.ui.phone.components.PhoneCardShape
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneHairline
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.phoneCard
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Nearby stations for one fuel type, split into what the screen shows. Pure ([fuelOverview]). */
data class FuelOverview(
    val fuelType: FuelType,
    /** Mean of the stations that list a price for [fuelType]; null when none does. */
    val averagePrice: BigDecimal?,
    val pricedCount: Int,
    val nearest: List<FuelStation>,
    val cheapest: List<FuelStation>,
)

fun fuelOverview(stations: List<FuelStation>, type: FuelType, limit: Int = 5): FuelOverview {
    val priced = stations.mapNotNull { s -> s.priceFor(type)?.let { s to it.pricePerLiter } }
    val average = if (priced.isEmpty()) null else
        priced.fold(BigDecimal.ZERO) { acc, p -> acc + p.second }.divide(BigDecimal(priced.size), 2, RoundingMode.HALF_UP)
    return FuelOverview(
        fuelType = type,
        averagePrice = average,
        pricedCount = priced.size,
        nearest = stations.sortedBy { it.distanceMeters }.take(limit),
        cheapest = priced.sortedWith(compareBy({ it.second }, { it.first.distanceMeters })).take(limit).map { it.first },
    )
}

/** Liters and cost for a trip; null when an input is missing or not positive. Pure. */
fun fuelCost(distanceKm: Double?, lPer100Km: Double?, pricePerLiter: Double?): Pair<Double, BigDecimal>? {
    if (distanceKm == null || lPer100Km == null || pricePerLiter == null) return null
    if (distanceKm <= 0 || lPer100Km <= 0 || pricePerLiter <= 0) return null
    val liters = distanceKm * lPer100Km / 100.0
    return liters to BigDecimal(liters * pricePerLiter).setScale(2, RoundingMode.HALF_UP)
}

data class FuelUiState(
    val overview: UiState<FuelOverview> = UiState.Loading,
    /** Active vehicle's average consumption, used to prefill the calculator. */
    val consumption: Double? = null,
)

@HiltViewModel
class FuelViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val fuel: FuelRepository,
    private val environment: PhoneEnvironment,
    private val vehicles: VehicleRepository,
) : ViewModel() {
    private val overview = MutableStateFlow<UiState<FuelOverview>>(UiState.Loading)

    val state: StateFlow<FuelUiState> = combine(
        overview,
        combine(vehicles.vehicles, vehicles.activeVehicleId) { list, id -> list.firstOrNull { it.id == id } ?: list.firstOrNull() }
            .catch { emit(null) },
    ) { o, v -> FuelUiState(o, v?.consumptionLPer100Km) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FuelUiState())

    private var loaded = false
    private var job: Job? = null

    fun loadIfNeeded() {
        if (!loaded) refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        loaded = true
        job?.cancel()
        overview.value = UiState.Loading
        job = viewModelScope.launch {
            val hasPermission = environment.isGranted(PhonePermission.FINE_LOCATION) || environment.isGranted(PhonePermission.COARSE_LOCATION)
            val here = if (hasPermission) environment.currentLocation() else null
            if (here == null) {
                overview.value = UiState.Failed(if (!hasPermission) AppError.PermissionDenied(PhonePermission.FINE_LOCATION.manifestName) else AppError.LocationUnavailable)
                return@launch
            }
            val prefs = settings.settings.first()
            val vehicle = runCatching {
                val list = vehicles.vehicles.first()
                val id = vehicles.activeVehicleId.first()
                list.firstOrNull { it.id == id } ?: list.firstOrNull()
            }.getOrNull()
            val type = vehicle?.fuelType ?: prefs.defaultFuelType
            val result = safeCall {
                fuel.nearbyStations(
                    FuelQuery(center = here, radiusMeters = 10_000, fuelType = type, sort = FuelSort.NEAREST, preferredBrands = prefs.preferredBrands),
                    forceRefresh = force,
                )
            }.map { fuelOverview(it, type) }
            overview.update { result.toUiState() }
        }
    }
}

@Composable
fun FuelRoute(onBack: () -> Unit, viewModel: FuelViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    val inApp = com.innova.drive.ui.phone.common.LocalInAppNavigate.current
    FuelScreen(
        state,
        onBack = onBack,
        onRetry = { viewModel.refresh() },
        onGrantLocation = { PhoneIntents.openAppSettings(context) },
        onOpenStation = { s ->
            if (inApp != null) {
                inApp(com.innova.drive.core.model.Destination(s.name, s.location, s.address))
                true
            } else {
                PhoneIntents.driveTo(context, s.location.latitude, s.location.longitude, s.name)
            }
        },
    )
}

@Composable
fun FuelScreen(
    state: FuelUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onGrantLocation: () -> Unit,
    onOpenStation: (FuelStation) -> Boolean,
) {
    PhoneScreen(title = stringResource(R.string.phone_fuel_title), onBack = onBack) {
        when (val o = state.overview) {
            UiState.Loading -> item(key = "loading") { InlineLoading(Modifier.padding(vertical = 16.dp)) }
            is UiState.Failed -> item(key = "error") { PhoneErrorCard(o.error, onRetry = onRetry, onGrantLocation = onGrantLocation) }
            is UiState.Ready -> {
                val data = o.data
                item(key = "avg") { AverageCard(data) }
                item(key = "nearest_title") { SectionTitle(stringResource(R.string.phone_fuel_nearest)) }
                item(key = "nearest") { StationList(data.nearest, data.fuelType, "fuel_nearest", onOpenStation) }
                if (data.cheapest.isNotEmpty()) {
                    item(key = "cheapest_title") { SectionTitle(stringResource(R.string.phone_fuel_cheapest)) }
                    item(key = "cheapest") { StationList(data.cheapest, data.fuelType, "fuel_cheapest", onOpenStation) }
                }
            }
        }
        item(key = "calc_title") { SectionTitle(stringResource(R.string.phone_fuel_cost)) }
        item(key = "calc") {
            val avg = (state.overview as? UiState.Ready)?.data?.averagePrice
            CostCalculator(state.consumption, avg)
        }
    }
}

@Composable
private fun AverageCard(data: FuelOverview) {
    val colors = InnovaTheme.colors
    PhoneCard(Modifier.testTag("fuel_average")) {
        Text(stringResource(R.string.phone_fuel_average, fuelTypeLabel(data.fuelType)), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
        Spacer(Modifier.height(4.dp))
        val avg = data.averagePrice
        if (avg == null) {
            Text(stringResource(R.string.phone_fuel_no_price), style = PhoneTheme.typography.title, color = colors.textPrimary)
        } else {
            Text(priceText(avg), style = PhoneTheme.typography.numeric.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium), color = colors.textPrimary)
            Text(stringResource(R.string.phone_fuel_average_from, data.pricedCount), style = PhoneTheme.typography.caption, color = colors.textTertiary)
        }
    }
}

@Composable
private fun StationList(stations: List<FuelStation>, type: FuelType, tag: String, onOpen: (FuelStation) -> Boolean) {
    val colors = InnovaTheme.colors
    Column(Modifier.fillMaxWidth().phoneCard().testTag(tag)) {
        stations.forEachIndexed { i, s ->
            if (i > 0) PhoneHairline(Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .innovaClickable(shape = PhoneCardShape, onClickLabel = stringResource(R.string.phone_fuel_route)) { onOpen(s) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(InnovaIcons.Fuel, null, tint = colors.textSecondary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.brandDisplayName ?: s.name, style = PhoneTheme.typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(distanceText(s.distanceMeters), style = PhoneTheme.typography.caption, color = colors.textSecondary)
                }
                val p = s.priceFor(type)
                Text(
                    p?.let { priceText(it.pricePerLiter) } ?: "—",
                    style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = if (p != null) colors.textPrimary else colors.textTertiary,
                )
            }
        }
    }
}

private fun parseDecimal(s: String): Double? = s.trim().replace(".", "").replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()
private fun parseDecimalKeepDot(s: String): Double? = s.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()

@Composable
private fun CostCalculator(consumption: Double?, averagePrice: BigDecimal?) {
    val colors = InnovaTheme.colors
    var distance by rememberSaveable { mutableStateOf("") }
    var cons by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(consumption) { if (cons.isEmpty() && consumption != null) cons = oneDecimal(consumption) }
    LaunchedEffect(averagePrice) { if (price.isEmpty() && averagePrice != null) price = formatPriceNumber(averagePrice) }
    val result = fuelCost(parseDecimal(distance), parseDecimalKeepDot(cons), parseDecimalKeepDot(price))
    PhoneCard(Modifier.testTag("fuel_calc")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InnovaTextField(distance, { distance = it.take(7) }, stringResource(R.string.phone_fuel_cost_distance), keyboardType = KeyboardType.Number, testTag = "fuel_calc_distance")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InnovaTextField(cons, { cons = it.take(5) }, stringResource(R.string.phone_fuel_cost_consumption), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, testTag = "fuel_calc_consumption")
                InnovaTextField(price, { price = it.take(7) }, stringResource(R.string.phone_fuel_cost_price), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, testTag = "fuel_calc_price")
            }
            Spacer(Modifier.height(4.dp))
            if (result == null) {
                Text(stringResource(R.string.phone_fuel_cost_hint), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
            } else {
                Text(
                    stringResource(R.string.phone_fuel_cost_result, String.format(TurkishLocale, "%.1f", result.first), stringResource(R.string.phone_price_try, formatMoney(result.second))),
                    style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    modifier = Modifier.testTag("fuel_calc_result"),
                )
            }
        }
    }
}
