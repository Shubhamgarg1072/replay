package com.replay.domain.model

/**
 * An ordered set of cases run unattended.
 *
 * [setupCaseId] is Replay's answer to state reset: without adb we cannot clear another app's data,
 * so a recorded flow (sign in, dismiss the tour) runs before every case instead.
 */
data class Suite(
    val id: SuiteId,
    val name: String,
    val target: AppRef,
    val orderedCaseIds: List<CaseId> = emptyList(),
    val stopOnFailure: Boolean = false,
    val retries: Int = 2,
    val setupCaseId: CaseId? = null,
    val runSetupBetweenCases: Boolean = true,
)
