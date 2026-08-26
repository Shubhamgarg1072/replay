package com.replay.domain.sample

import com.replay.domain.model.Action
import com.replay.domain.model.AppRef
import com.replay.domain.model.Assertion
import com.replay.domain.model.CaseId
import com.replay.domain.model.CaseRunResult
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.Point
import com.replay.domain.model.Precondition
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Selector
import com.replay.domain.model.Status
import com.replay.domain.model.Step
import com.replay.domain.model.StepError
import com.replay.domain.model.StepResult
import com.replay.domain.model.Suite
import com.replay.domain.model.SuiteId
import com.replay.domain.model.TestCase
import com.replay.domain.model.WaitStrategy

/**
 * The corpus the canvas was drawn against.
 *
 * It seeds Compose previews, so a screen looks the same in the preview pane, in a screenshot test
 * and on a device. It is fixture data, not production content.
 *
 * As of M1 nothing at runtime reads it: Room replaced the in-memory repositories, and a fresh
 * install now starts genuinely empty rather than pre-populated with someone else's cases. It is
 * kept for previews and for M6's screenshot tests, and is deliberately not wired into any
 * repository — seeding a QA tool with fake recordings would make "1 case" mean nothing.
 */
object SampleData {

    /**
     * Anchored to the current clock, not a fixed constant: the fixtures describe runs "4h ago" and
     * "yesterday", and a hardcoded epoch makes a seeded app read "52w ago" the moment the calendar
     * moves past it. Screen previews build their own literal UiState, so nothing depends on this
     * being stable.
     */
    val NOW_EPOCH_MS: Long = System.currentTimeMillis()

    val pixel7 = DeviceProfile(
        model = "Pixel 7",
        androidRelease = "A14",
        widthPx = 1080,
        heightPx = 2400,
        densityDpi = 420,
        locale = "en-GB",
    )

    val shopDemo = AppRef("com.shopdemo.android", "Shop Demo", "4.8.2", 2841)
    val shopDemoNext = AppRef("com.shopdemo.android", "Shop Demo", "4.9.0", 2903)
    val market = AppRef("com.market.mobile", "Market", "2.1.0", 210)
    val payLite = AppRef("com.paylite.wallet", "PayLite", "9.4", 940)
    val feed = AppRef("com.feed.reader", "Feed", "1.12.3", 1123)
    val tickets = AppRef("com.tickets.app", "Tickets", "3.0.1", 301)
    val notes = AppRef("com.notes.simple", "Notes", "5.5", 550)

    val installedApps = listOf(shopDemo, market, payLite, feed, tickets, notes)

    private fun byId(id: String, text: String? = null, className: String = "android.widget.TextView") =
        Selector(resourceId = "com.shopdemo.android:id/$id", text = text, className = className)

    private fun byText(text: String, className: String = "android.widget.TextView") =
        Selector(text = text, className = className)

