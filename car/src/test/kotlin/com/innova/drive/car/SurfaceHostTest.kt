package com.innova.drive.car

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.car.app.CarContext
import androidx.car.app.HandshakeInfo
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestAppManager
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.surface.CarSurfaceHost
import com.innova.drive.car.surface.FocusKey
import com.innova.drive.car.surface.SurfaceMetricsStore
import com.innova.drive.car.surface.SurfaceScreen
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavigationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SurfaceHostTest {

    private lateinit var carContext: TestCarContext
    private var lastInsets: PaddingValues? = null
    private var lastDark: Boolean? = null
    private var lastNavigator: CarSurfaceNavigator? = null
    private var lastChrome: CarSurfaceChrome? = null
    private var lastDensity: Float? = null
    private var clicks = 0
    private var compositions = 0
    private var composeBacks = 0
    private val keys = mutableListOf<Key>()

    /** Mirrors the car UI: back is only handled when a control inside the frame has focus. */
    private val content = object : CarSurfaceContent {
        @Composable
        override fun Content(
            visibleInsets: PaddingValues,
            carDarkMode: Boolean,
            navigator: CarSurfaceNavigator,
            onRequestExit: () -> Unit,
            chrome: CarSurfaceChrome,
        ) {
            compositions++
            lastChrome = chrome
            lastDensity = LocalDensity.current.density
            lastInsets = visibleInsets
            lastDark = carDarkMode
            lastNavigator = navigator
            Column(
                Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) keys += e.key
                    false
                },
            ) {
                Box(Modifier.size(200.dp).clickable { clicks++ })
                Box(Modifier.size(200.dp).clickable { })
            }
        }
    }

    /** Content with a sub-page open: registers a BackHandler. */
    private val contentWithBackHandler = object : CarSurfaceContent {
        @Composable
        override fun Content(
            visibleInsets: PaddingValues,
            carDarkMode: Boolean,
            navigator: CarSurfaceNavigator,
            onRequestExit: () -> Unit,
            chrome: CarSurfaceChrome,
        ) {
            BackHandler(enabled = true) { composeBacks++ }
            Box(Modifier.fillMaxSize())
        }
    }

    @Before
    fun setUp() {
        carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
    }

    /** Runs pending main-thread work and a few Choreographer frames so Compose can recompose. */
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)

    /** Lets the host's geometry settle (density decision + diagnostics write). */
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)

    private fun container(w: Int = 800, h: Int = 480, dpi: Int = 160) =
        SurfaceContainer(Surface(SurfaceTexture(0)), w, h, dpi)

    @Test
    fun rendersComposeContentAndForwardsTaps() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        idle()
        assertTrue(host.isShowing)
        assertTrue(compositions > 0)

        assertEquals(0.dp, lastInsets!!.calculateLeftPadding(LayoutDirection.Ltr))

        // Insets state handed to the composition (Robolectric does not run Compose frames for a
        // Presentation window, so the recomposition itself is not observable here).
        host.onVisibleAreaChanged(Rect(80, 0, 800, 440))
        assertEquals(80.dp, host.visibleInsets.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(40.dp, host.visibleInsets.calculateBottomPadding())

        host.onClick(100f, 100f)
        idle()
        assertEquals(1, clicks)

        host.onSurfaceDestroyed(container())
        assertFalse(host.isShowing)
        host.release() // idempotent
    }

    @Test
    fun stableAreaWinsOverVisibleArea() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container(800, 480, 240))
        // Action strip shown: stable = smaller area; later the strip auto-hides and only the visible area grows.
        host.onStableAreaChanged(Rect(0, 96, 800, 480))
        host.onVisibleAreaChanged(Rect(0, 96, 800, 480))
        host.onVisibleAreaChanged(Rect(0, 0, 800, 480))
        val dpi = host.displayDpi
        assertEquals(96f * 160 / dpi, host.visibleInsets.calculateTopPadding().value, 0.01f)
        settle()
        assertEquals(160, host.displayDpi) // 800×384 px usable → readability floor for a 240 dpi host
        assertEquals(96.dp, host.visibleInsets.calculateTopPadding())
        host.release()
    }

    @Test
    fun darkModeIsHandedToContent() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {}, initialDarkMode = true)
        host.onSurfaceAvailable(container())
        idle()
        assertEquals(true, lastDark)
        host.setDarkMode(false)
        assertFalse(host.carDarkMode)
        host.release()
    }

    @Test
    fun surfaceWithoutSurfaceObjectIsIgnored() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(SurfaceContainer(null, 800, 480, 160))
        assertFalse(host.isShowing)
        host.onClick(1f, 1f) // no crash without a surface
        assertFalse(host.handleBack())
        assertFalse(host.sendKey(FocusKey.DOWN))
    }

    @Test
    fun resizeRecreatesDisplay() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container(800, 480))
        idle()
        host.onSurfaceAvailable(container(1280, 720, 240))
        idle()
        assertTrue(host.isShowing)
        host.release()
        assertFalse(host.isShowing)
    }

    @Test
    fun panModeTurnsRotaryNudgesIntoFocusKeysAndSelectClicks() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        idle()
        host.panMode = true

        // First nudge with nothing focused: Compose's own D-pad handling moves focus into the content.
        host.onScroll(0f, 30f)
        idle()
        // Second nudge (new burst) is seen by the content's key handler.
        shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        host.onScroll(0f, -30f)
        idle()
        assertTrue("keys seen: $keys", keys.contains(Key.DirectionUp))

        // "Seç" activates the focused control (the first box).
        host.sendKey(FocusKey.SELECT)
        idle()
        assertEquals(1, clicks)

        // With focus inside the content, back reaches the car UI's key handler (CarFrame goes one level up there).
        assertFalse(host.handleBack()) // this fake content does not consume it
        assertTrue(keys.contains(Key.Back))
        assertTrue(host.isShowing)

        // Outside pan mode scrolls stay touch drags (no keys).
        host.panMode = false
        keys.clear()
        host.onScroll(0f, 30f)
        idle()
        assertTrue(keys.isEmpty())
        host.release()
    }

    @Test
    fun mapTargetTakesDragsFlingsAndPinchesOnlyWhenItCapturesThem() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        idle()
        val calls = mutableListOf<String>()
        val map = object : com.innova.drive.core.common.SurfaceGestures.Target {
            var captures = true
            override val capturesScroll get() = captures
            override fun contains(x: Float, y: Float) = x < 400f
            override fun scrollBy(dx: Float, dy: Float) { calls += "scroll $dx $dy" }
            override fun fling(velocityX: Float, velocityY: Float) { calls += "fling" }
            override fun scaleBy(factor: Float, x: Float, y: Float) { calls += "scale $factor" }
        }
        com.innova.drive.core.common.SurfaceGestures.register(map)
        try {
            host.onScroll(10f, -20f)
            host.onFling(100f, 0f)
            host.onScale(100f, 100f, 1.5f)
            host.onScale(600f, 100f, 1.5f) // pinch outside the map: ignored
            assertEquals(listOf("scroll -10.0 20.0", "fling", "scale 1.5"), calls)
            // Not capturing (destination list beside the map): drags go to the UI as touches again.
            map.captures = false
            calls.clear()
            host.onScroll(0f, 30f)
            idle()
            assertTrue(calls.isEmpty())
        } finally {
            com.innova.drive.core.common.SurfaceGestures.unregister(map)
            host.release()
        }
    }

    @Test
    fun backGoesToContentBackHandlerFirst() {
        val host = CarSurfaceHost(carContext, contentWithBackHandler, onRequestExit = {})
        host.onSurfaceAvailable(container())
        idle()
        assertTrue(host.handleBack())
        assertEquals(1, composeBacks)
        assertTrue(host.isShowing)
        host.release()
    }

    @Test
    fun backAtRootIsNotConsumedAndNeverClosesThePresentation() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        idle()
        assertFalse(host.handleBack())
        idle()
        assertTrue(host.isShowing)
        host.release()
    }

    @Test
    fun navigatorStartsCarNavigationIntent() {
        val screen = SurfaceScreen(carContext, TestDeps(carContext).deps, content)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val appManager = carContext.getCarService(TestAppManager::class.java)
        appManager.surfaceCallback!!.onSurfaceAvailable(container())
        idle()

        val ok = lastNavigator!!.navigate(NavigationTarget("Ev", GeoPoint(38.4237, 27.1428)))
        assertTrue(ok)
        val intent = carContext.startCarAppIntents.single()
        assertEquals(CarContext.ACTION_NAVIGATE, intent.action)
        assertEquals("geo:38.423700,27.142800", intent.data.toString())
        screen.host.release()
    }

    @Test
    fun backOnSurfaceScreenAtRootKeepsAppOpen() {
        val screen = SurfaceScreen(carContext, TestDeps(carContext).deps, content)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val appManager = carContext.getCarService(TestAppManager::class.java)
        appManager.surfaceCallback!!.onSurfaceAvailable(container())
        idle()

        carContext.onBackPressedDispatcher.onBackPressed()
        idle()
        assertTrue(screen.host.isShowing)
        assertFalse(carContext.hasCalledFinishCarApp())
        // A second press must not crash either (callback re-enabled after the fallback).
        carContext.onBackPressedDispatcher.onBackPressed()
        assertTrue(screen.host.isShowing)
        screen.host.release()
    }

    @Test
    fun backWithTemplateScreenOnTopIsLeftToTheScreenStack() {
        // Session running, so screens pushed by the screen manager get their lifecycle like on a host.
        carContext.lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        val screen = SurfaceScreen(carContext, TestDeps(carContext).deps, contentWithBackHandler)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        carContext.getCarService(TestAppManager::class.java).surfaceCallback!!.onSurfaceAvailable(container())
        idle()
        // "Menü" pushes the template home screen; the surface screen stops and its back callback goes inactive.
        val menu = (screen.onGetTemplate() as NavigationTemplate).actionStrip!!.actions.single()
        menu.onClickDelegate!!.sendClick(noopDone)
        val screens = carContext.getCarService(TestScreenManager::class.java)
        val pushed = screens.screensPushed.last()
        assertTrue(pushed !is SurfaceScreen)
        carContext.onBackPressedDispatcher.onBackPressed()
        assertEquals(0, composeBacks)
        assertTrue(screens.screensRemoved.contains(pushed))
        screen.host.release()
    }

    @Test
    fun surfaceScreenRegistersCallbackAndOffersMenu() {
        val deps = TestDeps(carContext).deps
        val screen = SurfaceScreen(carContext, deps, content)
        val controller = ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val appManager = carContext.getCarService(TestAppManager::class.java)
        assertNotNull(appManager.surfaceCallback)

        val template = screen.onGetTemplate() as NavigationTemplate
        val menu = template.actionStrip!!.actions.single()
        // Icon-only menu button (small round button, no wide "Menü" pill over the screen).
        assertEquals(null, menu.title)
        assertNotNull(menu.icon)
        assertEquals(Action.PAN, template.mapActionStrip!!.actions.single())
        assertNotNull(template.panModeDelegate)

        controller.moveToState(Lifecycle.State.DESTROYED)
        assertNull(appManager.surfaceCallback)
    }

    @Test
    fun panModeAddsSelectActionAndRoutesGesturesToFocus() {
        val screen = SurfaceScreen(carContext, TestDeps(carContext).deps, content)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val template = screen.onGetTemplate() as NavigationTemplate
        template.panModeDelegate!!.sendPanModeChanged(true, noopDone)
        assertTrue(screen.host.panMode)

        val inPan = screen.onGetTemplate() as NavigationTemplate
        val actions = inPan.mapActionStrip!!.actions
        assertEquals(2, actions.size)
        assertEquals(Action.PAN, actions[0])
        assertNotNull(actions[1].icon)

        inPan.panModeDelegate!!.sendPanModeChanged(false, noopDone)
        assertFalse(screen.host.panMode)
        assertEquals(1, (screen.onGetTemplate() as NavigationTemplate).mapActionStrip!!.actions.size)
    }

    @Test
    fun configurationChangeRefreshesDarkMode() {
        val screen = SurfaceScreen(carContext, TestDeps(carContext).deps, content)
        assertEquals(carContext.isDarkMode, screen.host.carDarkMode)
        screen.host.setDarkMode(!carContext.isDarkMode)
        screen.onCarConfigurationChanged()
        assertEquals(carContext.isDarkMode, screen.host.carDarkMode)
    }

    // ------------------------------------------------------------ CN7 geometry, density, diagnostics, perf

    private fun prefs() = carContext.getSharedPreferences(SurfaceMetricsStore.FILE, android.content.Context.MODE_PRIVATE)

    /** CN7-like: 800×480 px at 240 dpi, "Menü" band 76 px on top, Coolwalk dock 90 px at the bottom. */
    private fun cn7(host: CarSurfaceHost) {
        host.onSurfaceAvailable(container(800, 480, 240))
        host.onVisibleAreaChanged(Rect(0, 76, 800, 390))
        host.onStableAreaChanged(Rect(0, 76, 800, 390))
    }

    @Test
    fun cn7SurfaceGetsReadableDensityAndMoreRoom() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        cn7(host)
        settle()
        assertTrue(host.isShowing)
        // 314 px of usable height: 400 dp would need 125 dpi, the floor for a 240 dpi host is 160.
        assertEquals(160, host.displayDpi)
        assertEquals(76.dp, host.visibleInsets.calculateTopPadding())
        assertEquals(90.dp, host.visibleInsets.calculateBottomPadding())
        // The Presentation was re-created at the new density: the content composes with density 1.0.
        assertEquals(1f, lastDensity!!, 0.001f)
        assertEquals(CarSurfaceChrome(hostShowsClock = true), host.surfaceChrome)
        host.release()
    }

    @Test
    fun topEndReserveGivesTheBandBackWhenContentHandlesIt() {
        val reserving = object : CarSurfaceContent {
            override val handlesTopEndReserved: Boolean get() = true

            @Composable
            override fun Content(
                visibleInsets: PaddingValues,
                carDarkMode: Boolean,
                navigator: CarSurfaceNavigator,
                onRequestExit: () -> Unit,
                chrome: CarSurfaceChrome,
            ) {
                lastChrome = chrome
                Box(Modifier.fillMaxSize())
            }
        }
        val host = CarSurfaceHost(carContext, reserving, onRequestExit = {})
        cn7(host)
        settle()
        // 390 px usable height → 156 dpi would give 400 dp, floor 160 wins → 390 dp.
        assertEquals(160, host.displayDpi)
        assertEquals(0.dp, host.visibleInsets.calculateTopPadding())
        assertEquals(androidx.compose.ui.unit.DpSize(228.dp, 76.dp), host.surfaceChrome.topEndReserved)
        assertTrue(host.surfaceChrome.hostShowsClock)
        host.release()
    }

    @Test
    fun diagnosticsArePersistedAndReconnectStartsAtTheRememberedDensity() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        cn7(host)
        settle()
        val p = prefs()
        assertEquals(800, p.getInt("width", 0))
        assertEquals(480, p.getInt("height", 0))
        assertEquals(240, p.getInt("host_dpi", 0))
        assertEquals(160, p.getInt("used_dpi", 0))
        assertEquals("0,76,800,390", p.getString("stable", null))
        assertEquals("0,76,800,390", p.getString("visible", null))
        assertTrue(p.getLong("updated_at", 0L) > 0L)
        host.onSurfaceDestroyed(container(800, 480, 240))

        // Next connection to the same car: starts at 160 dpi right away, no second Presentation once areas arrive.
        val again = CarSurfaceHost(carContext, content, onRequestExit = {})
        again.onSurfaceAvailable(container(800, 480, 240))
        assertEquals(160, again.displayDpi)
        val window = again.presentationWindow
        again.onStableAreaChanged(Rect(0, 76, 800, 390))
        settle()
        assertTrue(window === again.presentationWindow)
        again.release()
    }

    @Test
    fun unknownAreasAreStoredEmpty() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container(1280, 720, 240))
        settle()
        assertEquals("", prefs().getString("stable", null))
        assertEquals("", prefs().getString("visible", null))
        // Large surface without chrome: 720 px is already ≥ 400 dp at 240 dpi → host density kept.
        assertEquals(240, host.displayDpi)
        host.release()
    }

    @Test
    fun presentationWindowIsHardwareAccelerated() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        val flags = host.presentationWindow!!.attributes.flags
        assertTrue(flags and android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED != 0)
        host.release()
    }

    @Test
    fun newSurfaceWithSameGeometryKeepsThePresentation() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(container())
        settle()
        val window = host.presentationWindow
        host.onSurfaceAvailable(container()) // new Surface object, same size and dpi
        settle()
        assertTrue(host.isShowing)
        assertTrue(window === host.presentationWindow)
        host.release()
    }

    @Test
    fun areasSurviveSurfaceReturnOfSameSizeButNotResize() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        cn7(host)
        settle()
        // "Menü" template screens on top: surface destroyed, later handed back without new area callbacks.
        host.onSurfaceDestroyed(container(800, 480, 240))
        host.onSurfaceAvailable(container(800, 480, 240))
        assertEquals(76.dp, host.visibleInsets.calculateTopPadding())
        // Another size: old areas no longer apply.
        host.onSurfaceAvailable(container(1280, 720, 240))
        assertEquals(0.dp, host.visibleInsets.calculateTopPadding())
        host.release()
    }

    @Test
    fun autoHidingActionStripDoesNotChangeInsets() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        cn7(host)
        settle()
        val before = host.visibleInsets
        val window = host.presentationWindow
        repeat(5) {
            host.onVisibleAreaChanged(Rect(0, 0, 800, 390))
            host.onVisibleAreaChanged(Rect(0, 76, 800, 390))
        }
        settle()
        assertEquals(before, host.visibleInsets)
        assertTrue(window === host.presentationWindow)
        host.release()
    }

    private val noopDone = object : androidx.car.app.OnDoneCallback {}
}
