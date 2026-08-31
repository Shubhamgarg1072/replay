package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The crawler's contract, exercised against the real corpus with no device.
 *
 * The guardrail tests come first because they are the ones that matter most: the app under test is a
 * point-of-sale system, and everything else in M8 can be got wrong and retried.
 */
class CrawlerTest {

    private val pos = "com.adr.assisted"

    // ─────────────────────────── guardrails ───────────────────────────

    @Test
    fun `the crawler refuses anything that spends money or destroys data`() {
        val rails = CrawlGuardrails(targetPackage = pos)
        val dangerous = listOf(
            "Pay", "PAY NOW", "Refund", "Void", "Checkout", "Place Order",
            "Delete", "Clear all", "Logout", "Sign out", "Print receipt", "Submit",
        )

        val allowed = dangerous.filter { rails.allows(button(it)) is CrawlGuardrails.Verdict.Allowed }

        assertEquals(emptyList<String>(), allowed)
    }

    @Test
    fun `the deny list matches a resource id as readily as a label`() {
        // An icon-only control has no text at all — which is exactly the 10% M7 exists for, and
        // exactly the kind of button a crawler must not press blind.
        val rails = CrawlGuardrails(targetPackage = pos)
        val byId = UiNode(className = "android.widget.ImageView", resourceId = "com.shop:id/btn_pay", bounds = box)

        assertTrue(rails.allows(byId) is CrawlGuardrails.Verdict.Denied)
    }

    @Test
    fun `ordinary controls are still allowed, or the crawl explores nothing`() {
        val rails = CrawlGuardrails(targetPackage = pos)
        val ordinary = listOf("Pickup", "DineIn", "+ Add", "Signature", "Drinks", "Search menu", "Back")

        val denied = ordinary.filter { rails.allows(button(it)) is CrawlGuardrails.Verdict.Denied }

        assertEquals(emptyList<String>(), denied)
    }

    @Test
    fun `a refused element is reported rather than silently dropped`() {
        // "We did not test the payment button" has to be sayable, or the report overstates coverage.
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val tree = screen(button("Pay"), button("Add item"))

        crawler.next(tree)

        val skipped = crawler.progress().skipped
        assertEquals(1, skipped.size)
        assertTrue(skipped.single().because.contains("destructive"))
    }

    @Test
    fun `leaving the app is detected rather than crawled`() {
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val elsewhere = screen(button("Wi-Fi")).copy(packageName = "com.android.settings")

        assertTrue(crawler.next(elsewhere) is CrawlDecision.LeftTheApp)
    }

    // ─────────────────────────── the walk ───────────────────────────

    @Test
    fun `a crawl of one screen presses each element once and then reports it exhausted`() {
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val tree = screen(button("Pickup"), button("DineIn"), button("Back"))

        val pressed = generateSequence { crawler.next(tree) }
            .takeWhile { it is CrawlDecision.Press }
            .map { (it as CrawlDecision.Press).element.text }
            .toList()

        assertEquals(listOf("Pickup", "DineIn", "Back"), pressed)
        assertTrue(crawler.next(tree) is CrawlDecision.Exhausted)
    }

    @Test
    fun `a crawl terminates on a real screen rather than pressing forever`() {
        // The failure that makes a crawler useless: never finishing. Run it against the densest real
        // screen in the corpus, 22 clickable elements, and it must run dry.
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val tree = FixtureTrees.menuSignature().copy(packageName = pos)

        var decisions = 0
        while (crawler.next(tree) is CrawlDecision.Press && decisions < 1_000) decisions++

        assertTrue("crawler pressed $decisions times without running dry", decisions < 1_000)
        assertTrue("crawler should have pressed something", decisions > 0)
    }

