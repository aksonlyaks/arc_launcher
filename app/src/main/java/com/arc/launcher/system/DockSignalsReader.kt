package com.arc.launcher.system

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import com.arc.launcher.data.DockSignals
import java.time.LocalDateTime

/**
 * Reads what the smart dock reacts to. Connected audio devices come from AudioManager, which gives their
 * names without the Nearby devices permission.
 */
object DockSignalsReader {
    private val headsetTypes = buildSet {
        add(AudioDeviceInfo.TYPE_WIRED_HEADSET); add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); add(AudioDeviceInfo.TYPE_USB_HEADSET)
        if (android.os.Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET); add(AudioDeviceInfo.TYPE_BLE_SPEAKER) }
    }
    private val btTypes = buildSet {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        if (android.os.Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET); add(AudioDeviceInfo.TYPE_BLE_SPEAKER) }
    }

    fun read(ctx: Context): DockSignals {
        val now = LocalDateTime.now()
        val am = ctx.getSystemService(AudioManager::class.java)
        val outs = runCatching { am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList() }.getOrNull().orEmpty()
        val names = outs.filter { it.type in btTypes || it.type in headsetTypes }
            .mapNotNull { it.productName?.toString()?.trim()?.takeIf { n -> n.isNotEmpty() && n != android.os.Build.MODEL } }.toSet()
        return DockSignals(
            minute = now.hour * 60 + now.minute,
            day = now.dayOfWeek.value,
            audio = names,
            headphones = outs.any { it.type in headsetTypes },
            charging = charging(ctx),
        )
    }

    fun charging(ctx: Context): Boolean {
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL ||
            b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }
}
