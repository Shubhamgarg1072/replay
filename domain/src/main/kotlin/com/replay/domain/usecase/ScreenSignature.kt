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
            if (label != null) parts += "!${label.stable()}"
        }
        node.children.forEach { walk(it, depth + 1) }
    }

    walk(root, 0)
    return ScreenSignature("$packageName#${parts.joinToString("|").hashCode()}")
}

/**
 * A label with live measurements collapsed, so a screen does not re-sign while it ticks.
 *
 * Measured in spike 5: a 25-step crawl of a real app reported **25 distinct screens**, three times
 * what that app has. Every press looked like a new state because labels on interactive elements
 * carry live numbers — a download row reading "22.5 MB of 2.6 GB · 2.0 MB/s" re-signs the screen
 * several times a second, and a crawler that believes it is somewhere new every second never
 * revisits anything and never finishes exploring.
 *
 * Stripping digits outright was the first attempt and it was too blunt: it collided "Gemma-4-E2B-it"
 * with "Gemma-4-E4B-it", which are genuinely different models on genuinely different rows. Only a
 * number that carries a *unit* is a measurement, and only measurements tick.
 */
private fun String.stable(): String =
    if (MEASUREMENT.containsMatchIn(this)) MEASUREMENT.replace(this, "#") else this

/** A number followed by a size, rate, percentage or duration — the things that change by themselves. */
private val MEASUREMENT = Regex(
    // The lookbehind is load-bearing: without it "E2B" in a model name reads as two bytes, and
    // "Gemma-4-E2B-it" and "Gemma-4-E4B-it" collapse into the same screen. A measurement starts at a
    // boundary, never in the middle of a word.
    """(?<![A-Za-z0-9])\d[\d.,]*\s*(%|[KMGT]?B(/s)?|ms|min|h)\b""",
    RegexOption.IGNORE_CASE,
)

/** Deep enough for any real hierarchy; the same bound the mapper and the hit test use. */
private const val MAX_DEPTH = 60
