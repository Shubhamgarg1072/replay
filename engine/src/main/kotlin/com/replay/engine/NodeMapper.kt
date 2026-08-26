package com.replay.engine

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode

/**
 * `AccessibilityNodeInfo` → [UiNode], and the recycling discipline that goes with it.
 *
 * Architecture rule 3: no Android framework type crosses into `:domain`. Every native node is read
 * and released inside this file, so a use-after-recycle is a bug that can only exist here — not
 * smeared across the recorder, the runner and the UI.
 */
internal object NodeMapper {

    /**
     * Depth is bounded because a malformed or maliciously deep hierarchy would otherwise blow the
     * stack inside a system callback, taking the service down with it.
     */
    private const val MAX_DEPTH = 60

    /** Guards against the cyclic parent/child links some custom views produce. */
    private const val MAX_NODES = 4_000

    fun toUiNode(node: AccessibilityNodeInfo): UiNode {
        val budget = intArrayOf(MAX_NODES)
        return map(node, depth = 0, budget = budget)
    }

    private fun map(node: AccessibilityNodeInfo, depth: Int, budget: IntArray): UiNode {
        budget[0]--

        val children = if (depth >= MAX_DEPTH || budget[0] <= 0) {
            emptyList()
        } else {
            (0 until node.childCount).mapNotNull { index ->
                // A child can be null mid-teardown; that is normal, not exceptional.
                val child = runCatching { node.getChild(index) }.getOrNull() ?: return@mapNotNull null
                child.useNode { map(it, depth + 1, budget) }
            }
        }

        return UiNode(
            className = node.className?.toString().orEmpty(),
            resourceId = node.viewIdResourceName?.takeIf { it.isNotBlank() },
            contentDesc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() },
            // A password field's text is the secret itself; it must not enter the tree at all,
            // because the tree is what selectors, screenshots and JSON exports are built from.
            text = if (node.isPassword) null else node.text?.toString()?.takeIf { it.isNotBlank() },
            bounds = node.boundsInScreen(),
            isClickable = node.isClickable,
            isScrollable = node.isScrollable,
            isEditable = node.isEditable,
            isPassword = node.isPassword,
            children = children,
        )
    }

    /** The class names from the root down to this node, used as a structural fallback selector. */
    fun ancestorPath(node: AccessibilityNodeInfo): List<String> {
        val path = ArrayDeque<String>()
        var current = runCatching { node.parent }.getOrNull()
        var guard = 0
        while (guard++ < MAX_DEPTH) {
            val here = current ?: break
            path.addFirst(here.className?.toString().orEmpty())
            val parent = runCatching { here.parent }.getOrNull()
            here.recycleIfNeeded()
            current = parent
        }
        return path.toList()
    }

    /**
     * This node's position among its siblings, which disambiguates repeated rows in a list.
     *
     * Matched on screen bounds rather than node identity: `AccessibilityNodeInfo` equality compares
     * a pooled native handle, and the pool is exactly what is being recycled underneath here.
     */
    fun siblingIndex(node: AccessibilityNodeInfo): Int? {
        val target = node.boundsInScreen()
        val parent = runCatching { node.parent }.getOrNull() ?: return null
        return parent.useNode { p ->
            (0 until p.childCount).firstOrNull { index ->
                val child = runCatching { p.getChild(index) }.getOrNull() ?: return@firstOrNull false
                child.useNode { it.boundsInScreen() == target }
            }
        }
    }

    fun AccessibilityNodeInfo.boundsInScreen(): Bounds {
        val rect = Rect()
        getBoundsInScreen(rect)
        return Bounds(rect.left, rect.top, rect.right, rect.bottom)
    }
}

/**
 * Runs [block] against a native node and releases it afterwards, whatever happens.
 *
 * `recycle()` became a no-op in API 33 — the platform pools nodes itself — but Replay ships to
 * API 26, where failing to recycle exhausts the pool and makes `getRootInActiveWindow()` start
 * returning null on a long recording session.
 */
internal inline fun <T> AccessibilityNodeInfo.useNode(block: (AccessibilityNodeInfo) -> T): T {
    try {
        return block(this)
    } finally {
        recycleIfNeeded()
    }
}

@Suppress("DEPRECATION")
internal fun AccessibilityNodeInfo.recycleIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        runCatching { recycle() }
    }
}
