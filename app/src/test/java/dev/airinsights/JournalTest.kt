package dev.airinsights

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class JournalTest {
    private val today = LocalDate.of(2026, 1, 2)
    private val baseline = Snapshot().days(today, 480)

    @Test fun matchesFollowingMorningAndSkipsMissingReadingsIndependently() {
        val entries = (1L..10L).associate { today.minusDays(it) to (it % 2L == 1L) }
        val days = entries.map { (day, yes) ->
            val next = day.plusDays(1)
            next to baseline.getValue(next).copy(
                night = Night(500, if (yes) 440 else 400, 0, 0),
                recovery = if (yes) 60 else 70,
            )
        }.toMap()
        val complete = journalPatterns(today, entries, days)
        assertEquals(40, complete.sleep.difference)
        assertEquals(-10, complete.recovery.difference)
        val partial = days + (today to days.getValue(today).copy(recovery = null))
        val sparse = journalPatterns(today, entries, partial)
        assertEquals(40, sparse.sleep.difference)
        assertEquals(4, sparse.recovery.yes.size)
        assertNull(sparse.recovery.difference)
        val unknown = journalPatterns(today, entries - today.minusDays(2), days)
        assertEquals(4, unknown.sleep.no.size)
        assertNull(unknown.sleep.difference)
    }

    @Test fun ignoresTodayAndExpiredDaysAndNeverSubstitutesSessionForSleep() {
        val data = (-30L..1L).associate { i ->
            val date = today.plusDays(i)
            date to baseline.getValue(today).copy(
                date = date, night = Night(450, null, 0, 0), recovery = 0,
            )
        }
        val entries = listOf(0L, 1L, 28L, 29L).associate { today.minusDays(it) to true }
        val pattern = journalPatterns(today, entries, data)
        assertEquals(emptyList<Int>(), pattern.sleep.yes)
        assertEquals(listOf(0, 0), pattern.recovery.yes)
        assertTrue(pattern.recovery.no.isEmpty())
        assertNull(pattern.recovery.difference)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class JournalScreenTest {
    @get:Rule val ui = createComposeRule()

    private fun showJournal() {
        val today = LocalDate.of(2026, 1, 2)
        val days = Snapshot().days(today, 480)
        ui.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Journal(today, days)
                }
            }
        }
    }

    @Test fun goalsRespondToActualAnswersAndPreserveNeutralTracking() {
        showJournal()
        ui.onNodeWithContentDescription("Caffeine after 2 pm, Yes").performClick()
        ui.onNodeWithText("Goal No  ·  Off target").assertExists()
        ui.onNodeWithText("1 / 6 logged").assertExists()
        ui.onNodeWithText("0 on target").assertExists()
        ui.onNodeWithContentDescription("Caffeine after 2 pm, No").performClick()
        ui.onNodeWithText("Goal No  ·  On target").assertExists()
        ui.onNodeWithText("1 on target").assertExists()
        ui.onNodeWithContentDescription("Wind-down routine, Yes").performScrollTo().performClick()
        ui.onNodeWithText("2 on target").assertExists()
        ui.onAllNodesWithText("Caffeine after 2 pm")[0].performScrollTo().performClick()
        ui.onNodeWithText("Did you have caffeine", substring = true).assertExists()
        ui.onNodeWithContentDescription("Goal, Just track").performClick()
        ui.onNodeWithContentDescription("Actual, Yes").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Just track  ·  Logged").assertExists()
        ui.onNodeWithText("1 on target").assertExists()
        ui.onNodeWithText("2 / 6 logged").assertExists()
        ui.onNodeWithContentDescription("Caffeine after 2 pm, Skip").performClick()
        ui.onNodeWithText("1 skipped").assertExists()
        ui.onNodeWithText("1 / 6 logged").assertExists()
        ui.onNodeWithContentDescription("Caffeine after 2 pm, Skip").performClick()
        ui.onNodeWithText("0 skipped").assertExists()
    }

    @Test fun customHabitRuleAndTargetSurviveClosingAndClearingAnswers() {
        showJournal()
        ui.onNodeWithText("Edit habits").performClick()
        ui.onNodeWithText("Custom habit").performTextInput("Reading")
        ui.onNodeWithText("Add habit").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onAllNodesWithText("Reading")[0].performScrollTo().performClick()
        ui.onNodeWithText("What counts as Yes").performTextInput("Read ten pages")
        ui.onNodeWithContentDescription("Goal, Yes").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Actual, Yes").performScrollTo().performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Goal Yes  ·  On target").assertExists()
        ui.onAllNodesWithText("Reading")[0].performScrollTo().performClick()
        ui.onNodeWithText("Read ten pages").assertExists()
        ui.onNodeWithContentDescription("Goal, Yes").assertIsSelected()
        ui.onNodeWithText("Clear answer").performScrollTo().performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("0 / 7 logged").assertExists()
        ui.onNodeWithText("Clear journal").performScrollTo().performClick()
        ui.onNodeWithText("Clear all").performClick()
        ui.onNodeWithText("Reading").assertDoesNotExist()
        ui.onNodeWithText("0 / 6 logged").assertExists()
    }

    @Test fun responsesAreDateSpecificAndCanBeCleared() {
        showJournal()
        fun answer(value: String) = ui.onNodeWithContentDescription("Caffeine after 2 pm, $value")
        answer("Skip").assertIsNotSelected()
        answer("No").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("Earlier journal day").performClick()
        answer("Skip").assertIsNotSelected()
        answer("Yes").performClick().assertIsSelected()
        ui.onNodeWithText("1 / 28 days logged").assertExists()
        ui.onNodeWithContentDescription("Later journal day").performClick()
        answer("No").assertIsSelected()
        ui.onNodeWithContentDescription("Earlier journal day").performClick()
        answer("Skip").performClick().assertIsSelected()
        ui.onNodeWithText("0 / 28 days logged").assertExists()
    }
}
