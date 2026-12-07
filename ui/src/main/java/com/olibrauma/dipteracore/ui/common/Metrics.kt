package com.olibrauma.dipteracore.ui.common

/*
 * The spec for screen components. **Things with the same role are drawn with the same component on every screen.**
 * Before making a new one, check whether something here fits. Components decide color and size; callers do not change them.
 *
 * | Role                                              | Component                                                       |
 * |---------------------------------------------------|-----------------------------------------------------------------|
 * | An action alone in the flow of a page or sheet    | Full width. The main action (the screen's or sheet's primary) is a filled Button; others are settings.ActionButton (outlined) |
 * | Actions inside a dialog                           | Text buttons at the bottom right (Material's dialog as is; SettingsDialog places them) |
 * | Empty state actions (scan, create)                | A text-width filled Button centered below the illustration and text (EmptyState places it) |
 * | Notices and warnings about ongoing states         | settings.SettingsAlert (color and icon by AlertTone)            |
 * | What is shown instead of the content              | Decided by pageEmpty (no vSIM, unreachable, blocked, could not read) |
 * | Empty, or cannot do                               | EmptyState                                                      |
 * | Lists of rows                                     | SegmentedListItem in the form of settings.SettingsGroup         |
 * | An empty list                                     | settings.EmptyRow                                               |
 * | A row's leading icon                              | IconAvatar (default / neutral: another component carries the color / selected: a selected row) |
 * | A value replaced by another                       | home.Reel and home.rememberReel (drops in from above to replace) |
 * | Deletion that takes effort to undo                | DeleteButton (red trash can; vSIMs)                             |
 * | Deletion easy to undo                             | RemoveButton (achromatic ✕; input rows, AllowedIPs, tags)       |
 * | Waiting                                           | BusyIndicator (M3 Expressive loading indicator)                 |
 * | Notes added to a row or field                     | Hint / settings.Note                                            |
 * | A frame showing text verbatim                     | CodeBlock (type MonoSmall; the only monospace styles are MonoSmall / MonoMedium) |
 * | Notes shown by (i)                                | Short text in InfoTooltip (a tooltip), longer in a sheet        |
 * | Headings                                          | settings.SectionLabel                                           |
 *
 * **Feedback after pressing is decided by meaning, not by where it was pressed.** The same inside dialogs and sheets
 * (snackbars appear above modals; ModalMessages).
 *
 * | Meaning                                                    | Feedback                                                  |
 * |------------------------------------------------------------|-----------------------------------------------------------|
 * | Input missing or wrong (fixable on the spot)               | Mark the field and move to it (FormCheck)                 |
 * | Not run because a precondition is missing (reason elsewhere) | Snackbar (rememberNotice), with an action to go fix it if there is a place |
 * | Ran but failed                                             | Snackbar (NoticeOnce), with "Retry" if it can be retried  |
 * | The result of running itself                               | A result frame where it was pressed (metadata responses, for example) |
 * | Done (copied)                                              | Snackbar (on Android 13 and later, the system's notice)   |
 * | Ongoing state                                              | Callout (SettingsAlert). Not used for the result of a press |
 *
 * Spacing and padding use only the values below.
 */

import androidx.compose.ui.unit.dp

// Pull-to-refresh dimensions. Shifted up by the indicator's diameter to hide behind the bar's background, and emerge from under the bar.
internal val RefreshThreshold = 80.dp
internal val ContentTopGap = 20.dp
internal val RowGap = 2.dp

/** The height of the collapsed top bar (the "←" row). M3's small top app bar default. */
internal val CollapsedBarHeight = 64.dp

internal val GroupCorner = 24.dp

/** The screen's horizontal padding. Used by settings screens ([com.olibrauma.dipteracore.ui.settings.SettingsPage]) and the drawer. */
internal val ScreenPadding = 16.dp

/** The gap when a block without a heading follows the block above. */
internal val ContinueGap = 12.dp

/** The gap above a block set apart from what is read (action buttons and so on). The same as the gap above a heading. */
internal val ApartGap = 24.dp

/** The size of small icons placed inside rows and frames, and of progress indicators placed there (delete ✕, callout icons and so on). */
internal val InlineIconSize = 20.dp

/** An even smaller icon placed beside text (value row icons, code block copy). The same size as M3 button icons. */
internal val SmallIconSize = 18.dp

/** The padding left of a heading. Distance from the row's edge. */
internal val SectionLabelInset = 20.dp
