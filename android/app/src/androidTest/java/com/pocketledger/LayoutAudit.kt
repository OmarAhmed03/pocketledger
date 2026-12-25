package com.pocketledger

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow

/**
 * Finds what a person would call broken: text cut off by its box, text pushed
 * outside its parent, and controls too small to tap. Works on whatever is on screen.
 */
object LayoutAudit {
    /**
     * What is wrong with one laid-out text, or null. Uses the measured lines:
     * hasVisualOverflow alone also fires on text that fits, after a color-only change.
     */
    fun flaw(r: TextLayoutResult): String? {
        val text = r.layoutInput.text.text
        if (text.isBlank()) return null
        val last = r.lineCount - 1
        // Lines dropped or cut below the box. A long title shortened with "…" is fine; a short label is not.
        if (r.didOverflowHeight) return if (r.layoutInput.overflow == TextOverflow.Ellipsis && text.length > 24) null else "text cut off"
        if ((0..last).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1.5f }) return "line wider than its box"
        if (r.multiParagraph.height > r.size.height + 1.5f) return "text taller than its box"
        if (r.isLineEllipsized(last)) return if (text.length <= 24) "short label shortened" else null
        if (r.getLineEnd(last, visibleEnd = true) < text.trimEnd().length) return "last words missing"
        for (i in 0 until last) {
            val end = r.getLineEnd(i)
            if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return "word split across lines"
        }
        return null
    }

    /** Raw measurements of every text on screen, for when a check needs explaining. */
    fun dump(rule: ComposeTestRule): String = buildString {
        fun walk(n: SemanticsNode) {
            val out = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            out.firstOrNull()?.let { appendLine("\"${it.layoutInput.text}\" node ${n.size} box ${it.size} text ${it.multiParagraph.width}x${it.multiParagraph.height} lines ${it.lineCount} h=${it.didOverflowHeight} limits ${it.layoutInput.constraints}") }
            n.children.forEach(::walk)
        }
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
    }

    fun run(rule: ComposeTestRule, screen: String): Set<String> {
        rule.waitForIdle()
        val density = rule.density.density
        val problems = linkedSetOf<String>()
        fun name(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
            ?: n.children.firstNotNullOfOrNull { name(it).ifBlank { null } } ?: "").take(50)

        fun text(n: SemanticsNode) {
            val editable = n.config.getOrNull(SemanticsActions.SetText) != null
            val out = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            val r = out.firstOrNull()
            if (r != null && !editable && n.size.width > 0) {
                flaw(r)?.let { problems += "$screen: $it: \"${name(n)}\"" }
                val visible = n.boundsInRoot.width
                if (visible > 0 && n.size.width - visible > 2) problems += "$screen: text runs outside its box: \"${name(n)}\""
            }
            n.children.forEach(::text)
        }
        fun tap(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsActions.OnClick) != null) {
                val w = n.size.width / density; val h = n.size.height / density
                if (w > 0 && (w < 36 || h < 32)) problems += "$screen: small button ${w.toInt()}x${h.toInt()}dp: \"${name(n)}\""
                if (name(n).isBlank()) problems += "$screen: button with no label"
            }
            n.children.forEach(::tap)
        }
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::text)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach(::tap)
        return problems
    }
}
