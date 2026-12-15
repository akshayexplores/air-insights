package dev.airinsights

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class DashboardTest {
    @get:Rule val ui = createComposeRule()

    @Test fun widgetDeepLinkOpensScoreAndInfoWithoutChangingData() {
        val route = androidx.compose.runtime.mutableStateOf<String?>("SLEEP")
        ui.setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = dark)) {
                Dashboard(Snapshot(), LocalDate.of(2026, 12, 15), false, route.value, { route.value = null }) {}
            }
        }
        ui.onNodeWithContentDescription("Sleep score").assertIsDisplayed().performClick()
        ui.onNodeWithText("Stages must cover",substring = true).assertExists()
        ui.onNodeWithText("Close").performClick()
        ui.runOnIdle { route.value = "RECOVERY" }
        ui.onNodeWithText("Recovery signals").assertExists()
        ui.runOnIdle { route.value = "STRAIN" }
        ui.onNodeWithContentDescription("Strain estimate").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("AIR INSIGHTS").assertExists()
        ui.onNodeWithContentDescription("Readiness unavailable").assertExists()
        ui.onNodeWithText(" steps", substring = true).assertDoesNotExist()
        ui.runOnIdle { route.value = readinessRoute }
        ui.onNodeWithContentDescription("Readiness estimate").performClick()
        ui.onNodeWithText("Subtract today", substring = true).assertExists()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Waiting for recovery").assertExists()
    }

    @Test fun sleepGoalOnlyChangesAfterSaving() {
        val goal = androidx.compose.runtime.mutableIntStateOf(480)
        ui.setContent { SleepGoalEditor(goal.intValue) { goal.intValue = it } }
        val row = ui.onNodeWithText("Sleep goal")
        row.performTouchInput { swipeLeft() }
        ui.onNodeWithText("Edit sleep goal").assertDoesNotExist()
        row.performClick()
        ui.onNodeWithContentDescription("Add 15 minutes").performClick()
        ui.onNodeWithText("Cancel").performClick()
        org.junit.Assert.assertEquals(480,goal.intValue)
        row.performClick()
        ui.onNodeWithContentDescription("Subtract 15 minutes").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.waitForIdle()
        org.junit.Assert.assertEquals(465,goal.intValue)
        ui.onNodeWithText("7h 45m").assertExists()
    }

    @Test fun trainingWorksWithoutHealthPermissions() {
        ui.setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = dark)) {
                Dashboard(Snapshot(), LocalDate.of(2026, 12, 15), false) {}
            }
        }
        ui.onNodeWithText("Low").performScrollTo().performClick()
        ui.onNodeWithText("Make space for rest").assertExists()
        ui.onNodeWithText("Why this?").assertDoesNotExist()
        ui.onNodeWithText("Make space for rest").performClick()
        ui.onNodeWithText("Daily outlook").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Customize").assertDoesNotExist()
        ui.onNodeWithText("Start session").performScrollTo().performClick()
        ui.onNodeWithText("Pause").performClick()
        ui.onNodeWithText("End").performClick()
        ui.onNodeWithText("Leave").performClick()
        ui.onNodeWithText("Train").performClick()
        ui.onNodeWithText("Easy movement").assertExists()
        ui.onNodeWithText("Customize").assertDoesNotExist()
        ui.onNodeWithContentDescription("Workout settings").performScrollTo().performClick()
        ui.onNodeWithText("Advanced · 45 sec", substring = true).performScrollTo().performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Strength").performClick()
        ui.onNodeWithText("Pike push-up").assertExists()
        ui.onAllNodesWithContentDescription("Show form")[0].performScrollTo().performClick()
        ui.onNodeWithText(Move.MARCH.cue).assertExists()
        ui.onNodeWithText("Running").performScrollTo().performClick()
        ui.onNodeWithText("Running intervals").assertExists()
        ui.onNodeWithText("Customize").assertDoesNotExist()
        ui.onNodeWithText("Football").performClick()
        ui.onNodeWithText("Ball control").assertExists()
        ui.onNodeWithContentDescription("Workout settings").performScrollTo().performClick()
        ui.onAllNodesWithText("Swap")[0].performClick()
        ui.onNodeWithText("Inside cut").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Inside cut").assertExists()
        ui.onNodeWithText("Start 20 minutes").performScrollTo().performClick()
        ui.onNodeWithText("Pause").performClick()
        ui.onNodeWithText("Skip exercise").performClick()
        ui.onNodeWithText("Brisk walk").assertExists()
        ui.onNodeWithText("Previous").performClick()
        ui.onNodeWithText("Easy march").assertExists()
        ui.onNodeWithText("End").performClick()
        ui.onNodeWithText("Leave").performClick()
        ui.onNodeWithText("Log a session I finished on my own").performScrollTo().performClick()
        ui.onNodeWithText("Comfortable").performScrollTo().performClick()
        ui.onNodeWithText("Completed · 20/20", substring = true).assertExists()
        ui.onNodeWithText("Calendar").performClick()
        ui.onNodeWithText("1 done").assertExists()
        ui.onNodeWithContentDescription("2026-12-16, Easy").performClick()
        ui.onNodeWithText("Planned · Gentle touches", substring = true).assertExists()
        ui.onNodeWithContentDescription("2026-12-15, Completed").performClick()
        ui.onNodeWithText("Football · Ball control").assertExists()
        ui.onNodeWithContentDescription("Next month").performClick()
        ui.onNodeWithText("January 2027").assertExists()
        ui.onNodeWithText("Insights").performClick()
        ui.onNodeWithText("Fitness age").performClick()
        ui.onNodeWithText("Cardio fitness").assertExists()
        ui.onNodeWithText("Set age & reference").performScrollTo().performClick()
        ui.onNodeWithText("Current age · 20–79").performTextInput("37")
        ui.onNodeWithText("Save").assertIsNotEnabled()
        ui.onNodeWithText("Men").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("37 · Men").assertExists()
        ui.onNodeWithText("Clear profile").performScrollTo().performClick()
        ui.onNodeWithText("Set age & reference").assertExists()
    }
}
