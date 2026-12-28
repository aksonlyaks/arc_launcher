package com.arc.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.AppShortcut
import com.arc.launcher.data.DockContext
import com.arc.launcher.data.Shortcuts
import com.arc.launcher.data.SmartDockConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun rememberShortcutIcon(s: AppShortcut): ImageBitmap? {
    val icon by produceState<ImageBitmap?>(null, s.key) {
        value = withContext(Dispatchers.IO) { runCatching { Shortcuts.source?.icon(s)?.asImageBitmap() }.getOrNull() }
    }
    return icon
}

@Composable
private fun ShortcutIcon(s: AppShortcut, size: Int) {
    val icon = rememberShortcutIcon(s)
    if (icon != null) Image(icon, null, Modifier.size(size.dp))
    else Icon(Icons.Outlined.Bolt, null, Modifier.size(size.dp))
}

/** An app's own shortcut at the top of its long-press menu. */
@Composable
internal fun ShortcutMenuItem(s: AppShortcut, index: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { ShortcutIcon(s, 22) },
        onClick = onClick,
        modifier = Modifier.testTag("app_shortcut_$index"),
    )
}

/** Picks which Smart docks [app] appears in. */
@Composable
internal fun SmartDockPicker(app: AppInfo, start: SmartDockConfig, onSave: (SmartDockConfig) -> Unit, onDismiss: () -> Unit) {
    var config by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${app.label} to Smart dock") },
        text = {
            Column {
                DockContext.entries.forEach { c ->
                    val rule = config.rule(c)
                    val inIt = app.key in rule.apps
                    val full = !inIt && rule.apps.size >= SmartDockConfig.MAX
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !full) { config = config.toggleApp(c, app.key) }
                            .padding(vertical = 4.dp).testTag("smart_pick_${c.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = inIt, onCheckedChange = null, enabled = !full)
                        Text(c.emoji, Modifier.padding(start = 8.dp, end = 8.dp), fontSize = 20.sp)
                        Column(Modifier.weight(1f)) {
                            Text(c.title)
                            Text(if (full) "Full (${SmartDockConfig.MAX} apps)" else c.hint, fontSize = 12.sp, maxLines = 2)
                        }
                    }
                }
                Text("Change when each dock shows in Settings › Smart dock.", fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(config); onDismiss() }, Modifier.testTag("smart_pick_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Widget of one-tap app shortcuts the user picked. */
@Composable
internal fun AppShortcutsWidget(raw: String?, modifier: Modifier, onEdit: () -> Unit) {
    val picked = remember(raw) { Shortcuts.decode(raw) }
    WidgetCard(modifier, onClick = if (picked.isEmpty()) onEdit else null) {
        if (picked.isEmpty()) Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
            Text("Tap to choose app shortcuts", color = Soft, textAlign = TextAlign.Center)
        } else Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Adaptive(76.dp), Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.Center) {
                items(picked, key = { it.key }) { s ->
                    Column(
                        Modifier.clickable { Shortcuts.source?.launch(s) }.padding(6.dp).testTag("shortcut_chip_${s.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ShortcutIcon(s, 32)
                        Text(s.label, color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
            IconButton(onClick = onEdit, Modifier.align(Alignment.TopEnd).size(28.dp).testTag("shortcuts_edit")) {
                Icon(Icons.Outlined.Edit, "Choose shortcuts", tint = Soft, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Lists every app's shortcuts to pick from. */
@Composable
internal fun AppShortcutsDialog(raw: String?, apps: List<AppInfo>, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf(Shortcuts.decode(raw)) }
    var query by remember { mutableStateOf("") }
    val all by produceState<List<AppShortcut>?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { Shortcuts.source?.all() }.getOrNull().orEmpty() }
    }
    val names = remember(apps) { apps.associate { it.packageName to it.label } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App shortcuts (${picked.size}/${Shortcuts.WIDGET})") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search") })
                val list = all
                when {
                    list == null -> Text("Loading…", Modifier.padding(top = 12.dp))
                    list.isEmpty() -> Text("No shortcuts found. Arc must be your default Home app to read them.", Modifier.padding(top = 12.dp))
                    else -> {
                        val shown = list.filter { s ->
                            val app = names[s.pkg] ?: s.pkg
                            query.isBlank() || s.label.contains(query, true) || app.contains(query, true)
                        }.sortedBy { (names[it.pkg] ?: it.pkg).lowercase() }
                        LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                            items(shown, key = { it.key }) { s ->
                                val on = picked.any { it.key == s.key }
                                Row(
                                    Modifier.fillMaxWidth().clickable { picked = Shortcuts.toggle(picked, s) }.padding(vertical = 4.dp).testTag("shortcut_pick_${s.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = on, onCheckedChange = null)
                                    Box(Modifier.padding(horizontal = 8.dp)) { ShortcutIcon(s, 24) }
                                    Column(Modifier.weight(1f)) {
                                        Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(names[s.pkg] ?: s.pkg, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(Shortcuts.encode(picked)) }, Modifier.testTag("shortcuts_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One-tap button that opens StandBy, charging or not. */
@Composable
internal fun StandbyButtonWidget(modifier: Modifier, onOpen: () -> Unit) {
    WidgetCard(modifier, onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val icon = (minOf(maxWidth, maxHeight) * 0.38f).coerceIn(18.dp, 52.dp)
            val tall = maxHeight >= 72.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(icon + 16.dp).clip(CircleShape).background(Color(0xFF5E5CE6)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Bedtime, "Open StandBy", tint = Color.White, modifier = Modifier.size(icon))
                }
                if (tall) Text("StandBy", color = Color.White, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp).testTag("standby_button_label"))
            }
        }
    }
}
