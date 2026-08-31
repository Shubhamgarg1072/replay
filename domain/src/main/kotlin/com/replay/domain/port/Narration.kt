package com.replay.domain.port

import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.ScreenshotRef
import kotlinx.coroutines.flow.StateFlow

/**
 * Names an element that nothing in the tree can name.
 *
 * Measured across every step recorded so far: 10 of 97 carry no identifier at all and replay by
 * coordinate alone. Every one is an icon at a screen edge — a close button, a cart — anonymous
 * *because there is no text anywhere near it*, which is exactly why a text-only model reading the
 * node tree could not name them either. The picture is the only signal, and every step now carries
 * one.
 *
 * **What comes back is a label for humans and never reaches a [com.replay.domain.model.Selector]**
 * (REPLAY.md decision 20). A model-invented `contentDesc` would be an identifier the app does not
 * have, and the resolver would then score real nodes against a fiction — quietly, and worst on
 * exactly the anonymous elements this exists to help with. Naming is comprehension; matching stays
 * deterministic and testable.
 */
interface StepNarrator {

    /** Drives one Settings row and nothing else. */
    val availability: StateFlow<NarratorAvailability>

    /**
     * @return a short label, or why there is not one. Never throws — a missing narration is
     * ordinary, and nothing downstream may treat it as an error.
     */
    suspend fun narrate(request: NarrationRequest): NarrationResult
}

/**
 * [screenshot] is the whole screen and [element] says which part of it to look at; cropping belongs
 * to whatever feeds the model, not to the caller and not to `:domain`.
 */
data class NarrationRequest(
    val screenshot: ScreenshotRef,
    val element: NormalizedBounds,
    /** Weak, but free: "android.view.View" at least rules some things out. */
    val className: String? = null,
    /** Labels close by, which is often enough to tell a close button from a share button. */
    val nearbyText: List<String> = emptyList(),
    /** The recorder's name for the screen, when it has one. */
    val screenName: String? = null,
)

sealed interface NarrationResult {
    data class Named(val label: String) : NarrationResult

    /** No model, or a device that cannot run one. */
    data object Unavailable : NarrationResult

    /**
     * It ran and produced nothing usable.
     *
     * Deliberately distinct from [Unavailable]: "the model looked and had nothing to say" is a
     * different fact from "there is no model", and only the second belongs in a Settings row.
     */
    data object Declined : NarrationResult
}

enum class NarratorAvailability { NotInstalled, Unsupported, Loading, Ready }
