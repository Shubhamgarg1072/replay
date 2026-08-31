package com.replay.domain.usecase

import com.replay.domain.model.UiNode

/**
 * What an unattended crawler is allowed to touch.
 *
 * **Built before the crawl loop, deliberately** (REPLAY.md decision 24). The app under test is a
 * point-of-sale system. A crawler that taps *Pay*, *Void*, *Confirm* or *Logout* does not produce a
 * test result — it produces a transaction, possibly a real one against a real terminal. Every other
 * part of M8 can be got wrong and retried; this one cannot.
 *
 * The rule is deny-by-keyword rather than allow-by-keyword because the set of safe controls is
 * unknowable — it is every button in every app anyone ever tests — while the set of dangerous ones
 * is short, familiar, and the same in almost every business app.
 */
data class CrawlGuardrails(
    /**
     * Words that make an element untouchable, matched case-insensitively against its text, content
     * description and resource id.
     *
     * Deliberately blunt. A control called "Confirm delivery" is probably harmless and will be
     * skipped anyway, and a crawl that explores slightly less of the app is a far better outcome
     * than one that refunds a payment. False positives cost coverage; false negatives cost money.
     */
    val deniedWords: Set<String> = DEFAULT_DENIED,
    /** Exact labels the user has ruled out for this run, on top of [deniedWords]. */
    val deniedLabels: Set<String> = emptySet(),
    /** The only package the crawler may act in. Anything else is somewhere it wandered into. */
    val targetPackage: String,
) {

    fun allows(node: UiNode): Verdict {
        val words = listOfNotNull(node.text, node.contentDesc, node.resourceId?.substringAfterLast('/'))
        if (words.isEmpty()) return Verdict.Allowed

        deniedLabels.firstOrNull { label -> words.any { it.equals(label, ignoreCase = true) } }
            ?.let { return Verdict.Denied("on this run's do-not-touch list: \"$it\"") }

        deniedWords.firstOrNull { word -> words.any { it.contains(word, ignoreCase = true) } }
            ?.let { return Verdict.Denied("looks destructive: matched \"$it\"") }

        return Verdict.Allowed
    }

    /**
     * Whether the crawler is still where it is supposed to be.
     *
     * A crawler that has wandered into Settings or the dialer is not just useless, it is dangerous —
     * the deny list was written for the app under test, and none of its words mean anything in the
     * system UI.
     */
    fun isInsideFence(foregroundPackage: String?): Boolean = foregroundPackage == targetPackage

    sealed interface Verdict {
        data object Allowed : Verdict
        data class Denied(val because: String) : Verdict
    }

    companion object {
        /**
         * Conservative by design, and every entry has a reason to be here.
         *
         * Money leaves the business: pay, refund, void, charge, checkout, place order.
         * Data is destroyed: delete, remove, clear, reset, discard.
         * The session ends and the crawl is over: logout, sign out, exit.
         * Something reaches the outside world: print, send, submit, share, email, call.
         */
        val DEFAULT_DENIED: Set<String> = setOf(
            "pay", "refund", "void", "charge", "checkout", "place order", "complete order",
            "delete", "remove", "clear", "reset", "discard", "cancel order",
            "logout", "log out", "sign out", "exit",
            "print", "send", "submit", "share", "email", "call",
        )
    }
}
