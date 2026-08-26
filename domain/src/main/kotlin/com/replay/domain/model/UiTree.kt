package com.replay.domain.model

/**
 * A pure-Kotlin snapshot of a foreign app's node tree.
 *
 * `AccessibilityNodeInfo` never leaves :engine — it is mapped to [UiNode] at that boundary and
 * recycled there, so recycling discipline lives in exactly one module.
 *
 * The screen size travels with the tree because selectors record bounds as screen fractions: both
 * building a selector and resolving one need to convert, and neither is allowed to reach for a
 * `Context` to find out.
 */
data class UiTree(
    val root: UiNode,
    val packageName: String,
    val capturedAtEpochMs: Long,
    val screenWidthPx: Int = 0,
    val screenHeightPx: Int = 0,
)

data class UiNode(
    val className: String,
    val resourceId: String? = null,
    val contentDesc: String? = null,
    val text: String? = null,
    val bounds: Bounds,
    val isClickable: Boolean = false,
    val isScrollable: Boolean = false,
    val isEditable: Boolean = false,
    val isPassword: Boolean = false,
    val children: List<UiNode> = emptyList(),
) {
    fun walk(): Sequence<UiNode> = sequence {
        yield(this@UiNode)
        children.forEach { yieldAll(it.walk()) }
    }
}