    @Test
    fun `the step budget stops a crawl that would otherwise keep going`() {
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos), CrawlBudget(maxSteps = 3))
        val tree = FixtureTrees.menuSignature().copy(packageName = pos)

        repeat(3) { assertTrue(crawler.next(tree) is CrawlDecision.Press) }

        assertTrue(crawler.next(tree) is CrawlDecision.Finished)
    }

    @Test
    fun `identical rows are treated as different elements`() {
        // Six "+ Add" buttons on the menu are six things to press, not one. If the crawler keys on
        // the label alone it explores one row and calls the screen done.
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val tree = screen(
            button("+ Add", at = Bounds(0, 0, 100, 60)),
            button("+ Add", at = Bounds(0, 200, 100, 260)),
        )

        assertTrue(crawler.next(tree) is CrawlDecision.Press)
        assertTrue(crawler.next(tree) is CrawlDecision.Press)
        assertTrue(crawler.next(tree) is CrawlDecision.Exhausted)
    }

    // ─────────────────────────── findings that need no model ───────────────────────────

    @Test
    fun `a control that changes nothing is observable without a model`() {
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val tree = screen(button("Pickup"))
        val before = tree.signature()

        assertEquals(CrawlObservation.NothingHappened, crawler.observe(before, tree))
    }

    @Test
    fun `a control that opens a new screen is observable without a model`() {
        val crawler = Crawler(CrawlGuardrails(targetPackage = pos))
        val before = screen(button("Pickup")).signature()
        val after = FixtureTrees.menuSignature().copy(packageName = pos)

        assertEquals(CrawlObservation.Moved, crawler.observe(before, after))
    }

    // ─────────────────────────── screen identity ───────────────────────────

    @Test
    fun `the same screen signs the same twice`() {
        assertEquals(FixtureTrees.menuSignature().signature(), FixtureTrees.menuSignature().signature())
    }

    @Test
    fun `different screens sign differently`() {
        val all = FixtureTrees.all().map { it.signature() }.toSet()
        assertEquals(FixtureTrees.all().size, all.size)
    }

    @Test
    fun `a download in progress does not re-sign the screen several times a second`() {
        // Spike 5: a 25-step crawl reported 25 distinct screens, three times what the app has,
        // because a row reading "22.5 MB of 2.6 GB · 2.0 MB/s" is a *clickable* element and its
        // label ticks. A crawler that thinks it is somewhere new every second never revisits
        // anything and never finishes exploring.
        val a = screen(button("22.5 MB of 2.6 GB · 2.0 MB/s"))
        val b = screen(button("48.1 MB of 2.6 GB · 1.7 MB/s"))

        assertEquals(a.signature(), b.signature())
    }

    @Test
    fun `two genuinely different models are still different screens`() {
        assertNotEquals(screen(button("Gemma-4-E2B-it")).signature(), screen(button("Gemma-4-E4B-it")).signature())
    }

    @Test
    fun `a signature ignores what changes on a screen that has not changed`() {
        // Prices, counts and clocks tick without the screen becoming a different screen. If they
        // counted, every tick would look like a new state and the crawl would never terminate.
        val tree = FixtureTrees.menuSignature().copy(packageName = pos)
        val repriced = tree.copy(
            root = tree.root.mapAll { node ->
                if (node.text?.endsWith("AED") == true && !node.isClickable) node.copy(text = "99.00 AED") else node
            },
        )

        assertEquals(tree.signature(), repriced.signature())
    }

    @Test
    fun `a signature notices when the controls change`() {
        val tree = FixtureTrees.selectOrderMode().copy(packageName = pos)
        val renamed = tree.copy(root = tree.root.mapAll { if (it.contentDesc == "Back") it.copy(contentDesc = "Close") else it })

        assertNotEquals(tree.signature(), renamed.signature())
    }

    @Test
    fun `two Compose screens with the same layout but different cards are different states`() {
        // The case that makes or breaks a crawl of this app: its clickable cards carry no label of
        // their own, so a signature built on structure alone would collide them into one state and
        // the crawler would call the app explored after one screen.
        val tree = FixtureTrees.selectOrderMode().copy(packageName = pos)
        val other = tree.copy(
            root = tree.root.mapAll {
                when (it.text) {
                    "Pickup" -> it.copy(text = "Delivery")
                    "DineIn" -> it.copy(text = "Takeaway")
                    else -> it
                }
            },
        )

        assertNotEquals(tree.signature(), other.signature())
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private val box = Bounds(0, 0, 100, 60)

    private fun button(label: String, at: Bounds = box) =
        UiNode(className = "android.widget.Button", text = label, bounds = at, isClickable = true)

    private fun screen(vararg children: UiNode) = UiTree(
        root = UiNode(className = "android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 1920), children = children.toList()),
        packageName = pos,
        capturedAtEpochMs = 0,
        screenWidthPx = 1080,
        screenHeightPx = 1920,
    )
}

private fun UiNode.mapAll(f: (UiNode) -> UiNode): UiNode =
    f(this).let { it.copy(children = it.children.map { child -> child.mapAll(f) }) }
