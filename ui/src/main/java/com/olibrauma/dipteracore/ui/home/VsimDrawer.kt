package com.olibrauma.dipteracore.ui.home

import com.olibrauma.dipteracore.ui.navigation.Route
import com.olibrauma.dipteracore.engine.decision.VsimInventory
import com.olibrauma.dipteracore.ui.common.LocalMessages
import com.olibrauma.dipteracore.ui.edition.LockedNotice
import com.olibrauma.dipteracore.ui.common.rememberPageStretch
import com.olibrauma.dipteracore.ui.common.stretchOnEdges
import androidx.compose.foundation.lazy.rememberLazyListState
import android.text.Annotation
import android.text.Spanned
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.linkedText
import com.olibrauma.dipteracore.ui.theme.contentSurface
import com.olibrauma.dipteracore.ui.settings.SimRisks
import com.olibrauma.dipteracore.ui.common.SectionLabelInset
import com.olibrauma.dipteracore.ui.common.ScreenPadding
import com.olibrauma.dipteracore.ui.common.ContinueGap
import com.olibrauma.dipteracore.ui.common.ApartGap
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.DeleteButton
import com.olibrauma.dipteracore.ui.common.IconAvatar
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.edition.NotKeptCallout
import com.olibrauma.dipteracore.ui.edition.EditionUi
import com.olibrauma.dipteracore.ui.settings.AlertTone
import com.olibrauma.dipteracore.ui.settings.EmptyRow
import com.olibrauma.dipteracore.ui.settings.rowColors
import com.olibrauma.dipteracore.ui.settings.RowValue
import com.olibrauma.dipteracore.ui.settings.SettingsAlert
import com.olibrauma.dipteracore.ui.common.SmallIconSize
import com.olibrauma.dipteracore.ui.common.MenuAction
import com.olibrauma.dipteracore.ui.common.SplitMenuButton
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.animation.core.animateFloatAsState

/**
 * The vSIM lying near the top of the drawer. As the main content sweeps away, it comes in from the side, passing the
 * main content. It moves with how far the drawer is pulled, not with time, so pulling back brings it back too. With no
 * registrations at all, a SIM with a slash lies there.
 */
@Composable
private fun SimTray(
    progress: () -> Float,
    empty: Boolean,
    active: ArcProfile?,
    /** The tray's height. The icon is centered vertically in it. If the ID does not fit, it grows by that much. */
    height: Dp,
    modifier: Modifier,
) {
    // Presence is shown by shape (the slash). The color does not change.
    val tint = MaterialTheme.colorScheme.primary
    // While closed, the drawer's content is frozen at the previous values and catches up as it starts opening
    // (DipteraActivity). **Catching up is not reselection**, so the reel replaces without advancing. The opening pass is
    // decided by the value from the pass before opening (closed). **When it opens, the current vSIM is already there.**
    //
    // Open/closed is read here and redrawn on every change. Without redrawing, the copy would stay "open" and a vSIM that
    // changed while closed (deleted and recreated from a key pair, for example) would advance the moment it opened.
    val open by remember { derivedStateOf { progress() > 0f } }
    val wasOpen = remember { booleanArrayOf(false) }
    val rolls = wasOpen[0]
    val openNow = open
    SideEffect { wasOpen[0] = openNow }
    BoxWithConstraints(modifier.heightIn(min = height)) {
        val hiddenPx = with(LocalDensity.current) { maxWidth.toPx() }

        // The icon is centered vertically in the tray, and the ID flows below it.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                // The edge padding is taken outside. On the row, everything would shift by the padding.
                .padding(horizontal = 24.dp)
                // When the tray is shorter than the icon (landscape, for example), pack to the top.
                .padding(top = ((height - TraySimSize) / 2).coerceAtLeast(0.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // When a vSIM is reselected, the SIM is replaced by the same reel as the ID. An effect where the same picture
            // replaces the same picture, showing on this device's screen that it changed.
            val simReel = rememberReel(key = active?.id, value = empty, animate = rolls)
            Reel(
                reel = simReel.reel,
                itemHeight = TraySimSize,
                contentAlignment = Alignment.Center,
                modifier = Modifier.graphicsLayer {
                    // The further it is pulled, the more it comes back from outside on the right.
                    translationX = hiddenPx * (1f - progress())
                },
            ) { index ->
                val shownEmpty = simReel.valueAt(index) ?: return@Reel
                Icon(
                    painter = painterResource(if (shownEmpty) R.drawable.ic_no_sim else R.drawable.ic_sim_card),
                    contentDescription = null,
                    tint = tint,
                    // It stays lying down. Only the picture rotates; the reel advances vertically.
                    modifier = Modifier.size(TraySimSize).graphicsLayer { rotationZ = RightAngle },
                )
            }

            // A copy of the two values fixed to the SIM. Names and values in two columns, with **the name column's right
            // edge fixed at the center**, so names do not move with value length. Values are replaced when a vSIM is
            // reselected. If there is no value to show, the field is not shown either.
            if (active == null) return@Column

            Spacer(Modifier.height(20.dp))
            val idsReel = rememberReel(key = active.id, value = active.simId to active.operatorId, animate = rolls)
            val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    TrayLabel(stringResource(R.string.drawer_sim_id))
                    TrayLabel(stringResource(R.string.term_operator_id))
                }
                Spacer(Modifier.width(12.dp))
                Reel(reel = idsReel.reel, itemHeight = lineHeight * 2, modifier = Modifier.weight(1f)) { index ->
                    val (simId, operatorId) = idsReel.valueAt(index) ?: return@Reel
                    Column {
                        TrayValue(simId)
                        TrayValue(operatorId)
                    }
                }
            }
        }
    }
}

