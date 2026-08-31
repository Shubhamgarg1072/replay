package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.FindingKind
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a crawl can notice without a model.
 *
 * Half of these tests are about **not** firing. A findings report is read by someone deciding what to
 * investigate, and a list padded with false positives is one they stop reading — at which point the
 * real findings are lost too.
 */
class FindScreenProblemsTest {

    private val find = FindScreenProblems()

    // ─────────────────────────── blank ───────────────────────────

    @Test
    fun `a screen with nothing to read and nothing to press is reported`() {
        assertTrue(FindingKind.BlankScreen in find(screen(node())))
    }

    @Test
    fun `a toolbar of icons is not blank`() {
        // No text at all, but plenty to do. This is most of RestroPOS.
        assertTrue(FindingKind.BlankScreen !in find(screen(node(clickable = true), node(clickable = true))))
    }

    @Test
    fun `an article is not blank`() {
        assertTrue(FindingKind.BlankScreen !in find(screen(node(text = "Terms of service"))))
    }

    // ─────────────────────────── errors ───────────────────────────

    @Test
    fun `an error dialog with a way to dismiss it is reported`() {
        val found = find(screen(node(text = "Something went wrong"), node(text = "OK", clickable = true)))

        assertTrue(FindingKind.ErrorDialog in found)
    }

    @Test
    fun `the word error on an ordinary screen is not an error dialog`() {
        // A settings row called "Error reporting" is a working screen. Requiring an acknowledge
        // control is what separates a failure being shown from a word being used.
        val found = find(screen(node(text = "Error reporting"), node(text = "Notifications")))

        assertTrue(FindingKind.ErrorDialog !in found)
    }

    @Test
    fun `a dismiss button with no complaint is not an error`() {
        assertTrue(FindingKind.ErrorDialog !in find(screen(node(text = "Choose your size"), node(text = "Close"))))
    }

    @Test
    fun `the offline dialog this app really shows is reported`() {
        // Taken from RestroPOS, which put this up mid-session during recording.
        val found = find(
            screen(
                node(text = "You're offline"),
                node(text = "Check your connection and try again."),
                node(text = "OK", clickable = true),
            ),
        )

        assertTrue(FindingKind.ErrorDialog in found)
    }

    // ─────────────────────────── placeholders ───────────────────────────

    @Test
    fun `text that should never have shipped is reported`() {
        listOf("TODO", "Lorem ipsum dolor sit amet", "Hello %s", "undefined", "null").forEach {
            assertTrue("\"$it\" should be flagged", FindingKind.PlaceholderText in find(screen(node(text = it))))
        }
    }

    @Test
    fun `a word that merely contains a placeholder is not one`() {
        // "annulled" contains "null". A report that says otherwise trains people to ignore it.
        listOf("annulled", "Nullify order", "Todoist", "Placeholders explained").forEach {
            assertTrue("\"$it\" should not be flagged", FindingKind.PlaceholderText !in find(screen(node(text = it))))
        }
    }

    // ─────────────────────────── the real corpus ───────────────────────────

    @Test
    fun `no rule fires on any healthy screen in the corpus`() {
        // The strongest false-positive test available: four screens captured from running apps, none
        // of which was broken. Anything reported here is noise by definition.
        val noise = FixtureTrees.all().flatMap { tree -> find(tree).map { tree.packageName to it } }

        assertEquals(emptyList<Pair<String, FindingKind>>(), noise)
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private fun node(text: String? = null, clickable: Boolean = false) = UiNode(
        className = "android.widget.TextView",
        text = text,
        bounds = Bounds(0, 0, 100, 40),
        isClickable = clickable,
    )

    private fun screen(vararg children: UiNode) = UiTree(
        root = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1080, 1920),
            children = children.toList(),
        ),
        packageName = "com.shop",
        capturedAtEpochMs = 0,
        screenWidthPx = 1080,
        screenHeightPx = 1920,
    )
}
