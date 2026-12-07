package com.olibrauma.dipteracore.ui.edition

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.olibrauma.dipteracore.ui.common.ActionRisk

/**
 * What each edition adds to the screens. :ui only lays these out and makes no decisions about them. The counterpart of
 * :engine's [com.olibrauma.dipteracore.engine.edition.Edition]. An edition that adds nothing is [None].
 *
 * **Only content is passed (text, links, actions, extra screens).** Core owns the flow and drawing that show it (the
 * flow for trying to use something unavailable is `settings.UnlockGate`).
 */
interface EditionUi {

    /** Rows added to the "App" section of settings, and their destination screens. */
    val settingsEntries: List<SettingsEntry>

    /** Rows with destinations added to [Legal] in "Safety & regulatory", and their destination screens (privacy policy and so on). */
    val legalEntries: List<SettingsEntry> get() = emptyList()

    /** Value rows added to [Security] in "Safety & regulatory" (where encryption keys are stored and so on). */
    val securityRows: List<SecurityRow>

    /**
     * Overrides the subtitle of the "Safety & regulatory" row in settings. When [legalEntries] adds rows to the screen,
     * include them in the subtitle. Null means Core's default (permissions, licenses).
     */
    val securityLegalSummary: @Composable () -> String? get() = { null }

    /**
     * Overrides the drawer's "vSIMs are not saved on the device" callout ([NotKeptCallout]). **Core draws it.** Null
     * keeps Core's default.
     */
    val notKept: @Composable () -> NotKeptCallout? get() = { null }

    /**
     * The prompt when trying to use something not usable now that the edition can unlock
     * ([com.olibrauma.dipteracore.engine.decision.Availability.UNLOCKABLE]). **Core draws it** (`settings.UnlockSheet`).
     * Null means no prompt; it tells the user it is unavailable.
     */
    val unlockOffer: @Composable () -> UnlockOffer?

    /**
     * What to show when an unusable vSIM ([com.olibrauma.dipteracore.engine.vsim.VsimSource.locked]) is pressed.
     * **Core draws it** (a snackbar). It explains that something usable before is not usable now, so it is a snackbar
     * rather than a prompt sheet. Null shows nothing.
     */
    val lockedVsimNotice: @Composable () -> LockedNotice? get() = { null }

    /**
     * What to place at the app's root (a dialog shown once on open, for example). [open] opens an edition settings
     * destination ([SettingsEntry.route]).
     */
    val overlay: @Composable (open: (route: String) -> Unit) -> Unit

    /** An edition that adds nothing. */
    object None : EditionUi {
        override val settingsEntries: List<SettingsEntry> = emptyList()
        override val securityRows: List<SecurityRow> = emptyList()
        override val unlockOffer: @Composable () -> UnlockOffer? = { null }
        override val overlay: @Composable (open: (route: String) -> Unit) -> Unit = {}
    }
}

/**
 * The unlock prompt for something unavailable ([EditionUi.unlockOffer]). The sheet's title and body, an action to unlock
 * on the spot ([start]; not shown if absent), and a link to a detail screen ([link]). The main action is filled
 * ([start] if present, otherwise [link]).
 */
class UnlockOffer(
    /** A line added to locked options (the name of what unlocking makes available, for example). */
    val badge: String,
    val title: String,
    val body: String,
    val start: UnlockStart?,
    val link: EntryLink,
)

/**
 * An action to unlock on the spot. When [run] finishes, it waits for availability and continues the pressed action. If
 * [confirm] is present, it confirms with that severity and text before running (for actions that cannot be undone,
 * for example). The confirm button is [label].
 */
class UnlockStart(
    val label: String,
    val run: () -> Unit,
    val confirm: ActionRisk? = null,
)

/** One settings row and its destination. [route] is placed under `edition/`. */
class SettingsEntry(
    val route: String,
    @param:DrawableRes val icon: Int,
    val title: @Composable () -> String,
    val subtitle: @Composable () -> String,
    val content: @Composable (onBack: () -> Unit) -> Unit,
)

/** One sentence shown in a snackbar, and an action to go fix it ([EditionUi.lockedVsimNotice]). */
class LockedNotice(
    val text: String,
    val link: EntryLink,
)

/**
 * Overrides the callout about not being saved ([EditionUi.notKept]).
 *
 * @property title The title. Null means Core's default ("vSIMs are not saved on the device").
 * @property note One sentence added as a separate paragraph after how to keep a copy. Null adds nothing.
 */
class NotKeptCallout(
    val title: String? = null,
    val note: LinkedNote? = null,
)

/**
 * One sentence containing a link ([NotKeptCallout.note]). The part of [text] wrapped in `<annotation link="…">`
 * becomes a link; pressing it closes the drawer and opens [route] (an edition settings destination).
 */
class LinkedNote(
    val text: CharSequence,
    val route: String,
)

/** One value row in "Safety & regulatory" ([EditionUi.securityRows]): a heading and a value. */
class SecurityRow(
    val title: @Composable () -> String,
    val value: @Composable () -> String,
)

/**
 * One action that opens an edition settings destination ([SettingsEntry.route]). Core draws it as an action button,
 * and pressing it closes the drawer and opens it.
 */
class EntryLink(
    @param:DrawableRes val icon: Int,
    val label: String,
    val route: String,
)
