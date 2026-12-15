@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nodyssey.ios

import io.github.nodyssey.data.diagnostics.NetworkTransport
import io.github.plaza.core.net.AppleRouteNetwork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

/** Share the process-lifetime path monitor between Coil's metering policy and ECH routing. */
internal object IosImageNetworkMonitor {
    private val directory = requireNotNull(cachesDirectory().path)
    private val network = MutableStateFlow<AppleRouteNetwork?>(null)
    private val pathGeneration = MutableStateFlow(0L)
    val generation = pathGeneration.asStateFlow()
    private val unmetered = MutableStateFlow<Boolean?>(null)
    private val monitor = nw_path_monitor_create()

    init {
        val monitor = monitor
        if (monitor == null) {
            network.value = AppleRouteNetwork(NetworkTransport.OTHER.name, 0, directory)
            unmetered.value = false
        } else {
            nw_path_monitor_set_update_handler(monitor) { path ->
                val transport = when {
                    path == null || nw_path_get_status(path) != nw_path_status_satisfied -> NetworkTransport.NONE
                    nw_path_uses_interface_type(path, nw_interface_type_wifi) -> NetworkTransport.WIFI
                    nw_path_uses_interface_type(path, nw_interface_type_cellular) -> NetworkTransport.CELLULAR
                    nw_path_uses_interface_type(path, nw_interface_type_wired) -> NetworkTransport.ETHERNET
                    else -> NetworkTransport.OTHER
                }
                val next = AppleRouteNetwork(transport.name, (network.value?.generation ?: -1L) + 1, directory)
                network.value = next
                pathGeneration.value = next.generation
                unmetered.value = path != null && transport != NetworkTransport.NONE && !nw_path_is_expensive(path)
            }
            nw_path_monitor_set_queue(monitor, dispatch_queue_create("io.github.nodyssey.images.network", null))
            nw_path_monitor_start(monitor)
        }
    }

    suspend fun routeNetwork(): AppleRouteNetwork = network.filterNotNull().first()

    suspend fun hasUnmeteredNetwork(): Boolean = unmetered.filterNotNull().first()
}
