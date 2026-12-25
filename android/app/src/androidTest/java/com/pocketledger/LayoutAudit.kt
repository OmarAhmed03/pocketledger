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
                val ellipsis = r.layoutInput.overflow == TextOverflow.Ellipsis
                if (r.hasVisualOverflow && !ellipsis) problems += "$screen: text cut off: \"${name(n)}\" box ${r.size} text ${r.multiParagraph.width}x${r.multiParagraph.height} " +
                    "lines ${r.lineCount} w=${r.didOverflowWidth} h=${r.didOverflowHeight} limits ${r.layoutInput.constraints}"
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
