package com.olibrauma.dipteracore.ui

import com.olibrauma.dipteracore.ui.navigation.Route
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.StrictMode
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.olibrauma.dipteracore.ui.common.rootShown
import com.olibrauma.dipteracore.ui.common.LocalMessages
import com.olibrauma.dipteracore.ui.common.LocalVpnConsentRequest
import com.olibrauma.dipteracore.ui.common.VpnConsentDialog
import com.olibrauma.dipteracore.ui.common.LocalPageAnimationScope
import com.olibrauma.dipteracore.ui.common.MessageSlot
import com.olibrauma.dipteracore.ui.common.MessageTarget
import com.olibrauma.dipteracore.ui.common.MessagesModel
import com.olibrauma.dipteracore.ui.common.textRes
import com.olibrauma.dipteracore.ui.edition.EditionUi
import com.olibrauma.dipteracore.ui.home.HomeControlsClearance
import com.olibrauma.dipteracore.ui.home.HomeScreen
import com.olibrauma.dipteracore.ui.home.VsimDrawerScaffold
import com.olibrauma.dipteracore.ui.home.VsimDrawerSheet
import com.olibrauma.dipteracore.ui.home.rememberVsimDrawerState
import com.olibrauma.dipteracore.ui.qr.QrScanner
import com.olibrauma.dipteracore.ui.settings.SecurityLegalScreen
import com.olibrauma.dipteracore.ui.settings.SubscriberScreen
import com.olibrauma.dipteracore.ui.settings.AllowedIpsScreen
import com.olibrauma.dipteracore.ui.settings.ClientKeyScreen
import com.olibrauma.dipteracore.ui.settings.ConfigQrScreen
import com.olibrauma.dipteracore.ui.settings.DetailScreen
import com.olibrauma.dipteracore.ui.settings.GroupScreen
import com.olibrauma.dipteracore.ui.settings.LicenseDetailScreen
import com.olibrauma.dipteracore.ui.settings.LicensesScreen
import com.olibrauma.dipteracore.ui.settings.MetadataServiceScreen
import com.olibrauma.dipteracore.ui.settings.PayloadScreen
import com.olibrauma.dipteracore.ui.settings.TelemetryScreen
import com.olibrauma.dipteracore.ui.settings.rememberUnlockGate
import com.olibrauma.dipteracore.ui.settings.SessionRunsScreen
import com.olibrauma.dipteracore.ui.settings.SessionScreen
import com.olibrauma.dipteracore.ui.settings.SettingsHomeScreen
import com.olibrauma.dipteracore.ui.settings.TagsScreen
import com.olibrauma.dipteracore.ui.settings.TerminateScreen
import com.olibrauma.dipteracore.ui.settings.UserDataScreen
import com.olibrauma.dipteracore.ui.settings.WireGuardScreen
import com.olibrauma.dipteracore.ui.theme.DipteraTheme
import com.olibrauma.dipteracore.ui.theme.pageBackground
import com.olibrauma.dipteracore.ui.viewmodel.VsimViewModel
import kotlinx.coroutines.launch

/**
 * The container for Diptera's screens. The app module extends it and passes what each edition adds (settings rows,
 * the "Safety & regulatory" row, the prompt at capacity, permissions) through [editionUi].
 */
open class DipteraActivity : ComponentActivity() {
    /** What this edition adds to the screens. */
    protected open val editionUi: EditionUi = EditionUi.None

    private val viewModel: VsimViewModel by viewModels { VsimViewModel.Factory }