/** The name side. The value is what is read, so the name is one step fainter. Same size as body text. */
@Composable
private fun TrayLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/** The value side. A bar is placed if it has not been read. */
@Composable
private fun TrayValue(value: String?) {
    Text(
        value ?: stringResource(R.string.drawer_id_unknown),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The drawer's content listing registered vSIMs. [VsimDrawerScaffold] lays it full screen under the main content. */
@Composable
fun VsimDrawerSheet(
    /** How far the drawer is pulled. 0 = closed, 1 = fully open. Read every frame. */
    progress: () -> Float,
    /**
     * The vSIMs on the device ([VsimInventory]). Unusable vSIMs are listed below usable ones with a lock icon. Pressing an
     * unusable one shows its state in a snackbar ([lockedNotice]), and it can also be deleted.
     */
    inventory: VsimInventory,
    /** What to show when an unusable vSIM is pressed ([com.olibrauma.dipteracore.ui.edition.EditionUi.lockedVsimNotice]). */
    lockedNotice: @Composable () -> LockedNotice?,
    /** Whether registered vSIMs stay on the device. If not, the list says so below it. */
    keepsVsims: Boolean,
    /** Overrides the callout that says vSIMs are not saved ([com.olibrauma.dipteracore.ui.edition.EditionUi.notKept]). */
    notKept: @Composable () -> NotKeptCallout?,
    /** Opens an edition settings destination from the callout's link. */
    onEditionEntryRequested: (route: String) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRemoveLocked: (String) -> Unit,
    /**
     * Adds by scanning a QR code. **The caller checks whether it can be added** (at capacity, a prompt or a notice;
     * `settings.UnlockGate`). Both ways of adding are handled the same.
     */
    onAddRequested: () -> Unit,
    /** Creates a vSIM from a key pair. After creating, the user fills in the connection config (the caller navigates). */
    onCreateRequested: () -> Unit,
    /** Opens the connection config screen from "Connection config" in the callout about not being saved. */
    onConfigRequested: () -> Unit,
    onClose: () -> Unit,
) {
    // The vSIM whose deletion is being confirmed. Its id is saved with rememberSaveable to keep the dialog across configuration changes.
    var pendingRemovalId by rememberSaveable { mutableStateOf<String?>(null) }
    // Whether the one being deleted is an unusable vSIM.
    var pendingLocked by rememberSaveable { mutableStateOf(false) }
    val pendingRemoval = pendingRemovalId?.let { id -> (if (pendingLocked) inventory.locked else inventory.usable).firstOrNull { it.id == id } }
    val notice = lockedNotice()
    val messages = LocalMessages.current

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        // Exclude the IME inset. The drawer has no input fields, and if another screen's IME shrinks the height while
        // drawing behind, the tray's height would change.
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))) {
            // The tray's height is decided from the screen height (height fractions do not work inside a list).
            val trayHeight = maxHeight * TrayHeightFraction
            // Laid out the same as settings screens: rows as a grouped list, actions as separate buttons, callouts following.
            // The tray and heading are in the list too, so the whole screen stretches as one. Even a list of a few vSIMs
            // that does not move stretches when scrolled at the edge (same as settings screens).
            val stretch = rememberPageStretch()
            val listState = rememberLazyListState()
            stretch.follow(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().stretchOnEdges(stretch),
                contentPadding = PaddingValues(bottom = ScreenPadding),
                overscrollEffect = stretch.effect,
            ) {
                item {
                    SimTray(
                        progress = progress,
                        empty = inventory.active == null,
                        active = inventory.active,
                        height = trayHeight,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                item {
                    // The heading uses the same type and position as settings screens' section headings ([SectionLabel]).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = ScreenPadding + SectionLabelInset, end = 8.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.drawer_vsim_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        // Fully open, the main content is off screen, so the back navigation is placed here.
                        IconButton(onClick = onClose) {
                            Icon(painter = painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_close))
                        }
                    }
                }

                // Before the list is read, it cannot be said there are none ([VsimInventory.known]).
                if (inventory.known && inventory.isEmpty) {
                    // Like settings screens' lists (AllowedIPs, tags), an empty row shows there are none. Not being saved
                    // is not shown yet: with nothing to keep a copy of, there is nothing to do about it. It is shown below
                    // the list once vSIMs are listed.
                    item {
                        Box(Modifier.padding(horizontal = ScreenPadding)) {
                            EmptyRow(ListItemDefaults.segmentedShapes(index = 0, count = 1), stringResource(R.string.drawer_vsim_empty))
                        }
                    }
                }

                // Usable and unusable ones are listed in one group (unusable ones last).
                val usable = inventory.usable
                val locked = inventory.locked
                val count = usable.size + locked.size
                itemsIndexed(usable, key = { _, it -> it.id }) { index, profile ->
                    Column(Modifier.padding(horizontal = ScreenPadding)) {
                        if (index > 0) Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                        VsimRow(
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
                            profile = profile,
                            selected = profile.id == inventory.activeId,
                            onClick = { onSelect(profile.id) },
                            onRemoveClick = { pendingRemovalId = profile.id; pendingLocked = false },
                        )
                    }
                }
                itemsIndexed(locked, key = { _, it -> "locked:" + it.id }) { index, profile ->
                    Column(Modifier.padding(horizontal = ScreenPadding)) {
                        if (usable.isNotEmpty() || index > 0) Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                        VsimRow(
                            shapes = ListItemDefaults.segmentedShapes(index = usable.size + index, count = count),
                            profile = profile,
                            selected = false,
                            locked = true,
                            // Pressing shows the reason it is unusable and where to unlock it, in a snackbar.
                            onClick = {
                                notice?.let { n ->
                                    messages.show(n.text, actionLabel = n.link.label) { open(Route.Edition(n.link.route)) }
                                }
                            },
                            onRemoveClick = { pendingRemovalId = profile.id; pendingLocked = true },
                        )
                    }
                }

                item {
                    Column(Modifier.padding(horizontal = ScreenPadding)) {
                        Spacer(Modifier.height(ApartGap))
                        // "Add" stays shown even at capacity, with no prompt text. Pressed at capacity, it does not go to
                        // scanning and only reports the capacity. Some storage would silently swap the current one on
                        // registering, and a vSIM not kept on the device would be gone for good. **Have the user free a slot first.**
                        // There are two ways to add, but they are not equal (most use QR). With Material's split button,
                        // the left is the main action (scan QR) and the right ▼ is a menu of alternatives (create from a key pair).
                        // Both add a vSIM, so capacity is handled the same.
                        AddVsimButton(onScan = onAddRequested, onCreate = onCreateRequested)
                    }
                }

                // Not being saved is shown only when vSIMs are listed. Closing without keeping a copy is irreversible, so it
                // is the same warning callout as the QR code screen.
                // The edition's sentence is added as a separate paragraph after how to keep a copy.
                if (!keepsVsims && inventory.usable.isNotEmpty()) {
                    item {
                        val callout = notKept()
                        val note = callout?.note
                        val body = linkedText(LocalResources.current.getText(R.string.drawer_vsim_not_kept_body)) { onConfigRequested() }
                        Column(Modifier.padding(horizontal = ScreenPadding)) {
                            Spacer(Modifier.height(ContinueGap))
                            SettingsAlert(
                                title = callout?.title ?: stringResource(R.string.drawer_vsim_not_kept_title),
                                tone = AlertTone.Warning,
                                paragraphs = listOfNotNull(
                                    body,
                                    note?.let { linkedText(it.text) { _ -> onEditionEntryRequested(it.route) } },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    pendingRemoval?.let { target ->
        // Shown as a destructive action. The saved vSIM disappears from the device, and getting it back needs the QR code.
        ConfirmDialog(
            risk = SimRisks.RemoveVsim,
            messageArgs = listOf(target.simName ?: target.id),
            confirmLabel = stringResource(R.string.drawer_vsim_remove_confirm),
            edit = null,
            onConfirm = {
                if (pendingLocked) onRemoveLocked(target.id) else onRemove(target.id)
                pendingRemovalId = null
            },
            onDismiss = { pendingRemovalId = null },
        )
    }
}

/** One registered vSIM. The same grouped list item as settings rows; only the current one changes color. */
@Composable
private fun VsimRow(
    shapes: ListItemShapes,
    profile: ArcProfile,
    selected: Boolean,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit,
    /**
     * Not usable now ([VsimInventory.locked]). The avatar becomes a lock and the text as faint as an untouchable row.
     * The row stays pressable (pressing shows the reason).
     */
    locked: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    // Laid out like settings rows: the title is the name, the second line the public key (monospace, for comparing).
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = when {
            locked -> rowColors(locked = true)
            else -> ListItemDefaults.segmentedColors(
                containerColor = if (selected) colors.secondaryContainer else colors.contentSurface,
                contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
            )
        },
        // The selected one gets a filled icon, others an outlined one. Row icons are circled ([IconAvatar]).
        leadingContent = {
            when {
                locked -> IconAvatar(R.drawable.ic_lock, contentDescription = stringResource(R.string.vsim_locked), neutral = true)
                else -> IconAvatar(if (selected) R.drawable.ic_sim_card_fill else R.drawable.ic_sim_card, selected = selected)
            }
        },
        supportingContent = { RowValue(profile.id, monospace = true, maxLines = 1) },
        trailingContent = {
            DeleteButton(
                onClick = onRemoveClick,
                contentDescription = stringResource(R.string.drawer_vsim_remove_action, profile.simName ?: profile.id),
            )
        },
    ) {
        // The name is known only via the metadata service. If not fetched, a faint "Name not fetched".
        val name = profile.simName
        Text(
            name ?: stringResource(R.string.vsim_name_unknown),
            style = MaterialTheme.typography.bodyLarge,
            color = if (name == null) colors.onSurfaceVariant.copy(alpha = 0.6f) else Color.Unspecified,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The button that adds a vSIM. The left is the main action, scanning a QR code; the right ▼ is a menu of other ways to
 * add (create from a key pair). Placed full width with the left part expanding (the rule for a main action alone on a page or sheet).
 */
@Composable
private fun AddVsimButton(onScan: () -> Unit, onCreate: () -> Unit) {
    SplitMenuButton(
        label = stringResource(R.string.drawer_vsim_add),
        onClick = onScan,
        moreLabel = stringResource(R.string.drawer_vsim_add_more),
        actions = listOf(MenuAction(stringResource(R.string.drawer_vsim_create), onCreate)),
        icon = R.drawable.ic_add,
    )
}

/** The height near the top of the drawer where the vSIM lies. */
private const val TrayHeightFraction = 1f / 3f

private const val RightAngle = 90f

private val TraySimSize = 96.dp
