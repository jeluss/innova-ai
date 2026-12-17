package com.innova.drive.core.navigation

import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.ConnectivityMonitor
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Internet reachability as guidance needs it (reroute retries, offline status). Injectable so tests drive it. */
interface NetworkState {
    /** True while a validated internet connection exists. */
    val online: StateFlow<Boolean>
}

/** [NetworkState] from the app-wide [ConnectivityMonitor] (ConnectivityManager callback, validated networks only). */
@Singleton
class ConnectivityNetworkState @Inject constructor(
    monitor: ConnectivityMonitor,
    @ApplicationScope scope: CoroutineScope,
) : NetworkState {
    override val online: StateFlow<Boolean> =
        monitor.status.map { it.online }.stateIn(scope, SharingStarted.Eagerly, monitor.isOnline())
}
