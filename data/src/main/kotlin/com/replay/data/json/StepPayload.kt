package com.replay.data.json

import com.replay.domain.model.Action
import com.replay.domain.model.AppRef
import com.replay.domain.model.Assertion
import com.replay.domain.model.Bounds
import com.replay.domain.model.DeviceKey
import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.Point
import com.replay.domain.model.NarrationSource
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.model.Selector
import com.replay.domain.model.Step
import com.replay.domain.model.WaitStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `:data`'s own wire format for a step, mirroring the domain model rather than reusing it.
 *
 * The duplication is the point. `:domain` is a pure Kotlin module with no serialization plugin, and
 * making its models `@Serializable` would mean the storage format and the domain model could never
 * again change independently — a renamed field would silently fail to read every case ever
 * recorded. Keeping a DTO here means a schema migration is a change to this file, and REPLAY.md §2's
 * promise that cases export as plain, diffable JSON stays a property of a format we own.
 *
 * This is also the exact JSON that M5's export/import writes, so the two never drift.
 */
@Serializable
internal data class StepPayload(
    val index: Int,
    val action: ActionPayload,
    val selector: SelectorPayload? = null,
    val fallbackCoords: PointPayload? = null,
    val wait: WaitPayload = WaitPayload.Settle(),
    val isOptional: Boolean = false,
    val screenshot: String? = null,
    val screenshotMask: BoundsPayload? = null,
    val screenGroup: String? = null,
    // Defaulted so a case written before narration existed still loads.
    val narration: String? = null,
    val narrationSource: String? = null,
)

@Serializable
internal sealed interface ActionPayload {
    @Serializable @SerialName("tap")
    data object Tap : ActionPayload

    @Serializable @SerialName("long_press")
    data object LongPress : ActionPayload

    @Serializable @SerialName("swipe")
    data class Swipe(
        val from: PointPayload,
        val to: PointPayload,
        val durationMs: Long,
        val fling: Boolean = false,
    ) : ActionPayload

    @Serializable @SerialName("type")
    data class TypeText(val text: String) : ActionPayload

    /** Carries only the vault entry name; the value is never written to disk. */
    @Serializable @SerialName("sensitive")
    data class SensitiveInput(val vaultRef: String) : ActionPayload

    @Serializable @SerialName("key")
    data class KeyPress(val key: String) : ActionPayload

    @Serializable @SerialName("wait")
    data class Wait(val millis: Long) : ActionPayload

    @Serializable @SerialName("assert")
    data class Assert(val assertion: AssertionPayload) : ActionPayload

    @Serializable @SerialName("launch")
    data class LaunchApp(val app: AppPayload) : ActionPayload
}

@Serializable
internal sealed interface AssertionPayload {
    val timeoutMs: Long

    @Serializable @SerialName("visible")
    data class ElementVisible(override val timeoutMs: Long = 5_000) : AssertionPayload

    @Serializable @SerialName("absent")
    data class ElementAbsent(override val timeoutMs: Long = 5_000) : AssertionPayload

    @Serializable @SerialName("text")
    data class TextMatches(val expected: String, override val timeoutMs: Long = 5_000) : AssertionPayload

    @Serializable @SerialName("screenshot")
    data class ScreenshotMatches(
        val reference: String,
        val tolerancePercent: Float = 2f,
        override val timeoutMs: Long = 5_000,
    ) : AssertionPayload
}

@Serializable
internal sealed interface WaitPayload {
    @Serializable @SerialName("settle")
    data class Settle(val quietMs: Long = 300, val timeoutMs: Long = 5_000) : WaitPayload

    @Serializable @SerialName("fixed")
    data class Fixed(val millis: Long) : WaitPayload
}

@Serializable
internal data class SelectorPayload(
    val resourceId: String? = null,
    val contentDesc: String? = null,
    val text: String? = null,
    val className: String? = null,
    val siblingIndex: Int? = null,
    val ancestorPath: List<String> = emptyList(),
    // Defaulted so a case written before these existed still loads; an older case simply has no
    // context and resolves exactly as it did before.
    val contextText: List<String> = emptyList(),
    val contextFromInside: Boolean = false,
    val bounds: NormalizedBoundsPayload? = null,
)

@Serializable
internal data class NormalizedBoundsPayload(val left: Float, val top: Float, val right: Float, val bottom: Float)

@Serializable
internal data class BoundsPayload(val left: Int, val top: Int, val right: Int, val bottom: Int)

@Serializable
internal data class PointPayload(val x: Int, val y: Int)

@Serializable
internal data class AppPayload(
    val packageName: String,
    val label: String,
    val versionName: String? = null,
    val versionCode: Long? = null,
)

// ─────────────────────────── domain → payload ───────────────────────────

internal fun Step.toPayload() = StepPayload(
    index = index,
    action = action.toPayload(),
    selector = selector?.toPayload(),
    fallbackCoords = fallbackCoords?.toPayload(),
    wait = waitStrategy.toPayload(),
    isOptional = isOptional,
    screenshot = screenshotRef?.path,
    screenshotMask = screenshotMask?.toPayload(),
    screenGroup = screenGroup,
    narration = narration,
    narrationSource = narrationSource?.name,
)

