package com.replay.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.replay.domain.model.CaseId
import com.replay.domain.model.ExplorationId
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.RunId
import com.replay.domain.model.SuiteId
import com.replay.feature.cases.detail.CaseDetailRoute
import com.replay.feature.cases.detail.CaseDetailViewModel
import com.replay.feature.cases.list.CasesRoute
import com.replay.feature.execution.progress.RunProgressRoute
import com.replay.feature.execution.progress.RunProgressViewModel
import com.replay.feature.execution.exploration.ExplorationReportRoute
import com.replay.feature.execution.exploration.ExplorationReportViewModel
import com.replay.feature.execution.report.RunReportRoute
import com.replay.feature.execution.report.RunReportViewModel
import com.replay.feature.execution.suites.SuiteDetailRoute
import com.replay.feature.execution.suites.SuiteDetailViewModel
import com.replay.feature.execution.suites.SuitesRoute
import com.replay.feature.recording.permissions.PermissionGateRoute
import com.replay.app.service.RecordingService
import com.replay.app.service.ReplayRunService
import com.replay.domain.model.Precondition
import com.replay.feature.recording.start.StartRecordingRoute

/** Every destination in the app, named once. */
object Destinations {
    const val PERMISSION_GATE = "permissions"
    const val CASES = "cases"
    const val CASE_DETAIL = "cases/{caseId}"
    const val START_RECORDING = "record/new"
    const val SUITES = "suites"
    const val SUITE_DETAIL = "suites/{suiteId}"
    const val RUN_PROGRESS = "runs/{runId}/progress"
    const val RUN_REPORT = "runs/{runId}/report"
    const val EXPLORATION_REPORT = "explorations/{explorationId}"

    fun caseDetail(id: CaseId) = "cases/${id.value}"
    fun suiteDetail(id: SuiteId) = "suites/${id.value}"
    fun runProgress(id: RunId) = "runs/${id.value}/progress"
    fun runReport(id: RunId) = "runs/${id.value}/report"
}

/**
 * `:app` is the only module that sees every feature, so navigation is wired here and nowhere else.
 * No feature module knows another one exists — routes take lambdas, not a NavController.
 */
