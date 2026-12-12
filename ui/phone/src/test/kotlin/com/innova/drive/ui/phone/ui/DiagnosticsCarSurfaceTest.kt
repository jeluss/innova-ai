package com.innova.drive.ui.phone.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.ui.phone.diagnostics.CarSurfaceMetrics
import com.innova.drive.ui.phone.diagnostics.DiagnosticsScreen
import com.innova.drive.ui.phone.diagnostics.DiagnosticsUiState
import com.innova.drive.ui.phone.diagnostics.DiagnosticsViewModel
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSpotifyController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tanılama › "Araç ekranı": shown from the `car_surface_metrics` preferences when they exist, hidden otherwise. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class DiagnosticsCarSurfaceTest {

    @get:Rule
    val rule = createComposeRule()

    private val sample = mapOf(
        "width" to 800, "height" to 480, "host_dpi" to 240, "used_dpi" to 160,
        "stable" to "0,90,800,480", "visible" to "0,0,800,480", "content" to "0,90,800,480", "updated_at" to 1_765_560_600_000L,
    )

    @Test
    fun parsesPreferences() {
        val m = CarSurfaceMetrics.from(sample)!!
        assertEquals(800, m.widthPx)
        assertEquals(480, m.heightPx)
        assertEquals(240, m.hostDpi)
        assertEquals(160, m.usedDpi)
        assertEquals("0,90,800,480", m.stable)
        assertEquals(800 to 390, m.contentDp)
        assertEquals(1_765_560_600_000L, m.updatedAtMillis)
    }

    @Test
    fun missingOrEmptyValues() {
        assertNull(CarSurfaceMetrics.from(emptyMap<String, Any>()))
        assertNull(CarSurfaceMetrics.from(mapOf("width" to 0, "height" to 480)))
        val m = CarSurfaceMetrics.from(sample + mapOf("stable" to "", "content" to "", "updated_at" to 0L))!!
        assertNull(m.stable)
        assertNull(m.contentDp)
        assertNull(m.updatedAtMillis)
        // Density 240 → 1.5 px per dp.
        assertEquals(533 to 260, CarSurfaceMetrics.from(sample + mapOf("used_dpi" to 240))!!.contentDp)
    }

    private fun show(metrics: CarSurfaceMetrics?) {
        val vm = DiagnosticsViewModel(FakeEnvironment(carSurface = metrics), FakeSecretStore(), FakeSafetyController(), FakeSpotifyController())
        rule.setContent { PhoneTestTheme { DiagnosticsScreen(vm.state.value, onBack = {}, onShare = {}) } }
        rule.waitForIdle()
    }

    @Test
    fun groupShownWithPlainValues() {
        show(CarSurfaceMetrics.from(sample))
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Araç ekranı"))
        rule.onNodeWithText("Araç ekranı").assertExists()
        rule.onNodeWithText("800×480 px • 240 → 160 dpi").assertExists()
        rule.onNodeWithText("800×390 dp").assertExists()
    }

    @Test
    fun groupHiddenWithoutMetrics() {
        show(null)
        rule.onNodeWithText("Araç ekranı").assertDoesNotExist()
        assertNull(DiagnosticsUiState().carSurface)
    }
}
