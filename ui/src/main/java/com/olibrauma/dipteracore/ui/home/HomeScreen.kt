package com.olibrauma.dipteracore.ui.home

import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.AnimatedVisibility
import com.olibrauma.dipteracore.ui.navigation.Route
import com.olibrauma.dipteracore.ui.common.CompactHeight
import com.olibrauma.dipteracore.ui.common.rememberPageStretch
import com.olibrauma.dipteracore.ui.common.stretchOnEdges
import androidx.compose.foundation.lazy.rememberLazyListState
import com.olibrauma.dipteracore.ui.common.ContinueGap
import com.olibrauma.dipteracore.ui.common.ScreenPadding
import com.olibrauma.dipteracore.ui.settings.AlertTone
import com.olibrauma.dipteracore.ui.settings.SettingsAlert
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.olibrauma.dipteracore.ui.theme.pageBackground
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.VsimProblem
import com.olibrauma.dipteracore.engine.decision.Reachability
import com.olibrauma.dipteracore.engine.tunnel.isFailure
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.BusyIndicator
import com.olibrauma.dipteracore.ui.common.EmptyState
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.recordsFailure
import com.olibrauma.dipteracore.ui.common.LocalMessages
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.status.hasGroupOrNull
import com.olibrauma.dipteracore.ui.status.settingsTroubleCount
import com.olibrauma.dipteracore.ui.theme.recordRed
import com.olibrauma.dipteracore.ui.viewmodel.HomeViewModel
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.getValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
    onScanQrRequested: () -> Unit,
    onSettingsRequested: () -> Unit,
    onVsimDrawerRequested: () -> Unit,
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val hasVsim by viewModel.hasVsim.collectAsStateWithLifecycle()
    val vsimsKnown by viewModel.vsimsKnown.collectAsStateWithLifecycle()
    val isReporting by viewModel.isReporting.collectAsStateWithLifecycle()
    val nextReportAt by viewModel.nextReportAtMillis.collectAsStateWithLifecycle()
    val reportInterval by viewModel.reportIntervalMillis.collectAsStateWithLifecycle()
    val vsimProblem by viewModel.vsimProblem.collectAsStateWithLifecycle()
    val connectionProblem by viewModel.connectionProblem.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
    val metadataAccess by viewModel.metadataAccess.collectAsStateWithLifecycle()
    val simInfo by viewModel.simInfo.collectAsStateWithLifecycle()
    val harvestEnabled by viewModel.harvestEnabled.collectAsStateWithLifecycle()
    val link by viewModel.link.collectAsStateWithLifecycle()
    // **A failure that is only a missing reply has no exception**, so it is decided by the connection status, not the reason.
    val connectionFailed = connectionState.isFailure || connectionProblem != null
    val troubleCount = settingsTroubleCount(
        link = link,
        hasGroup = hasGroupOrNull(simInfo, metadataAccess),
        metadata = metadataAccess,
        harvestEnabled = harvestEnabled,
        hasVsim = hasVsim,
        connectionFailed = connectionFailed,
    )

    val refresh = rememberHarvestRefresh(viewModel)

    // Location permission is asked when starting to send with location selected. **Precise and approximate location are
    // asked together** (on Android 12 and later, asking only for precise may be ignored). If either is granted, location
    // is sent. If denied, sending still starts, and it shows that it sends without location and where to fix it (app settings).
    //
    // Other permissions (the recording notification, exact alarms) are not asked when recording starts. Sending
    // continues without either, and the user chooses whether to use them (notifications in Android's App info, exact
    // alarms with "Exact send interval" in telemetry).
    val context = LocalContext.current
    val messages = LocalMessages.current
    val locationDenied = stringResource(R.string.message_location_denied)
    val nothingWithoutLocation = stringResource(R.string.message_nothing_without_location)
    val openSettings = stringResource(R.string.action_open_settings)
    val started = { viewModel.startReporting() }
    val startPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val askedLocation = LocationPermissions.any { it in results }
        when {
            !askedLocation -> started()
            LocationPermissions.any { results[it] == true } -> {
                viewModel.onLocationPermissionGranted()
                started()
            }
            // If there is nothing to send besides location, starting would deliver nothing. Do not start; tell the user.
            !viewModel.hasSomethingToSendWithoutLocation() ->
                messages.show(nothingWithoutLocation, actionLabel = openSettings) { openAppSettings() }
            else -> {
                messages.show(locationDenied, actionLabel = openSettings) { openAppSettings() }
                viewModel.startReporting()
            }
        }
    }
    val nothingToSend = stringResource(R.string.message_nothing_to_send)
    val payloadLabel = stringResource(R.string.payload_row)
    val startReporting = start@{
        // Starting with nothing to send would only count without delivering anything. Do not start; show where to fix it.
        if (!viewModel.hasSomethingToSend()) {
            messages.show(nothingToSend, actionLabel = payloadLabel) { open(Route.Payload) }
            return@start
        }
        val locationGranted = LocationPermissions.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (viewModel.sendsLocation() && !locationGranted) startPermissions.launch(LocationPermissions) else started()
    }

    // The list runs under the gesture bar, and only what must not be hidden (the last card and the record button)
    // is moved inward by that height.
    val bottomInset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // When height is small (landscape, for example), the record button goes to the bottom right. At the bottom
        // center, it would overlap the empty state or connection failure shown instead of the list. Material's FAB landscape placement.
        val compactHeight = maxHeight < CompactHeight
        // No gap between the app bar and the list (so date headings stick right under the app bar).
        Column(modifier = Modifier.fillMaxSize()) {
            // The row with the drawer icon, vSIM name and gear is fixed; only the list scrolls.
            val shownProfile = activeProfile
            TopAppBar(
                title = {
                    // With no vSIM there is no name to show. The app name is not shown either.
                    if (shownProfile != null) VsimTitle(profile = shownProfile)
                },
                navigationIcon = {
                    // Left of the name is the entry point for replacing it (the drawer). The drawer also opens with a
                    // right swipe, but without the icon nobody would know it is there.
                    if (shownProfile != null) {
                        IconButton(onClick = onVsimDrawerRequested) {
                            Icon(
                                painter = painterResource(R.drawable.ic_eject_fill),
                                contentDescription = stringResource(R.string.action_vsim_drawer),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onSettingsRequested) {
                        // If something is missing on the settings side, show how many. Every reason sending fails is
                        // over there, yet from here it is not known until opened.
                        BadgedBox(
                            badge = {
                                if (troubleCount > 0) {
                                    Badge { Text(troubleCount.toString()) }
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = if (troubleCount > 0) {
                                    stringResource(R.string.action_settings_attention, troubleCount)
                                } else {
                                    stringResource(R.string.title_settings)
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.pageBackground,
                    scrolledContainerColor = MaterialTheme.colorScheme.pageBackground,
                ),
            )

            // Everything below the title row is the pull-to-refresh area. Pulling is needed most when not connected,
            // so what is placed outside the list (waiting display, error text, empty state) also goes inside the
            // scrollable content, and its scroll flows here via nested scroll.
            // What is shown instead of the list is decided the same way as settings screens ([pageEmpty]).
            val harvestEntries by viewModel.harvestEntries.collectAsStateWithLifecycle()
            val read = harvestRead(viewModel, refresh)
            val overlay = pageEmpty(reach, R.drawable.ic_qr_code_scanner, read, keepsRecords = harvestEntries.isNotEmpty())
                .takeIf { hasVsim }
            val listFailure = recordsFailure(reach, read).takeIf { harvestEntries.isNotEmpty() }
            // Even if the list is short and does not move, scrolling at the edge stretches it. Attached outside pull-to-refresh.
            val stretch = rememberPageStretch()
            PullToRefreshBox(
                isRefreshing = refresh.isRefreshing,
                state = refresh.state,
                onRefresh = refresh.onRefresh,
                modifier = Modifier.weight(1f).stretchOnEdges(stretch),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(ContinueGap),
                ) {
                    // Home splits in two by whether there is a vSIM. Everything about the tunnel is confined to this
                    // side (so failure reasons do not remain after the vSIM is deleted).
                    if (hasVsim) {
                        // Not placed when there is nothing to show. Even empty, it counts as one item in the column, and a
                        // gap (ContinueGap) opens above the list (widening the space above the date heading in landscape).
                        val waiting = reach == Reachability.CONNECTING
                        if (waiting || vsimProblem != null) {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(ContinueGap),
                            ) {
                                // Do not wait when connecting failed. The reason is overlaid below.
                                if (waiting) ConnectionWait()

                                // **Placed above the list.** Below, it would be hidden under the floating record button.
                                vsimProblem?.let { VsimProblemText(it) }
                            }
                        }

                        HarvestList(
                            viewModel = viewModel,
                            refresh = refresh,
                            hidden = overlay != null,
                            failure = listFailure,
                            stretch = stretch,
                            modifier = Modifier.weight(1f),
                            // Leave space so the last card is not hidden under the record button.
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = bottomInset + ControlsBottomPadding + RecordButtonSize + 16.dp,
                            ),
                        )
                    } else if (!vsimsKnown) {
                        // The vSIM list has not been read yet. It cannot be said there are none, so wait without an empty
                        // state (normally reading finishes on the splash screen; this shows only when the time limit passes).
                        ConnectionWait()
                    } else {
                        // So the empty state can be pulled too, place it full screen as one list item.
                        val noVsimList = rememberLazyListState()
                        stretch.follow(noVsimList)
                        LazyColumn(state = noVsimList, modifier = Modifier.weight(1f), overscrollEffect = stretch.effect) {
                            item {
                                NoVsimEmptyState(
                                    onScanQrRequested = onScanQrRequested,
                                    modifier = Modifier.fillParentMaxSize(),
                                )
                            }
                        }

                        // Below the scanning entry point (the empty state's button). Leave the gesture bar's height so it
                        // does not go under it.
                        vsimProblem?.let {
                            VsimProblemText(
                                it,
                                Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = bottomInset + ScreenPadding),
                            )
                        }
                    }
                }

                // What is shown instead of the list is overlaid outside the list's flow, centered between the heading and
                // the bottom of the screen (the same position as settings screens' empty states). It is not pushed by the
                // height of the waiting shape above the list. It has nothing to press, so a pulling finger reaches the list below.
                overlay?.invoke()
            }
        }

        if (hasVsim) {
            RecordButton(
                isRecording = isReporting,
                nextReportAtMillis = nextReportAt,
                intervalMillis = reportInterval,
                onClick = {
                    if (isReporting) viewModel.stopReporting() else startReporting()
                },
                modifier = if (compactHeight) {
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = ControlsBottomPadding, bottom = bottomInset + ControlsBottomPadding)
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomInset + ControlsBottomPadding)
                },
            )
        }
    }
}

