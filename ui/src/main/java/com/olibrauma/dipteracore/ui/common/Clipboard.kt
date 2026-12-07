package com.olibrauma.dipteracore.ui.common

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.olibrauma.dipteracore.ui.R

/**
 * Long-pressing a row of values copies the value to the clipboard. Tapping is the row's action (edit), so every row
 * follows "tap = action, long press = copy". Null for rows without a value (not accepted).
 * Pass it to the row ([SegmentedListItem]) itself. Adding it from outside shows a square pressed area.
 */
@Composable
internal fun rememberCopyOnLongClick(title: String, value: String?): (() -> Unit)? {
    val context = LocalContext.current
    val messages = LocalMessages.current
    val haptics = LocalHapticFeedback.current
    val copyable = value != null && value.isNotBlank() && value != emptyValue
    if (!copyable) return null
    return {
        // A long press takes effect before the finger lifts, so respond with haptics.
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        // Row values are SIM identifiers and connection settings (IMSI, SIM ID, addresses and so on).
        copyToClipboard(context, messages, title, value, sensitive = true)
    }
}

/**
 * Copies [value] to the clipboard.
 *
 * @param sensitive Whether the value can identify a person or a SIM (location, IMSI and so on). On Android 13 and later,
 *   the system's copy notice does not show the content. Not set for values anyone may see (public keys, times).
 */
internal fun copyToClipboard(
    context: Context,
    messages: Messages,
    label: String,
    value: String,
    sensitive: Boolean = false,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, value)
    if (sensitive) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
    // On Android 13 and later the system shows a copy notice, so do not show another.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        messages.show(context.getString(R.string.copied_format, label))
    }
}
