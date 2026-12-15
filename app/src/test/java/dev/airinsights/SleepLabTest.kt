package dev.airinsights

import java.time.LocalDate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.Assert.*
import org.junit.Test

class SleepLabTest {
    private val date = LocalDate.of(2026,12,1)
    private fun sample(i: Int, wake: Int = 420, asleep: Int? = 480) =
        SleepDot(date.plusDays(i.toLong()), 1360, wake, asleep, 20, 70, 90)

    @Test fun medianWrapsAtMidnight() {
        assertEquals(0,medianClock(listOf(1430,10)))
        assertEquals(1430,medianClock(listOf(1430,10,1420)))
        assertEquals(420,medianClock(listOf(390,420,430)))
    }

    @Test fun bedtimeRequiresEnoughScoredNightsAndConsistentWakeTimes() {
        val stable = (1..5).map { sample(it) }
        assertEquals(BedtimePlan(1360,420,20),bedtimePlan(stable,480))
        assertNull(bedtimePlan(stable.dropLast(1) + sample(6,asleep=null),480))
        assertNull(bedtimePlan(stable.take(3) + listOf(sample(4,780), sample(5,780)),480))
    }

    @Test fun debtUsesSevenCalendarNightsAndNeverPenalizesMissingSleep() {
        assertNull(sleepDebt(listOf(null,360,400,480,450,null,null),480))
        assertEquals(45,sleepDebt(listOf(120,420,null,495,480,null,480,480),480))
        assertEquals(0,sleepDebt(List(7) { 520 },480))
    }

    @Test fun netBalanceOffsetsShortNightsAndSkipsMissingValues() {
        val days = listOf(450,470,480,495,450,null).mapIndexed { i, duration -> sample(i,asleep=duration) }
        assertEquals(-55, sleepBalance(days,480))
        assertNull(sleepBalance(days.drop(1),480))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class SleepChartTest {
    @get:Rule val ui = createComposeRule()

    @Test fun timelineMergesSamplesButKeepsGapsAndUnstagedSleepSeparate() {
        val start = java.time.Instant.parse("2026-12-14T19:00:00Z")
        fun stage(i: Long, type: Int) = SleepSessionRecord.Stage(start.plusSeconds(i*60), start.plusSeconds((i+1)*60), type)
        val record = SleepSessionRecord(start,null,start.plusSeconds(600),null,Metadata.manualEntry(),stages=listOf(
            stage(0,SleepSessionRecord.STAGE_TYPE_LIGHT),stage(1,SleepSessionRecord.STAGE_TYPE_LIGHT),
            stage(4,SleepSessionRecord.STAGE_TYPE_LIGHT),stage(5,SleepSessionRecord.STAGE_TYPE_SLEEPING),
            stage(6,SleepSessionRecord.STAGE_TYPE_UNKNOWN)))
        val runs = record.runs()
        assertEquals(listOf(SleepBand.LIGHT,SleepBand.GAP,SleepBand.LIGHT,SleepBand.ASLEEP,SleepBand.GAP),runs.map { it.band })
        assertEquals(120000L,runs.first().millis)
        assertEquals(0.30f,runs.shares().getValue(SleepBand.LIGHT),0.001f)
        assertEquals(0.60f,runs.shares().getValue(SleepBand.GAP),0.001f)
        val today = LocalDate.of(2026,12,15)
        assertTrue(stageHistory(mapOf(today.minusDays(1) to record),today).isEmpty())
        ui.setContent { SleepCard(Snapshot(nights=mapOf(today to record)),today) }
        val chart = ui.onNodeWithContentDescription("Sleep timeline")
        chart.performTouchInput { click(center.copy(x = width*.3f)) }
        ui.onNodeWithText("Missing  ·",substring=true).assertExists()
        val before = chart.fetchSemanticsNode().boundsInRoot
        ui.onNodeWithContentDescription("Reading sleep stages").performClick()
        ui.onNodeWithText("Close").performClick()
        assertEquals(before,chart.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("Missing  ·",substring=true).assertExists()
    }

    @Test fun genericStagesAreExcludedAndMissingNightsStayBlank() {
        val today = LocalDate.of(2026,12,15)
        val wake = today.atTime(7,0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val start = wake.minusSeconds(8L * 3600)
        val record = SleepSessionRecord(start, null, wake, null, Metadata.manualEntry(),
            stages = listOf(SleepSessionRecord.Stage(start, wake, SleepSessionRecord.STAGE_TYPE_SLEEPING)))
        val data = Snapshot(nights = mapOf(today to record))
        val days = data.days(today,480)
        ui.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SleepLab(data, days, today, 480)
            }
        }
        ui.onNodeWithText("Deep + REM").performScrollTo().performClick()
        ui.onNodeWithText("Stages unavailable").assertExists()
        ui.onNodeWithText("Goal").performScrollTo().performClick()
        ui.onNodeWithText("Goal met").assertExists()
        ui.onNodeWithContentDescription("Earlier night").performScrollTo().performClick()
        ui.onNodeWithText("No session").assertExists()
    }
}
