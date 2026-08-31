package com.replay.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The stored shape of a test case.
 *
 * Steps are one JSON column rather than a child table, and that is a considered choice, not a
 * shortcut. A case's steps are only ever read, written and reordered *as a whole* — there is no
 * query anywhere in the product that asks for "steps matching X across cases" — so a child table
 * would buy join cost and a renumbering transaction on every edit in exchange for nothing. It also
 * means the row and the JSON export in REPLAY.md §2 are the same bytes, so the two formats cannot
 * drift apart.
 *
 * The columns that *are* columns are exactly the ones the case list sorts and filters on.
 */
@Entity(tableName = "cases")
internal data class CaseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tags: String,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "app_label") val appLabel: String,
    @ColumnInfo(name = "app_version_name") val appVersionName: String?,
    @ColumnInfo(name = "app_version_code") val appVersionCode: Long?,
    val precondition: String,
    @ColumnInfo(name = "steps_json") val stepsJson: String,
    @ColumnInfo(name = "device_model") val deviceModel: String,
    @ColumnInfo(name = "device_release") val deviceRelease: String,
    @ColumnInfo(name = "device_width_px") val deviceWidthPx: Int,
    @ColumnInfo(name = "device_height_px") val deviceHeightPx: Int,
    @ColumnInfo(name = "device_density_dpi") val deviceDensityDpi: Int,
    @ColumnInfo(name = "device_locale") val deviceLocale: String,
    @ColumnInfo(name = "last_exported_at") val lastExportedAtEpochMs: Long?,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
)

@Entity(tableName = "suites")
internal data class SuiteEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "app_label") val appLabel: String,
    @ColumnInfo(name = "app_version_name") val appVersionName: String?,
    @ColumnInfo(name = "app_version_code") val appVersionCode: Long?,
    @ColumnInfo(name = "case_ids") val caseIds: String,
    @ColumnInfo(name = "stop_on_failure") val stopOnFailure: Boolean,
    val retries: Int,
    @ColumnInfo(name = "setup_case_id") val setupCaseId: String?,
    @ColumnInfo(name = "run_setup_between_cases") val runSetupBetweenCases: Boolean,
)

/**
 * A finished or in-flight run.
 *
 * Written repeatedly while a run is in progress — once per step — which is what makes the progress
 * screen a plain observer of the database rather than a second live channel that has to be kept in
 * sync with it, and what will let M4's suite resume after process death read its own history back.
 */
@Entity(tableName = "runs")
internal data class RunEntity(
    @PrimaryKey val id: String,
    val sequence: Int,
    @ColumnInfo(name = "target_kind") val targetKind: String,
    @ColumnInfo(name = "target_id") val targetId: String,
    @ColumnInfo(name = "target_name") val targetName: String,
    @ColumnInfo(name = "started_at") val startedAtEpochMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val status: String,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "app_label") val appLabel: String,
    @ColumnInfo(name = "app_version_name") val appVersionName: String?,
    @ColumnInfo(name = "app_version_code") val appVersionCode: Long?,
    @ColumnInfo(name = "device_model") val deviceModel: String,
    @ColumnInfo(name = "device_release") val deviceRelease: String,
    @ColumnInfo(name = "device_width_px") val deviceWidthPx: Int,
    @ColumnInfo(name = "device_height_px") val deviceHeightPx: Int,
    @ColumnInfo(name = "device_density_dpi") val deviceDensityDpi: Int,
    @ColumnInfo(name = "device_locale") val deviceLocale: String,
    @ColumnInfo(name = "step_results_json") val stepResultsJson: String,
    @ColumnInfo(name = "case_results_json") val caseResultsJson: String,
)

/**
 * A crawl report.
 *
 * Its own table rather than a row in `runs`, because a crawl is not a run and decision 22 turns on
 * keeping the two apart. Sharing a table would have meant sharing a `status` column, and a status
 * column on a crawl is exactly the thing that must never exist.
 *
 * Findings and skipped controls live as JSON for the same reason steps do (decision 8): they are
 * only ever read and written as a whole, and no query anywhere asks for findings across reports.
 */
@Entity(tableName = "explorations")
internal data class ExplorationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "app_label") val appLabel: String,
    @ColumnInfo(name = "started_at") val startedAtEpochMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "screens_visited") val screensVisited: Int,
    @ColumnInfo(name = "elements_pressed") val elementsPressed: Int,
    @ColumnInfo(name = "findings_json") val findingsJson: String,
    @ColumnInfo(name = "skipped_json") val skippedJson: String,
    @ColumnInfo(name = "ended_because") val endedBecause: String,
    @ColumnInfo(name = "device_model") val deviceModel: String,
    @ColumnInfo(name = "device_release") val deviceRelease: String,
    @ColumnInfo(name = "device_width_px") val deviceWidthPx: Int,
    @ColumnInfo(name = "device_height_px") val deviceHeightPx: Int,
    @ColumnInfo(name = "device_density_dpi") val deviceDensityDpi: Int,
    @ColumnInfo(name = "device_locale") val deviceLocale: String,
)