/** Home when there is no vSIM at all. Puts the only thing to do on this screen in the middle. */
@Composable
private fun NoVsimEmptyState(onScanQrRequested: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        mark = R.drawable.ic_qr_code_scanner,
        title = stringResource(R.string.empty_home_title),
        actionLabel = stringResource(R.string.action_scan_qr),
        actionIcon = R.drawable.ic_qr_code_scanner,
        onAction = onScanQrRequested,
        modifier = modifier,
    )
}

/**
 * Uses the top of home only to show waiting, until the tunnel is up and until the vSIM list is read. Left blank, it
 * would be unclear whether it is broken or waiting. Once up (once read), the whole area goes away. If it does not come
 * up, this is not called and [ConnectionFailedState] is overlaid.
 */
@Composable
private fun ConnectionWait() {
    val description = stringResource(R.string.home_connecting)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(WaitAreaHeight)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        // The default size is too small for the space left.
        BusyIndicator(size = WaitIconSize)
    }
}

/** The height kept free while waiting. About twice the waiting display. */
private val WaitAreaHeight = 148.dp

private val WaitIconSize = 72.dp

/**
 * The record start/stop button. Follows Pixel's Recorder.
 *
 * When not recording, a circle with a circle in the middle. While recording, a rounded rectangle with a square and
 * "Stop", and below them, small, the time left until the next send ("Next send 00:09"). The shape change is what
 * Material's [ToggleButton] provides (recording is treated as selected). The content color is onError, matching the
 * filled red ([recordRed] = error).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordButton(
    isRecording: Boolean,
    nextReportAtMillis: Long?,
    intervalMillis: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(if (isRecording) R.string.action_stop else R.string.action_start)
    // What pressing does (contentDescription) and which state it is in (stateDescription) are announced separately.
    val state = stringResource(
        if (isRecording) R.string.record_state_running else R.string.record_state_idle,
    )
    val red = MaterialTheme.colorScheme.recordRed
    val onRed = MaterialTheme.colorScheme.onError
    ToggleButton(
        checked = isRecording,
        onCheckedChange = { onClick() },
        modifier = modifier
            .height(RecordButtonSize)
            // When not recording, a circle as wide as it is tall. While recording, it widens to fit the content.
            .widthIn(min = RecordButtonSize)
            .semantics {
                contentDescription = description
                stateDescription = state
            },
        shapes = ToggleButtonDefaults.shapesFor(RecordButtonSize),
        colors = ToggleButtonDefaults.colors(
            containerColor = red,
            contentColor = onRed,
            checkedContainerColor = red,
            checkedContentColor = onRed,
        ),
        // It floats above the list, so it has a shadow. It does not sink when pressed.
        elevation = ToggleButtonDefaults.elevation(
            defaultElevation = RecordElevation,
            pressedElevation = RecordElevation,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        // The circle and square are one icon whose size and corner rounding animate (square to circle, circle to square).
        // "Stop" and the time left are shown to the right of the icon, expanding horizontally and shrinking away. The
        // button's width follows this content, so the icon moves to the center as it shrinks. All animations share one Transition.
        val transition = updateTransition(isRecording, label = "record")
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
        val iconSize by transition.animateDp({ spatial }, label = "iconSize") { if (it) StopSquareSize else RecordCircleSize }
        val corner by transition.animateDp({ spatial }, label = "corner") { if (it) 0.dp else RecordCircleSize / 2 }
        // The horizontal padding while recording is Material's padding for a button of this height with a leading icon.
        // The padding and gap ([StopLabelGap]) are all measured from the drawn icon's edge. Material's values are from the
        // edge of a 32dp icon area, but here the icon is drawn without that area, so padding and gap are the visible sizes.
        val direction = LocalLayoutDirection.current
        val recordingPadding = ToggleButtonDefaults.contentPaddingFor(RecordButtonSize, hasStartIcon = true)
        val start by transition.animateDp({ spatial }, label = "start") {
            if (it) recordingPadding.calculateStartPadding(direction) else 0.dp
        }
        val end by transition.animateDp({ spatial }, label = "end") {
            if (it) recordingPadding.calculateEndPadding(direction) else 0.dp
        }
        // Spatial motion uses a spring that overshoots slightly and comes back. Corner rounding and padding cannot be negative, so they stop at 0.
        Row(
            modifier = Modifier.padding(start = start.coerceAtLeast(0.dp), end = end.coerceAtLeast(0.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(iconSize).background(LocalContentColor.current, RoundedCornerShape(corner.coerceAtLeast(0.dp))))
            transition.AnimatedVisibility(
                visible = { it },
                enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), expandFrom = Alignment.Start) +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), shrinkTowards = Alignment.Start) +
                    fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                RecordingLabel(countdownToNextReport(nextReportAtMillis, intervalMillis))
            }
        }
    }
}

/**
 * The text placed to the right of the icon while recording. Laid out like a Material list item, in two lines ("Stop"
 * and, small below it, "Next send 00:09"). The two lines are left-aligned, and the icon is centered vertically on them.
 * The time left is always "minutes:seconds" with two digits each and tabular figures, so the button width does not
 * move as the numbers change.
 *
 * **The time-left line is kept even while the time left is unknown.** It is known only after recording starts, the
 * sensors are ready and the first send is done, and it disappears first when stopping. Adding the line when known and
 * removing it when gone would change the label's height between one and two lines mid-animation, moving the icon and
 * "Stop" up and down. While unknown, a value of the same width is placed transparently and faded in once known. When
 * disappearing, it fades out with the last known value (changing to 0 first would show "Next send 00:00" while fading).
 */
