package com.innova.drive.car.surface

import com.innova.drive.core.common.SurfaceGestures

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.innova.drive.car.CarSurfaceChrome
import com.innova.drive.car.CarSurfaceContent
import com.innova.drive.car.CarSurfaceNavigator

/**
 * Lifecycle / ViewModelStore / SavedStateRegistry / OnBackPressedDispatcher owner for the ComposeView inside the
 * [Presentation] (a Presentation is not a ComponentActivity, ARCHITECTURE §5). The back dispatcher has no
 * fallback: back the content does not handle goes to the template screen stack (see [CarSurfaceHost.handleBack]).
 */
internal class SurfaceViewTreeOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val onBackPressedDispatcher = OnBackPressedDispatcher()

    fun create() {
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.INITIALIZED) return
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }

    fun install(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeOnBackPressedDispatcherOwner(this)
    }
}

/** Converts the content area into insets (surface pixels → dp). */
internal object SurfaceInsets {
    /** left, top, right, bottom in pixels; zero when [area] is unknown or degenerate. */
    fun insetsPx(width: Int, height: Int, area: Rect?): IntArray {
        if (area == null || area.isEmpty || width <= 0 || height <= 0) return IntArray(4)
        return intArrayOf(
            area.left.coerceIn(0, width),
            area.top.coerceIn(0, height),
            (width - area.right).coerceIn(0, width),
            (height - area.bottom).coerceIn(0, height),
        )
    }

    fun toPadding(px: IntArray, dpi: Int): PaddingValues = PaddingValues(
        start = SurfaceDensity.toDp(px[0], dpi).dp,
        top = SurfaceDensity.toDp(px[1], dpi).dp,
        end = SurfaceDensity.toDp(px[2], dpi).dp,
        bottom = SurfaceDensity.toDp(px[3], dpi).dp,
    )

    fun densityOf(dpi: Int): Float = SurfaceDensity.hostOrDefault(dpi) / SurfaceDensity.REFERENCE_DPI.toFloat()
}

/** Presentation that never dismisses itself on back: back is routed by the car screen (see [CarSurfaceHost.handleBack]). */
private class CarPresentation(context: Context, display: Display) : Presentation(context, display) {
    init {
        setCancelable(false)
    }

    @Deprecated("Dialog.onBackPressed is deprecated on API 33+; kept as a safety net")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // Intentionally empty: closing the Presentation would leave a black car screen.
    }
}

/**
 * Renders [content] on the Android Auto surface: `VirtualDisplay` sized to the surface + [Presentation] hosting a
 * [ComposeView]. Everything is released when the surface goes away and on [release] (session destroy).
 *
 * Geometry (see [SurfaceGeometry], [SurfaceDensity]):
 * - Insets come from the stable area (visible area only pulls in thin bars) and are handed to the content at once.
 * - The display density is chosen by us, not taken from `SurfaceContainer.dpi`, so the usable area is ~640×400 dp
 *   where the readability floor allows. It is re-evaluated [GEOMETRY_SETTLE_MS] after the last area callback; a
 *   meaningful change re-creates display and Presentation on the same Surface (a Presentation cannot change density;
 *   the car UI starts again at Home — normally only on the first connection to a car, see below).
 *   The last density per surface is remembered ([SurfaceMetricsStore]), so reconnecting to the same car starts right.
 * - A new `Surface` with unchanged size/dpi is swapped into the existing display (no UI re-creation).
 *
 * Input (the Car App Library never delivers raw key events to apps):
 * - Touch screens: `onClick/onScroll/onFling` → synthetic touch via [TouchInjector].
 * - Rotary / touchpad: only in pan mode ([panMode], set from the template's `PanModeListener`) the host turns nudges
 *   into `onScroll`; those become D-pad focus keys via [PanModeKeyTranslator]. [sendKey] dispatches into the
 *   Compose view tree of the Presentation.
 * - Back: [handleBack], called from the screen's `OnBackPressedCallback`.
 *
 * All callbacks arrive on the main thread.
 */
