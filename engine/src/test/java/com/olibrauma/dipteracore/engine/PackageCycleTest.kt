package com.olibrauma.dipteracore.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Dependencies between packages go **one way.**
 *
 * Gradle enforces the module direction (:app → :ui → :engine), but nothing enforces packages within a module. Once
 * they start referring to each other, neither can be understood by reading it alone. This counts imports and fails if
 * there is a cycle.
 */
class PackageCycleTest {

    @Test
    fun `package dependencies have no cycles`() {
        val graph = importGraph(MODULES.map { File(ROOT, it) })
        assertEquals("Cycles: ", emptyList<List<String>>(), cyclesOf(graph))
    }

    @Test
    fun `finds cycles`() {
        val graph = mapOf("a" to setOf("b"), "b" to setOf("c"), "c" to setOf("a"), "d" to setOf("a"))
        assertEquals(listOf(listOf("a", "b", "c", "a")), cyclesOf(graph))
    }

    @Test
    fun `extracts packages from imports`() {
        assertEquals("ui.settings", packageOf("ui.settings.copyToClipboard"))
        assertEquals("engine.problem", packageOf("engine.problem.EditState.Idle"))
        assertEquals("engine.sending", packageOf("engine.sending.effectiveFor"))
    }

    private companion object {
        /** Unit tests run in the module's directory. */
        val ROOT = File("..")

        /** The modules to check. */
        val MODULES = listOf("engine", "ui", "app")

        const val PREFIX = "com.olibrauma.dipteracore."

        /** Package → packages it imports. The generated `R` is not counted. */
        fun importGraph(modules: List<File>): Map<String, Set<String>> {
            val graph = mutableMapOf<String, MutableSet<String>>()
            modules.flatMap { module ->
                File(module, "src").listFiles().orEmpty()
                    .filterNot { it.name.startsWith("test") || it.name.startsWith("androidTest") }
                    .flatMap { set -> set.walkTopDown().filter { it.extension == "kt" }.toList() }
            }.forEach { file ->
                val lines = file.readLines()
                val pkg = lines.firstOrNull { it.startsWith("package ") }
                    ?.removePrefix("package $PREFIX")?.trim() ?: return@forEach
                val imports = lines.asSequence()
                    .filter { it.startsWith("import $PREFIX") }
                    .map { it.removePrefix("import $PREFIX").trim() }
                    .filterNot { it.substringAfterLast('.') == "R" }
                    .map(::packageOf)
                    .filter { it != pkg }
                graph.getOrPut(pkg) { mutableSetOf() } += imports
            }
            return graph
        }

        /** Segments starting with a lowercase letter are the package. The last one is a name (possibly a function). */
        fun packageOf(import: String): String {
            val parts = import.split('.')
            val name = parts.dropLast(1).indexOfFirst { it.first().isUpperCase() }
            return parts.take(if (name < 0) parts.size - 1 else name).joinToString(".")
        }

        /** The cycles found. Each cycle once, written from its alphabetically first node. */
        fun cyclesOf(graph: Map<String, Set<String>>): List<List<String>> {
            val found = mutableSetOf<List<String>>()
            fun walk(path: List<String>) {
                for (next in graph[path.last()].orEmpty().sorted()) {
                    val at = path.indexOf(next)
                    if (at >= 0) {
                        val loop = path.drop(at)
                        val start = loop.indexOf(loop.min())
                        val rotated = loop.drop(start) + loop.take(start)
                        found += rotated + rotated.first()
                    } else {
                        walk(path + next)
                    }
                }
            }
            graph.keys.sorted().forEach { walk(listOf(it)) }
            return found.sortedBy { it.joinToString() }
        }
    }
}