@Composable
private fun RecordingLabel(secondsLeft: Long?) {
    val known = secondsLeft != null
    val alpha by animateFloatAsState(
        targetValue = if (known) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "countdownAlpha",
    )
    // Remembered after drawing (do not write state during composition).
    var lastKnown by remember { mutableLongStateOf(0L) }
    SideEffect { if (secondsLeft != null) lastKnown = secondsLeft }
    val seconds = secondsLeft ?: lastKnown
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(StopLabelGap))
        Column {
            Text(stringResource(R.string.action_stop), style = ButtonDefaults.textStyleFor(RecordButtonSize))
            Text(
                text = stringResource(
                    R.string.record_time_left,
                    stringResource(
                        R.string.record_countdown_minutes,
                        seconds / SECONDS_PER_MINUTE,
                        seconds % SECONDS_PER_MINUTE,
                    ),
                ),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                // The placeholder value while unknown is not announced.
                modifier = Modifier
                    .graphicsLayer { this.alpha = alpha }
                    .then(if (known) Modifier else Modifier.clearAndSetSemantics {}),
            )
        }
    }
}

/**
 * The seconds left until the next send (rounded up). Null while stopped or when the interval is unknown. Re-read every
 * second.
 */
@Composable
private fun countdownToNextReport(nextReportAtMillis: Long?, intervalMillis: Long): Long? {
    if (nextReportAtMillis == null || intervalMillis <= 0L) return null
    val secondsLeft by produceState(secondsUntil(nextReportAtMillis), nextReportAtMillis) {
        while (true) {
            value = secondsUntil(nextReportAtMillis)
            // Wait until the next second ticks over.
            val untilNextSecond = (nextReportAtMillis - System.currentTimeMillis()).mod(MILLIS_PER_SECOND)
            delay(if (untilNextSecond == 0L) MILLIS_PER_SECOND else untilNextSecond)
        }
    }
    return secondsLeft
}

