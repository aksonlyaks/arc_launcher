package com.arc.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.PaymentApps

/** A permission edge lighting or the notch still needs, and how to ask for it. */
internal data class Need(val name: String, val ask: LauncherEvent)

/**
 * What's missing for an overlay feature. Both need notification access (it keeps them running) and "display
 * over other apps"; knowing which app opened needs usage access, unless the gestures service is on anyway.
 */
@Composable
internal fun overlayNeeds(state: LauncherState, notificationAccess: Boolean, accessibilityEnabled: Boolean, frontApp: Boolean): List<Need> {
    val overlay = android.provider.Settings.canDrawOverlays(LocalContext.current)
    return listOfNotNull(
        if (!notificationAccess) Need("notification access", LauncherEvent.EnableNotificationAccess) else null,
        if (!overlay) Need("display over other apps", LauncherEvent.RequestOverlayPermission) else null,
        if (frontApp && !state.usageAccess) Need("usage access", LauncherEvent.RequestUsageAccess) else null,
    )
}

/** "Still needs …" with a button for the next permission; nothing once all are given. */
@Composable
internal fun NeedsRow(needs: List<Need>, tag: String, onEvent: (LauncherEvent) -> Unit) {
    if (needs.isEmpty()) return
    SettingRow(
        title = "Permission needed",
        subtitle = "Still needs " + needs.joinToString(" and ") { it.name },
        action = "Allow" to { onEvent(needs.first().ask) },
        modifier = Modifier.testTag(tag),
        icon = Icons.Outlined.Security,
    )
}

internal fun Appearance.hidesOver(pkg: String) = PaymentApps.hidden(pkg, hideAdded, hideRemoved)

/** Turns hiding over [pkg] on or off, keeping the saved lists as small as possible. */
internal fun Appearance.withHidden(pkg: String, hide: Boolean): Appearance {
    val likely = PaymentApps.likely(pkg)
    return copy(
        hideAdded = if (hide && !likely) hideAdded + pkg else hideAdded - pkg,
        hideRemoved = if (!hide && likely) hideRemoved + pkg else hideRemoved - pkg,
    )
}

/** Payment and bank apps: edge lighting and the notch stay away while one is open. */
@Composable
internal fun PaymentAppsRow(state: LauncherState, onEvent: (LauncherEvent) -> Unit) {
    val look = state.appearance
    if (!look.edge.enabled && !look.notch.enabled) return
    var open by remember { mutableStateOf(false) }
    val count = state.apps.map { it.packageName }.distinct().count { look.hidesOver(it) }
    Row(
        Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 20.dp, vertical = 10.dp).testTag("payment_apps"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(Icons.Outlined.Payments)
        Column(Modifier.weight(1f)) {
            Text("Hide in payment apps", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            Text(
                "Glow and notch stay away in $count payment and bank ${if (count == 1) "app" else "apps"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Hide in payment apps") },
        text = {
            Column {
                Text(
                    "Payment and bank apps are found automatically. Turn on any others that complain about the glow or notch.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val apps = state.apps.distinctBy { it.packageName }.sortedWith(compareBy({ !look.hidesOver(it.packageName) }, { it.label.lowercase() }))
                LazyColumn(Modifier.heightIn(max = 420.dp).testTag("payment_app_list")) {
                    items(apps, key = { it.packageName }) { app ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(app.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Switch(
                                checked = look.hidesOver(app.packageName),
                                onCheckedChange = { onEvent(LauncherEvent.SetAppearance(look.withHidden(app.packageName, it))) },
                                modifier = Modifier.testTag("payment_${app.label}"),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }, modifier = Modifier.testTag("payment_done")) { Text("Done") } },
    )
}
