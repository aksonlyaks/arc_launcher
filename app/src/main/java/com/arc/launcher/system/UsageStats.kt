package com.arc.launcher.system

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageSource
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Install time for every app; last used, screen time and storage size once Usage access is granted. */
class AndroidUsageSource(private val context: Context) : UsageSource {
    override fun hasAccess(): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    override fun load(packages: Collection<String>): Map<String, SystemUsage> {
        val pm = context.packageManager
        val access = hasAccess()
        val now = System.currentTimeMillis()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = if (access) runCatching { usm.queryAndAggregateUsageStats(midnight, now) }.getOrNull().orEmpty() else emptyMap()
        val week = if (access) runCatching { usm.queryAndAggregateUsageStats(now - TimeUnit.DAYS.toMillis(7), now) }.getOrNull().orEmpty() else emptyMap()
        val storage = if (access) context.getSystemService(StorageStatsManager::class.java) else null
        return packages.associateWith { pkg ->
            val installed = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            val size = storage?.let { s ->
                runCatching {
                    val st = s.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
                    st.appBytes + st.dataBytes + st.cacheBytes
                }.getOrNull()
            }
            SystemUsage(
                installed = installed,
                lastUsed = week[pkg]?.lastTimeUsed ?: 0L,
                todayMs = today[pkg]?.totalTimeInForeground ?: 0L,
                weekMs = week[pkg]?.totalTimeInForeground ?: 0L,
                sizeBytes = size,
            )
        }
    }
}