private fun secondsUntil(atMillis: Long): Long {
    val left = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
    return (left + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
}

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60L

/**
 * The icon size of Material's button at this height. The basis for the circle and square sizes. **Read with get.**
 * Reading [RecordButtonSize], defined later in the file, at initialization would still give 0.
 */
private val RecordIconSize: Dp get() = ButtonDefaults.iconSizeFor(RecordButtonSize)

/** The circle's diameter when not recording. The drawn circle (5/6) of Material Symbols' circle shown at [RecordIconSize]. */
private val RecordCircleSize: Dp get() = RecordIconSize * 5 / 6

/** The square's side while recording. The drawn square (1/2) of Material Symbols' stop shown at [RecordIconSize]. */
private val StopSquareSize: Dp get() = RecordIconSize / 2

/** The gap from the square's edge to "Stop". Material's gap between icon and label for a button of this height. */
private val StopLabelGap: Dp get() = ButtonDefaults.iconSpacingFor(RecordButtonSize)

/** The elevation above the surface. The same level as Material's FAB (level 3). */
private val RecordElevation = 6.dp

/** The padding from the bottom. Does not overlap the gesture bar. */
private val ControlsBottomPadding = 32.dp

/** The record button's outer size. Material's largest FAB size. */
private val RecordButtonSize = 96.dp

/** The height the record button occupies from the bottom (excluding the gesture bar). Snackbars are shown above this. */
internal val HomeControlsClearance = ControlsBottomPadding + RecordButtonSize

/**
 * What happened while registering and connecting a vSIM ([VsimProblem]). Rescanning a QR code can happen even with a
 * vSIM, so it is shown on both branches of home.
 *
 * It is not only scan failures (could not save, and so on), so there is no prefix. Every message is written to read on
 * its own.
 */
@Composable
private fun VsimProblemText(problem: VsimProblem, modifier: Modifier = Modifier) {
    // Notices are shown as warning callouts everywhere.
    Box(modifier.padding(horizontal = ScreenPadding)) {
        SettingsAlert(title = problem.text(), tone = AlertTone.Warning)
    }
}

/** Location permissions. **Asked together.** If either is granted, location is sent (the provider is chosen to match the permission). */
private val LocationPermissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
