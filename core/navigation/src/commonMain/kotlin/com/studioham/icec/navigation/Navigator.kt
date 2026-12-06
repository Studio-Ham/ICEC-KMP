package com.studioham.icec.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf

/**
 * The back stack: the app's only navigation state, which both hosts show ([ComposeNavHost], and `NativeNavHost` on
 * iOS 26+).
 *
 * Every change names the screen that asks for it (`from`) and applies only while that screen is on top. A late or
 * repeated callback from a screen that has already left changes nothing. The root entry always stays, because a host
 * cannot show an empty stack. Keys compare by `equals`, so use data classes or objects.
 */
@Stable
class Navigator<K : Any>(
    root: K,
) {
    private val entries = mutableStateListOf(root)

    /** Bottom first. Reading it in composition or `snapshotFlow` observes changes. */
    val backStack: List<K> get() = entries

    fun push(
        from: K,
        to: K,
    ) {
        if (isTop(from)) entries.add(to)
    }

    fun pop(from: K) {
        if (entries.size > 1 && isTop(from)) entries.removeAt(entries.lastIndex)
    }

    fun replace(
        from: K,
        to: K,
    ) {
        if (isTop(from)) entries[entries.lastIndex] = to
    }

    /**
     * Drops entries from the top until the top matches [target], so the newest match stays on top. [from] stays when it
     * matches [target]. Only the root stays when nothing matches.
     */
    fun popTo(
        from: K,
        target: (K) -> Boolean,
    ) {
        if (!isTop(from)) return
        while (entries.size > 1 && !target(entries.last())) entries.removeAt(entries.lastIndex)
    }

    /** A native swipe already popped to [depth]: the stack follows. Only the host calls this. */
    internal fun trimTo(depth: Int) {
        while (entries.size > maxOf(depth, 1)) entries.removeAt(entries.lastIndex)
    }

    private fun isTop(key: K) = entries.last() == key
}

/**
 * How many entries from the bottom stay when the stack changes to [next]: the same key at the same depth keeps its
 * screen, and everything above the first change is new.
 */
internal fun <K> List<K>.keptDepth(next: List<K>): Int = zip(next).takeWhile { (old, new) -> old == new }.size
