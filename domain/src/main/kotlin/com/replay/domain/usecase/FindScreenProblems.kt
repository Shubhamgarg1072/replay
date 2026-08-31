package com.replay.domain.usecase

import com.replay.domain.model.FindingKind
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree

/**
 * What is wrong with a screen, judged from its node tree alone.
 *
 * **None of this needs a model**, which is the point. The plan's instinct was that an "AI mode"
 * would need a model to notice anything; in fact a dead button is a property of the crawl graph, and
 * a blank screen, an error dialog and shipped placeholder text are all properties of the tree. The
 * model earns its place only on what a tree cannot express — text that is visually clipped, or a
 * screen that parses fine and still looks wrong — and those wait for M7.
 *
 * The rules are deliberately narrow. A findings report is read by a person deciding what to
 * investigate, and a list padded with false positives is one they stop reading; a rule that fires
 * only when it is fairly sure is worth more than a rule that catches everything.
 */
class FindScreenProblems {

    operator fun invoke(tree: UiTree): List<FindingKind> {
        val nodes = tree.root.walk().toList()
        val texts = nodes.mapNotNull { it.text?.takeIf(String::isNotBlank) } +
            nodes.mapNotNull { it.contentDesc?.takeIf(String::isNotBlank) }

        return buildList {
            if (nodes.isBlank()) add(FindingKind.BlankScreen)
            if (texts.looksLikeAnError()) add(FindingKind.ErrorDialog)
            if (texts.any { it.isPlaceholder() }) add(FindingKind.PlaceholderText)
        }
    }

    /**
     * Nothing to read and nothing to press.
     *
     * Both halves are required. A screen with no text but a row of icons is a perfectly good toolbar,
     * and a screen of text with nothing to press is an article — neither is broken. A screen with
     * neither is one a user has arrived at and can do nothing with, which is worth a line in a report
     * even when it turns out to be a splash that was slow.
     */
    private fun List<UiNode>.isBlank(): Boolean =
        none { !it.text.isNullOrBlank() || !it.contentDesc.isNullOrBlank() } && none { it.isClickable }

    /**
     * Error wording *and* a way to dismiss it.
     *
     * The second half is what makes this usable. "Error" appears on screens that are working
     * perfectly — a log viewer, a settings row named "Error reporting", a form's helper text. What
     * distinguishes a failure the user is being shown is that the app is asking them to acknowledge
     * it.
     */
    private fun List<String>.looksLikeAnError(): Boolean {
        val complains = any { text -> ERROR_WORDS.any { text.contains(it, ignoreCase = true) } }
        val dismissible = any { text -> DISMISS_WORDS.any { text.equals(it, ignoreCase = true) } }
        return complains && dismissible
    }

    /**
     * Text that should never have shipped.
     *
     * Matched as whole tokens, because "null" inside "annulled" is not a bug and a report that says
     * it is trains people to ignore the report.
     */
    private fun String.isPlaceholder(): Boolean {
        val tokens = split(' ', '\n', '\t', ',', '.', ':', ';', '(', ')', '[', ']', '"').filter { it.isNotBlank() }
        return tokens.any { token -> PLACEHOLDERS.any { token.equals(it, ignoreCase = true) } } ||
            contains("lorem ipsum", ignoreCase = true)
    }

    private companion object {
        val ERROR_WORDS = listOf(
            "error", "failed", "failure", "went wrong", "unable to", "could not",
            "unexpected", "try again", "not responding",
        )

        /** A control that exists to make a message go away. */
        val DISMISS_WORDS = listOf("ok", "close", "dismiss", "retry", "got it", "cancel")

        val PLACEHOLDERS = listOf(
            "todo", "tbd", "fixme", "placeholder",
            "null", "undefined", "nan",
            "%s", "%d", "%1\$s", "{}", "xxx",
        )
    }
}
