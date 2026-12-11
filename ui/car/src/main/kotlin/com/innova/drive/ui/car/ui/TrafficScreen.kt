package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.TrafficMapState
import com.innova.drive.ui.car.state.WazeEmbed

/**
 * Trafik: the Waze Live Map (live traffic, no key) full size, centred on the current position, with a small
 * "Konumum" button to re-centre. Not behind the park gate: the map is read-only for the driver (no text entry,
 * no video, no pages other than the embed), like a navigation map.
 */
@Composable
internal fun TrafficScreen(state: TrafficMapState) {
    val center by state.center.collectAsState()
    val reload by state.reloadToken.collectAsState()
    // Follows the position only while this screen is shown.
    LaunchedEffect(state) { state.follow() }
    Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
        TrafficMapPane(center, reload, onRetryLocation = state::retry, modifier = Modifier.fillMaxSize())
        if (center is UiState.Ready) {
            SecondaryButton(
                stringResource(R.string.car_traffic_recenter),
                state::recenter,
                modifier = Modifier.align(Alignment.BottomEnd).padding(InnovaTheme.spacing.m).testTag("traffic_recenter"),
                icon = Icons.Outlined.MyLocation,
            )
        }
    }
}

@Composable
private fun TrafficMapPane(center: UiState<GeoPoint>, reloadToken: Int, onRetryLocation: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    Box(modifier.clip(shape).background(InnovaTheme.colors.surface).testTag("traffic_map"), contentAlignment = Alignment.Center) {
        when (center) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> MessageView(
                InnovaIcons.Warning,
                appErrorMessage(center.error),
                tone = AlertTone.WARNING,
                action = { RetryButton(onRetryLocation) },
            )
            is UiState.Ready -> {
                var load by remember { mutableStateOf(WazeMapLoad.LOADING) }
                var generation by remember { mutableIntStateOf(0) }
                if (load != WazeMapLoad.FAILED) {
                    key(generation) {
                        WazeMapWebView(
                            url = WazeEmbed.url(center.data),
                            reloadToken = reloadToken,
                            allowTextInput = false,
                            onLoad = { load = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                when (load) {
                    WazeMapLoad.LOADING -> InlineLoading(
                        Modifier
                            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
                            .background(InnovaTheme.colors.surfaceElevated)
                            .padding(InnovaTheme.spacing.m),
                    )
                    WazeMapLoad.FAILED -> MessageView(
                        InnovaIcons.Warning,
                        stringResource(R.string.car_traffic_map_load_failed),
                        tone = AlertTone.WARNING,
                        modifier = Modifier.testTag("traffic_map_failed"),
                        action = {
                            RetryButton {
                                load = WazeMapLoad.LOADING
                                generation += 1
                            }
                        },
                    )
                    WazeMapLoad.READY -> Unit
                }
            }
        }
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    SecondaryButton(
        stringResource(com.innova.drive.core.design.R.string.innova_retry),
        onClick = onClick,
        icon = InnovaIcons.Refresh,
        modifier = Modifier.testTag("traffic_map_retry"),
    )
}
