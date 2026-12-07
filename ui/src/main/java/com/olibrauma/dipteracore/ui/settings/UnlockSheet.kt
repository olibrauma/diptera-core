package com.olibrauma.dipteracore.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.common.ConfirmActionDialog
import com.olibrauma.dipteracore.ui.common.ContinueGap
import com.olibrauma.dipteracore.ui.common.SettingsSheet
import com.olibrauma.dipteracore.ui.edition.UnlockOffer

/**
 * The prompt when trying to use something unavailable ([com.olibrauma.dipteracore.ui.edition.EditionUi.unlockOffer]).
 * **The same shape wherever it is shown.**
 *
 * Below the title and body, the main action as a filled button and the other as an outlined button, stacked vertically
 * (sheet actions are full width; the button rule in `Metrics.kt`). If unlocked on the spot
 * ([com.olibrauma.dipteracore.ui.edition.UnlockStart]), it closes and then [onUnlocked] continues the pressed action. If
 * the unlock action has a confirmation ([com.olibrauma.dipteracore.ui.edition.UnlockStart.confirm]), a confirmation
 * dialog is shown over the sheet before unlocking. The link closes the sheet and then [onLink] opens its destination.
 */
@Composable
internal fun UnlockSheet(
    offer: UnlockOffer,
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit,
    onLink: (route: String) -> Unit,
) {
    SettingsSheet(title = offer.title, onDismiss = onDismiss) { close ->
        Text(
            offer.body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(ContinueGap))
        val start = offer.start
        val openLink = { close { onDismiss(); onLink(offer.link.route) } }
        if (start != null) {
            var confirming by remember { mutableStateOf(false) }
            val begin = {
                start.run()
                close { onDismiss(); onUnlocked() }
            }
            Button(
                onClick = { if (start.confirm != null) confirming = true else begin() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(start.label) }
            start.confirm?.takeIf { confirming }?.let { risk ->
                ConfirmActionDialog(
                    risk = risk,
                    confirmLabel = start.label,
                    onConfirm = {
                        confirming = false
                        begin()
                    },
                    onDismiss = { confirming = false },
                )
            }
            Spacer(Modifier.height(8.dp))
            ActionButton(offer.link.label, openLink, destructive = false, icon = offer.link.icon)
        } else {
            Button(onClick = openLink, modifier = Modifier.fillMaxWidth()) { Text(offer.link.label) }
        }
    }
}
