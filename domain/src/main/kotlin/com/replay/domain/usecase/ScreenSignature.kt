package com.replay.domain.usecase

import com.replay.domain.model.UiTree

/**
 * What makes two screens "the same screen".
 *
 * The crawler treats an app as a graph, and this is the function that decides how many nodes that
 * graph has. Get it too strict and every scroll position, clock tick and loading spinner is a new
 * state, so the crawl never terminates. Get it too loose and two genuinely different screens collide,
 * so most of the app is never visited and the crawl reports far more coverage than it achieved.
 *
 * The signature is therefore built from what a screen *is* rather than what it currently shows:
 *
 *  - the structure — class names and nesting, which is the screen's identity;
 *  - the labels of its interactive elements, which is what a human would call the screen by;
 *  - deliberately **not** free text, prices, counts, timestamps or scroll offsets, all of which
 *    change on a screen that has not changed.
 */
@JvmInline
value class ScreenSignature(val value: String)

fun UiTree.signature(): ScreenSignature {
    val parts = mutableListOf<String>()

    fun walk(node: com.replay.domain.model.UiNode, depth: Int) {
        if (depth > MAX_DEPTH) return
        // Structure always. Two screens built from different layouts are different screens even when
        // they happen to say the same words.
        parts += "$depth:${node.className}"

        // The words on things you can press. A tab bar reading Signature/Chicken/Buckets identifies
        // the menu screen; the price of the third item does not, and changes when stock does.
        if (node.isClickable || node.isEditable) {
            // A Compose control usually carries no label of its own — 77% of them in this corpus —
            // so fall back to the words inside it, exactly as the resolver does. Without this a
            // screen whose buttons are all anonymous signs on its structure alone, and two different
            // screens built from the same layout collide into one state.
            val label = node.contentDesc
                ?: node.text
                ?: node.resourceId
                ?: node.ownContext().texts.joinToString(",").takeIf { it.isNotEmpty() }
            if (label != null) parts += "!$label"
        }
        node.children.forEach { walk(it, depth + 1) }
    }

    walk(root, 0)
    return ScreenSignature("$packageName#${parts.joinToString("|").hashCode()}")
}

/** Deep enough for any real hierarchy; the same bound the mapper and the hit test use. */
private const val MAX_DEPTH = 60
