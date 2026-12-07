package com.olibrauma.dipteracore.ui.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import com.olibrauma.dipteracore.ui.common.isFirstRead
import com.olibrauma.dipteracore.ui.common.valueOrEmpty
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel

/** SIM details. Read only. The IP address belongs to the connection screen, and the expiry to the termination screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onBack: () -> Unit) {
    val stored by viewModel.simInfo.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // The IMSI never changes for a vSIM, so the previous value is shown even if it cannot be read. The rest can change.
    val info = stored.ifConfirmed(loadState)
    val loading = loadState is EditState.Running
    val firstRead = loadState.isFirstRead(stored)


    SettingsPage(
        title = stringResource(R.string.term_details),
        onBack = onBack,
        onReachChange = { if (info == null) viewModel.loadSimInfo() },
        onRefresh = { viewModel.loadSimInfo() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState),
    ) {
        stage(0) {

            // Sections are split by address on the network, the SIM under contract, and the device it is in.
            section(stringResource(R.string.detail_section_network)) {
                value(stringResource(R.string.term_imsi), stored.valueOrEmpty { imsi }, firstRead)
                value(stringResource(R.string.term_msisdn), info.valueOrEmpty { msisdn }, firstRead)
                value(stringResource(R.string.term_apn), info.valueOrEmpty { apn }, firstRead)
            }
        }

        stage(1) {
            section(stringResource(R.string.term_sim)) {
                value(stringResource(R.string.term_status), info.valueOrEmpty { status }, firstRead)
                value(stringResource(R.string.term_plan), info.valueOrEmpty { subscription }, firstRead)
                value(stringResource(R.string.term_speed_class), info.valueOrEmpty { speedClass }, firstRead)
                value(stringResource(R.string.term_module_type), info.valueOrEmpty { moduleType }, firstRead)
                value(stringResource(R.string.term_serial_number), info.valueOrEmpty { serialNumber }, firstRead)
            }
        }

        // vSIMs return no IMEI, but this screen shows what can and cannot be obtained, so it is not hidden.
        stage(2) {
            section(stringResource(R.string.detail_section_device)) {
                value(stringResource(R.string.term_imei), info.valueOrEmpty { imei }, firstRead, monospace = true)
            }
        }
    }
}