    /** 28 steps across three screen groups — the case every screen in the canvas is built around. */
    val guestCheckoutSteps: List<Step> = buildList {
        add(Step(1, Action.Tap, byId("cart_button", "Cart", "android.widget.Button"), screenGroup = "Cart", waitStrategy = WaitStrategy.Fixed(400)))
        add(Step(2, Action.Swipe(Point(540, 1600), Point(540, 960), 260), fallbackCoords = Point(540, 1600), screenGroup = "Cart", waitStrategy = WaitStrategy.Fixed(300)))
        add(Step(3, Action.Assert(Assertion.ElementVisible()), byText("2 items"), screenGroup = "Cart"))
        add(Step(4, Action.Tap, byId("checkout_button", "Checkout", "android.widget.Button"), screenGroup = "Cart", waitStrategy = WaitStrategy.Fixed(900)))
        add(Step(5, Action.Tap, byId("checkout_continue_btn", "Continue to payment", "android.widget.Button"), screenGroup = "Checkout", waitStrategy = WaitStrategy.Fixed(1200)))
        add(Step(6, Action.TypeText("4242 4242 4242 4242"), byId("card_number_field", className = "android.widget.EditText"), screenGroup = "Checkout", waitStrategy = WaitStrategy.Fixed(200)))
        add(Step(7, Action.Tap, byId("save_card_switch", "Save card for later", "android.widget.Switch"), screenGroup = "Checkout", waitStrategy = WaitStrategy.Fixed(300)))
        add(Step(8, Action.TypeText("09/28"), byId("card_expiry_field", className = "android.widget.EditText"), screenGroup = "Checkout"))
        // isPassword on the node flagged this at capture; only the vault reference is stored.
        add(Step(9, Action.SensitiveInput("shopdemo_test_card_cvv"), byId("card_cvv_field", className = "android.widget.EditText"), screenGroup = "Checkout"))
        add(Step(10, Action.Tap, byText("Promo code"), screenGroup = "Checkout", isOptional = true))
        add(Step(11, Action.Assert(Assertion.TextMatches("$128.40")), byId("order_total", "$128.40"), screenGroup = "Checkout"))
        add(Step(12, Action.Swipe(Point(540, 1800), Point(540, 1320), 240), screenGroup = "Checkout"))
        add(Step(13, Action.Tap, byId("pay_now_button", "Pay now", "android.widget.Button"), screenGroup = "Payment", waitStrategy = WaitStrategy.Fixed(1800)))
        add(Step(14, Action.Assert(Assertion.ElementVisible()), byText("Order confirmed"), screenGroup = "Payment"))
        add(Step(15, Action.Tap, byText("View receipt"), screenGroup = "Payment"))
        add(Step(16, Action.Swipe(Point(540, 1700), Point(540, 1220), 240), screenGroup = "Payment"))
        (17..26).forEach { index ->
            add(Step(index, Action.Tap, byText("Receipt line $index"), screenGroup = "Payment"))
        }
        add(Step(27, Action.Assert(Assertion.ScreenshotMatches(com.replay.domain.model.ScreenshotRef("receipt.png"))), screenGroup = "Payment"))
        add(Step(28, Action.KeyPress(com.replay.domain.model.DeviceKey.Back), screenGroup = "Payment"))
    }

    val guestCheckout = TestCase(
        id = CaseId("case-guest-checkout"),
        name = "Guest checkout — card payment",
        tags = listOf("checkout", "smoke"),
        target = shopDemo,
        precondition = Precondition.FreshLaunch,
        steps = guestCheckoutSteps,
        recordedOn = pixel7,
        lastExportedAtEpochMs = NOW_EPOCH_MS - 6 * 24 * 60 * 60 * 1000L,
    )

    val addToCart = TestCase(
        id = CaseId("case-add-to-cart"),
        name = "Add to cart from search",
        tags = listOf("smoke"),
        target = shopDemo,
        steps = List(14) { Step(it + 1, Action.Tap, byText("Step ${it + 1}")) },
        recordedOn = pixel7,
    )

    val applyPromo = TestCase(
        id = CaseId("case-apply-promo"),
        name = "Apply promo code",
        tags = listOf("checkout"),
        target = shopDemo,
        steps = List(9) { Step(it + 1, Action.Tap, byText("Step ${it + 1}")) },
        recordedOn = pixel7,
    )

    val signIn = TestCase(
        id = CaseId("case-sign-in"),
        name = "Sign in with saved account",
        tags = listOf("smoke"),
        target = shopDemo,
        steps = List(11) { Step(it + 1, Action.Tap, byText("Step ${it + 1}")) },
        recordedOn = pixel7,
    )

    val wishlist = TestCase(
        id = CaseId("case-wishlist"),
        name = "Wishlist → cart handoff",
        target = shopDemo,
        steps = List(6) { Step(it + 1, Action.Tap, byText("Step ${it + 1}")) },
        recordedOn = pixel7,
    )

    val addressBook = TestCase(
        id = CaseId("case-address-book"),
        name = "Address book — edit default",
        tags = listOf("regression"),
        target = shopDemo,
        steps = List(19) { Step(it + 1, Action.Tap, byText("Step ${it + 1}")) },
        recordedOn = pixel7,
    )

