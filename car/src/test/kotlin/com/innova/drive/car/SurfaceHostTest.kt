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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.surface.CarSurfaceHost
import com.innova.drive.car.surface.FocusKey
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
        ) {
            compositions++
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
        assertEquals(64.dp, host.visibleInsets.calculateTopPadding()) // 96 px at 240 dpi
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
        assertEquals("Menü", menu.title.toString())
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

    private val noopDone = object : androidx.car.app.OnDoneCallback {}
}
