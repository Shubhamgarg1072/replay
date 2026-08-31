package com.replay.domain.usecase

import com.replay.domain.port.NarrationRequest
import com.replay.domain.port.NarrationResult
import com.replay.domain.port.NarratorAvailability
import com.replay.domain.port.StepNarrator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The narrator used when there is no model, which is the default and will be most installs.
 *
 * It exists so that "no model present" is an ordinary state rather than a branch every caller has to
 * remember: the queue asks, gets [NarrationResult.Unavailable], and stops. The test M7 is measured
 * against is that an app bound to this behaves identically to one built before narration existed —
 * so this is not a stub to be replaced later, it is the shipping implementation for any device
 * without a 2.5 GB file on it.
 */
class AbsentNarrator : StepNarrator {
    override val availability: StateFlow<NarratorAvailability> =
        MutableStateFlow(NarratorAvailability.NotInstalled)

    override suspend fun narrate(request: NarrationRequest): NarrationResult = NarrationResult.Unavailable
}
