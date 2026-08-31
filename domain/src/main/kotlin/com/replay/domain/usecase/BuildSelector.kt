package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.Selector
import com.replay.domain.model.UiNode

/**
 * Turns a captured node into the [Selector] a future run will re-resolve it by.
 *
 * Everything the node offered is kept, not just the best identifier: the resolver weighs them at run
 * time, and a resource id that survives one release and disappears the next is exactly the case the
 * remaining fields exist for.
 */
fun UiNode.toSelector(
    screenWidthPx: Int,
    screenHeightPx: Int,
    ancestorPath: List<String> = emptyList(),
    siblingIndex: Int? = null,
    contextText: List<String> = emptyList(),
    contextFromInside: Boolean = false,
): Selector = Selector(
    resourceId = resourceId?.takeIf { it.isNotBlank() },
    // A password field's text is never an identifier — it is the secret itself.
    contentDesc = contentDesc?.takeIf { it.isNotBlank() },
    text = text?.takeIf { it.isNotBlank() && !isPassword },
    className = className.takeIf { it.isNotBlank() },
    siblingIndex = siblingIndex,
    ancestorPath = ancestorPath,
    contextText = contextText,
    contextFromInside = contextFromInside,
    normalizedBounds = bounds.normalize(screenWidthPx, screenHeightPx),
)

fun ObservedInteraction.selector(): Selector? = node?.toSelector(
    screenWidthPx = screenWidthPx,
    screenHeightPx = screenHeightPx,
    ancestorPath = ancestorPath,
    siblingIndex = siblingIndex,
    contextText = contextText,
    contextFromInside = contextFromInside,
)

/**
 * Screen fractions rather than pixels, so a case recorded on a 1080×2400 phone still points at the
 * right region of a 1440×3120 one. Returns null when the screen size is unknown — a wrong fraction
 * is worse than an absent one, because the resolver would score against it.
 */
fun Bounds.normalize(screenWidthPx: Int, screenHeightPx: Int): NormalizedBounds? {
    if (screenWidthPx <= 0 || screenHeightPx <= 0) return null
    return NormalizedBounds(
        left = left.toFloat() / screenWidthPx,
        top = top.toFloat() / screenHeightPx,
        right = right.toFloat() / screenWidthPx,
        bottom = bottom.toFloat() / screenHeightPx,
    )
}

/** Inverse of [normalize], used for the coordinate fallback path. */
fun NormalizedBounds.toBounds(screenWidthPx: Int, screenHeightPx: Int): Bounds = Bounds(
    left = (left * screenWidthPx).toInt(),
    top = (top * screenHeightPx).toInt(),
    right = (right * screenWidthPx).toInt(),
    bottom = (bottom * screenHeightPx).toInt(),
)
