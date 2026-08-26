package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.AppRef
import com.replay.domain.model.Bounds
import com.replay.domain.model.CaseId
import com.replay.domain.model.DeviceKey
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.Point
import com.replay.domain.model.Precondition
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.Selector
import com.replay.domain.model.Status
import com.replay.domain.model.Step
import com.replay.domain.model.StepError
import com.replay.domain.model.TestCase
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import com.replay.domain.model.WaitStrategy
import com.replay.domain.port.CredentialVault
import com.replay.domain.port.GestureOutcome
import com.replay.domain.port.GesturePort
import com.replay.domain.port.RunRepository
import com.replay.domain.port.UiTreeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The runner, with the screen and the finger faked out.
 *
 * Everything that decides whether a QA result is trustworthy lives in [RunCase] — which element a
 * step meant, whether a weaker match still counts, what a failure is called. None of it needs a
 * device, and none of these tests use one.
 */
class RunCaseTest {

    @Test
    fun `a tap on a resolvable element passes and reports how it matched`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/checkout", text = "Checkout")))
        val gestures = FakeGestures()

        val result = run(case(tapStep(Selector(resourceId = "com.shop:id/checkout"))), trees, gestures)

        assertEquals(Status.Passed, result.status)
        assertEquals(MatchStrategy.ByResourceId, result.stepResults.last().resolvedBy)
        assertEquals(listOf(Point(540, 1260)), gestures.taps)
    }

    @Test
    fun `a step that matched by something weaker than it recorded is healed, not merely passed`() = runTest {
        // The id was renamed between releases; the label survived.
        val trees = FakeTrees(tree(button(id = "com.shop:id/checkout_v2", text = "Checkout")))
        val step = tapStep(Selector(resourceId = "com.shop:id/checkout", text = "Checkout"))

        val result = run(case(step), trees, FakeGestures())

        assertEquals(Status.Healed, result.status)
        assertEquals(MatchStrategy.ByText, result.stepResults.last().resolvedBy)
    }

    @Test
    fun `an unresolvable element falls back to coordinates, and is reported as healed`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/something_else", text = "Cancel")))
        val gestures = FakeGestures()
        val step = tapStep(
            selector = Selector(resourceId = "com.shop:id/checkout", text = "Checkout"),
            fallback = Point(400, 900),
        )

        val result = run(case(step), trees, gestures, timeoutMs = 0)

        // Not Passed: a coordinate tap can land on a different element entirely after a layout
        // change, and a plain pass would hide that. Healed makes a human look.
        assertEquals(Status.Healed, result.status)
        assertEquals(MatchStrategy.ByCoordinates, result.stepResults.last().resolvedBy)
        assertEquals(listOf(Point(400, 900)), gestures.taps)
    }

    @Test
    fun `an unresolvable element with no coordinate fallback fails as not found`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/other")))
        val step = tapStep(Selector(resourceId = "com.shop:id/checkout"), fallback = null)

        val result = run(case(step), trees, FakeGestures(), timeoutMs = 0)

        assertEquals(Status.Failed, result.status)
        assertTrue(result.stepResults.last().error is StepError.ElementNotFound)
    }

    @Test
    fun `a rejected gesture fails the step rather than passing silently`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/checkout")))
        val gestures = FakeGestures(outcome = GestureOutcome.Rejected("FLAG_SECURE window"))

        val result = run(case(tapStep(Selector(resourceId = "com.shop:id/checkout"))), trees, gestures)

        assertEquals(Status.Failed, result.status)
        assertEquals("FLAG_SECURE window", result.stepResults.last().error?.message)
    }

    @Test
    fun `steps after a failure are recorded as skipped, not omitted`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/present")))
        val case = numbered(
            tapStep(Selector(resourceId = "com.shop:id/missing"), fallback = null),
            tapStep(Selector(resourceId = "com.shop:id/present")),
            tapStep(Selector(resourceId = "com.shop:id/present")),
        )

        val result = run(case, trees, FakeGestures(), timeoutMs = 0)

        assertEquals(Status.Failed, result.status)
        assertEquals(3, result.stepResults.size)
        assertEquals(listOf(Status.Failed, Status.Skipped, Status.Skipped), result.stepResults.map { it.status })
    }

    @Test
    fun `an optional step that fails does not stop the run`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/present")))
        val case = numbered(
            tapStep(Selector(resourceId = "com.shop:id/missing"), fallback = null).copy(isOptional = true),
            tapStep(Selector(resourceId = "com.shop:id/present")),
        )

        val result = run(case, trees, FakeGestures(), timeoutMs = 0)

        assertEquals(listOf(Status.Failed, Status.Passed), result.stepResults.map { it.status })
    }

    @Test
    fun `a fresh-launch case fails when the app never comes to the foreground`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/checkout")), foreground = "com.replay.app")
        val case = case(tapStep(Selector(resourceId = "com.shop:id/checkout")))
            .copy(precondition = Precondition.FreshLaunch)

        val result = run(case, trees, FakeGestures(), launchTimeoutMs = 0)

        assertEquals(Status.Failed, result.status)
        val error = result.stepResults.first().error
        assertTrue(error is StepError.AppNotForeground)
        assertEquals("com.replay.app", (error as StepError.AppNotForeground).actual)
    }

    @Test
    fun `a sensitive step fails clearly when the vault has no such entry, rather than typing nothing`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/password")))
        val gestures = FakeGestures()
        val step = Step(
            index = 1,
            action = Action.SensitiveInput(vaultRef = "missing_entry"),
            selector = Selector(resourceId = "com.shop:id/password"),
            waitStrategy = WaitStrategy.Settle(quietMs = 0, timeoutMs = 0),
        )

        val result = run(case(step), trees, gestures, vault = EmptyVault)

        assertEquals(Status.Failed, result.status)
        assertTrue(result.stepResults.last().error?.message?.contains("missing_entry") == true)
        assertTrue("nothing should have been typed", gestures.typed.isEmpty())
    }

    @Test
    fun `progress is published to the repository as the run goes, not only at the end`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/checkout")))
        val runs = RecordingRunRepository()

        run(
            case(tapStep(Selector(resourceId = "com.shop:id/checkout"))),
            trees,
            FakeGestures(),
            runs = runs,
        )

        // The progress screen is a plain observer of the repository, so a run that only saved its
        // verdict would leave that screen blank for the whole run.
        assertTrue("saved ${runs.saved.size} times", runs.saved.size > 2)
        assertTrue(runs.saved.any { it.status == Status.Running })
        assertEquals(Status.Passed, runs.saved.last().status)
    }

    @Test
    fun `assert-absent passes when the element is gone and does not wait out the timeout`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/other")))
        val step = Step(
            index = 1,
            action = Action.Assert(com.replay.domain.model.Assertion.ElementAbsent(timeoutMs = 60_000)),
            selector = Selector(resourceId = "com.shop:id/spinner"),
            waitStrategy = WaitStrategy.Settle(quietMs = 0, timeoutMs = 0),
        )

        val result = run(case(step), trees, FakeGestures())

        assertEquals(Status.Passed, result.status)
        // One capture, not sixty seconds of polling for something expected to be missing.
        assertEquals(1, trees.captures)
    }

    @Test
    fun `a key press needs no element and passes on its own`() = runTest {
        val trees = FakeTrees(tree(button(id = "com.shop:id/anything")))
        val gestures = FakeGestures()
        val step = Step(
            index = 1,
            action = Action.KeyPress(DeviceKey.Back),
            waitStrategy = WaitStrategy.Settle(quietMs = 0, timeoutMs = 0),
        )

        val result = run(case(step), trees, gestures)

        assertEquals(Status.Passed, result.status)
        assertEquals(listOf(DeviceKey.Back), gestures.keys)
    }

    // ─────────────────────────── harness ───────────────────────────

    private suspend fun run(
        case: TestCase,
        trees: FakeTrees,
        gestures: FakeGestures,
        runs: RunRepository = RecordingRunRepository(),
        vault: CredentialVault = EmptyVault,
        timeoutMs: Long = 0,
        launchTimeoutMs: Long = 0,
    ): RunResult {
        // Timeouts are driven to zero so the tests exercise the decisions, not the waiting.
        val prepared = case.copy(
            steps = case.steps.map {
                if (it.waitStrategy is WaitStrategy.Settle) {
                    it.copy(waitStrategy = WaitStrategy.Settle(quietMs = 0, timeoutMs = timeoutMs))
                } else {
                    it
                }
            },
        )
        var now = 0L
        return RunCase(
            trees = trees,
            gestures = gestures,
            runs = runs,
            vault = vault,
            resolve = ResolveSelector(),
            // A clock that always moves forward makes every deadline expire on its second check,
            // so a "not found" test finishes instantly instead of waiting a real five seconds.
            clock = { now += (launchTimeoutMs + timeoutMs + 1); now },
        )(prepared, device, RunId("run-1"), sequence = 1)
    }

    /**
     * A case whose steps carry their real positions. [RunCase] identifies a step by its index — that
     * is how it knows which ones a failure skipped — and the recorder guarantees indices are
     * positions, so a fixture that leaves them all at 1 is testing something that cannot happen.
     */
    private fun numbered(vararg steps: Step) =
        case(*steps.mapIndexed { position, step -> step.copy(index = position + 1) }.toTypedArray())

    private fun case(vararg steps: Step) = TestCase(
        id = CaseId("case-1"),
        name = "Checkout",
        target = AppRef("com.shop", "Shop"),
        precondition = Precondition.Continue,
        steps = steps.toList(),
        recordedOn = device,
    )

    private fun tapStep(selector: Selector, fallback: Point? = Point(540, 1260)) = Step(
        index = 1,
        action = Action.Tap,
        selector = selector,
        fallbackCoords = fallback,
        waitStrategy = WaitStrategy.Settle(quietMs = 0, timeoutMs = 0),
    )

    private fun button(id: String? = null, text: String? = null, desc: String? = null) = UiNode(
        className = "android.widget.Button",
        resourceId = id,
        contentDesc = desc,
        text = text,
        bounds = Bounds(108, 1200, 972, 1320),
        isClickable = true,
    )

    private fun tree(vararg children: UiNode) = UiTree(
        root = UiNode("android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400), children = children.toList()),
        packageName = "com.shop",
        capturedAtEpochMs = 0,
        screenWidthPx = 1080,
        screenHeightPx = 2400,
    )

    private val device = DeviceProfile("Pixel", "A15", 1080, 2400, 440, "en-GB")

    private class FakeTrees(
        private val tree: UiTree,
        private val foreground: String = "com.shop",
        override val isConnected: Boolean = true,
    ) : UiTreeSource {
        var captures = 0
            private set

        override fun observeConnected(): Flow<Boolean> = flowOf(isConnected)
        override suspend fun capture(): UiTree = tree.also { captures++ }
        override fun observeInteractions(): Flow<ObservedInteraction> = emptyFlow()
        override suspend fun awaitSettle(quietMs: Long, timeoutMs: Long) = true
        override suspend fun currentPackage(): String = foreground
    }

    private class FakeGestures(
        private val outcome: GestureOutcome = GestureOutcome.Completed,
    ) : GesturePort {
        val taps = mutableListOf<Point>()
        val typed = mutableListOf<String>()
        val keys = mutableListOf<DeviceKey>()

        override suspend fun tap(point: Point) = outcome.also { taps += point }
        override suspend fun longPress(point: Point, durationMs: Long) = outcome.also { taps += point }
        override suspend fun swipe(from: Point, to: Point, durationMs: Long, fling: Boolean) = outcome
        override suspend fun typeText(text: String) = outcome.also { typed += text }
        override suspend fun pressKey(key: DeviceKey) = outcome.also { keys += key }
        override suspend fun launchApp(packageName: String) = outcome
    }

    private class RecordingRunRepository : RunRepository {
        val saved = mutableListOf<RunResult>()
        private val flow = MutableStateFlow<RunResult?>(null)

        override fun observeRuns(): Flow<List<RunResult>> = flow.map { listOfNotNull(it) }
        override fun observeRun(id: RunId): Flow<RunResult?> = flow
        override fun observeLatestRunFor(caseId: CaseId): Flow<RunResult?> = flow
        override suspend fun save(result: RunResult) {
            saved += result
            flow.value = result
        }
    }

    private object EmptyVault : CredentialVault {
        override fun observeEntryNames(): Flow<List<String>> = flowOf(emptyList())
        override suspend fun resolve(name: String): String? = null
        override suspend fun put(name: String, value: String) = Unit
        override suspend fun rename(from: String, to: String) = Unit
        override suspend fun delete(name: String) = Unit
    }
}
