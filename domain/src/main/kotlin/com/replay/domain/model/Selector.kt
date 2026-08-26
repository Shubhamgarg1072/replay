package com.replay.domain.model

/**
 * A resilient description of one element, recorded once and re-resolved on every run.
 *
 * Every field is optional because real apps supply different subsets: an id-rich XML screen, a
 * content-description-only icon, a WebView node with nothing but text. The resolver scores whatever
 * is present; see [MatchStrategy] for how a match is reported back to the user.
 */
data class Selector(
    val resourceId: String? = null,
    val contentDesc: String? = null,
    val text: String? = null,
    val className: String? = null,
    val siblingIndex: Int? = null,
    val ancestorPath: List<String> = emptyList(),
    val normalizedBounds: NormalizedBounds? = null,
) {
    /** Best identifier available, used for chips and report rows. */
    val display: String
        get() = resourceId?.let { "id/${it.substringAfterLast('/')}" }
            ?: contentDesc?.let { "\"$it\"" }
            ?: text?.let { "\"$it\"" }
            ?: className
            ?: "unidentified"
}

/** Bounds expressed as 0..1 fractions of the screen, so they survive a resolution change. */
data class NormalizedBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * How a step's element was actually found on the last run. Reported per step so QA can see when a
 * case is quietly degrading — a case that runs entirely [ByCoordinates] is one layout change from
 * failing.
 */
enum class MatchStrategy { ByResourceId, ByContentDesc, ByText, ByCoordinates }

/** Result of resolving a [Selector] against a live tree. */
data class SelectorMatch(
    val strategy: MatchStrategy,
    /** 0..1. How likely the same element is found again on the next run. */
    val confidence: Float,
    val bounds: Bounds?,
    val describedAs: String,
)
