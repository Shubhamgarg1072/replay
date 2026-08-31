package com.replay.domain.model

/**
 * The result of a crawl.
 *
 * **Not a [RunResult], and deliberately a different type** (REPLAY.md decision 22). A run has a
 * verdict because it repeats; a crawl goes somewhere different every time, so the only honest thing
 * it can report is what it saw. Sharing a model with runs would have made it far too easy for one to
 * grow a status field, and a QA org that starts reading PASS off a crawl has lost the thing the tool
 * exists to provide.
 */
data class ExplorationReport(
    val id: ExplorationId,
    val target: AppRef,
    val startedAtEpochMs: Long,
    val durationMs: Long,
    val device: DeviceProfile,
    val screensVisited: Int,
    val elementsPressed: Int,
    val findings: List<Finding>,
    /**
     * What the guardrails refused to press.
     *
     * Carried into the report so coverage is never overstated: "we did not test the payment button"
     * is a fact the reader needs, and a crawl that silently skipped half the app while reporting
     * forty screens would be actively misleading.
     */
    val skipped: List<SkippedControl>,
    val endedBecause: String,
)

@JvmInline
value class ExplorationId(val value: String)

data class Finding(
    val kind: FindingKind,
    /** What was pressed, or what was on screen — named the way a human would say it. */
    val element: String,
    /** Which screen, as the crawler identified it. */
    val screen: String,
    val screenshotRef: ScreenshotRef? = null,
)

/**
 * Deliberately without a severity.
 *
 * A crawl reports what it saw; whether a dead button matters is the QA engineer's judgement, and a
 * tool that grades its own findings invites them to be believed rather than checked.
 */
enum class FindingKind {
    /** Pressed it, and the screen was afterwards exactly as it was before. */
    NothingHappened,

    /** Nothing to read and nothing to press. */
    BlankScreen,

    /** Error wording, with a control to acknowledge it. */
    ErrorDialog,

    /** Text that should never have shipped — `TODO`, `%s`, `null`. */
    PlaceholderText,

    /** The app left the foreground after a press and did not come back. */
    AppStopped,
}

data class SkippedControl(val element: String, val because: String)