    val sharedSetup = TestCase(
        id = CaseId("case-shared-setup"),
        name = "Shared setup — sign in",
        target = shopDemo,
        steps = List(6) { Step(it + 1, Action.Tap, byText("Setup ${it + 1}")) },
        recordedOn = pixel7,
    )

    val cases = listOf(guestCheckout, addToCart, applyPromo, signIn, wishlist, addressBook, sharedSetup)

    val nightlySmoke = Suite(
        id = SuiteId("suite-nightly-smoke"),
        name = "Nightly smoke",
        target = shopDemo,
        orderedCaseIds = listOf(addToCart.id, applyPromo.id, guestCheckout.id, signIn.id, wishlist.id, addressBook.id, sharedSetup.id),
        stopOnFailure = false,
        retries = 2,
        setupCaseId = sharedSetup.id,
        runSetupBetweenCases = true,
    )

    val paymentsRegression = Suite(
        id = SuiteId("suite-payments"),
        name = "Payments regression",
        target = shopDemo,
        orderedCaseIds = listOf(guestCheckout.id, applyPromo.id, addToCart.id, signIn.id, addressBook.id),
    )

    val releaseCandidate = Suite(
        id = SuiteId("suite-release"),
        name = "Release candidate",
        target = shopDemo,
        orderedCaseIds = List(12) { CaseId("case-rc-$it") },
    )

    val onboardingFlows = Suite(
        id = SuiteId("suite-onboarding"),
        name = "Onboarding flows",
        target = shopDemo,
        orderedCaseIds = listOf(signIn.id, addToCart.id, wishlist.id, applyPromo.id),
    )

    val suites = listOf(nightlySmoke, paymentsRegression, releaseCandidate, onboardingFlows)

    /** Run #184: the failing checkout run the report screen shows. */
    val run184 = RunResult(
        id = RunId("run-184"),
        sequence = 184,
        target = RunTarget.SingleCase(guestCheckout.id, guestCheckout.name),
        startedAtEpochMs = NOW_EPOCH_MS - 3 * 60 * 60 * 1000,
        durationMs = 72_000,
        device = pixel7,
        appUnderTest = shopDemoNext,
        status = Status.Failed,
        stepResults = buildList {
            (1..10).forEach {
                add(StepResult(it, "Step $it", Status.Passed, MatchStrategy.ByResourceId, 0.98f, 2_410))
            }
            add(
                StepResult(
                    stepIndex = 11,
                    description = "Tap “Save card for later”",
                    status = Status.Failed,
                    durationMs = 5_000,
                    attempts = 3,
                    error = StepError.ElementNotFound(
                        expected = byId("save_card_switch"),
                        closestMatch = Selector(resourceId = "com.shopdemo.android:id/remember_card", text = "Remember this card"),
                        closestConfidence = 0.71f,
                        closestNote = "renamed in 4.9.0",
                        timeoutMs = 5_000,
                    ),
                ),
            )
            add(StepResult(12, "Tap “Pay now”", Status.Healed, MatchStrategy.ByText, 0.74f, 1_800))
            (13..26).forEach {
                add(StepResult(it, "Step $it", Status.Passed, MatchStrategy.ByResourceId, 0.96f, 2_740))
            }
            add(
                StepResult(
                    stepIndex = 27,
                    description = "Assert receipt screenshot",
                    status = Status.Failed,
                    durationMs = 1_200,
                    error = StepError.ScreenshotMismatch(differencePercent = 6.4f, tolerancePercent = 2f),
                ),
            )
            add(StepResult(28, "Press Back", Status.Healed, MatchStrategy.ByCoordinates, 0.31f, 400))
        },
    )

