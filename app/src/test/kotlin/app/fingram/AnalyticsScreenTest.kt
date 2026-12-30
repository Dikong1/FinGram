package app.fingram

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.fingram.data.ThemeMode
import app.fingram.data.ThemeSettings
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalyticsScreenTest : AppTest() {
    private fun text(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { it.text }.replace('\u00A0', ' ')

    private fun waitFor(tag: String, expected: String) {
        try {
            rule.waitUntil(10_000) { text(tag) == expected }
        } catch (e: Throwable) {
            assertEquals(expected, text(tag))
            throw e
        }
    }

    private fun TouchInjectionScope.tapBar(index: Int) {
        val gutter = 36.dp.toPx()
        click(Offset(gutter + (width - gutter) * (index + 0.5f) / 12, height / 2f))
    }

    @Test fun changesByPeriodAndCategory() {
        // All on the 1st, so that they count in every comparison, whatever today's date is.
        fun first(monthsAgo: Long): LocalDate = today.withDayOfMonth(1).minusMonths(monthsAgo)
        val groceries = listOf(90, 60, 75, 80, 72, 95, 88, 60, 70, 65, 82, 78)
        val entries = groceries.flatMapIndexed { i, amount ->
            listOf(
                entry("g$i", amount * 1_000L, "groceries", first(i.toLong())),
                entry("t$i", 20_000L + i * 1_000, "transport", first(i.toLong())),
                entry("s$i", if (i < 3) 450_000 else 400_000, "salary", first(i.toLong()), income = true),
            )
        }
        seed(*entries.toTypedArray(), entry("r", 10_000, "groceries", first(0)).copy(refundOf = "g0"))
        waitText("Transport")
        rule.onNodeWithContentDescription("Analytics").performClick()
        waitText("Compared with")

        // 80 000 + 20 000 against 60 000 + 21 000.
        waitFor("amount-EXPENSE", "100 000 ₸")
        waitFor("change-EXPENSE", "▲ +19 000 ₸ (+23%)")
        waitFor("change-INCOME", "No change")
        shot("analytics")

        rule.onNodeWithText("Biggest changes by category").performScrollTo()
        shot("analytics-changes")
        rule.onNodeWithText("🛒 Groceries").performScrollTo().performClick()
        waitFor("amount-EXPENSE", "80 000 ₸")
        waitFor("change-EXPENSE", "▲ +20 000 ₸ (+33%)")

        // The second to last bar is last month.
        rule.onNodeWithTag("chart-EXPENSE").performTouchInput {
            tapBar(10)
        }
        waitFor("change-EXPENSE", "▼ −15 000 ₸ (−20%)")
        rule.onNodeWithText("Show numbers").performScrollTo().performClick()
        shot("analytics-category")

        // Before the first entry there is nothing to compare with, and so no percentage.
        rule.onNodeWithTag("chart-EXPENSE").performScrollTo().performTouchInput {
            tapBar(0)
        }
        waitFor("change-EXPENSE", "▲ +78 000 ₸")

        rule.onNodeWithText("Year").performScrollTo().performClick()
        shot("analytics-year")
        rule.onNodeWithText("Day").performClick()
        shot("analytics-day")
        rule.onNodeWithText("Month").performClick()
        rule.onNode(hasText("🛒 Groceries") and isSelectable()).performClick()
        rule.onNodeWithText("All categories").performClick()
        rule.runOnUiThread { (rule.activity.application as FinGramApp).repository.setTheme(ThemeSettings(ThemeMode.DARK, true)) }
        repeat(11) { rule.onNodeWithContentDescription("Next").performClick() }
        waitFor("change-EXPENSE", "▲ +19 000 ₸ (+23%)")
        shot("analytics-amoled")
        rule.runOnUiThread { (rule.activity.application as FinGramApp).repository.setTheme(ThemeSettings(ThemeMode.DARK)) }
        shot("analytics-dark")
    }
}
