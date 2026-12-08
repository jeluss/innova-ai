package com.innova.drive.car.screens

import android.Manifest
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Load state of a car screen. */
internal sealed interface ScreenState<out T> {
    data object Loading : ScreenState<Nothing>
    /** [staleError] set when [data] is cached data served because the refresh failed. */
    data class Ready<T>(val data: T, val staleError: AppError? = null) : ScreenState<T>
    data class Failed(val error: AppError) : ScreenState<Nothing>
}

internal fun <T> DataResult<T>.toScreenState(): ScreenState<T> = when (this) {
    is DataResult.Success -> ScreenState.Ready(data)
    is DataResult.Error -> cached?.let { ScreenState.Ready(it, staleError = error) } ?: ScreenState.Failed(error)
}

/**
 * Template screen that loads data once when created (and on [reload]). Shows the host's loading
 * state meanwhile and a MessageTemplate with "Tekrar dene" on failure. Never throws into the host.
 */
internal abstract class DataScreen<T>(carContext: CarContext) : Screen(carContext) {

    protected var state: ScreenState<T> = ScreenState.Loading
        private set
    private var job: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) = reload()
        })
    }

    protected abstract suspend fun load(): ScreenState<T>

    protected abstract fun readyTemplate(data: T, staleError: AppError?): Template

    protected abstract fun loadingTemplate(): Template

    fun reload() {
        job?.cancel()
        state = ScreenState.Loading
        invalidate()
        job = lifecycleScope.launch {
            val result = try {
                load()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                ScreenState.Failed(AppError.Unknown(t.message))
            }
            state = result
            invalidate()
        }
    }

    final override fun onGetTemplate(): Template = when (val s = state) {
        ScreenState.Loading -> loadingTemplate()
        is ScreenState.Ready -> readyTemplate(s.data, s.staleError)
        is ScreenState.Failed -> carContext.errorTemplate(
            error = s.error,
            onRetry = ::reload,
            onRequestPermission = ::requestLocationPermission,
        )
    }

    private fun requestLocationPermission() {
        try {
            carContext.requestPermissions(
                listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            ) { _, _ -> reload() }
        } catch (e: RuntimeException) {
            reload()
        }
    }
}
