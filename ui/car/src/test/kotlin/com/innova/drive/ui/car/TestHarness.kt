package com.innova.drive.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.ui.LocalCarZone
import java.util.TimeZone
import kotlinx.coroutines.flow.flowOf

/** Renders the full car app with fakes, a frozen clock (14:26) and the Istanbul time zone. */
@Composable
internal fun TestCarApp(
    deps: CarUiDeps,
    nav: CarNavState,
    playback: FakePlayback = FakePlayback(),
    displayTarget: DisplayTarget = DisplayTarget.CAR_SCREEN,
    onRequestExit: () -> Unit = {},
    carDarkMode: Boolean? = null,
    showStatusClock: Boolean = true,
    topEndReserved: androidx.compose.ui.unit.DpSize = androidx.compose.ui.unit.DpSize.Zero,
) {
    TimeZone.setDefault(TimeZone.getTimeZone(TestData.zone))
    CompositionLocalProvider(LocalCarZone provides TestData.zone) {
        CarApp(
            deps = deps,
            playback = playback,
            clock = flowOf(TestData.now),
            displayTarget = displayTarget,
            onRequestExit = onRequestExit,
            nav = nav,
            carDarkMode = carDarkMode,
            showStatusClock = showStatusClock,
            topEndReserved = topEndReserved,
        )
    }
}
