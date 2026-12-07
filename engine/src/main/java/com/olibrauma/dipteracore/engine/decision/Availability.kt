package com.olibrauma.dipteracore.engine.decision

/**
 * Whether something (adding a vSIM, a device model) can be used now. **If not, also whether the edition can unlock it.**
 * Screens use this to run it, show an unlock prompt, or report that it cannot be used
 * (`ui.settings.UnlockGate`). The edition provides the unlock details (the prompt text and the unlock action).
 */
enum class Availability {
    /** Available. */
    AVAILABLE,

    /** Not available now, but the edition can unlock it (show the prompt if there is one). */
    UNLOCKABLE,

    /** Not available, even after unlocking (for example, a vSIM must be deleted before another can be added). */
    UNAVAILABLE,
}
