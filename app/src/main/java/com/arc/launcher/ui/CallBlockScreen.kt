package com.arc.launcher.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhoneDisabled
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arc.launcher.data.Disclosure
import com.arc.launcher.data.BlockAction
import com.arc.launcher.data.BlockRule
import com.arc.launcher.data.CallBlock
import com.arc.launcher.data.CallRules
import com.arc.launcher.data.Countries
import com.arc.launcher.data.RecentCall
import com.arc.launcher.system.RecentCallLog
import com.arc.launcher.system.CallBlockStore
import com.arc.launcher.system.CallScreening
import java.text.DateFormat
import java.util.Date

/** The call blocker, first thing in settings as its own card, apart from the launcher options. */
@Composable
internal fun CallBlockCard() {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp)),
    ) { CallBlockRow() }
}

/** Settings row that opens the call blocker. */
@Composable
internal fun CallBlockRow() {
    val context = LocalContext.current
    val store = remember { CallBlockStore(context) }
    var open by remember { mutableStateOf(false) }
    var cfg by remember(open) { mutableStateOf(store.load()) }
    val sub = when {
        !CallScreening.supported -> "Needs Android 10 or newer"
        !cfg.enabled -> "Off · block numbers, series and countries"
        else -> "On · ${cfg.rules.size} ${if (cfg.rules.size == 1) "rule" else "rules"}, ${store.log().size} blocked"
    }
    Row(
        Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 20.dp, vertical = 12.dp).testTag("call_block_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(Icons.Outlined.PhoneDisabled)
        Column(Modifier.weight(1f)) {
            Text("Call blocker", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
    if (open) CallBlockScreen(store) { open = false; cfg = store.load() }
}

/** Full-screen call blocker: switches, rules, a number checker and the log of blocked calls. */
@Composable
internal fun CallBlockScreen(
    store: CallBlockStore,
    recentCalls: (android.content.Context) -> List<RecentCall>? = { RecentCallLog.load(it) },
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var recent by remember { mutableStateOf(recentCalls(context)) }
    var pasting by remember { mutableStateOf(false) }
    val logAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { recent = recentCalls(context) }
    val notifyAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var cfg by remember { mutableStateOf(store.load()) }
    var log by remember { mutableStateOf(store.log()) }
    var names by remember { mutableStateOf(store.names()) }
    var held by remember { mutableStateOf(CallScreening.held(context)) }
    var contactsOk by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    var adding by remember { mutableStateOf<AddKind?>(null) }
    fun update(c: CallBlock) { cfg = c; store.save(c) }

    val roleAsk = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { held = CallScreening.held(context) }
    val contactsAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contactsOk = it }
    var disclosure by remember { mutableStateOf<PendingDisclosure?>(null) }
    fun askContacts() { disclosure = PendingDisclosure(Disclosure.CONTACTS) { contactsAsk.launch(Manifest.permission.READ_CONTACTS) } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DisclosureDialog(disclosure) { disclosure = null }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).testTag("call_block_screen")) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("call_close")) { Icon(Icons.Filled.Close, "Close") }
                Text("Call blocker", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(
                    checked = cfg.enabled,
                    onCheckedChange = { update(cfg.copy(enabled = it)) },
                    modifier = Modifier.testTag("call_block_on"),
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                when {
                    !CallScreening.supported -> Notice("Call blocking needs Android 10 or newer.", null, "call_role")
                    !held -> Notice(
                        "Let Arc screen calls. Your phone app stays the same; Arc only gets a say on incoming calls.",
                        "Allow" to { disclosure = PendingDisclosure(Disclosure.CALL_SCREENING) { CallScreening.request(context)?.let { runCatching { roleAsk.launch(it) } } } },
                        "call_role",
                    )
                }
                Text(
                    "Everything stays on this phone. Numbers are checked against your rules and nothing is sent anywhere.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )

                Toggle("Tell me when a call is blocked", "A notification with Unblock and Call back, instead of silence", cfg.notify, "call_notify") {
                    update(cfg.copy(notify = it))
                    if (it && android.os.Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifyAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Title("From your recent calls")
                RecentSection(
                    recent, cfg,
                    onAsk = { disclosure = PendingDisclosure(Disclosure.CALL_LOG) { logAsk.launch(Manifest.permission.READ_CALL_LOG) } },
                    onBlock = { rule -> update(cfg.copy(rules = cfg.rules + rule)) },
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Title("Quick blocks")
                Toggle("Hidden and private numbers", "Calls that don't show a number", cfg.blockHidden, "call_hidden") {
                    update(cfg.copy(blockHidden = it))
                }
                Toggle(
                    "Network says spam",
                    "Calls your operator names Spam, Suspected Spam, Likely spam, Fraud or Scam",
                    cfg.labelBlock, "call_label",
                ) { update(cfg.copy(labelBlock = it)) }
                if (cfg.labelBlock) {
                    Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlockAction.entries.forEach { a ->
                            FilterChip(
                                selected = cfg.labelAction == a, onClick = { update(cfg.copy(labelAction = a)) },
                                label = { Text(a.title) }, modifier = Modifier.testTag("call_label_action_${a.name}"),
                            )
                        }
                    }
                    var words by remember { mutableStateOf(cfg.labelWords.joinToString(", ")) }
                    OutlinedTextField(
                        value = words,
                        onValueChange = { t ->
                            words = t
                            update(cfg.copy(labelWords = t.split(',').map { it.trim() }.filter { it.length >= 2 }))
                        },
                        label = { Text("Your own words, comma separated") },
                        placeholder = { Text("Loan, Insurance") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).testTag("call_label_words"),
                    )
                    Toggle("Remember labelled numbers", "Add each caught number to the block list, so it's stopped even without a label", cfg.labelLearn, "call_label_learn") {
                        update(cfg.copy(labelLearn = it))
                    }
                    Text(
                        "Backup: with Notification access, Arc also reads the label from the Phone app's incoming-call screen.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    )
                }
                Toggle(
                    "All international calls",
                    "Anything not starting +${cfg.home} (${Countries.name(cfg.home) ?: "home"})",
                    cfg.blockInternational, "call_intl",
                ) { update(cfg.copy(blockInternational = it)) }
                Toggle("Everyone not in contacts", "Only saved numbers ring", cfg.blockStrangers, "call_strangers") {
                    update(cfg.copy(blockStrangers = it))
                    if (it && !contactsOk) askContacts()
                }
                Toggle("Always let contacts through", "Saved numbers ring even if a rule matches", cfg.allowContacts, "call_contacts") {
                    update(cfg.copy(allowContacts = it))
                    if (it && !contactsOk) askContacts()
                }
                if ((cfg.allowContacts || cfg.blockStrangers) && !contactsOk) {
                    Notice("Arc needs contacts access to know who's saved.", "Allow" to { askContacts() }, "call_contacts_needed")
                }
                if (cfg.rules.none { it is BlockRule.Prefix && it.prefix == cfg.home + CallRules.TELEMARKETING_IN } && cfg.home == "91") {
                    Notice(
                        "Telemarketers in India must call from numbers starting 140.",
                        "Block 140" to { update(cfg.copy(rules = cfg.rules + BlockRule.Prefix(cfg.home + CallRules.TELEMARKETING_IN))) },
                        "call_preset_140",
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Title("Your rules")
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddKind.entries.forEach { k ->
                        TextButton(onClick = { adding = k }, modifier = Modifier.testTag("call_add_${k.name}")) { Text("+ ${k.title}") }
                    }
                }
                TextButton(onClick = { pasting = true }, modifier = Modifier.padding(horizontal = 16.dp).testTag("call_add_PASTE")) { Text("+ Paste a list") }
                if (cfg.home == "91") Text(
                    "Bank and service numbers starting 1600 or 1601 always ring, so payment alerts get through.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp).testTag("call_protected"),
                )
                if (cfg.rules.isEmpty()) {
                    Text(
                        "No rules yet. Add a number, a series like 140 or 98765 4XXXX, or a country.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                cfg.rules.forEachIndexed { i, rule ->
                    RuleRow(
                        rule, i,
                        onAction = { a -> update(cfg.copy(rules = cfg.rules.toMutableList().also { it[i] = rule.with(a) })) },
                        onDelete = { update(cfg.copy(rules = cfg.rules.filterIndexed { j, _ -> j != i })) },
                    )
                }

                if (cfg.allow.isNotEmpty()) {
                    Title("Always ring")
                    cfg.allow.sorted().forEachIndexed { i, n ->
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp).testTag("call_allow_$i"), verticalAlignment = Alignment.CenterVertically) {
                            Text("+$n", fontSize = 15.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { update(cfg.copy(allow = cfg.allow - n)) }, modifier = Modifier.testTag("call_allow_delete_$i")) {
                                Icon(Icons.Outlined.Delete, "Remove")
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Names the network sent", Modifier.weight(1f))
                    if (names.isNotEmpty()) TextButton(
                        onClick = { store.clearNames(); names = emptyList() },
                        modifier = Modifier.padding(end = 12.dp).testTag("call_names_clear"),
                    ) { Text("Clear") }
                }
                if (names.isEmpty()) Text(
                    "None yet. When a call comes with a caller name from your operator, it shows here, so you can see what labels it uses.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp).testTag("call_names_empty"),
                )
                val nameFmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                names.forEachIndexed { i, n ->
                    val label = CallRules.spamLabel(n.name, cfg.labelWords)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).testTag("call_name_$i")) {
                        Text(
                            n.name, fontSize = 15.sp,
                            color = if (label != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${n.number} · ${nameFmt.format(Date(n.at))}" + if (label != null) " · spam label" else "",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Title("Check a number")
                Checker(cfg)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Blocked calls (${log.size})", Modifier.weight(1f))
                    if (log.isNotEmpty()) TextButton(
                        onClick = { store.clearLog(); log = emptyList() },
                        modifier = Modifier.padding(end = 12.dp).testTag("call_log_clear"),
                    ) { Text("Clear") }
                }
                if (log.isEmpty()) Text(
                    "Nothing blocked yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                log.take(50).forEachIndexed { i, call ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("call_log_$i"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(call.number, fontSize = 15.sp)
                            Text("${fmt.format(Date(call.at))} · ${call.reason}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(call.action.title, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.heightIn(min = 32.dp))
            }
        }
    }

    if (pasting) PasteDialog(cfg.home, onDismiss = { pasting = false }) { rules ->
        val have = cfg.rules.map { it.encode() }.toSet()
        update(cfg.copy(rules = cfg.rules + rules.filter { it.encode() !in have }))
        pasting = false
    }
    adding?.let { kind ->
        AddRuleDialog(kind, cfg.home, onDismiss = { adding = null }) { rule ->
            if (cfg.rules.none { it.encode().substringBeforeLast('|') == rule.encode().substringBeforeLast('|') }) {
                update(cfg.copy(rules = cfg.rules + rule))
            }
            adding = null
        }
    }
}

internal enum class AddKind(val title: String) { NUMBER("Number"), SERIES("Series"), COUNTRY("Country") }

@Composable
private fun AddRuleDialog(kind: AddKind, home: String, onDismiss: () -> Unit, onAdd: (BlockRule) -> Unit) {
    var text by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(BlockAction.REJECT) }
    var query by remember { mutableStateOf("") }
    val parsed = if (kind == AddKind.COUNTRY) null else CallRules.parse(text, home, action)
    val fits = when (kind) {
        AddKind.NUMBER -> parsed is BlockRule.Single
        AddKind.SERIES -> parsed is BlockRule.Prefix || parsed is BlockRule.Pattern || parsed is BlockRule.Range
        AddKind.COUNTRY -> false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Block a ${kind.title.lowercase()}") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlockAction.entries.forEach { a ->
                        FilterChip(selected = action == a, onClick = { action = a }, label = { Text(a.title) }, modifier = Modifier.testTag("add_action_${a.name}"))
                    }
                }
                if (kind == AddKind.COUNTRY) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text("Search country or code") }, modifier = Modifier.fillMaxWidth().testTag("add_country_search"),
                    )
                    val q = query.trim().removePrefix("+").lowercase()
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Countries.all.filter { it.first != home && (q.isEmpty() || it.second.lowercase().contains(q) || it.first.startsWith(q)) }.forEach { (code, name) ->
                            Text(
                                "$name  +$code",
                                Modifier.fillMaxWidth().clickable { onAdd(BlockRule.Country(code, action)) }.padding(vertical = 10.dp).testTag("add_country_$code"),
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it }, singleLine = true,
                        label = { Text(if (kind == AddKind.NUMBER) "Phone number" else "Series") },
                        modifier = Modifier.fillMaxWidth().testTag("add_input"),
                    )
                    Text(
                        if (kind == AddKind.NUMBER) "e.g. 98765 43210 or +44 20 7946 0000"
                        else "Start: 140 or +91 22   ·   Pattern: 98765 4XXXX   ·   Range: 98765 40000 - 98765 49999",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                    if (text.isNotBlank()) Text(
                        if (fits) "Blocks ${parsed!!.title}" else "That doesn't look like a ${kind.title.lowercase()}",
                        fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp).testTag("add_preview"),
                        color = if (fits) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (kind != AddKind.COUNTRY) TextButton(onClick = { parsed?.let(onAdd) }, enabled = fits, modifier = Modifier.testTag("add_confirm")) { Text("Block") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RuleRow(rule: BlockRule, index: Int, onAction: (BlockAction) -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp).testTag("call_rule_$index"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rule.title, fontSize = 15.sp)
            Text(rule.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(
            onClick = { onAction(if (rule.action == BlockAction.REJECT) BlockAction.SILENCE else BlockAction.REJECT) },
            modifier = Modifier.testTag("call_rule_action_$index"),
        ) { Text(rule.action.title) }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("call_rule_delete_$index")) { Icon(Icons.Outlined.Delete, "Delete") }
    }
}

@Composable
private fun Checker(cfg: CallBlock) {
    var number by remember { mutableStateOf("") }
    OutlinedTextField(
        value = number, onValueChange = { number = it }, singleLine = true, label = { Text("Phone number") },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("call_check"),
    )
    if (number.isNotBlank()) {
        val v = CallRules.judge(cfg.copy(enabled = true), number, hidden = false, isContact = false)
        Text(
            when {
                v == null -> "Would ring"
                else -> "Would be ${if (v.action == BlockAction.REJECT) "rejected" else "silenced"} · ${v.reason}"
            } + if (!cfg.enabled) " (blocker is off)" else "",
            fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).testTag("call_check_result"),
            color = if (v == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) {
    Text(
        text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Toggle(title: String, sub: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Notice(text: String, action: Pair<String, () -> Unit>?, tag: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 13.sp, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer)
        action?.let { (label, go) -> TextButton(onClick = go, modifier = Modifier.testTag("${tag}_go")) { Text(label) } }
    }
}

/** Unsaved numbers that called lately, grouped into series where they share all but the last two digits. */
@Composable
private fun RecentSection(recent: List<RecentCall>?, cfg: CallBlock, onAsk: () -> Unit, onBlock: (BlockRule) -> Unit) {
    if (recent == null) {
        Notice(
            "See unknown numbers that called you in the last two weeks and block them, or their whole series, in one tap.",
            "Show" to onAsk, "call_recent_ask",
        )
        Text(
            "On Android 13 and newer, if the permission is greyed out: App info → ⋮ → Allow restricted settings.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
        )
        return
    }
    val tips = remember(recent, cfg) { CallRules.suggest(recent, cfg).take(15) }
    if (tips.isEmpty()) {
        Text(
            "No unknown callers to block in the last two weeks.", fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp).testTag("call_recent_empty"),
        )
        return
    }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    tips.forEachIndexed { i, tip ->
        val series = tip.rule is BlockRule.Pattern
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp).testTag("call_recent_$i"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (series) "Series ${tip.rule.title}" else tip.rule.title, fontSize = 15.sp, fontWeight = if (series) FontWeight.SemiBold else FontWeight.Normal)
                tip.label?.let {
                    Text("⚠ Spam label: ${CallRules.cleanName(it)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("call_recent_label_$i"))
                }
                Text(
                    buildString {
                        append("${tip.calls} ${if (tip.calls == 1) "call" else "calls"}")
                        if (series) append(" from ${tip.numbers.size} numbers")
                        append(" · last ${fmt.format(Date(tip.last))}")
                    },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { onBlock(tip.rule) }, modifier = Modifier.testTag("call_recent_block_$i")) {
                Text(if (series) "Block series" else "Block")
            }
            if (!series) {
                val n = (tip.rule as BlockRule.Single).number
                if (n.length > 4) TextButton(onClick = { onBlock(BlockRule.Pattern(n.dropLast(2) + "XX")) }, modifier = Modifier.testTag("call_recent_series_$i")) {
                    Text("Series")
                }
            }
        }
    }
}

/** Several numbers or series at once. */
@Composable
private fun PasteDialog(home: String, onDismiss: () -> Unit, onAdd: (List<BlockRule>) -> Unit) {
    var text by remember { mutableStateOf("") }
    val rules = remember(text) { CallRules.parseMany(text, home) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste numbers") },
        text = {
            Column {
                Text("One per line or separated by commas. Use X for any digit, e.g. 70759 171XX.", fontSize = 13.sp)
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, minLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("paste_input"),
                )
                Text(
                    if (rules.isEmpty()) "Nothing readable yet" else rules.joinToString(", ") { it.title },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp).testTag("paste_preview"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(rules) }, enabled = rules.isNotEmpty(), modifier = Modifier.testTag("paste_confirm")) {
                Text("Block ${rules.size}")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