    /** The in-flight suite run behind the progress screen and the ongoing notification. */
    val runningSuite = RunResult(
        id = RunId("run-185"),
        sequence = 185,
        target = RunTarget.WholeSuite(nightlySmoke.id, nightlySmoke.name),
        startedAtEpochMs = NOW_EPOCH_MS - 138_000,
        durationMs = 138_000,
        device = pixel7,
        appUnderTest = shopDemoNext,
        status = Status.Running,
        caseResults = listOf(
            CaseRunResult(addToCart.id, addToCart.name, Status.Passed, 38_000),
            CaseRunResult(applyPromo.id, applyPromo.name, Status.Passed, 24_000),
            CaseRunResult(guestCheckout.id, guestCheckout.name, Status.Running, 0),
            CaseRunResult(signIn.id, signIn.name, Status.Pending, 0),
            CaseRunResult(wishlist.id, wishlist.name, Status.Pending, 0),
            CaseRunResult(addressBook.id, addressBook.name, Status.Pending, 0),
            CaseRunResult(sharedSetup.id, sharedSetup.name, Status.Pending, 0),
        ),
        stepResults = buildList {
            (1..10).forEach { add(StepResult(it, "Step $it", Status.Passed, MatchStrategy.ByResourceId, 0.97f, 2_410)) }
            add(
                StepResult(
                    stepIndex = 11,
                    description = "Tap “Save card for later”",
                    status = Status.Failed,
                    durationMs = 5_000,
                    attempts = 3,
                    error = StepError.ElementNotFound(byId("save_card_switch"), timeoutMs = 5_000),
                ),
            )
            add(StepResult(12, "Tap “Pay now”", Status.Healed, MatchStrategy.ByText, 0.74f, 1_800))
            add(StepResult(13, "Assert “Order confirmed” visible", Status.Running, durationMs = 2_100))
            add(StepResult(14, "Tap “View receipt”", Status.Pending))
            add(StepResult(15, "Scroll down 480 px", Status.Pending))
            add(StepResult(16, "Assert receipt screenshot", Status.Pending))
        },
    )

    /**
     * One run per case so the seeded list reads like the canvas. Built from [lastRunByCase] so the
     * two cannot drift apart.
     */
    val perCaseRuns: List<RunResult> by lazy {
        lastRunByCase.entries.mapIndexed { index, (caseId, outcome) ->
            RunResult(
                id = RunId("run-seed-${'$'}{caseId.value}"),
                sequence = 170 + index,
                target = RunTarget.SingleCase(caseId, outcome.caseName),
                startedAtEpochMs = lastRunAtByCase[caseId] ?: (NOW_EPOCH_MS - 60 * 60 * 1000),
                durationMs = outcome.durationMs,
                device = pixel7,
                appUnderTest = shopDemo,
                status = outcome.status,
                stepResults = emptyList(),
            )
        }
    }

    /** Last-run status per case, as the cases list shows it. */
    val lastRunByCase: Map<CaseId, CaseRunResult> = mapOf(
        guestCheckout.id to CaseRunResult(guestCheckout.id, guestCheckout.name, Status.Failed, 72_000),
        addToCart.id to CaseRunResult(addToCart.id, addToCart.name, Status.Passed, 38_000),
        applyPromo.id to CaseRunResult(applyPromo.id, applyPromo.name, Status.Healed, 24_000),
        signIn.id to CaseRunResult(signIn.id, signIn.name, Status.Skipped, 0),
        addressBook.id to CaseRunResult(addressBook.id, addressBook.name, Status.Passed, 52_000),
    )

    val lastRunAtByCase: Map<CaseId, Long> = mapOf(
        guestCheckout.id to NOW_EPOCH_MS - 4 * 60 * 60 * 1000,
        addToCart.id to NOW_EPOCH_MS - 4 * 60 * 60 * 1000,
        applyPromo.id to NOW_EPOCH_MS - 26 * 60 * 60 * 1000,
        signIn.id to NOW_EPOCH_MS - 27 * 60 * 60 * 1000,
        wishlist.id to NOW_EPOCH_MS - 2 * 24 * 60 * 60 * 1000L,
        addressBook.id to NOW_EPOCH_MS - 3 * 24 * 60 * 60 * 1000L,
    )
}

/** Vault entry names a case may reference. Values live only on the device that owns them. */
val sampleVaultEntryNames = listOf(
    "shopdemo_test_card_cvv",
    "staging_admin_password",
    "qa_user_otp_seed",
)
