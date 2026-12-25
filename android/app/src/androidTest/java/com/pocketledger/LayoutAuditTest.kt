package com.pocketledger

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.ui.PocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The checker itself: it must catch planted mistakes and stay quiet on good layouts. */
class LayoutAuditTest {
    @get:Rule val rule = createComposeRule()

    @Test fun catchesPlantedMistakes() {
        rule.setContent { PocketTheme("light", "en") {
            Column {
                Text("One line that cannot possibly fit", maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = Modifier.width(60.dp))
                Text("Several words that need many lines", modifier = Modifier.width(80.dp).height(18.dp))
                Text("Settings", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(30.dp))
                TextButton(onClick = {}, modifier = Modifier.size(20.dp)) { Text("x") }
            }
        } }
        val found = LayoutAudit.run(rule, "t").joinToString("\n")
        listOf("One line that", "Several words", "Settings", "small button").forEach { assertTrue("missed: $it in\n$found\n${LayoutAudit.dump(rule)}", it in found) }
    }

    @Test fun quietOnGoodLayouts() {
        rule.setContent { PocketTheme("light", "en") { Column(Modifier.width(300.dp)) {
            Text("Fits"); Text("A longer sentence that simply wraps onto a second line without any trouble at all")
            TextButton(onClick = {}) { Text("Save") } } } }
        assertEquals(emptySet<String>(), LayoutAudit.run(rule, "t"))
    }
}
