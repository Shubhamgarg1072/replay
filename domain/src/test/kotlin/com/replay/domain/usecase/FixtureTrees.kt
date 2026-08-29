package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The fixture corpus: real node trees, captured from apps actually running on a device.
 *
 * **Why these are not hand-written.** Every fixture written by hand encodes what the author
 * *believed* a tree looks like, and the belief this project was built on was wrong in the way that
 * mattered most — the plan assumed clickable elements carry identifiers, and in the app the user
 * actually tests **77% of them carry none of the three** and not one carries a resource id. A
 * hand-written fixture would have had ids on the buttons, every test would have passed, and the
 * recorder would still have saved empty cases.
 *
 * So the corpus is captured instead: `uiautomator dump` from the running app, converted to the same
 * shape [com.replay.domain.model.UiTree] takes, committed under `src/test/resources/fixtures`.
 *
 * **Two strings are redacted.** The signed-in cashier's name and the store identifier were real, and
 * these fixtures live in a public repository; they are replaced with placeholders of about the same
 * length. Nothing any test asserts on is affected — the corpus exists for the tree's *shape* and for
 * which nodes carry an identifier at all, never for what a particular label says. Redact anything
 * personal before adding a capture here.
 */
object FixtureTrees {

    /** RestroPOS login: Compose, no resource id anywhere, every label on a child of the control. */
    fun cashierLogin(): UiTree = load("restropos_cashier_login")

    /** RestroPOS: two anonymous clickable cards, each named only by a descendant. */
    fun selectOrderMode(): UiTree = load("restropos_select_order_mode")

    /** RestroPOS menu grid: the densest real screen, 83 nodes and 22 clickable. */
    fun menuSignature(): UiTree = load("restropos_menu_signature")

    /** Android Settings: classic XML, for contrast — this is the tree the plan assumed. */
    fun settings(): UiTree = load("settings_classic_xml")

    fun all(): List<UiTree> = listOf(cashierLogin(), selectOrderMode(), menuSignature(), settings())

    private fun load(name: String): UiTree {
        val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/$name.json")) {
            "Missing fixture $name.json"
        }
        val root = Json.parseToJsonElement(stream.bufferedReader().readText()).jsonObject
        return UiTree(
            root = root.getValue("root").jsonObject.toNode(),
            packageName = root.str("packageName").orEmpty(),
            capturedAtEpochMs = 0L,
            screenWidthPx = root.int("screenWidthPx"),
            screenHeightPx = root.int("screenHeightPx"),
        )
    }

    private fun JsonObject.toNode(): UiNode {
        val bounds = getValue("bounds").jsonObject
        return UiNode(
            className = str("className").orEmpty(),
            resourceId = str("resourceId"),
            contentDesc = str("contentDesc"),
            text = str("text"),
            bounds = Bounds(
                left = bounds.int("left"),
                top = bounds.int("top"),
                right = bounds.int("right"),
                bottom = bounds.int("bottom"),
            ),
            isClickable = bool("isClickable"),
            isScrollable = bool("isScrollable"),
            isEditable = bool("isEditable"),
            isPassword = bool("isPassword"),
            children = this["children"]?.jsonArray.orEmpty().map { it.jsonObject.toNode() },
        )
    }

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull()
    private fun JsonObject.int(key: String): Int = this[key]?.jsonPrimitive?.int ?: 0
    private fun JsonObject.bool(key: String): Boolean = this[key]?.jsonPrimitive?.boolean ?: false
}

/** The converter omits absent fields entirely rather than writing nulls, so absence is normal. */
private fun kotlinx.serialization.json.JsonPrimitive.contentOrNull(): String? =
    content.takeIf { it.isNotEmpty() && it != "null" }

/** Every node in a tree, for the corpus-wide assertions. */
fun UiTree.allNodes(): List<UiNode> = root.walk().toList()