    private val qrScanner by lazy { QrScanner(this) }

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // Reconnect once permission is granted; any connect started before permission has failed. Tell the user if declined.
        viewModel.onVpnConsentResult(result.resultCode == RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Log disk reads on the main thread to logcat. Debug builds only.
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
            )
        }
        // Switch from the launch window to the real one. Must be called before super.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // **Stay on the splash screen until the vSIM list is read.** Drawing before reading would briefly show the
        // no-vSIM screen even when there are vSIMs. If reading does not finish (Play does not answer about the plan,
        // for example), switch to the real screen at the time limit, and home waits with a loading display.
        val splashShownAt = SystemClock.uptimeMillis()
        splash.setKeepOnScreenCondition {
            !viewModel.vsimsKnown.value && SystemClock.uptimeMillis() - splashShownAt < SPLASH_WAIT_MILLIS
        }
        enableEdgeToEdge()
        setContent {
            DipteraTheme {
                // Ask for permissions when they are needed, not just on launch.
                // VPN permission is asked after there is an endpoint (vSIM) to connect to, with an explanation ([VpnConsentDialog]).
                // Location, and what background sending needs (notifications and so on), are asked when home's start button begins recording.
                val hasVsim by viewModel.hasVsim.collectAsStateWithLifecycle()
                LaunchedEffect(hasVsim) {
                    if (hasVsim) viewModel.onVsimAvailable()
                }

                val navController = rememberNavController()
                val back: () -> Unit = { navController.popBackStack() }
                fun go(route: Route): () -> Unit = { navController.navigate(route) }
                val drawerState = rememberVsimDrawerState()
                val scope = rememberCoroutineScope()
                // When navigating from the drawer, the main content is outside the drawer (off screen). Sliding there
                // would show it sliding in from home while the drawer closes. Switch straight to the destination and
                // restore the normal slide once the drawer has closed.
                var instantNav by remember { mutableStateOf(false) }
                fun goFromDrawer(route: Route) {
                    instantNav = true
                    navController.navigate(route)
                    scope.launch {
                        drawerState.close()
                        instantNav = false
                    }
                }
                val backStackEntry by navController.currentBackStackEntryAsState()
                val onHome = backStackEntry?.destination?.hasRoute<Route.Home>() == true

                val addAvailability by viewModel.addAvailability.collectAsStateWithLifecycle()
                val keepsVsims by viewModel.keepsVsims.collectAsStateWithLifecycle()

                // Opening ejects, closing inserts. Staying connected while open would extend the session of the vSIM
                // from before the switch. Right after reselecting it is already connected, so nothing happens.
                // **Only when open/closed changes.** Not on the initial value (drop(1)): when the Activity is recreated
                // by a rotation, collection restarts from the initial value and would reconnect even after an outside disconnect (REVOKED).
                LaunchedEffect(drawerState) {
                    snapshotFlow { drawerState.isOpen }.drop(1).collect { open ->
                        if (open) viewModel.disconnectTunnel() else viewModel.connectIfDown()
                    }
                }

                // Registering a QR code from the drawer connects to that vSIM, so the drawer closes.
                // **Collected only while STARTED.** If the screen rotates during scanning, the old Activity, already
                // stopped, would consume the event first, and the recreated Activity's drawer would stay open (the old
                // Activity's drawer state was saved at onStop).
                LaunchedEffect(drawerState) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        viewModel.drawerCloseRequests.collect { drawerState.close() }
                    }
                }

                // The snackbar host ([Messages]). Shown in the same place from any screen.
                // Held by the ViewModel, so a showing snackbar is not lost when the Activity is recreated by a configuration change.
                val messages = viewModel<MessagesModel>().messages
                // Navigates with the current NavController. If the drawer is open, it navigates while closing the drawer.
                fun open(route: Route) {
                    if (drawerState.isOpen) goFromDrawer(route) else navController.navigate(route)
                }
                // Snackbar actions run with the Activity and NavController current when pressed. References to destroyed Activities are dropped.
                DisposableEffect(messages, navController, drawerState) {
                    val target = MessageTarget(this@DipteraActivity, ::open)
                    messages.target = target
                    onDispose { if (messages.target === target) messages.target = null }
                }
                val resources = LocalResources.current
                LaunchedEffect(viewModel, resources) {
                    viewModel.notices.collect { messages.show(resources.getString(it.textRes())) }
                }
                // The background sending mechanism could not start. Attach where to fix it (app settings).
                LaunchedEffect(viewModel, resources) {
                    viewModel.backgroundUnavailable.collect {
                        messages.show(
                            resources.getString(R.string.message_background_unavailable),
                            actionLabel = resources.getString(R.string.action_open_settings),
                        ) { openAppSettings() }
                    }
                }

                // VPN permission was declined. Where to fix it ([Allow VPN]) is on the screen showing it cannot connect.
                LaunchedEffect(viewModel, resources) {
                    viewModel.vpnConsentDenied.collect { messages.show(resources.getString(R.string.message_vpn_denied)) }
                }

                CompositionLocalProvider(
                    LocalMessages provides messages,
                    LocalVpnConsentRequest provides viewModel::requestVpnConsent,
                ) {
                    // Every entry point for adding a vSIM (two in the drawer, home's [Scan]) handles capacity with the same flow.
                    val addGate = rememberUnlockGate(editionUi.unlockOffer(), stringResource(R.string.vsim_full))
                    val whenAddable: (() -> Unit) -> Unit = { action -> addGate.attempt({ addAvailability }, action) }
                    Box(Modifier.fillMaxSize()) {
                        VsimDrawerScaffold(
                            state = drawerState,
                            // Screens other than home have their own back navigation, so do not take the right swipe. It works while open.
                            gesturesEnabled = onHome || drawerState.progress > 0f,
                            drawerContent = {
                                val inventory by viewModel.inventory.collectAsStateWithLifecycle()
                                // Not recomposed while closed. Do not spend the open screen's frames on an invisible
                                // list. It catches up to the current value as it starts opening.
                                val visible by remember { derivedStateOf { drawerState.progress > 0f } }
                                val shownInventory = remember(visible, inventory.takeIf { visible }) { inventory }
                                VsimDrawerSheet(
                                    progress = { drawerState.progress },
                                    inventory = shownInventory,
                                    lockedNotice = editionUi.lockedVsimNotice,
                                    keepsVsims = keepsVsims,
                                    notKept = editionUi.notKept,
                                    onEditionEntryRequested = { route -> goFromDrawer(Route.Edition(route)) },
                                    onClose = { scope.launch { drawerState.close() } },
                                    // Selecting does not close the drawer. Only ✕ or a swipe closes it (closing connects).
                                    onSelect = viewModel::selectProfile,
                                    onRemove = viewModel::removeProfile,
                                    onRemoveLocked = viewModel::removeLockedProfile,
                                    // Open scanning straight from the drawer without going through home. If it registers,
                                    // it goes to connect, so close the drawer (the promise is offline while open). If it
                                    // was just closed or could not be read, return to the drawer.
                                    onAddRequested = {
                                        whenAddable { startQrScan(fromDrawer = true) }
                                    },
                                    // Right after creation the server values are empty, so let the user fill them in via the connection config.
                                    onCreateRequested = {
                                        whenAddable {
                                            viewModel.createBlankProfile()
                                            goFromDrawer(Route.WireGuard)
                                        }
                                    },
                                    onConfigRequested = { goFromDrawer(Route.WireGuard) },
                                )
                            },
                        ) {
                            // The drawer is under the main content, so keep the main content opaque.
                            Surface(color = MaterialTheme.colorScheme.pageBackground) {
                                NavHost(
                                    navController = navController,
                                    startDestination = Route.Home,
                                    // Sweep left when going deeper and right when going back. Both the default spring and
                                    // Material's motion spec spring (motionScheme) reach the end in one frame for this
                                    // transition (confirmed by recording, 2026-11-20). So pass a duration.
                                    enterTransition = {
                                        if (instantNav) {
                                            EnterTransition.None
                                        } else {
                                            slideIntoContainer(SlideDirection.Start, tween(NavMillis))
                                        }
                                    },
                                    exitTransition = {
                                        if (instantNav) {
                                            ExitTransition.None
                                        } else {
                                            slideOutOfContainer(SlideDirection.Start, tween(NavMillis))
                                        }
                                    },
                                    popEnterTransition = {
                                        slideIntoContainer(SlideDirection.End, tween(NavMillis))
                                    },
                                    popExitTransition = {
                                        slideOutOfContainer(SlideDirection.End, tween(NavMillis))
                                    },
                                    // Give the edge swipe the same slide. The default is a shrinking motion, which would
                                    // make the back button and the swipe look different.
                                    predictivePopEnterTransition = { _ ->
                                        slideIntoContainer(SlideDirection.End, tween(NavMillis))
                                    },
                                    predictivePopExitTransition = { _ ->
                                        slideOutOfContainer(SlideDirection.End, tween(NavMillis))
                                    },
                                    // Top and sides are avoided here. The bottom is left to each screen; lists run under
                                    // the gesture bar and clear it with inner padding.
                                    modifier = Modifier.windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
                                        ),
                                    ),
                                ) {
                                    page<Route.Home> {
                                        HomeScreen(
                                            onVsimDrawerRequested = {
                                                scope.launch { drawerState.open() }
                                            },
                                            onScanQrRequested = { whenAddable { startQrScan() } },
                                            onSettingsRequested = go(Route.Settings),
                                        )
                                    }
                                    page<Route.Subscriber> {
                                        SubscriberScreen(
                                            onGroupRequested = go(Route.Group),
                                            onTagsRequested = go(Route.Tags),
                                            onDetailRequested = go(Route.Detail),
                                            onTerminateRequested = go(Route.Terminate),
                                            onBack = back,
                                        )
                                    }
                                    page<Route.Group> {
                                        GroupScreen(
                                            onUserDataRequested = go(Route.UserData),
                                            onBack = back,
                                        )
                                    }
                                    page<Route.UserData> {
                                        UserDataScreen(onBack = back)
                                    }
                                    page<Route.Detail> {
                                        DetailScreen(onBack = back)
                                    }
                                    page<Route.Terminate> {
                                        TerminateScreen(onBack = back)
                                    }
                                    page<Route.Tags> {
                                        TagsScreen(onBack = back)
                                    }
                                    page<Route.Session> {
                                        SessionScreen(
                                            onPastSessionsRequested = go(Route.SessionHistory),
                                            onBack = back,
                                        )
                                    }
                                    page<Route.SessionHistory> {
                                        SessionRunsScreen(
                                            onBack = back,
                                            title = stringResource(R.string.session_recent),
                                        )
                                    }
                                    page<Route.WireGuard> {
                                        WireGuardScreen(
                                            onBack = back,
                                            onAllowedIpsRequested = go(Route.AllowedIps),
                                            onClientKeyRequested = go(Route.ClientKey),
                                            onQrRequested = go(Route.ConfigQr),
                                        )
                                    }
                                    page<Route.ConfigQr> {
                                        ConfigQrScreen(onBack = back)
                                    }
                                    page<Route.ClientKey> {
                                        ClientKeyScreen(onBack = back)
                                    }
                                    page<Route.AllowedIps> {
                                        AllowedIpsScreen(onBack = back)
                                    }
                                    page<Route.Settings> {
                                        SettingsHomeScreen(
                                            onNodeSelected = { navController.navigate(routeForNode(it)) },
                                            onBack = back,
                                            onTelemetryRequested = go(Route.Telemetry),
                                            onSecurityLegalRequested = go(Route.SecurityLegal),
                                            extraEntries = editionUi.settingsEntries,
                                            onExtraEntryRequested = { navController.navigate(Route.Edition(it)) },
                                            securityLegalSummary = editionUi.securityLegalSummary,
                                        )
                                    }
                                    page<Route.Telemetry> {
                                        TelemetryScreen(
                                            onPayloadRequested = go(Route.Payload),
                                            onBack = back,
                                            unlockOffer = editionUi.unlockOffer,
                                            onEditionEntryRequested = { navController.navigate(Route.Edition(it)) },
                                        )
                                    }
                                    page<Route.Payload> {
                                        PayloadScreen(onBack = back)
                                    }
                                    page<Route.SecurityLegal> {
                                        SecurityLegalScreen(
                                            securityRows = editionUi.securityRows,
                                            legalEntries = editionUi.legalEntries,
                                            onLegalEntryRequested = { navController.navigate(Route.Edition(it)) },
                                            onLicensesRequested = go(Route.Licenses),
                                            onBack = back,
                                        )
                                    }
                                    page<Route.Licenses> {
                                        LicensesScreen(
                                            onSelected = { navController.navigate(Route.LicenseDetail(it)) },
                                            onBack = back,
                                        )
                                    }
                                    page<Route.LicenseDetail> { entry ->
                                        LicenseDetailScreen(
                                            id = entry.toRoute<Route.LicenseDetail>().id,
                                            onMetadataRequested = go(Route.Metadata),
                                            onBack = back,
                                        )
                                    }
                                    page<Route.Metadata> {
                                        MetadataServiceScreen(onBack = back)
                                    }
                                    page<Route.Edition> { backStack ->
                                        val key = backStack.toRoute<Route.Edition>().key
                                        (editionUi.settingsEntries + editionUi.legalEntries).firstOrNull { it.route == key }
                                            ?.content?.invoke { navController.popBackStack() }
                                    }
                                }
                            }
                        }
                        // On home, shown above the record button (Material: place above floating actions). While the drawer
                        // is open the button is off screen, so it moves down.
                        // While a dialog or sheet is open, it is shown at the position above it ([ModalMessages]).
                        val bottomInset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
                        SideEffect { messages.bottomInset = bottomInset }
                        // What the edition places at the root (a notice shown once on open, for example).
                        editionUi.overlay { route -> navController.navigate(Route.Edition(route)) }
                        // The prompt when adding at capacity. The link goes to the edition's destination (from the drawer, it closes and moves).
                        addGate.Host { route ->
                            open(Route.Edition(route))
                        }
                        // The explanation before asking for VPN permission. Continuing goes to Android's permission screen.
                        val vpnConsentExplaining by viewModel.vpnConsentExplaining.collectAsStateWithLifecycle()
                        if (vpnConsentExplaining) {
                            VpnConsentDialog(
                                onContinue = { viewModel.continueVpnConsent()?.let(vpnConsentLauncher::launch) },
                                onDismiss = viewModel::dismissVpnConsent,
                            )
                        }
                        val accessibility = LocalAccessibilityManager.current
                        SideEffect { messages.accessibility = accessibility }
                        if (messages.rootShown) MessageSlot(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(bottom = if (onHome && hasVsim && !drawerState.isOpen) HomeControlsClearance else 0.dp),
                        )
                    }
                }
            }
        }
    }

    /**
     * The scanning UI is a full-screen Activity in Play services. The result goes directly to the ViewModel.
     *
     * The result callback reaches the Activity that started the scan. The Activity may be recreated during scanning,
     * so it does not refer to Composition state (drawer state and so on) and only passes it to the ViewModel.
     *
     * @param fromDrawer Started from the drawer. If it registers, the drawer closes.
     */
    private fun startQrScan(fromDrawer: Boolean = false) {
        qrScanner.start(
            onScanned = { if (fromDrawer) viewModel.onQrScannedFromDrawer(it) else viewModel.onQrScanned(it) },
            onCancelled = { /* The user just closed it, so show nothing */ },
            onFailed = viewModel::onScanFailed,
        )
    }

    /** Nodes with a dedicated screen go to their own route. */
    private fun routeForNode(nodeId: String): Route = when (nodeId) {
        "subscriber" -> Route.Subscriber
        "wireguard" -> Route.WireGuard
        "current_session" -> Route.Session
        else -> error("no screen for settings node $nodeId")
    }
}

/** How long to wait on the splash screen for the vSIM list to be read. */
private const val SPLASH_WAIT_MILLIS = 1_000L

/** How long screen transitions take. Material's screen transition duration. */
private const val NavMillis = 400

/** Adds one destination to the NavHost. The content gets the enter/exit progress ([LocalPageAnimationScope]). */
private inline fun <reified T : Route> NavGraphBuilder.page(
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) = composable<T> { entry ->
    CompositionLocalProvider(LocalPageAnimationScope provides this) { content(entry) }
}
