package com.innova.drive.ui.car

import androidx.compose.ui.semantics.SemanticsActions
import com.innova.drive.ui.car.fakes.FakeFuelRepository
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home, its shortcut dock and the all-apps page never ellipsize or clip a label: every Text on screen is checked
 * with [TextLayoutResult.hasVisualOverflow] at each target canvas, down to the compact tier's 520×300 dp. Home also
 * never scrolls: nothing under it is vertically scrollable and all its content lies inside the viewport.
 */
@RunWith(AndroidJUnit4::class)
// Native graphics: real font metrics, so overflow is measured as on a device.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarTextOverflowTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(
        nav: CarNavState,
        playing: Boolean,
        external: FakeExternalMedia = FakeExternalMedia(),
        fuel: FakeFuelRepository = FakeFuelRepository(),
    ) {
        val speed = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        rule.setContent {
            TestCarApp(
                fakeDeps(safety = FakeSafetyController(SafetyStates.moving), speedLimit = speed, external = external, fuel = fuel),
                nav,
                if (playing) FakePlayback(samplePlaying()) else FakePlayback(),
            )
        }
        rule.waitForIdle()
    }

    private fun assertNoOverflow() {
        rule.waitForIdle()
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("no text found", nodes.isNotEmpty())
        val overflowing = nodes.mapNotNull { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.firstOrNull()?.takeIf { it.overflows() }?.let { r -> "${r.layoutInput.text.text}|${r.size}|oh=${r.didOverflowHeight} ml=${r.multiParagraph.didExceedMaxLines} el=${r.isLineEllipsized(0)} lw=${r.getLineRight(0) - r.getLineLeft(0)}" }
        }
        assertTrue("ellipsized / clipped text: $overflowing", overflowing.isEmpty())
    }

    /**
     * [TextLayoutResult.hasVisualOverflow], made robust for the semantics copy of the layout: that copy lays the
     * paragraph out at the max constraint width while `size` is the measured width, so `didOverflowWidth` reports
     * every short label. Here a text overflows if it is clipped vertically, cut by maxLines, ellipsized, or a line is
     * wider than the laid-out box (softWrap = false).
     */
    private fun TextLayoutResult.overflows(): Boolean =
        didOverflowHeight || multiParagraph.didExceedMaxLines ||
            (0 until lineCount).any { isLineEllipsized(it) || getLineRight(it) - getLineLeft(it) > size.width + 1f }

    /** Home is one screen: no vertically scrollable node, every node inside the Home viewport. */
    private fun assertHomeFits() {
        rule.waitForIdle()
        val root = rule.onNodeWithTag("home_root").fetchSemanticsNode()
        val viewport = root.boundsInRoot
        val inside = rule.onAllNodes(hasAnyAncestor(hasTestTag("home_root")), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("home has content", inside.isNotEmpty())
        val scrollable = inside.filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null } +
            listOf(root).filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
        assertTrue("home must not scroll: ${scrollable.map { it.id }}", scrollable.isEmpty())
        val outside = inside.filter { n ->
            val b = n.boundsInRoot
            b.height > 0f && (b.top < viewport.top - 0.5f || b.bottom > viewport.bottom + 0.5f || b.left < viewport.left - 0.5f || b.right > viewport.right + 0.5f)
        }
        assertTrue("home content outside the viewport $viewport: ${outside.map { it.boundsInRoot to it.config }}", outside.isEmpty())
    }

    private fun home() { show(CarNavState(CarSection.HOME), playing = true); assertNoOverflow(); assertHomeFits() }
    private fun homeIdle() { show(CarNavState(CarSection.HOME), playing = false); assertNoOverflow(); assertHomeFits() }

    /**
     * User: "ana sayfada yakıt fiyat yeri çok kötü duruyor, kaldır". Home shows no fuel price at any size (even with
     * stations available) and does not query fuel prices at all; the layout still fits without it.
     */
    private fun homeBrandPrice() {
        val fuel = FakeFuelRepository(DataResult.Success(listOf(TestData.stations.first()), TestData.provenance))
        show(CarNavState(CarSection.HOME), playing = true, fuel = fuel)
        rule.onNodeWithTag("home_fuel", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("home_fuel_kind", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Dağıtıcı", useUnmergedTree = true).assertDoesNotExist()
        org.junit.Assert.assertTrue("home must not load fuel prices: ${fuel.queries}", fuel.queries.isEmpty())
        assertNoOverflow()
        assertHomeFits()
    }
    private fun homeSpotify() {
        val spotify = ExternalPlayback(
            packageName = "com.spotify.music", appName = "Spotify", title = "Gece Yolu", artist = "Örnek Sanatçı", album = null,
            durationMs = 214_000, positionMs = 61_000, isPlaying = true, canPlayPause = true, canSkipNext = true,
            canSkipPrevious = true, artworkKey = null,
        )
        show(CarNavState(CarSection.HOME), playing = false, external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify))
        assertNoOverflow()
        assertHomeFits()
    }
    private fun traffic() { show(CarNavState(CarSection.TRAFFIC), playing = false); assertNoOverflow() }
    private fun allApps() { show(CarNavState(CarSection.HOME).apply { allAppsOpen = true }, playing = false); assertNoOverflow() }

    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun home_914x411() = home()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun home_800x480() = home()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun home_1280x720() = home()
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun home_1920x720() = home()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun home_cn7700x480() = home()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun home_640x360_xhdpi() = home()
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun homeIdle_914x411() = homeIdle()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeIdle_800x480() = homeIdle()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeIdle_1280x720() = homeIdle()
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun homeIdle_1920x720() = homeIdle()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun homeIdle_cn7700x480() = homeIdle()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun homeIdle_640x360_xhdpi() = homeIdle()
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun homeSpotify_914x411() = homeSpotify()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeSpotify_800x480() = homeSpotify()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeSpotify_1280x720() = homeSpotify()
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun homeSpotify_1920x720() = homeSpotify()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun homeSpotify_cn7700x480() = homeSpotify()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun homeSpotify_640x360_xhdpi() = homeSpotify()
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun traffic_914x411() = traffic()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun traffic_800x480() = traffic()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun traffic_cn7700x480() = traffic()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun traffic_640x360_xhdpi() = traffic()
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun allApps_914x411() = allApps()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun allApps_800x480() = allApps()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun allApps_1280x720() = allApps()
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun allApps_1920x720() = allApps()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun allApps_cn7700x480() = allApps()
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun allApps_640x360_xhdpi() = allApps()

    // Compact tier (short Android Auto canvases) and the fuel kind pill.
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun home_520x300() = home()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun home_600x340() = home()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun home_640x400() = home()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun homeIdle_520x300() = homeIdle()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun homeIdle_600x340() = homeIdle()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun homeIdle_640x400() = homeIdle()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun homeSpotify_520x300() = homeSpotify()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun homeSpotify_600x340() = homeSpotify()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun homeSpotify_640x400() = homeSpotify()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun traffic_520x300() = traffic()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun traffic_600x340() = traffic()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun traffic_640x400() = traffic()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun allApps_520x300() = allApps()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun allApps_600x340() = allApps()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun allApps_640x400() = allApps()
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun homeBrandPrice_520x300() = homeBrandPrice()
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun homeBrandPrice_600x340() = homeBrandPrice()
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun homeBrandPrice_640x400() = homeBrandPrice()
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun homeBrandPrice_cn7700x480() = homeBrandPrice()
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeBrandPrice_800x480() = homeBrandPrice()
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeBrandPrice_1280x720() = homeBrandPrice()

    // CN7 at ~160 dpi.
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun home_800x314() = home()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun home_800x390() = home()
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeIdle_800x314() = homeIdle()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeIdle_800x390() = homeIdle()
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeSpotify_800x314() = homeSpotify()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeSpotify_800x390() = homeSpotify()
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun traffic_800x314() = traffic()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun traffic_800x390() = traffic()
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun allApps_800x314() = allApps()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun allApps_800x390() = allApps()
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeBrandPrice_800x314() = homeBrandPrice()
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeBrandPrice_800x390() = homeBrandPrice()
}
