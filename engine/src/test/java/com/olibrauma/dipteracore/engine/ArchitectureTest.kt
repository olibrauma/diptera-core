package com.olibrauma.dipteracore.engine

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue as konsistAssertTrue
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Rules for how decisions that branch behavior flow.** Decisions are written in one place only, `engine.decision`,
 * and `engine.state` (AppState) publishes the results read only. Everything else only reads the results.
 *
 * Computing the same judgment in different places from different inputs and formulas judges the same state differently
 * in different places (with only locked vSIMs, home and the drawer disagreed about whether there were any). Writing the
 * rules in a document alone does not stop new code from breaking them, so this fails the build.
 *
 * - Dependencies point only **facts → decisions → results.** Packages that own facts and processing (`engine.session`)
 *   know neither decisions nor results (so they cannot publish decision results, and screens cannot read them from
 *   there). Processing receives decision results through functions passed in by the wiring.
 * - Decisions hold no state (they only take inputs and return values).
 * - Results are published read only.
 * - Shared screen components (`ui.common`) do not know the screen layer (view models, individual screens).
 * - Tunnel state values (`ArcConnectionState.CONNECTED` and so on) may be written only by their owner (`engine.tunnel`),
 *   the decisions, and the table of display names on screen.
 * - **An edition provides only facts, rules, mechanisms, actions and screen content** (`engine.edition.Edition`).
 *   Fact and processing packages do not know the edition (they cannot branch on the edition's circumstances). Only
 *   decisions create rules (`VsimRules`). There is only one flow for trying to use something unavailable:
 *   `settings.UnlockGate`.
 *
 * **Checked by syntax (declarations and imports) where possible.** Konsist does not parse expressions, so tunnel state
 * values and fully qualified references are checked as text of the code with comments and strings removed.
 */
class ArchitectureTest {

    private val scope = Konsist.scopeFromProduction()

    @Test
    fun `the rules have files to check`() {
        // With no targets, every rule would pass without checking anything.
        val packages = scope.files.mapNotNull { it.packagee?.name }.toSet()
        assertTrue(packages.containsAll(listOf(DECISION, STATE, "$UI.home")))
    }

    @Test
    fun `decisions depend only on fact types and know neither results nor processing`() {
        scope.files
            .filter { it.inPackage(DECISION) }
            .assertFalse { it.refersTo(FORBIDDEN_FROM_DECISION) }
    }

    @Test
    fun `decisions hold no state`() {
        scope.files
            .filter { it.inPackage(DECISION) }
            .flatMap { it.properties(includeNested = true) }
            .assertFalse { it.hasVarModifier || MUTABLE.containsMatchIn(it.text) }
    }

    @Test
    fun `fact and processing packages know neither decisions nor decision results (AppState)`() {
        // Processing (session) receives decision results through functions passed in by the wiring (Diptera).
        scope.files
            .filter { file -> (FACT_PACKAGES + SESSION).any { file.inPackage(it) } }
            .assertFalse { it.refersTo(listOf(DECISION, STATE)) }
    }

    @Test
    fun `fact and processing packages do not know the edition`() {
        // Behavior the edition changes is passed from the wiring (Diptera) as facts (EditionState) or rules (VsimRules).
        // Receiving the edition here would allow code that branches on the edition's circumstances.
        scope.files
            .filter { file -> (FACT_PACKAGES + SESSION).any { file.inPackage(it) } }
            .assertFalse { it.refersTo(listOf(EDITION)) }
    }

    @Test
    fun `shared screen components do not know the screen layer`() {
        // What shared components (dialogs, rows and so on) need is received through interfaces on the component side
        // (write progress is EditStateHolder). Knowing view models or individual screens would tie components to screens.
        scope.files
            .filter { it.inPackage("$UI.common") }
            .assertFalse { it.refersTo(SCREEN_PACKAGES) }
    }

    @Test
    fun `only decisions create vSIM rules`() {
        val rules = scope.classes(includeNested = true) + scope.objects(includeNested = true)
        rules.filter { c -> c.parents().any { it.name == "VsimRules" } }
            .assertFalse { it.resideOutsidePackage("$DECISION..") }
        scope.files
            .filter { !it.inPackage(DECISION) }
            .assertFalse { file -> Regex("""\bVsimRules\s*[({]""").containsMatchIn(file.code()) }
    }

    @Test
    fun `only the unavailable flow shows the unlock prompt`() {
        scope.files
            .filter { file -> file.name !in UNLOCK_FLOW }
            .assertFalse { file -> Regex("""\bUnlockSheet\s*\(""").containsMatchIn(file.code()) }
    }

    @Test
    fun `decision results are published read only`() {
        // Require the type to be written. If left to inference, a mutable type cannot be told apart by name.
        scope.files
            .filter { it.inPackage(STATE) }
            .flatMap { it.properties(includeNested = true) }
            .filter { !it.hasPrivateModifier }
            .konsistAssertTrue { it.hasValModifier && it.type != null && !MUTABLE.containsMatchIn(it.type!!.text) }
    }

    @Test
    fun `only the owner, the decisions and the display name table write tunnel state values`() {
        scope.files
            .filter { file -> ALLOWED_TO_NAME_TUNNEL_STATES.none { file.inPackage(it) } }
            .filter { it.path.endsWith(TUNNEL_STATE_LABELS).not() }
            .assertFalse { file ->
                TUNNEL_STATE_VALUE.containsMatchIn(file.code()) ||
                    file.imports.any { it.name.startsWith("$TUNNEL_STATE.") || it.alias != null && it.name == TUNNEL_STATE }
            }
    }

    private fun KoFileDeclaration.inPackage(prefix: String): Boolean = packagee?.name?.startsWith(prefix) == true

    /** Whether it imports [packages] or refers to them by fully qualified name in code. */
    private fun KoFileDeclaration.refersTo(packages: List<String>): Boolean {
        val code = code()
        return packages.any { p -> imports.any { it.name.startsWith(p) } || Regex("""\b${Regex.escape(p)}\.""").containsMatchIn(code) }
    }

    /** The code with comments and strings removed. */
    private fun KoFileDeclaration.code(): String = text
        .replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
        .replace(Regex("\"(\\\\.|[^\"\\\\])*\""), "\"\"")
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        .replace(Regex("//.*"), "")

    private companion object {
        const val ROOT = "com.olibrauma.dipteracore"
        const val DECISION = "$ROOT.engine.decision"
        const val STATE = "$ROOT.engine.state"
        const val UI = "$ROOT.ui"
        const val TUNNEL_STATE = "$ROOT.engine.tunnel.ArcConnectionState"
        const val EDITION = "$ROOT.engine.edition"
        const val SESSION = "$ROOT.engine.session"

        /** The screen layer. Shared components (`ui.common`) do not know it. */
        val SCREEN_PACKAGES = listOf("$UI.viewmodel", "$UI.home", "$UI.settings", "$UI.status", "$UI.qr", "$UI.edition")

        /** Files allowed to show the unlock prompt (UnlockSheet): the prompt itself and the unavailable flow. */
        val UNLOCK_FLOW = setOf("UnlockSheet", "UnlockGate")

        /** What decisions must not know: results, owners of processing, screens. */
        val FORBIDDEN_FROM_DECISION = listOf(
            STATE, "$ROOT.engine.session", "$ROOT.engine.harvest", "$ROOT.engine.sending", UI,
        )

        /** Packages that own facts. */
        val FACT_PACKAGES = listOf(
            "$ROOT.engine.sim", "$ROOT.engine.metadata", "$ROOT.engine.vsim", "$ROOT.engine.tunnel", "$ROOT.engine.harvest",
            "$ROOT.engine.sending", "$ROOT.engine.payload", "$ROOT.engine.sensors",
        )

        /** Things that create mutable state. */
        val MUTABLE = Regex("""\bMutable\w*|\bmutable\w*Of\b|\bAtomic\w*""")

        val ALLOWED_TO_NAME_TUNNEL_STATES = listOf("$ROOT.engine.tunnel", DECISION)

        /** The table of display names for tunnel states. It only picks text per value and does not branch processing. */
        const val TUNNEL_STATE_LABELS = "ui/common/Labels.kt"

        /** References to tunnel state values. */
        val TUNNEL_STATE_VALUE = Regex("""\bArcConnectionState\s*\.\s*[A-Z][A-Z_]*\b""")
    }
}
