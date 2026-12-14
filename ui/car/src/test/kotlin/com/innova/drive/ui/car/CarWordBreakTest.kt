package com.innova.drive.ui.car

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.ui.car.fakes.FakeNavigationRepository
import com.innova.drive.ui.car.fakes.FakeNavigationSession
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSecrets
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * No label on any car screen is broken inside a word ("Hastan/e", "Akarya/kıt"): for every Text, a line break must fall
 * between words. Checked on every section at the small and mid canvases where it happened.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h390dp-land-mdpi")
class CarWordBreakTest {
    @get:Rule val rule = createComposeRule()

    private fun screens(): List<CarNavState> = listOf(
        CarNavState(CarSection.HOME),
        CarNavState(CarSection.HOME).apply { allAppsOpen = true },
        CarNavState(CarSection.NAV),
        CarNavState(CarSection.MEDIA, MediaTab.RADIO),
        CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY),
        CarNavState(CarSection.MEDIA, MediaTab.LOCAL),
        CarNavState(CarSection.MEDIA, MediaTab.TV),
        CarNavState(CarSection.TRIP),
        CarNavState(CarSection.FUEL),
        CarNavState(CarSection.WEATHER),
        CarNavState(CarSection.PLACES),
        CarNavState(CarSection.PHARMACY),
        CarNavState(CarSection.EARTHQUAKE),
        CarNavState(CarSection.SETTINGS),
        CarNavState(CarSection.TRAFFIC),
    )

    private fun brokenWords(): List<String> {
        rule.waitForIdle()
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        return nodes.flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val r = results.firstOrNull() ?: return@flatMap emptyList()
            val t = r.layoutInput.text.text
            (0 until r.lineCount - 1).mapNotNull { i ->
                val end = r.getLineEnd(i)
                if (end in 1 until t.length && t[end - 1].isLetterOrDigit() && t[end].isLetterOrDigit()) "'$t' @${t.substring(0, end)}| w=${r.size.width} at=${node.boundsInRoot}" else null
            }
        }
    }

    private fun checkAll() {
        val problems = mutableListOf<String>()
        val holder = androidx.compose.runtime.mutableStateOf(screens().first())
        rule.setContent {
            TestCarApp(
                fakeDeps(
                    safety = FakeSafetyController(SafetyStates.parked),
                    speedLimit = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance)),
                    favorites = FakeFavorites(listOf(FavoriteLocation(1, FavoriteKind.HOME, "Ev", CarNavData.destination, "Örnek Mahallesi"))),
                    navigation = FakeNavigationRepository(), navSession = FakeNavigationSession(recentList = listOf(CarNavData.dest)), secrets = FakeSecrets(),
                ),
                holder.value,
                FakePlayback(samplePlaying()),
            )
        }
        for (s in screens()) {
            rule.runOnIdle { holder.value = s }
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(500)
            brokenWords().forEach { problems += "${s.section}/${s.mediaTab}: $it" }
        }
        assertTrue("words broken across lines:\n" + problems.distinct().joinToString("\n"), problems.isEmpty())
    }

    @Test fun all_800x390() = checkAll()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun all_520x300() = checkAll()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun all_640x400() = checkAll()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun all_700x480() = checkAll()
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun all_914x411() = checkAll()
    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun all_split_560x480() = checkAll()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun all_1280x720() = checkAll()
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun all_1920x720() = checkAll()
}
