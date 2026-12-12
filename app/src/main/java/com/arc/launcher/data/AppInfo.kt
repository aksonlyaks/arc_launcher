package com.arc.launcher.data

/** A launchable activity on the device. [key] uniquely identifies it ("package/activity"). */
data class AppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
) {
    val key: String get() = "$packageName/$activityName"
}
