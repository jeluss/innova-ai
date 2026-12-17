package com.innova.drive.car

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.info.Speed
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.surface.AreaPx
import com.innova.drive.car.surface.SurfaceInsets
import com.innova.drive.car.surface.SurfaceMetrics
import com.innova.drive.car.surface.SurfaceMetricsStore
import com.innova.drive.car.surface.TouchInjector
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CarInfrastructureTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // ---------------------------------------------------------------- component switcher

    @Test
    fun switcherEnablesExactlyOneService() {
        val switcher = CarComponentSwitcher(context)
        val pm = context.packageManager

        assertTrue(switcher.apply(advancedCarScreenEnabled = true))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(switcher.poiComponent))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(switcher.surfaceComponent))
        assertTrue(switcher.isAdvancedActive())

        assertTrue(switcher.apply(advancedCarScreenEnabled = false))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(switcher.poiComponent))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(switcher.surfaceComponent))
        assertFalse(switcher.isAdvancedActive())
    }

    @Test
    fun switcherAlwaysDisablesBeforeEnabling() {
        val switcher = CarComponentSwitcher(context)
        listOf(true, false).forEach { advanced ->
            val plan = switcher.plan(advanced)
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, plan.first().second)
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, plan.last().second)
            assertEquals(2, plan.map { it.first }.toSet().size)
        }
        assertEquals(switcher.surfaceComponent, switcher.plan(true).last().first)
        assertEquals(switcher.poiComponent, switcher.plan(false).last().first)
    }

    @Test
    fun switcherAlwaysActivatesFullCarScreen_evenOverAnOldStoredState() = runTest(UnconfinedTestDispatcher()) {
        val switcher = CarComponentSwitcher(context)
        switcher.apply(advancedCarScreenEnabled = false) // state an older build may have stored
        assertFalse(switcher.isAdvancedActive())
        val settings = FakeSettings()
        settings.update { it.copy(advancedCarScreenEnabled = false) }
        val job = switcher.bind(backgroundScope, settings)
        assertTrue(switcher.isAdvancedActive())
        job.cancel()
    }

    @Test
    fun manifestDeclaresSurfaceServiceEnabled_poiDisabled() {
        val switcher = CarComponentSwitcher(context)
        val pm = context.packageManager
        // Untouched components report DEFAULT; the full car screen is the manifest default (never both enabled).
        val surfaceInfo = pm.getServiceInfo(switcher.surfaceComponent, PackageManager.MATCH_DISABLED_COMPONENTS)
        val poiInfo = pm.getServiceInfo(switcher.poiComponent, PackageManager.MATCH_DISABLED_COMPONENTS)
        assertTrue(surfaceInfo.enabled)
        assertFalse(poiInfo.enabled)
    }

    // ---------------------------------------------------------------- speed mapping

    @Test
    fun speedPrefersRawThenDisplayThenUnavailable() {
        fun speed(raw: CarValue<Float>, display: CarValue<Float>) =
            Speed.Builder().setRawSpeedMetersPerSecond(raw).setDisplaySpeedMetersPerSecond(display).build()
        val ok = CarValue(5f, 0, CarValue.STATUS_SUCCESS)
        val okDisplay = CarValue(4f, 0, CarValue.STATUS_SUCCESS)
        val unavailable = CarValue<Float>(null, 0, CarValue.STATUS_UNAVAILABLE)
        assertEquals(5f, CarSpeedBridge.speedMetersPerSecond(speed(ok, okDisplay)))
        assertEquals(4f, CarSpeedBridge.speedMetersPerSecond(speed(unavailable, okDisplay)))
        assertNull(CarSpeedBridge.speedMetersPerSecond(speed(unavailable, CarValue.UNKNOWN_FLOAT)))
    }

    // ---------------------------------------------------------------- surface insets

    @Test
    fun insetsFromVisibleArea() {
        assertArrayEquals(intArrayOf(100, 20, 0, 40), SurfaceInsets.insetsPx(1280, 720, Rect(100, 20, 1280, 680)))
        assertArrayEquals(IntArray(4), SurfaceInsets.insetsPx(1280, 720, null))
        assertArrayEquals(IntArray(4), SurfaceInsets.insetsPx(1280, 720, Rect()))
        val padding = SurfaceInsets.toPadding(intArrayOf(240, 0, 0, 0), dpi = 240)
        assertEquals(160.dp, padding.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(0.dp, padding.calculateTopPadding())
    }

    // ---------------------------------------------------------------- touch injection

    private class Recorder {
        val events = mutableListOf<Triple<Int, Float, Float>>()
        val dispatch: (MotionEvent) -> Boolean = { events += Triple(it.actionMasked, it.x, it.y); true }
        fun actions() = events.map { it.first }
    }

    private var clock = 1_000L

    private fun injector(rec: Recorder) =
        TouchInjector(Handler(Looper.getMainLooper()), rec.dispatch) { clock }.apply { setActiveArea(Rect(0, 0, 800, 480)) }

    @Test
    fun clickIsDownUpAtPoint() {
        val rec = Recorder()
        injector(rec).click(120f, 300f)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), rec.actions())
        assertTrue(rec.events.all { it.second == 120f && it.third == 300f })
    }

    @Test
    fun scrollBecomesDragLiftedAfterIdle() {
        val rec = Recorder()
        val inj = injector(rec)
        inj.scroll(0f, 30f) // finger moves up
        inj.scroll(0f, 30f)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_MOVE), rec.actions())
        val down = rec.events[0]
        assertEquals(480 * 0.85f, down.third, 0.01f) // starts near the bottom for an upward drag
        assertEquals(down.third - 60f, rec.events[2].third, 0.01f)
        shadowOf(Looper.getMainLooper()).idleFor(TouchInjector.SCROLL_IDLE_MS + 10, TimeUnit.MILLISECONDS)
        // Cancelled, not lifted: the made-up start point must never become a click.
        assertEquals(MotionEvent.ACTION_CANCEL, rec.actions().last())
        assertTrue(MotionEvent.ACTION_UP !in rec.actions())
    }

    /**
     * Regression (CN7 keyboard "tam algılamıyor"): a tap whose finger wobbled arrives from the host as a tiny onScroll.
     * Before, the drag went down at a fixed point in the bottom area and was lifted with UP there — a phantom press of
     * whatever key sat at that point. Now nothing but DOWN/MOVE/CANCEL is sent, so no view sees a click.
     */
    @Test
    fun wobblyTapReportedAsScrollNeverClicksTheFixedStartPoint() {
        val rec = Recorder()
        val inj = injector(rec)
        inj.scroll(0f, 3f)
        shadowOf(Looper.getMainLooper()).idleFor(TouchInjector.SCROLL_IDLE_MS + 10, TimeUnit.MILLISECONDS)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL), rec.actions())
    }

    /** Clicks map 1:1 from surface pixels to the window (virtual display = surface size), including the edges. */
    @Test
    fun clickCoordinatesAreSurfacePixelsUnchangedAtEveryEdge() {
        val corners = listOf(0f to 0f, 799f to 0f, 0f to 479f, 799f to 479f, 400.5f to 240.25f)
        corners.forEach { (x, y) ->
            val rec = Recorder()
            // Active area = content area under the host's insets; clicks are never clamped into it.
            TouchInjector(Handler(Looper.getMainLooper()), rec.dispatch) { clock }.apply { setActiveArea(Rect(0, 76, 800, 390)) }.click(x, y)
            assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), rec.actions())
            assertTrue("($x,$y) moved", rec.events.all { it.second == x && it.third == y })
        }
    }

    /** Two quick taps (fast typing): each one is a full DOWN/UP pair at its own point, in order, times monotonic. */
    @Test
    fun quickTapsStaySeparatePairs() {
        val times = mutableListOf<Pair<Int, Long>>()
        val inj = TouchInjector(Handler(Looper.getMainLooper()), { times += it.actionMasked to it.eventTime; true }) { clock }
            .apply { setActiveArea(Rect(0, 0, 800, 480)) }
        inj.click(100f, 400f)
        inj.click(160f, 400f) // same clock: within the first tap's 40 ms
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), times.map { it.first })
        assertTrue(times.zipWithNext().all { (a, b) -> b.second >= a.second })
    }

    @Test
    fun longScrollRegrabsInsteadOfLeavingTheArea() {
        val rec = Recorder()
        val inj = injector(rec)
        repeat(20) { inj.scroll(0f, 40f) } // 800 px upwards on a 480 px area
        val actions = rec.actions()
        assertTrue(actions.count { it == MotionEvent.ACTION_DOWN } >= 2)
        assertTrue(rec.events.all { it.third in 0f..480f })
    }

    @Test
    fun flingEndsDragOrSynthesizesOne() {
        val rec = Recorder()
        val inj = injector(rec)
        inj.scroll(0f, 20f)
        inj.fling(0f, -2000f)
        assertEquals(MotionEvent.ACTION_UP, rec.actions().last())

        val rec2 = Recorder()
        injector(rec2).fling(0f, 3000f)
        val actions = rec2.actions()
        assertEquals(MotionEvent.ACTION_DOWN, actions.first())
        assertEquals(MotionEvent.ACTION_UP, actions.last())
        assertTrue(rec2.events.last().third > rec2.events.first().third) // finger moved down
    }

    @Test
    fun clickDuringDragLiftsDragFirst() {
        val rec = Recorder()
        val inj = injector(rec)
        inj.scroll(10f, 0f)
        inj.click(5f, 5f)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP),
            rec.actions(),
        )
    }

    /**
     * Real-car "tıklamayı geç algılıyor": a tap that arrives while a synthetic drag is still open (the host's last
     * onScroll < 250 ms ago) is delivered at once — CANCEL + DOWN + UP inside the click call, with the main looper
     * paused, i.e. no wait for the drag's idle timeout — stamped at the current time, and the drag's pending idle end
     * never fires afterwards.
     */
    @Test
    fun clickDuringDragIsDeliveredSynchronouslyWithoutWaitingForTheIdleEnd() {
        // PAUSED looper mode: nothing posted to the main looper runs until idled below.
        val looper = shadowOf(Looper.getMainLooper())
        run {
            val times = mutableListOf<Pair<Int, Long>>()
            val inj = TouchInjector(Handler(Looper.getMainLooper()), { times += it.actionMasked to it.eventTime; true }) { clock }
                .apply { setActiveArea(Rect(0, 0, 800, 480)) }
            inj.scroll(0f, 12f)
            clock += 30 // tap 30 ms after the last scroll, well inside SCROLL_IDLE_MS
            inj.click(400f, 200f)
            assertEquals(
                listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP),
                times.map { it.first },
            )
            assertEquals(clock, times[3].second) // the tap's DOWN carries the arrival time, not a deferred one
            looper.idleFor(TouchInjector.SCROLL_IDLE_MS * 2, TimeUnit.MILLISECONDS)
            assertEquals(5, times.size) // no late CANCEL from the old drag's idle timer
        }
    }

    @Test
    fun flingDuringDragAddsTailAtHostVelocityThenLifts() {
        val events = mutableListOf<Triple<Int, Float, Long>>()
        val inj = TouchInjector(Handler(Looper.getMainLooper()), { events += Triple(it.actionMasked, it.y, it.eventTime); true }) { clock }
            .apply { setActiveArea(Rect(0, 0, 800, 480)) }
        inj.scroll(0f, 10f)
        inj.fling(0f, -2000f) // finger flung upwards at 2000 px/s
        val actions = events.map { it.first }
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE) +
                List(TouchInjector.FLING_TAIL_STEPS) { MotionEvent.ACTION_MOVE } + MotionEvent.ACTION_UP,
            actions,
        )
        // Tail: 20 px per 10 ms step = 2000 px/s, in the finger's direction.
        val tail = events.subList(2, 2 + TouchInjector.FLING_TAIL_STEPS)
        tail.zipWithNext().forEach { (a, b) ->
            assertEquals(-20f, b.second - a.second, 0.01f)
            assertEquals(TouchInjector.FLING_STEP_MS, b.third - a.third)
        }
        // The next gesture never starts before the synthetic tail ended.
        inj.click(10f, 10f)
        assertTrue(events.last().third >= events[events.size - 3].third)
        assertTrue(events.zipWithNext().all { (a, b) -> b.third >= a.third })
    }

    @Test
    fun surfaceMetricsRememberDensityOnlyForTheSameSurface() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SurfaceMetricsStore(ctx) { 42L }
        assertNull(store.lastDpiFor(800, 480, 240))
        store.save(SurfaceMetrics(800, 480, 240, 160, AreaPx(0, 76, 800, 390), null, AreaPx(0, 76, 800, 390)))
        assertEquals(160, store.lastDpiFor(800, 480, 240))
        assertNull(store.lastDpiFor(800, 480, 213))
        assertNull(store.lastDpiFor(1280, 720, 240))
        val p = ctx.getSharedPreferences("car_surface_metrics", Context.MODE_PRIVATE)
        assertEquals("", p.getString("visible", null))
        assertEquals(42L, p.getLong("updated_at", 0L))
    }
}
