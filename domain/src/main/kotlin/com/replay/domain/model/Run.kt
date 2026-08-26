package com.replay.domain.model

/**
 * Outcome of one step, one case or one suite.
 *
 * [Healed] is the status that earns this product its keep: the step matched, but not by its primary
 * identifier. A healed run passed, and still needs a human to look at it.
 */
enum class Status { Passed, Failed, Healed, Skipped, Running, Pending }

@JvmInline
value class RunId(val value: String)

@JvmInline
value class SuiteId(val value: String)

/** What a run was launched against. */
sealed interface RunTarget {
    data class SingleCase(val caseId: CaseId, val caseName: String) : RunTarget
    data class WholeSuite(val suiteId: SuiteId, val suiteName: String) : RunTarget
}

data class RunResult(
    val id: RunId,
    val sequence: Int,
    val target: RunTarget,
    val startedAtEpochMs: Long,
    val durationMs: Long,
    val device: DeviceProfile,
    val appUnderTest: AppRef,
    val status: Status,
    val stepResults: List<StepResult> = emptyList(),
    val caseResults: List<CaseRunResult> = emptyList(),
) {
    val passed: Int get() = stepResults.count { it.status == Status.Passed }
    val failed: Int get() = stepResults.count { it.status == Status.Failed }
    val healed: Int get() = stepResults.count { it.status == Status.Healed }
}

/** Per-case rollup inside a suite run; drives the segmented queue bar. */
data class CaseRunResult(
    val caseId: CaseId,
    val caseName: String,
    val status: Status,
    val durationMs: Long,
)

data class StepResult(
    val stepIndex: Int,
    val description: String,
    val status: Status,
    val resolvedBy: MatchStrategy? = null,
    val confidence: Float? = null,
    val durationMs: Long = 0,
    val screenshotRef: ScreenshotRef? = null,
    val error: StepError? = null,
    val attempts: Int = 1,
)

/** No exceptions cross a layer boundary; failures arrive as this. */
sealed interface StepError {
    val message: String

    data class ElementNotFound(
        val expected: Selector,
        val closestMatch: Selector? = null,
        val closestConfidence: Float? = null,
        val closestNote: String? = null,
        val timeoutMs: Long,
    ) : StepError {
        override val message: String get() = "Element not found after ${timeoutMs / 1000}s"
    }

    data class ScreenshotMismatch(val differencePercent: Float, val tolerancePercent: Float) : StepError {
        override val message: String
            get() = "${"%.1f".format(differencePercent)}% pixels differ · limit ${tolerancePercent.toInt()}%"
    }

    data class AssertionFailed(override val message: String) : StepError

    data class GestureRejected(override val message: String) : StepError

    data class AppNotForeground(val expected: String, val actual: String) : StepError {
        override val message: String get() = "Expected $expected, saw $actual"
    }
}
