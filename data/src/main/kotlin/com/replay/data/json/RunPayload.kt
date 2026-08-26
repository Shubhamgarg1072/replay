package com.replay.data.json

import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.model.Status
import com.replay.domain.model.StepError
import com.replay.domain.model.StepResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Per-step run outcomes, stored as one JSON column on the run row. See [StepPayload]. */
@Serializable
internal data class StepResultPayload(
    val stepIndex: Int,
    val description: String,
    val status: String,
    val resolvedBy: String? = null,
    val confidence: Float? = null,
    val durationMs: Long = 0,
    val screenshot: String? = null,
    val error: ErrorPayload? = null,
    val attempts: Int = 1,
)

@Serializable
internal sealed interface ErrorPayload {
    @Serializable @SerialName("not_found")
    data class ElementNotFound(
        val expected: SelectorPayload,
        val closestMatch: SelectorPayload? = null,
        val closestConfidence: Float? = null,
        val closestNote: String? = null,
        val timeoutMs: Long,
    ) : ErrorPayload

    @Serializable @SerialName("screenshot_mismatch")
    data class ScreenshotMismatch(val differencePercent: Float, val tolerancePercent: Float) : ErrorPayload

    @Serializable @SerialName("assertion")
    data class AssertionFailed(val message: String) : ErrorPayload

    @Serializable @SerialName("gesture")
    data class GestureRejected(val message: String) : ErrorPayload

    @Serializable @SerialName("not_foreground")
    data class AppNotForeground(val expected: String, val actual: String) : ErrorPayload
}

@Serializable
internal data class CaseRunPayload(
    val caseId: String,
    val caseName: String,
    val status: String,
    val durationMs: Long,
)

internal fun StepResult.toPayload() = StepResultPayload(
    stepIndex = stepIndex,
    description = description,
    status = status.name,
    resolvedBy = resolvedBy?.name,
    confidence = confidence,
    durationMs = durationMs,
    screenshot = screenshotRef?.path,
    error = error?.toPayload(),
    attempts = attempts,
)

internal fun StepError.toPayload(): ErrorPayload = when (this) {
    is StepError.ElementNotFound -> ErrorPayload.ElementNotFound(
        expected = expected.toPayload(),
        closestMatch = closestMatch?.toPayload(),
        closestConfidence = closestConfidence,
        closestNote = closestNote,
        timeoutMs = timeoutMs,
    )

    is StepError.ScreenshotMismatch -> ErrorPayload.ScreenshotMismatch(differencePercent, tolerancePercent)
    is StepError.AssertionFailed -> ErrorPayload.AssertionFailed(message)
    is StepError.GestureRejected -> ErrorPayload.GestureRejected(message)
    is StepError.AppNotForeground -> ErrorPayload.AppNotForeground(expected, actual)
}

internal fun StepResultPayload.toDomain() = StepResult(
    stepIndex = stepIndex,
    description = description,
    status = Status.valueOf(status),
    resolvedBy = resolvedBy?.let { MatchStrategy.valueOf(it) },
    confidence = confidence,
    durationMs = durationMs,
    screenshotRef = screenshot?.let { ScreenshotRef(it) },
    error = error?.toDomain(),
    attempts = attempts,
)

internal fun ErrorPayload.toDomain(): StepError = when (this) {
    is ErrorPayload.ElementNotFound -> StepError.ElementNotFound(
        expected = expected.toDomain(),
        closestMatch = closestMatch?.toDomain(),
        closestConfidence = closestConfidence,
        closestNote = closestNote,
        timeoutMs = timeoutMs,
    )

    is ErrorPayload.ScreenshotMismatch -> StepError.ScreenshotMismatch(differencePercent, tolerancePercent)
    is ErrorPayload.AssertionFailed -> StepError.AssertionFailed(message)
    is ErrorPayload.GestureRejected -> StepError.GestureRejected(message)
    is ErrorPayload.AppNotForeground -> StepError.AppNotForeground(expected, actual)
}
