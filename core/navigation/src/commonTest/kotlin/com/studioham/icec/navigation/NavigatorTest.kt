package com.studioham.icec.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class NavigatorTest {
    private fun navigatorOf(vararg keys: String) =
        Navigator(keys.first()).apply { keys.toList().zipWithNext { from, to -> push(from, to) } }

    @Test
    fun repeatedPopRemovesOnlyTheSourceEntry() {
        val navigator = navigatorOf("home", "gallery", "editor")

        navigator.pop("editor")
        navigator.pop("editor")

        assertEquals(listOf("home", "gallery"), navigator.backStack.toList())
    }

    @Test
    fun popKeepsTheRoot() {
        val navigator = navigatorOf("home")

        navigator.pop("home")

        assertEquals(listOf("home"), navigator.backStack.toList())
    }

    @Test
    fun repeatedPushAddsOnlyOneDestination() {
        val navigator = navigatorOf("home")

        navigator.push("home", "gallery")
        navigator.push("home", "gallery")

        assertEquals(listOf("home", "gallery"), navigator.backStack.toList())
    }

    @Test
    fun callbacksFromAnInactiveEntryDoNotChangeTheStack() {
        val navigator = navigatorOf("home", "gallery", "editor")

        navigator.pop("gallery")
        navigator.push("gallery", "analysis")
        navigator.replace("gallery", "analysis")
        navigator.popTo("gallery") { it == "home" }

        assertEquals(listOf("home", "gallery", "editor"), navigator.backStack.toList())
    }

    @Test
    fun popToStopsAtTheNewestMatchOrTheRoot() {
        val navigator = navigatorOf("home", "gallery", "palette", "analysis")

        navigator.popTo("analysis") { it == "gallery" }
        assertEquals(listOf("home", "gallery"), navigator.backStack.toList())

        navigator.popTo("gallery") { it == "missing" }
        assertEquals(listOf("home"), navigator.backStack.toList())
    }

    @Test
    fun trimToFollowsANativePopAndKeepsTheRoot() {
        val navigator = navigatorOf("home", "gallery", "palette")

        navigator.trimTo(2)
        assertEquals(listOf("home", "gallery"), navigator.backStack.toList())

        navigator.trimTo(0)
        assertEquals(listOf("home"), navigator.backStack.toList())
    }

    @Test
    fun keptDepthKeepsOnlyTheUnchangedBottomEntries() {
        val stack = listOf("home", "gallery", "palette", "analysis")

        assertEquals(4, stack.keptDepth(stack + "mochi"))
        assertEquals(3, stack.keptDepth(stack.dropLast(1) + "editor"))
        assertEquals(2, stack.keptDepth(listOf("home", "gallery")))
        assertEquals(1, stack.keptDepth(listOf("home", "gallery-2")))
    }
}