@Composable
fun ReplayNavHost(
    deviceProfile: DeviceProfile,
    startAtPermissionGate: Boolean,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    // Recording and replay both outlive the composition that starts them, so the routes hand off to
    // a foreground service rather than launching work in a coroutine that dies with the screen.
    val context = LocalContext.current

    /**
     * Starts a run and follows it onto the progress screen.
     *
     * The id is minted here so the progress screen is navigable immediately; the run materialises
     * under it a moment later. See RunController.runCase.
     *
     * [replacing] names a destination to drop from the back stack on the way. Re-running from a
     * report passes that report: its run has been superseded, and without this every re-run leaves
     * another dead report behind to be paged back through. A run started from the case detail
     * passes nothing — that screen is where the user expects to end up afterwards.
     */
    fun startRun(caseId: CaseId, caseName: String, replacing: String? = null) {
        val runId = RunId("run-${System.currentTimeMillis()}")
        ReplayRunService.run(context, caseId, caseName, runId)
        navController.navigate(Destinations.runProgress(runId)) {
            replacing?.let { popUpTo(it) { inclusive = true } }
        }
    }

    NavHost(
        navController = navController,
        startDestination = if (startAtPermissionGate) Destinations.PERMISSION_GATE else Destinations.CASES,
        modifier = modifier,
    ) {
        composable(Destinations.PERMISSION_GATE) {
            val leaveGate = {
                navController.navigate(Destinations.CASES) {
                    popUpTo(Destinations.PERMISSION_GATE) { inclusive = true }
                }
                Unit
            }
            PermissionGateRoute(onSkip = leaveGate, onAllGranted = leaveGate)
        }

        composable(Destinations.CASES) {
            CasesRoute(
                onOpenCase = { navController.navigate(Destinations.caseDetail(it)) },
                onStartRecording = { navController.navigate(Destinations.START_RECORDING) },
                onOpenSuites = { navController.navigate(Destinations.SUITES) },
                onRunAll = { navController.navigate(Destinations.SUITES) },
                onRunSelected = { navController.navigate(Destinations.SUITES) },
            )
        }

        composable(
            route = Destinations.CASE_DETAIL,
            arguments = listOf(navArgument(CaseDetailViewModel.ARG_CASE_ID) { type = NavType.StringType }),
        ) {
            CaseDetailRoute(
                onBack = navController::popBackStack,
                onRunCase = { caseId, caseName -> startRun(caseId, caseName) },
                // Straight into a recording against the case's own app, from wherever the user
                // currently is — not a fresh launch, because a re-record happens on a screen they
                // have already navigated to.
                onReRecordStep = { caseId, stepIndex, target, caseName ->
                    RecordingService.start(
                        context = context,
                        caseId = caseId,
                        caseName = caseName,
                        target = target,
                        freshLaunch = false,
                        replacing = stepIndex,
                    )
                },
            )
        }

        composable(
            route = Destinations.EXPLORATION_REPORT,
            arguments = listOf(
                navArgument(ExplorationReportViewModel.ARG_EXPLORATION_ID) { type = NavType.StringType },
            ),
        ) {
            ExplorationReportRoute(onBack = navController::popBackStack)
        }

        composable(Destinations.START_RECORDING) {
            StartRecordingRoute(
                onDismiss = navController::popBackStack,
                onRecordingStarted = { started ->
                    RecordingService.start(
                        context = context,
                        caseId = started.caseId,
                        caseName = started.caseName,
                        target = started.target,
                        freshLaunch = started.precondition == Precondition.FreshLaunch,
                    )
                    // Land on the case, not back on the list: it is where the steps will appear, and
                    // it is what the user comes back to when they stop.
                    navController.navigate(Destinations.caseDetail(started.caseId)) {
                        popUpTo(Destinations.START_RECORDING) { inclusive = true }
                    }
                },
                deviceProfile = deviceProfile,
            )
        }

        composable(Destinations.SUITES) {
            SuitesRoute(
                onOpenSuite = { navController.navigate(Destinations.suiteDetail(it)) },
                onRunSuite = { navController.navigate(Destinations.suiteDetail(it)) },
                onNewSuite = {},
            )
        }

        composable(
            route = Destinations.SUITE_DETAIL,
            arguments = listOf(navArgument(SuiteDetailViewModel.ARG_SUITE_ID) { type = NavType.StringType }),
        ) {
            SuiteDetailRoute(
                onBack = navController::popBackStack,
                onRunSuite = {},
                onOpenCase = { navController.navigate(Destinations.caseDetail(it)) },
            )
        }

        composable(
            route = Destinations.RUN_PROGRESS,
            arguments = listOf(navArgument(RunProgressViewModel.ARG_RUN_ID) { type = NavType.StringType }),
        ) {
            RunProgressRoute(
                onAbort = {
                    ReplayRunService.abort(context)
                    navController.popBackStack()
                },
                onPauseResume = {},
                onFinished = { runId ->
                    navController.navigate(Destinations.runReport(runId)) {
                        // Back from the report goes where the run was started, not to a progress
                        // screen for a run that has already finished.
                        popUpTo(Destinations.RUN_PROGRESS) { inclusive = true }
                    }
                },
            )
        }

        composable(
            route = Destinations.RUN_REPORT,
            arguments = listOf(navArgument(RunReportViewModel.ARG_RUN_ID) { type = NavType.StringType }),
        ) {
            RunReportRoute(
                onBack = navController::popBackStack,
                onOpenCase = { navController.navigate(Destinations.caseDetail(it)) },
                onReRun = { caseId, caseName ->
                    startRun(caseId, caseName, replacing = Destinations.RUN_REPORT)
                },
                onReRecordStep = { _, _ -> navController.navigate(Destinations.START_RECORDING) },
            )
        }
    }
}
