package com.innova.drive.car

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.Surface
import androidx.car.app.HandshakeInfo
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestAppManager
import androidx.car.app.testing.TestCarContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.surface.CarSurfaceHost
import com.innova.drive.car.surface.SurfaceScreen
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
    private var clicks = 0
    private var compositions = 0

    private val content = object : CarSurfaceContent {
        @Composable
        override fun Content(visibleInsets: PaddingValues, onRequestExit: () -> Unit) {
            compositions++
            lastInsets = visibleInsets
            Box(Modifier.fillMaxSize().clickable { clicks++ })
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

        host.onClick(400f, 200f)
        idle()
        assertEquals(1, clicks)

        host.onSurfaceDestroyed(container())
        assertFalse(host.isShowing)
        host.release() // idempotent
    }

    @Test
    fun surfaceWithoutSurfaceObjectIsIgnored() {
        val host = CarSurfaceHost(carContext, content, onRequestExit = {})
        host.onSurfaceAvailable(SurfaceContainer(null, 800, 480, 160))
        assertFalse(host.isShowing)
        host.onClick(1f, 1f) // no crash without a surface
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

        controller.moveToState(Lifecycle.State.DESTROYED)
        assertNull(appManager.surfaceCallback)
    }
}
