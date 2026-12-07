package com.olibrauma.dipteracore.ui.common

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.olibrauma.dipteracore.engine.decision.Reachability
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.ui.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The flow without VPN permission. Every screen shows [Allow VPN], and pressing it starts the root flow (explanation → permission). */
@RunWith(AndroidJUnit4::class)
class VpnConsentTest {

    @get:Rule
    val compose = createComposeRule()

    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test
    fun aPageWithoutVpnPermissionOffersToAllowIt() {
        var requested = 0
        compose.setContent {
            CompositionLocalProvider(LocalVpnConsentRequest provides { requested++ }) {
                pageEmpty(Reachability.NOT_PERMITTED, R.drawable.ic_error, EditState.Idle)?.invoke()
            }
        }
        compose.onNodeWithText(resources.getString(R.string.connection_allow_vpn_hint)).assertExists()
        compose.onNodeWithText(resources.getString(R.string.action_allow_vpn)).performClick()
        assertEquals(1, requested)
    }

    @Test
    fun theExplanationContinuesOrCancels() {
        var continued = 0
        var dismissed = 0
        compose.setContent {
            // The dialog's frame uses the message host (provided by the root).
            val messages = Messages(remember { SnackbarHostState() }, rememberCoroutineScope())
            CompositionLocalProvider(LocalMessages provides messages) {
                VpnConsentDialog(onContinue = { continued++ }, onDismiss = { dismissed++ })
            }
        }

        compose.onNodeWithText(resources.getString(R.string.vpn_consent_body)).assertExists()
        compose.onNodeWithText(resources.getString(R.string.action_continue)).performClick()
        compose.onNodeWithText(resources.getString(R.string.action_cancel)).performClick()
        assertEquals(1, continued)
        assertEquals(1, dismissed)
    }
}