internal class CarSurfaceHost(
    private val context: Context,
    private val content: CarSurfaceContent,
    private val onRequestExit: () -> Unit,
    private val navigator: CarSurfaceNavigator = CarSurfaceNavigator { false },
    initialDarkMode: Boolean = false,
    private val metrics: SurfaceMetricsStore = SurfaceMetricsStore(context),
) : SurfaceCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var container: SurfaceContainer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var composeView: ComposeView? = null
    private var owner: SurfaceViewTreeOwner? = null
    private var visibleArea: AreaPx? = null
    private var stableArea: AreaPx? = null

    /** Surface size the stored areas were reported for. */
    private var areasSize: Pair<Int, Int>? = null
    private var layout: SurfaceLayoutPx? = null
    private val insets = mutableStateOf(PaddingValues(0.dp))
    private val chrome = mutableStateOf(CarSurfaceChrome(hostShowsClock = true))
    private val darkMode = mutableStateOf(initialDarkMode)

    /** Density of the virtual display (0 while there is none). */
    var displayDpi: Int = 0
        private set

    private val touch = TouchInjector(mainHandler, dispatch = { event ->
        presentation?.window?.decorView?.dispatchTouchEvent(event) ?: false
    })

    private val panKeys = PanModeKeyTranslator(
        stepPx = { PanModeKeyTranslator.STEP_DP * SurfaceInsets.densityOf(displayDpi) },
    )

    private val settleGeometry = Runnable { onGeometrySettled() }

    val isShowing: Boolean get() = presentation?.isShowing == true

    /** Insets currently handed to the car UI (dp). */
    val visibleInsets: PaddingValues get() = insets.value

    /** Host chrome currently handed to the car UI. */
    val surfaceChrome: CarSurfaceChrome get() = chrome.value

    /** Day/night currently handed to the car UI. */
    val carDarkMode: Boolean get() = darkMode.value

    /** The Presentation window (tests: window flags). */
    internal val presentationWindow: Window? get() = presentation?.window

    /**
     * True while the host is in pan mode: surface gestures then come from rotary / touchpad and are turned into focus
     * keys instead of synthetic touch.
     */
    var panMode: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            touch.endDrag()
            panKeys.reset()
        }

    fun setDarkMode(dark: Boolean) {
        darkMode.value = dark
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val surface: Surface = surfaceContainer.surface ?: return
        val current = container
        val vd = virtualDisplay
        if (current != null && vd != null && current.width == surfaceContainer.width &&
            current.height == surfaceContainer.height && current.dpi == surfaceContainer.dpi
        ) {
            // Same geometry: keep display, Presentation and UI state; only follow a new Surface object.
            val old = current.surface
            if (old !== surface) {
                runCatching { vd.setSurface(surface) }
                old?.release()
            }
            container = surfaceContainer
            return
        }
        val old = current?.surface
        teardown()
        // Every Surface received from the host must be released (SurfaceCallback docs); the host may also hand the
        // same Surface again with a new size.
        if (old != null && old !== surface) old.release()
        val size = surfaceContainer.width to surfaceContainer.height
        if (areasSize != null && areasSize != size) {
            // Areas belong to another surface size; the host reports new ones after onSurfaceAvailable. Areas of the
            // same size are kept (e.g. surface back after the "Menü" template screens) in case the host does not resend.
            stableArea = null
            visibleArea = null
            areasSize = null
        }
        container = surfaceContainer
        try {
            show(surfaceContainer, surface)
        } catch (e: RuntimeException) {
            // Never crash the car session because of the experimental surface.
            Log.e(TAG, "could not render on car surface", e)
            release()
        }
    }

    private fun show(sc: SurfaceContainer, surface: Surface) {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return
        val dpi = metrics.lastDpiFor(sc.width, sc.height, sc.dpi) ?: run {
            val area = computeLayout(sc).content
            SurfaceDensity.choose(sc.dpi, area.width, area.height)
        }
        val vd = dm.createVirtualDisplay(
            DISPLAY_NAME, sc.width, sc.height, dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        virtualDisplay = vd
        displayDpi = dpi
        createPresentation(vd)
        updateGeometry()
    }

    private fun createPresentation(vd: VirtualDisplay) {
        val viewOwner = SurfaceViewTreeOwner().also { it.create() }
        owner = viewOwner
        val p = CarPresentation(context, vd.display)
        val view = ComposeView(p.context).apply {
            viewOwner.install(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { content.Content(insets.value, darkMode.value, navigator, onRequestExit, chrome.value) }
        }
        composeView = view
        p.window?.let { window ->
            // The Presentation window already inherits the application's hardwareAccelerated flag (checked in the
            // audit); set explicitly so the car UI can never silently fall back to software drawing on the main thread.
            window.setFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            )
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        }
        p.setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        p.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            viewOwner.install(window.decorView)
        }
        p.show()
        presentation = p
        viewOwner.resume()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        val area = AreaPx.of(visibleArea)
        if (area == this.visibleArea) return
        this.visibleArea = area
        container?.let { areasSize = it.width to it.height }
        updateGeometry()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        val area = AreaPx.of(stableArea)
        if (area == this.stableArea) return
        this.stableArea = area
        container?.let { areasSize = it.width to it.height }
        updateGeometry()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        release()
    }

    override fun onClick(x: Float, y: Float) {
        if (isShowing) touch.click(x, y)
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        if (!isShowing) return
        val map = SurfaceGestures.target
        when {
            panMode -> panKeys.onScroll(distanceX, distanceY).forEach { sendKey(it) }
            // A guidance map takes drags directly (finger delta = −distance), so panning never lands on the panel.
            map != null && map.capturesScroll -> map.scrollBy(-distanceX, -distanceY)
            else -> touch.scroll(distanceX, distanceY)
        }
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        if (!isShowing) return
        // In pan mode a fling only ends a touchpad gesture; the scroll events already moved the focus.
        if (panMode) return
        val map = SurfaceGestures.target
        if (map != null && map.capturesScroll) map.fling(velocityX, velocityY) else touch.fling(velocityX, velocityY)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        if (!isShowing) return
        // Pan mode: rotary rotation on hosts that report it as zoom → next / previous control.
        if (panMode) {
            panKeys.onScale(scaleFactor)?.let { sendKey(it) }
            return
        }
        // Touch pinch: zooms a map under the fingers (Android Auto gives the focus point); elsewhere ignored.
        val map = SurfaceGestures.target ?: return
        if (focusX < 0 || focusY < 0 || map.contains(focusX, focusY)) map.scaleBy(scaleFactor, focusX, focusY)
    }

    /**
     * Car back button. Order: the content's `BackHandler`s (view-tree back dispatcher), then a KEYCODE_BACK into the
     * Compose tree (handled by the car UI while one of its controls has focus). Returns false when the car UI is at
     * its root, so the caller can leave the decision to the template screen stack. Never dismisses the Presentation.
     */
    fun handleBack(): Boolean {
        if (!isShowing) return false
        val dispatcher = owner?.onBackPressedDispatcher
        if (dispatcher != null && dispatcher.hasEnabledCallbacks()) {
            dispatcher.onBackPressed()
            return true
        }
        return sendKey(FocusKey.BACK)
    }

    /**
     * Dispatches a down/up key pair into the Compose view tree (not through the Presentation dialog, whose own back
     * handling would close it). Focus keys first leave touch mode on the virtual display so Compose controls become
     * focusable. Returns true when the content consumed the key.
     */
    fun sendKey(key: FocusKey): Boolean {
        val window = presentation?.window ?: return false
        val view = composeView ?: return false
        if (key != FocusKey.BACK && view.isInTouchMode) view.requestFocusFromTouch()
        if (!view.hasFocus()) view.requestFocus()
        val t = SystemClock.uptimeMillis()
        val source = if (key == FocusKey.BACK) InputDevice.SOURCE_KEYBOARD else InputDevice.SOURCE_DPAD
        fun event(action: Int) = KeyEvent(
            t, t, action, key.keyCode, 0, key.metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, source,
        )
        return try {
            val down = window.superDispatchKeyEvent(event(KeyEvent.ACTION_DOWN))
            val up = window.superDispatchKeyEvent(event(KeyEvent.ACTION_UP))
            down || up
        } catch (e: RuntimeException) {
            Log.w(TAG, "key dispatch failed", e)
            false
        }
    }

    private fun computeLayout(sc: SurfaceContainer): SurfaceLayoutPx = SurfaceGeometry.layout(
        sc.width, sc.height, stableArea, visibleArea, reserveTopEnd = content.handlesTopEndReserved,
    )

    /**
     * Cheap and immediate: insets, chrome and the touch area follow the host's areas at the current density (state
     * writes only when the value changed, so an auto-hiding action strip does not recompose anything). The density
     * decision waits until the callbacks settle.
     */
    private fun updateGeometry() {
        val sc = container ?: return
        if (virtualDisplay == null) return
        val l = computeLayout(sc)
        layout = l
        applyLayout(sc, l)
        mainHandler.removeCallbacks(settleGeometry)
        mainHandler.postDelayed(settleGeometry, GEOMETRY_SETTLE_MS)
    }

    private fun applyLayout(sc: SurfaceContainer, l: SurfaceLayoutPx) {
        val padding = SurfaceInsets.toPadding(SurfaceInsets.insetsPx(sc.width, sc.height, l.content.toRect()), displayDpi)
        if (insets.value != padding) insets.value = padding
        val reserved = if (l.reservedWidth > 0 && l.reservedHeight > 0) {
            DpSize(SurfaceDensity.toDp(l.reservedWidth, displayDpi).dp, SurfaceDensity.toDp(l.reservedHeight, displayDpi).dp)
        } else {
            DpSize.Zero
        }
        val newChrome = CarSurfaceChrome(hostShowsClock = true, topEndReserved = reserved)
        if (chrome.value != newChrome) chrome.value = newChrome
        touch.setActiveArea(if (l.content.isEmpty) Rect(0, 0, sc.width, sc.height) else l.content.toRect())
    }

    private fun onGeometrySettled() {
        val sc = container ?: return
        val vd = virtualDisplay ?: return
        val l = layout ?: computeLayout(sc)
        val target = SurfaceDensity.choose(sc.dpi, l.content.width, l.content.height)
        if (target != displayDpi && SurfaceDensity.isMeaningfulChange(displayDpi, target)) {
            recreateAt(sc, vd, target, l)
        }
        if (virtualDisplay != null) {
            metrics.save(SurfaceMetrics(sc.width, sc.height, sc.dpi, displayDpi, stableArea, visibleArea, l.content))
        }
    }

    /**
     * New density. A Presentation cannot follow a metrics change (the framework cancels it), and `VirtualDisplay.resize`
     * reports the new metrics asynchronously — a Presentation built right after it would start with stale metrics and
     * be cancelled when the change arrives. So: fresh display on the same Surface, fresh Presentation.
     */
    private fun recreateAt(sc: SurfaceContainer, vd: VirtualDisplay, dpi: Int, l: SurfaceLayoutPx) {
        val surface = sc.surface ?: return
        try {
            destroyPresentation()
            runCatching { vd.release() }
            virtualDisplay = null
            val dm = context.getSystemService(DisplayManager::class.java) ?: return release()
            val fresh = dm.createVirtualDisplay(
                DISPLAY_NAME, sc.width, sc.height, dpi, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
            ) ?: return release()
            virtualDisplay = fresh
            displayDpi = dpi
            createPresentation(fresh)
            applyLayout(sc, l)
        } catch (e: RuntimeException) {
            Log.e(TAG, "could not change car surface density", e)
            release()
        }
    }

    private fun destroyPresentation() {
        touch.cancel()
        panKeys.reset()
        owner?.destroy()
        owner = null
        composeView = null
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
    }

    /** Releases presentation, composition, virtual display and the host's Surface. Safe to call repeatedly. */
    fun release() {
        val surface = container?.surface
        teardown()
        surface?.release()
    }

    /** Releases presentation, composition and virtual display; keeps the Surface. */
    private fun teardown() {
        mainHandler.removeCallbacks(settleGeometry)
        destroyPresentation()
        virtualDisplay?.let { runCatching { it.release() } }
        virtualDisplay = null
        container = null
        layout = null
        displayDpi = 0
    }

    private companion object {
        const val TAG = "CarSurfaceHost"
        const val DISPLAY_NAME = "INNOVA-Car"

        /** Hosts send surface, visible and stable area in a quick burst; decide density once they are in. */
        const val GEOMETRY_SETTLE_MS = 300L
    }
}
