package com.replay.data.json

import com.replay.domain.model.Finding
import com.replay.domain.model.FindingKind
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.model.SkippedControl
import com.replay.data.db.ReplayJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * Findings and skipped controls as JSON columns.
 *
 * Same reasoning as steps (decision 8): they are only ever read and written as a whole, and no query
 * anywhere asks for findings across reports. `:data` owns these DTOs so the storage format and the
 * domain model can drift apart without either dragging the other.
 */
@Serializable
internal data class FindingPayload(
    val kind: String,
    val element: String,
    val screen: String,
    val screenshot: String? = null,
)

@Serializable
internal data class SkippedPayload(val element: String, val because: String)

internal fun List<Finding>.encode(): String = ReplayJson.encodeToString(
    map { FindingPayload(it.kind.name, it.element, it.screen, it.screenshotRef?.path) },
)

internal fun decodeFindings(json: String): List<Finding> =
    runCatching { ReplayJson.decodeFromString<List<FindingPayload>>(json) }
        .getOrDefault(emptyList())
        .mapNotNull { payload ->
            // A kind written by a newer build is dropped rather than crashing the read. A report
            // missing one line beats a reports list that will not open.
            val kind = FindingKind.entries.firstOrNull { it.name == payload.kind } ?: return@mapNotNull null
            Finding(kind, payload.element, payload.screen, payload.screenshot?.let(::ScreenshotRef))
        }

@JvmName("encodeSkipped")
internal fun List<SkippedControl>.encode(): String =
    ReplayJson.encodeToString(map { SkippedPayload(it.element, it.because) })

internal fun decodeSkipped(json: String): List<SkippedControl> =
    runCatching { ReplayJson.decodeFromString<List<SkippedPayload>>(json) }
        .getOrDefault(emptyList())
        .map { SkippedControl(it.element, it.because) }
