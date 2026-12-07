package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.CodeBlock
import com.olibrauma.dipteracore.ui.common.rememberCodeCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.SettingsDialog
import com.olibrauma.dipteracore.ui.common.emptyValue
import com.olibrauma.dipteracore.ui.viewmodel.VsimViewModel

/** This device's keys. The parent shows only the values; regenerating (a destructive action) is placed beyond it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientKeyScreen(viewModel: VsimViewModel = viewModel(factory = VsimViewModel.Factory), onBack: () -> Unit) {
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()

    // Parsing happens outside composition.
    val stored by viewModel.storedPeer.collectAsStateWithLifecycle()

    var confirmingNewKeys by rememberSaveable { mutableStateOf(false) }
    var showingNewKey by rememberSaveable { mutableStateOf(false) }


    SettingsPage(
        title = stringResource(R.string.term_public_key),
        onBack = onBack,
    ) {
        stage(0) {
            section {
                // The public key is derived from the private key, so no pencil. A long press copies it.
                value(
                    stringResource(R.string.term_public_key),
                    stored?.interfacePublicKey ?: emptyValue,
                    monospace = true,
                )
            }
        }

        // Destructive actions are placed in a separate section.
        if (activeProfile != null) {
            stage(1) {
                button(
                    label = stringResource(R.string.client_key_regenerate_title),
                    onClick = { confirmingNewKeys = true },
                    destructive = SimRisks.RegenerateKey.destructive,
                )
            }
        }
    }

    if (confirmingNewKeys) {
        NewKeyPairDialog(
            viewModel = viewModel,
            onGenerated = { confirmingNewKeys = false; showingNewKey = true },
            onDismiss = { confirmingNewKeys = false },
        )
    }

    if (showingNewKey) {
        RegisterPublicKeyDialog(
            publicKey = activeProfile?.id,
            onDismiss = { showingNewKey = false },
        )
    }
}

/**
 * The confirmation before regenerating the key pair. The connection drops the moment it is pressed and does not come
 * back until the public key is registered in the console.
 */
@Composable
private fun NewKeyPairDialog(
    viewModel: VsimViewModel = viewModel(factory = VsimViewModel.Factory),
    onGenerated: () -> Unit,
    onDismiss: () -> Unit,
) = ConfirmDialog(
    risk = SimRisks.RegenerateKey,
    confirmLabel = stringResource(R.string.client_key_regenerate_confirm),
    edit = viewModel,
    onConfirm = { viewModel.regenerateKeyPair() },
    onDismiss = onDismiss,
    onSuccess = onGenerated,
)

/**
 * The public key created. It does not connect until registered, so this shows where to paste it, with the key in a
 * frame that copies when pressed (copying works like other frames; [rememberCodeCopy]).
 */
@Composable
private fun RegisterPublicKeyDialog(publicKey: String?, onDismiss: () -> Unit) {
    SettingsDialog(
        title = stringResource(R.string.client_key_register_title),
        confirmLabel = stringResource(R.string.action_close),
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        // A dialog that only informs. Nothing to cancel, so it only closes.
        cancelable = false,
    ) {
        Text(stringResource(R.string.client_key_register_message), style = MaterialTheme.typography.bodyMedium)
        if (publicKey != null) {
            // Anyone may see the public key.
            CodeBlock(
                publicKey,
                copy = rememberCodeCopy(stringResource(R.string.term_public_key), publicKey, sensitive = false),
            )
        } else {
            CodeBlock(emptyValue)
        }
    }
}
