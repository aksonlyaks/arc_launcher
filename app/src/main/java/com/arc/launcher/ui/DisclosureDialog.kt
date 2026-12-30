package com.arc.launcher.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.arc.launcher.data.Disclosure

/** A pending disclosure: what to explain, and what to run if the user continues. */
internal class PendingDisclosure(val what: Disclosure, val go: () -> Unit)

/** Google Play "prominent disclosure" shown before a permission prompt, in Compose screens. */
@Composable
internal fun DisclosureDialog(pending: PendingDisclosure?, onDone: () -> Unit) {
    val p = pending ?: return
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(p.what.title) },
        text = { Text(p.what.body, modifier = Modifier.testTag("disclosure_body")) },
        confirmButton = {
            TextButton(onClick = { onDone(); p.go() }, modifier = Modifier.testTag("disclosure_continue")) { Text(Disclosure.CONTINUE) }
        },
        dismissButton = {
            TextButton(onClick = onDone, modifier = Modifier.testTag("disclosure_not_now")) { Text(Disclosure.NOT_NOW) }
        },
        modifier = Modifier.testTag("disclosure_${p.what.name}"),
    )
}
