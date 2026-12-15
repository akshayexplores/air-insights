package dev.airinsights

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    @Test fun threeBandsRemainDistinctAtLauncherSizes() {
        val app = RuntimeEnvironment.getApplication()
        val icon = app.getDrawable(app.applicationInfo.icon) as AdaptiveIconDrawable
        for (size in listOf(24, 48, 96)) {
            for (layer in listOf(icon.foreground, requireNotNull(icon.monochrome))) {
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val inset = size / 4
                layer.setBounds(-inset, -inset, size + inset, size + inset)
                layer.draw(Canvas(bitmap))
                val column = (0 until size).map { Color.alpha(bitmap.getPixel(size / 2, it)) >= 128 }
                assertEquals(3, column.zipWithNext().count { (a, b) -> !a && b })
                // Keep the mark inside the central 66dp safe circle of the 108dp canvas.
                val radius = size * 33.0 / 72
                for (x in 0 until size) for (y in 0 until size) {
                    if (Color.alpha(bitmap.getPixel(x, y)) >= 128) {
                        assertTrue(kotlin.math.hypot(x + 0.5 - size/2, y + 0.5 - size/2) <= radius)
                    }
                }
            }
        }
    }
}
