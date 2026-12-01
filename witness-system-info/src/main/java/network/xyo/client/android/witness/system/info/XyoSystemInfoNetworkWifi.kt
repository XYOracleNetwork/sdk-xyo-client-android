package network.xyo.client.android.witness.system.info

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import com.squareup.moshi.JsonClass
import network.xyo.client.android.lib.hasPermission
import java.net.NetworkInterface

@JsonClass(generateAdapter = true)

class XyoSystemInfoNetworkWifi (
    @Suppress("unused")
    val ip: String?,
    @Suppress("unused")
    val mac: String?,
    @Suppress("unused")
    val rssi: Int?,
    @Suppress("unused")
    val ssid: String?
) {
    companion object {
        @SuppressLint("HardwareIds")
        fun detect(context: Context): XyoSystemInfoNetworkWifi? {
            if (!hasPermission(context, Manifest.permission.ACCESS_NETWORK_STATE)) return null
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) caps.transportInfo as? WifiInfo else null
            return XyoSystemInfoNetworkWifi(getIpAddress(), info?.macAddress, info?.rssi, info?.ssid?.trim('"'))
        }

        private fun getIpAddress(): String? {
            val networkInterfaces = NetworkInterface.getNetworkInterfaces()
            networkInterfaces.asSequence().forEach { networkInterface ->
                networkInterface.inetAddresses.asSequence().forEach { inetAddress ->
                    if (!inetAddress.isLoopbackAddress) {
                        return inetAddress.hostAddress
                    }
                }
            }
            return null
        }
    }
}
