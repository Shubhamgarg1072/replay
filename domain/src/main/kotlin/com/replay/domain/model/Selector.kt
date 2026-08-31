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
    /**
     * Text from the row or card this element sits in, which is the only thing that tells one of six
     * identical "+ Add" buttons from another.
     *
     * Measured, not assumed: the menu screen in the corpus has six elements whose text is "+ Add"
     * and four reading "0.00 AED". Their class, their text and even their position among their
     * siblings are identical, so geometry was the sole discriminator — and a release that adds a
     * banner and shifts the layout 96 px made the resolver pick the *neighbouring row* at confidence
     * 0.99. A step like that replays onto the wrong menu item and reports PASSED, which is the worst
     * outcome this system can produce.
     *
     * What a human uses to tell those rows apart is the product name beside the button. So does this.
     */
    val contextText: List<String> = emptyList(),
    /**
     * True when [contextText] came from *inside* this element rather than from the row around it.
     *
     * The difference decides whether the context may identify or only discriminate. Words inside a
     * container are that container's own words — the row that says "Network & internet" *is* that
     * row. Words borrowed from an ancestor are shared with every sibling, so a full match on them
     * says only "somewhere in this list", and treating that as identification made the resolver
     * report `ByText` at 0.60 for an element that had been **deleted** from the app.
     */
    val contextFromInside: Boolean = false,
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
