package com.arc.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.arc.launcher.data.Bands
import com.arc.launcher.data.CellBand
import com.arc.launcher.data.CellDetails
import com.arc.launcher.data.NetDetails
import com.arc.launcher.data.NetType
import com.arc.launcher.data.WifiDetails
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Reads band, tower, signal and Wi-Fi link details. Signal and Wi-Fi link speed need no permission; band, tower and
 * the Wi-Fi name need precise location (Android's rule for cell and Wi-Fi identity) with location turned on.
 */
object NetDetailsReader {
    private const val NONE = Int.MAX_VALUE

    fun hasLocation(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locationOn(c: Context): Boolean = runCatching {
        val lm = c.getSystemService(LocationManager::class.java) ?: return true
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else true
    }.getOrDefault(true)

    suspend fun read(c: Context): NetDetails {
        val type = NetInfo.type(c)
        val loc = hasLocation(c)
        val on = locationOn(c)
        val cell = runCatching { cell(c, loc && on) }.getOrNull()
        val wifi = if (type == NetType.WIFI) runCatching { wifi(c) }.getOrNull() else null
        return NetDetails(type, cell, wifi, locationNeeded = !loc, locationOff = loc && !on)
    }

    private fun tm(c: Context): TelephonyManager? {
        val base = c.getSystemService(TelephonyManager::class.java) ?: return null
        val sub = SubscriptionManager.getDefaultDataSubscriptionId()
        return if (sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) base.createForSubscriptionId(sub) else base
    }

    private fun v(x: Int) = x.takeIf { it != NONE && it != Int.MIN_VALUE }

    @SuppressLint("MissingPermission")
    private suspend fun cell(c: Context, identity: Boolean): CellDetails? {
        val tm = tm(c) ?: return null
        if (tm.simState != TelephonyManager.SIM_STATE_READY) return null
        val strengths: List<CellSignalStrength> = if (Build.VERSION.SDK_INT >= 29) tm.signalStrength?.cellSignalStrengths.orEmpty() else emptyList()
        val lteS = strengths.filterIsInstance<CellSignalStrengthLte>().firstOrNull()
        val nrS = if (Build.VERSION.SDK_INT >= 29) strengths.filterIsInstance<CellSignalStrengthNr>().firstOrNull() else null
        val infos = if (identity) cellInfos(tm) else emptyList()
        val lteInfo = infos.filterIsInstance<CellInfoLte>().filter { it.isRegistered }
        val nrInfo = if (Build.VERSION.SDK_INT >= 29) infos.filterIsInstance<CellInfoNr>().sortedByDescending { it.isRegistered } else emptyList()
        val nrReg = nrInfo.any { it.isRegistered } && lteInfo.isEmpty()
        val tech = when {
            nrReg || (nrS != null && lteS == null) -> "5G SA"
            nrS != null || nrInfo.isNotEmpty() -> "5G NSA"
            lteS != null || lteInfo.isNotEmpty() -> "4G"
            strengths.any { it is CellSignalStrengthWcdma } -> "3G"
            strengths.any { it is CellSignalStrengthGsm } -> "2G"
            else -> "Mobile"
        }
        val operator = tm.networkOperatorName?.takeIf { it.isNotBlank() }
        val bands = mutableListOf<CellBand>()
        lteInfo.forEach { i ->
            val id = i.cellIdentity
            val reported = if (Build.VERSION.SDK_INT >= 30) id.bands.firstOrNull() else null
            Bands.lte(v(id.earfcn), reported)?.let { if (bands.none { b -> b.name == it.name && b.channel == it.channel }) bands += it }
        }
        if (Build.VERSION.SDK_INT >= 29) nrInfo.firstOrNull()?.let { i ->
            val id = i.cellIdentity as CellIdentityNr
            val reported = if (Build.VERSION.SDK_INT >= 30) id.bands.firstOrNull() else null
            Bands.nr(v(id.nrarfcn), reported)?.let { bands += it }
        }
        // The tower: the 5G cell on standalone, otherwise the 4G anchor.
        val (cellId, tac, pci) = when {
            tech == "5G SA" && Build.VERSION.SDK_INT >= 29 -> (nrInfo.firstOrNull()?.cellIdentity as? CellIdentityNr)?.let {
                Triple(it.nci.takeIf { n -> n != Long.MAX_VALUE }, v(it.tac), v(it.pci))
            }
            else -> lteInfo.firstOrNull()?.cellIdentity?.let { Triple(v(it.ci)?.toLong(), v(it.tac), v(it.pci)) }
        } ?: Triple(null, null, null)
        val nrSig = nrS ?: if (Build.VERSION.SDK_INT >= 29) nrInfo.firstOrNull()?.cellSignalStrength as? CellSignalStrengthNr else null
        val lteSig = lteS ?: lteInfo.firstOrNull()?.cellSignalStrength
        // Signal of the leg carrying data: 5G when there is one, else 4G.
        val (rsrp, rsrq, sinr) = when {
            nrSig != null && v(nrSig.ssRsrp) != null -> Triple(v(nrSig.ssRsrp), v(nrSig.ssRsrq), v(nrSig.ssSinr))
            lteSig != null -> Triple(v(lteSig.rsrp), v(lteSig.rsrq), v(lteSig.rssnr)?.let { if (it > 100) it / 10 else it })
            else -> Triple(null, null, null)
        }
        val dbm = if (rsrp == null) strengths.firstOrNull()?.dbm?.let(::v) else null
        return CellDetails(tech, operator, bands, cellId, tac, pci, rsrp, rsrq, sinr, dbm)
    }

    @SuppressLint("MissingPermission")
    private suspend fun cellInfos(tm: TelephonyManager): List<CellInfo> {
        val fresh = if (Build.VERSION.SDK_INT >= 29) withTimeoutOrNull(2_000) {
            suspendCancellableCoroutine<List<CellInfo>?> { cont ->
                runCatching {
                    tm.requestCellInfoUpdate(Runnable::run, object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(info: MutableList<CellInfo>) { if (cont.isActive) cont.resume(info) }
                        override fun onError(errorCode: Int, detail: Throwable?) { if (cont.isActive) cont.resume(null) }
                    })
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        } else null
        return fresh ?: runCatching { tm.allCellInfo }.getOrNull().orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun wifi(c: Context): WifiDetails? {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val fromCaps = if (Build.VERSION.SDK_INT >= 31) cm?.getNetworkCapabilities(cm.activeNetwork)?.transportInfo as? WifiInfo else null
        val info = fromCaps ?: c.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo ?: return null
        val ssid = info.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != WifiManager.UNKNOWN_SSID.trim('<', '>') && !it.startsWith("<") }
        val rx = if (Build.VERSION.SDK_INT >= 29) info.rxLinkSpeedMbps.takeIf { it > 0 } else null
        val tx = if (Build.VERSION.SDK_INT >= 29) info.txLinkSpeedMbps.takeIf { it > 0 } else info.linkSpeed.takeIf { it > 0 }
        val std = if (Build.VERSION.SDK_INT >= 30) Bands.wifiStandard(info.wifiStandard) else null
        return WifiDetails(ssid, info.frequency, std, info.rssi.takeIf { it > -127 && it < 0 }, rx, tx)
    }
}
