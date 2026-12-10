package com.innova.drive.car.surface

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
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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

/** Converts the area reported by the host into insets (surface pixels → dp). */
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

    fun toPadding(px: IntArray, dpi: Int): PaddingValues {
        val density = densityOf(dpi)
        return PaddingValues(
            start = (px[0] / density).dp,
            top = (px[1] / density).dp,
            end = (px[2] / density).dp,
            bottom = (px[3] / density).dp,
        )
    }

    /**
     * Area the car UI lays out in. The stable area ("smallest rectangle always visible for the current template")
     * wins over the visible area, which grows and shrinks whenever the host auto-hides its action strip — following
     * it would re-layout the whole UI on every touch.
     */
    fun contentArea(stable: Rect?, visible: Rect?): Rect? =
        stable?.takeUnless { it.isEmpty } ?: visible?.takeUnless { it.isEmpty }

    fun densityOf(dpi: Int): Float = (if (dpi > 0) dpi else DEFAULT_DPI) / DEFAULT_DPI.toFloat()

    private const val DEFAULT_DPI = 160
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
 * Renders [content] on the Android Auto surface: `VirtualDisplay` (sized to the surface, density
 * from `SurfaceContainer.dpi`) + [Presentation] hosting a [ComposeView]. Everything is released when the surface
 * goes away and on [release] (session destroy). A new size re-creates the display (a Presentation does not survive
 * resizes).
 *
 * Input (the Car App Library never delivers raw key events to apps):
 * - Touch screens: `onClick/onScroll/onFling` → synthetic touch via [TouchInjector].
 * - Rotary / touchpad: only in pan mode ([panMode], set from the template's `PanModeListener`) the host turns nudges
 *   into `onScroll`; those become D-pad focus keys via [PanModeKeyTranslator]. [sendKey] dispatches into the
 *   Compose view tree of the Presentation.
 * - Back: [handleBack], called from the screen's `OnBackPressedCallback`.
 */
internal class CarSurfaceHost(
    private val context: Context,
    private val content: CarSurfaceContent,
    private val onRequestExit: () -> Unit,
    private val navigator: CarSurfaceNavigator = CarSurfaceNavigator { false },
    initialDarkMode: Boolean = false,
) : SurfaceCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var container: SurfaceContainer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var composeView: ComposeView? = null
    private var owner: SurfaceViewTreeOwner? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    private val insets = mutableStateOf(PaddingValues(0.dp))
    private val darkMode = mutableStateOf(initialDarkMode)

    private val touch = TouchInjector(mainHandler, dispatch = { event ->
        presentation?.window?.decorView?.dispatchTouchEvent(event) ?: false
    })

    private val panKeys = PanModeKeyTranslator(
        stepPx = { PanModeKeyTranslator.STEP_DP * SurfaceInsets.densityOf(container?.dpi ?: 0) },
    )

    val isShowing: Boolean get() = presentation?.isShowing == true

    /** Insets currently handed to the car UI (dp). */
    val visibleInsets: PaddingValues get() = insets.value

    /** Day/night currently handed to the car UI. */
    val carDarkMode: Boolean get() = darkMode.value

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
        if (current != null && virtualDisplay != null && current.surface === surface &&
            current.width == surfaceContainer.width && current.height == surfaceContainer.height &&
            current.dpi == surfaceContainer.dpi
        ) {
            return
        }
        release()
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
        val vd = dm.createVirtualDisplay(
            DISPLAY_NAME, sc.width, sc.height, sc.dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        virtualDisplay = vd

        val viewOwner = SurfaceViewTreeOwner().also { it.create() }
        owner = viewOwner
        val p = CarPresentation(context, vd.display)
        val view = ComposeView(p.context).apply {
            viewOwner.install(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { content.Content(insets.value, darkMode.value, navigator, onRequestExit) }
        }
        composeView = view
        p.setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        p.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            viewOwner.install(window.decorView)
        }
        p.show()
        presentation = p
        viewOwner.resume()
        updateGeometry()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        this.visibleArea = Rect(visibleArea)
        updateGeometry()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        this.stableArea = Rect(stableArea)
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
        if (panMode) {
            panKeys.onScroll(distanceX, distanceY).forEach { sendKey(it) }
        } else {
            touch.scroll(distanceX, distanceY)
        }
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        if (!isShowing) return
        // In pan mode a fling only ends a touchpad gesture; the scroll events already moved the focus.
        if (!panMode) touch.fling(velocityX, velocityY)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        // Touch: the car UI has no pinch gestures, ignored on purpose. Pan mode: rotary rotation on hosts that
        // report it as zoom → next / previous control.
        if (!isShowing || !panMode) return
        panKeys.onScale(scaleFactor)?.let { sendKey(it) }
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

    private fun updateGeometry() {
        val sc = container ?: return
        val area = SurfaceInsets.contentArea(stableArea, visibleArea)
        insets.value = SurfaceInsets.toPadding(SurfaceInsets.insetsPx(sc.width, sc.height, area), sc.dpi)
        touch.setActiveArea(area ?: Rect(0, 0, sc.width, sc.height))
    }

    /** Releases presentation, composition and virtual display. Safe to call repeatedly. */
    fun release() {
        touch.cancel()
        panKeys.reset()
        owner?.destroy()
        owner = null
        composeView = null
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        virtualDisplay?.let { runCatching { it.release() } }
        virtualDisplay = null
        container = null
    }

    private companion object {
        const val TAG = "CarSurfaceHost"
        const val DISPLAY_NAME = "INNOVA-Car"
    }
}
