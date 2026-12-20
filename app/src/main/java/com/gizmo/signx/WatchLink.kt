package com.gizmo.signx

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.gizmo.signx.data.LINK_CELLULAR
import com.gizmo.signx.data.LINK_PHONE
import com.gizmo.signx.data.LINK_WIFI
import java.net.URL
import java.net.URLConnection
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object WatchLink {
    @Volatile
    var route: String = com.gizmo.signx.data.LINK_AUTO

    @Volatile
    var lastFailure: String? = null

    private var context: Context? = null
    private var held: ConnectivityManager.NetworkCallback? = null
    private val lock = Any()

    fun attach(context: Context) {
        this.context = context.applicationContext
    }

    fun use(route: String) {
        this.route = route
        val app = context ?: return
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return
        synchronized(lock) {
            held?.let { callback ->
                runCatching { manager.unregisterNetworkCallback(callback) }
            }
            held = null
        }
    }

    fun prepare() {
        val app = context ?: return
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return
        val network = runCatching { requireNetwork() }.getOrNull() ?: return
        manager.bindProcessToNetwork(network)
    }

    fun open(url: URL): URLConnection {
        val network = runCatching { requireNetwork() }.getOrNull()
        return if (network != null) network.openConnection(url) else url.openConnection()
    }

    private fun requireNetwork(): Network {
        val app = context ?: error("This watch has no network link.")
        val manager = app.getSystemService(ConnectivityManager::class.java)
            ?: error("This watch has no network service.")
        val transports = transportsFor(route)
        find(manager, transports)?.let {
            lastFailure = null
            return it
        }
        val requested = if (transports == null) {
            request(manager, null)
                ?: request(manager, NetworkCapabilities.TRANSPORT_WIFI)
                ?: request(manager, NetworkCapabilities.TRANSPORT_CELLULAR)
                ?: request(manager, NetworkCapabilities.TRANSPORT_BLUETOOTH)
        } else {
            request(manager, transports.single())
        }
        if (requested == null) {
            val message = unavailable(route)
            lastFailure = message
            error(message)
        }
        lastFailure = null
        return requested
    }

    private fun find(manager: ConnectivityManager, transports: List<Int>?): Network? {
        val network = manager.activeNetwork ?: return null
        val capabilities = manager.getNetworkCapabilities(network) ?: return null
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
        val wanted = transports ?: listOf(
            NetworkCapabilities.TRANSPORT_WIFI,
            NetworkCapabilities.TRANSPORT_CELLULAR,
            NetworkCapabilities.TRANSPORT_BLUETOOTH,
        )
        return if (wanted.any { capabilities.hasTransport(it) }) network else null
    }

    private fun request(manager: ConnectivityManager, transport: Int?): Network? {
        val found = AtomicReference<Network?>(null)
        val latch = CountDownLatch(1)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                found.set(network)
                latch.countDown()
            }

            override fun onUnavailable() {
                latch.countDown()
            }
        }
        val builder = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (transport != null) builder.addTransportType(transport)
        return try {
            manager.requestNetwork(builder.build(), callback)
            if (!latch.await(12, TimeUnit.SECONDS) || found.get() == null) {
                runCatching { manager.unregisterNetworkCallback(callback) }
                null
            } else {
                synchronized(lock) {
                    held?.let { previous ->
                        runCatching { manager.unregisterNetworkCallback(previous) }
                    }
                    held = callback
                }
                found.get()
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun transportsFor(route: String): List<Int>? {
        return when (route) {
            LINK_WIFI -> listOf(NetworkCapabilities.TRANSPORT_WIFI)
            LINK_CELLULAR -> listOf(NetworkCapabilities.TRANSPORT_CELLULAR)
            LINK_PHONE -> listOf(NetworkCapabilities.TRANSPORT_BLUETOOTH)
            else -> null
        }
    }

    private fun unavailable(route: String): String {
        return when (route) {
            LINK_WIFI -> "Wi-Fi is not connected."
            LINK_CELLULAR -> "Cellular is not connected."
            LINK_PHONE -> "The phone link is not connected."
            else -> "No Wi-Fi, cellular, or phone link is connected."
        }
    }
}
