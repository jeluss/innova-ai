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
import android.util.Log
import android.view.Surface
import android.view.View
import android.view.ViewGroup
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

/**
 * Lifecycle / ViewModelStore / SavedStateRegistry owner for the ComposeView inside the
 * [Presentation] (a Presentation is not a ComponentActivity, ARCHITECTURE §5).
 */
internal class SurfaceViewTreeOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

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
    }
}

/** Converts the visible area reported by the host into insets (surface pixels → dp). */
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
        val density = (if (dpi > 0) dpi else DEFAULT_DPI) / DEFAULT_DPI.toFloat()
        return PaddingValues(
            start = (px[0] / density).dp,
            top = (px[1] / density).dp,
            end = (px[2] / density).dp,
            bottom = (px[3] / density).dp,
        )
    }

    private const val DEFAULT_DPI = 160
}

/**
 * Renders [content] on the Android Auto surface: `VirtualDisplay` (sized to the surface, density
 * from `SurfaceContainer.dpi`) + [Presentation] hosting a [ComposeView]. Touch from the host is
 * translated by [TouchInjector]. Everything is released when the surface goes away and on [release]
 * (session destroy). A new size re-creates the display (a Presentation does not survive resizes).
 */
internal class CarSurfaceHost(
    private val context: Context,
    private val content: CarSurfaceContent,
    private val onRequestExit: () -> Unit,
) : SurfaceCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var container: SurfaceContainer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var owner: SurfaceViewTreeOwner? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    private val insets = mutableStateOf(PaddingValues(0.dp))

    private val touch = TouchInjector(mainHandler, dispatch = { event ->
        presentation?.window?.decorView?.dispatchTouchEvent(event) ?: false
    })

    val isShowing: Boolean get() = presentation?.isShowing == true

    /** Insets currently handed to the car UI (dp). */
    val visibleInsets: PaddingValues get() = insets.value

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
        val p = Presentation(context, vd.display)
        val composeView = ComposeView(p.context).apply {
            viewOwner.install(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { content.Content(insets.value, onRequestExit) }
        }
        p.setContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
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
        if (isShowing) touch.scroll(distanceX, distanceY)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        if (isShowing) touch.fling(velocityX, velocityY)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        // The car UI has no pinch gestures; ignored on purpose.
    }

    private fun updateGeometry() {
        val sc = container ?: return
        val area = visibleArea ?: stableArea
        insets.value = SurfaceInsets.toPadding(SurfaceInsets.insetsPx(sc.width, sc.height, area), sc.dpi)
        touch.setActiveArea(area?.takeUnless { it.isEmpty } ?: Rect(0, 0, sc.width, sc.height))
    }

    /** Releases presentation, composition and virtual display. Safe to call repeatedly. */
    fun release() {
        touch.cancel()
        owner?.destroy()
        owner = null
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