internal fun Action.toPayload(): ActionPayload = when (this) {
    Action.Tap -> ActionPayload.Tap
    Action.LongPress -> ActionPayload.LongPress
    is Action.Swipe -> ActionPayload.Swipe(from.toPayload(), to.toPayload(), durationMs, fling)
    is Action.TypeText -> ActionPayload.TypeText(text)
    is Action.SensitiveInput -> ActionPayload.SensitiveInput(vaultRef)
    is Action.KeyPress -> ActionPayload.KeyPress(key.name)
    is Action.Wait -> ActionPayload.Wait(millis)
    is Action.Assert -> ActionPayload.Assert(assertion.toPayload())
    is Action.LaunchApp -> ActionPayload.LaunchApp(target.toPayload())
}

internal fun Assertion.toPayload(): AssertionPayload = when (this) {
    is Assertion.ElementVisible -> AssertionPayload.ElementVisible(timeoutMs)
    is Assertion.ElementAbsent -> AssertionPayload.ElementAbsent(timeoutMs)
    is Assertion.TextMatches -> AssertionPayload.TextMatches(expected, timeoutMs)
    is Assertion.ScreenshotMatches -> AssertionPayload.ScreenshotMatches(reference.path, tolerancePercent, timeoutMs)
}

internal fun WaitStrategy.toPayload(): WaitPayload = when (this) {
    is WaitStrategy.Settle -> WaitPayload.Settle(quietMs, timeoutMs)
    is WaitStrategy.Fixed -> WaitPayload.Fixed(millis)
}

internal fun Selector.toPayload() = SelectorPayload(
    resourceId = resourceId,
    contentDesc = contentDesc,
    text = text,
    className = className,
    siblingIndex = siblingIndex,
    ancestorPath = ancestorPath,
    contextText = contextText,
    contextFromInside = contextFromInside,
    bounds = normalizedBounds?.let { NormalizedBoundsPayload(it.left, it.top, it.right, it.bottom) },
)

internal fun Point.toPayload() = PointPayload(x, y)

internal fun Bounds.toPayload() = BoundsPayload(left, top, right, bottom)

internal fun AppRef.toPayload() = AppPayload(packageName, label, versionName, versionCode)

// ─────────────────────────── payload → domain ───────────────────────────

internal fun StepPayload.toDomain() = Step(
    index = index,
    action = action.toDomain(),
    selector = selector?.toDomain(),
    fallbackCoords = fallbackCoords?.toDomain(),
    waitStrategy = wait.toDomain(),
    isOptional = isOptional,
    screenshotRef = screenshot?.let { ScreenshotRef(it) },
    screenshotMask = screenshotMask?.toDomain(),
    screenGroup = screenGroup,
    narration = narration,
    // An unknown value from a newer build reads as "no source" rather than crashing the load.
    narrationSource = narrationSource?.let { name ->
        NarrationSource.entries.firstOrNull { it.name == name }
    },
)

internal fun ActionPayload.toDomain(): Action = when (this) {
    ActionPayload.Tap -> Action.Tap
    ActionPayload.LongPress -> Action.LongPress
    is ActionPayload.Swipe -> Action.Swipe(from.toDomain(), to.toDomain(), durationMs, fling)
    is ActionPayload.TypeText -> Action.TypeText(text)
    is ActionPayload.SensitiveInput -> Action.SensitiveInput(vaultRef)
    is ActionPayload.KeyPress -> Action.KeyPress(DeviceKey.valueOf(key))
    is ActionPayload.Wait -> Action.Wait(millis)
    is ActionPayload.Assert -> Action.Assert(assertion.toDomain())
    is ActionPayload.LaunchApp -> Action.LaunchApp(app.toDomain())
}

internal fun AssertionPayload.toDomain(): Assertion = when (this) {
    is AssertionPayload.ElementVisible -> Assertion.ElementVisible(timeoutMs)
    is AssertionPayload.ElementAbsent -> Assertion.ElementAbsent(timeoutMs)
    is AssertionPayload.TextMatches -> Assertion.TextMatches(expected, timeoutMs)
    is AssertionPayload.ScreenshotMatches ->
        Assertion.ScreenshotMatches(ScreenshotRef(reference), tolerancePercent, timeoutMs)
}

internal fun WaitPayload.toDomain(): WaitStrategy = when (this) {
    is WaitPayload.Settle -> WaitStrategy.Settle(quietMs, timeoutMs)
    is WaitPayload.Fixed -> WaitStrategy.Fixed(millis)
}

internal fun SelectorPayload.toDomain() = Selector(
    resourceId = resourceId,
    contentDesc = contentDesc,
    text = text,
    className = className,
    siblingIndex = siblingIndex,
    ancestorPath = ancestorPath,
    contextText = contextText,
    contextFromInside = contextFromInside,
    normalizedBounds = bounds?.let { NormalizedBounds(it.left, it.top, it.right, it.bottom) },
)

internal fun PointPayload.toDomain() = Point(x, y)

internal fun BoundsPayload.toDomain() = Bounds(left, top, right, bottom)

internal fun AppPayload.toDomain() = AppRef(packageName, label, versionName, versionCode)
