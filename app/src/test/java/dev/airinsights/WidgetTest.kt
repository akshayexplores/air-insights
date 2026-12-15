package dev.airinsights

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetTest {
    private val app = RuntimeEnvironment.getApplication()
    private val today = LocalDate.now()
    private val time = today.atTime(9,15).atZone(ZoneId.systemDefault()).toInstant()
    private val reading = WidgetReading(today,time, Scene.TIDE, 70, 88, 8.5, 61)

    @Test fun bothWidgetsRenderThreeScoresAndOpenMatchingDetails() {
        for (kind in listOf(WidgetKind.TODAY,WidgetKind.COMPACT)) {
            val view = ScoreWidgets.views(app,kind,reading).apply(app, FrameLayout(app))
            fun label(id: Int) = view.findViewById<TextView>(id).text.toString()
            assertEquals("70",label(R.id.recovery_value))
            assertEquals("88",label(R.id.sleep_value))
            assertEquals("%.1f".format(8.5),label(R.id.strain_value))
            fun labels(node: View): List<String> = when (node) {
                is TextView -> listOf(node.text.toString())
                is ViewGroup -> (0 until node.childCount).flatMap { labels(node.getChildAt(it)) }
                else -> emptyList()
            }
            assertEquals(listOf("70", "Recovery", "88", "Sleep", "%.1f".format(8.5), "Strain"), labels(view))
            for ((id,target) in listOf(R.id.sleep to "SLEEP", R.id.recovery to "RECOVERY", R.id.strain to "STRAIN")) {
                assertTrue(view.findViewById<View>(id).performClick())
                val launch = shadowOf(app).nextStartedActivity
                assertEquals(MainActivity::class.java.name,launch.component!!.className)
                assertEquals(target,launch.getStringExtra(widgetRouteKey))
            }
        }
    }

    @Test fun readinessHasItsOwnRouteAndDoesNotInventMissingValues() {
        for (entry in listOf(reading,reading.copy(readiness = null),null)) {
            val view = ScoreWidgets.views(app,WidgetKind.READINESS,entry).apply(app,FrameLayout(app))
            assertEquals(entry?.readiness?.toString() ?: "—",view.findViewById<TextView>(R.id.readiness_value).text.toString())
            assertTrue(view.performClick())
            assertEquals(readinessRoute,shadowOf(app).nextStartedActivity.getStringExtra(widgetRouteKey))
        }
    }

    @Test fun oneOutlineClipsTheEntireLandscapeAtEachSize() {
        for (kind in WidgetKind.entries) {
            val view = ScoreWidgets.views(app,kind,reading).apply(app,FrameLayout(app))
            assertTrue(view.clipToOutline)
            val shade = view.findViewById<View>(R.id.scene).parent as ViewGroup
            val overlay = shade.getChildAt(1).background as android.graphics.drawable.GradientDrawable
            assertEquals(0f,overlay.cornerRadius,0f)
            val base = view.background as android.graphics.drawable.GradientDrawable
            assertEquals(app.resources.getDimension(R.dimen.air_widget_radius),base.cornerRadius,0f)
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun legacyLandscapeHasFourTransparentCornersAndAnOpaqueCenter() {
        for ((w,h) in listOf(180 to 48,350 to 74,350 to 166)) {
            val bitmap = ScoreWidgets.legacyScene(app,Scene.RIDGE,w,h)
            for (x in listOf(0,bitmap.width-1)) for (y in listOf(0,bitmap.height-1)) {
                assertEquals(0,android.graphics.Color.alpha(bitmap.getPixel(x,y)))
            }
            assertEquals(255,android.graphics.Color.alpha(bitmap.getPixel(bitmap.width/2,bitmap.height/2)))
        }
    }

    @Test fun yesterdayAndMissingValuesStayBlank() {
        for (entry in listOf(null,reading.copy(date=today.minusDays(1)),reading.copy(recovery=null))) {
            val view = ScoreWidgets.views(app,WidgetKind.COMPACT,entry).apply(app,FrameLayout(app))
            assertEquals("—",view.findViewById<TextView>(R.id.recovery_value).text)
        }
    }

    @Test fun cacheRejectsLateResultsAndExpiresAtDayBoundary() {
        ScoreWidgets.publish(app,reading)
        ScoreWidgets.publish(app,reading.copy(time=time.minusSeconds(30),strain=17.0))
        assertEquals(reading,ScoreWidgets.read(app,today))
        assertNull(ScoreWidgets.read(app,today.plusDays(1)))
        assertEquals(Scene.FOREST, outlook(Snapshot().days(today,480).getValue(today),today,
            null,0,Signal(null,null),true).second.scene)
    }
}
