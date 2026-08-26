package com.replay.domain.model

/**
 * A recorded flow through one app under test: an ordered list of [Step]s plus the device/app
 * profile it was recorded against, so replay can warn when the two no longer match.
 */
data class TestCase(
    val id: CaseId,
    val name: String,
    val tags: List<String> = emptyList(),
    val target: AppRef,
    val precondition: Precondition = Precondition.FreshLaunch,
    val steps: List<Step> = emptyList(),
    val recordedOn: DeviceProfile,
    /**
     * When this case was last written to a JSON archive, or null if never.
     *
     * Surfaced in the UI because export is the only backup that exists: an uninstall or a lost
     * phone destroys anything that has not been exported.
     */
    val lastExportedAtEpochMs: Long? = null,
) {
    val assertionCount: Int get() = steps.count { it.action is Action.Assert }
}

@JvmInline
value class CaseId(val value: String)

/** Identity of an installed app: everything the picker and the case header need to show. */
data class AppRef(
    val packageName: String,
    val label: String,
    val versionName: String? = null,
    val versionCode: Long? = null,
) {
    /** Single letter used by the icon tiles until a real launcher icon is loaded by :engine. */
    val initial: Char get() = label.firstOrNull()?.uppercaseChar() ?: '?'
}

/** How replay should get the app into a known state before the first step runs. */
enum class Precondition { FreshLaunch, Continue }

/** The screen geometry and build a case was recorded against; drives import mismatch warnings. */
data class DeviceProfile(
    val model: String,
    val androidRelease: String,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val locale: String,
) {
    val resolution: String get() = "${widthPx}×${heightPx}"
}
