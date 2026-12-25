package com.streamtube.app.data.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.Socket

/** This device's place on the home network. */
object HomeNetwork {
    @androidx.annotation.VisibleForTesting internal var forTests: InetAddress? = null

    /** The address others on the same Wi-Fi or cable reach this device at; null without such a network. */
    fun address(context: Context): InetAddress? {
        forTests?.let { return it }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        near(cm).firstNotNullOfOrNull { n -> cm.getLinkProperties(n)?.linkAddresses?.map { it.address }?.firstOrNull(::home) }?.let { return it }
        // A phone that shares its own hotspot is not on a Wi-Fi network itself.
        return runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && Regex("(wlan|swlan|ap|softap|eth|rndis|usb)\\d*").matches(it.name) }
                .flatMap { it.inetAddresses.asSequence() }.firstOrNull(::home)
        }.getOrNull()
    }

    private fun home(a: InetAddress) = a is Inet4Address && a.isSiteLocalAddress

    @Suppress("DEPRECATION")
    private fun near(cm: ConnectivityManager) = cm.allNetworks.filter { n ->
        cm.getNetworkCapabilities(n)?.let { !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) } == true
    }

    /** The ways to a device at home: straight over the Wi-Fi, which also gets past a VPN, then as Android would. */
    fun ways(context: Context): List<(Socket) -> Unit> =
        near(context.getSystemService(ConnectivityManager::class.java)).map { n -> { s: Socket -> n.bindSocket(s) } } + listOf({ })

    /** The name the owner gave this device, or its model. */
    fun deviceName(context: Context): String =
        Transfer.cleanName(runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull().orEmpty()).ifBlank { Transfer.cleanName(Build.MODEL.orEmpty()) }.ifBlank { "Android" }
}
