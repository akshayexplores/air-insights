package dev.airinsights

import android.app.PendingIntent
import android.app.job.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import java.time.*
import kotlinx.coroutines.*

internal const val widgetAction = "dev.airinsights.OPEN_WIDGET"
internal const val widgetRouteKey = "metric"
private const val refreshJobId = 4517
internal val backgroundRead = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

internal fun outlook(now: Daily, start: LocalDate, energy: Energy?, lowDays: Int, sleep: Signal, restDay: Boolean): Pair<String?, Focus> {
    val today = now.date
    val reason = if (restDay) "You chose to rest today." else suggestion(strengthDay(start, today), energy, sleep, now.resting, now.hrv) ?: when {
        lowDays >= 3 -> "You logged low energy on $lowDays days this week."
        (now.sleepScore ?: 100) < 80 -> "Your sleep score is below 80 out of 100."
        (now.recovery ?: 100) < 50 -> "Your recovery estimate is low. Consider a lighter session."
        (now.load.score ?: 0.0) >= 15 -> "Your recorded strain is already high today."
        else -> null
    }
    val focus = if (restDay) Focus(Scene.FOREST,"Rest day","Take the day off","Your training plan resumes tomorrow.") else focus(now, energy, lowDays, reason, strengthDay(start, today))
    return reason to focus
}

internal data class WidgetReading(
    val date: LocalDate, val time: Instant, val scene: Scene,
    val recovery: Int?, val sleep: Int?, val strain: Double?, val readiness: Int?,
) {
    companion object {
        fun from(day: Daily, scene: Scene, time: Instant, energy: Energy?) =
            WidgetReading(day.date,time,scene,day.recovery,day.sleepScore,day.load.score,
                ReadinessBreakdown(day.recovery,day.load.score,energy).score)
    }
}

internal enum class WidgetKind(val label: String, val layout: Int, val receiver: Class<out DailyWidget>) {
    TODAY("Today",R.layout.air_widget,DailyWidget::class.java),
    COMPACT("Compact",R.layout.air_widget_compact,CompactWidget::class.java),
    READINESS("Readiness",R.layout.air_widget_readiness,ReadinessWidget::class.java);

    fun provider(context: Context) = ComponentName(context,receiver)
}

internal object ScoreWidgets {
    private fun cache(context: Context) = context.getSharedPreferences("widget-summary", Context.MODE_PRIVATE)

    internal fun read(context: Context, date: LocalDate = LocalDate.now()): WidgetReading? {
        val store = cache(context)
        if (store.getInt("scoreVersion", 0) != 2 || store.getString("date",null) != date.toString()) return null
        val time = Instant.ofEpochMilli(store.getLong("time",0))
        if (time.day() != date) return null
        return WidgetReading(date,time,Scene.valueOf(store.getString("scene", "RIDGE")!!),
            store.getString("recovery",null)?.toIntOrNull(),store.getString("sleep",null)?.toIntOrNull(),
            store.getString("strain",null)?.toDoubleOrNull(),store.getString("readiness",null)?.toIntOrNull())
    }

    @Synchronized
    fun publish(context: Context, result: WidgetReading) {
        if (result.date != LocalDate.now() || (read(context)?.time?.isAfter(result.time) == true)) return
        // Keep only the displayed results and their scene so a newly pinned widget can display the last sync.
        cache(context).edit().putInt("scoreVersion", 2).putString("date",result.date.toString()).putLong("time",result.time.toEpochMilli())
            .putString("scene",result.scene.name).putString("recovery",result.recovery?.toString())
            .putString("sleep",result.sleep?.toString()).putString("strain",result.strain?.toString())
            .putString("readiness",result.readiness?.toString()).apply()
        repaint(context)
    }

    @Synchronized
    fun repaint(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val result = read(context)
        if (result == null) cache(context).edit().clear().apply()
        for (kind in WidgetKind.entries) {
            val ids = manager.getAppWidgetIds(kind.provider(context))
            if (ids.isEmpty()) continue
            if (Build.VERSION.SDK_INT >= 31) manager.updateAppWidget(ids,views(context,kind,result))
            else for (id in ids) manager.updateAppWidget(id,views(context,kind,result,manager.getAppWidgetOptions(id)))
        }
    }

    private fun ring(value: Double?, metric: Metric): Bitmap {
        val bmp = Bitmap.createBitmap(168,168,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0x20000000
        canvas.drawCircle(84f,84f,80f,paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 5f
        paint.color = 0x43FFFFFF
        canvas.drawArc(5f,5f,163f,163f,130f,280f,false,paint)
        if (value != null) {
            paint.color = metric.color.toArgb()
            val max = if (metric == Metric.STRAIN) 21 else 100
            canvas.drawArc(5f,5f,163f,163f,130f,280f * (value/max).toFloat().coerceIn(0f,1f),false,paint)
        }
        return bmp
    }

    // API 28–30 cannot apply clipToOutline in a RemoteViews XML layout.
    internal fun legacyScene(context: Context, scene: Scene, width: Int, height: Int): Bitmap {
        // Limit bitmap transport size while retaining the widget aspect ratio.
        val scale = minOf(context.resources.displayMetrics.density, 680f/width, 420f/height)
        val w = (width*scale).toInt().coerceAtLeast(1)
        val h = (height*scale).toInt().coerceAtLeast(1)
        val result = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val image = android.graphics.BitmapFactory.decodeResource(context.resources,scene.image)
        val zoom = maxOf(w.toFloat()/image.width,h.toFloat()/image.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(image, Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
            setLocalMatrix(android.graphics.Matrix().apply {
                setScale(zoom,zoom)
                postTranslate((w-image.width*zoom)/2,(h-image.height*zoom)/2)
            })
        }
        val radius = scale*context.resources.getDimension(R.dimen.air_widget_radius)/context.resources.displayMetrics.density
        val canvas = Canvas(result)
        canvas.drawRoundRect(0f,0f,w.toFloat(),h.toFloat(),radius,radius,paint)
        val shade = requireNotNull(context.getDrawable(R.drawable.air_widget_shade)).mutate()
        shade.setBounds(0,0,w,h)
        val layer = canvas.saveLayer(0f,0f,w.toFloat(),h.toFloat(),Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
        })
        shade.draw(canvas)
        canvas.restoreToCount(layer)
        return result
    }

    internal fun views(context: Context, kind: WidgetKind, reading: WidgetReading?, options: android.os.Bundle? = null): RemoteViews {
        val r = reading?.takeIf { it.date == LocalDate.now() }
        val view = RemoteViews(context.packageName,kind.layout)
        val scene = r?.scene ?: Scene.RIDGE
        if (Build.VERSION.SDK_INT >= 31) view.setImageViewResource(R.id.scene,scene.image)
        else {
            val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)?.takeIf { it > 0 } ?: 320
            val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)?.takeIf { it > 0 }
                ?: if (kind == WidgetKind.COMPACT) 64 else 148
            view.setImageViewBitmap(R.id.scene,legacyScene(context,scene,width,height))
        }
        fun open(metric: Metric?): PendingIntent {
            val isArc = kind == WidgetKind.READINESS
            val intent = Intent(context,MainActivity::class.java).setAction(widgetAction)
                .putExtra(widgetRouteKey,if (isArc) readinessRoute else metric?.name ?: "HOME")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, if (isArc) 11 else metric?.ordinal ?: 10, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        if (kind == WidgetKind.READINESS) {
            view.setImageViewBitmap(R.id.readiness_arc,readinessArc(r?.readiness))
            view.setTextViewText(R.id.readiness_value,r?.readiness?.toString() ?: "—")
            view.setContentDescription(android.R.id.background,"Readiness " +
                (r?.readiness?.let { "$it out of 100" } ?: "unavailable"))
            view.setOnClickPendingIntent(android.R.id.background,open(null))
            return view
        }
        view.setOnClickPendingIntent(android.R.id.background,open(null))
        fun bind(metric: Metric, group: Int, valueId: Int, arcId: Int, n: Number?) {
            val value = if (n == null) "—" else if (metric == Metric.STRAIN) "%.1f".format(n.toDouble()) else n.toString()
            view.setTextViewText(valueId,value)
            view.setContentDescription(group,metric.title + " " + (if (n == null) "unavailable" else "$value ${metric.unit}"))
            if (kind == WidgetKind.TODAY) view.setImageViewBitmap(arcId,ring(n?.toDouble(),metric))
            view.setOnClickPendingIntent(group,open(metric))
        }
        bind(Metric.RECOVERY,R.id.recovery,R.id.recovery_value,R.id.recovery_ring,r?.recovery)
        bind(Metric.SLEEP,R.id.sleep,R.id.sleep_value,R.id.sleep_ring,r?.sleep)
        bind(Metric.STRAIN,R.id.strain,R.id.strain_value,R.id.strain_ring,r?.strain)
        return view
    }
}

open class DailyWidget : AppWidgetProvider() {
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int,
        newOptions: android.os.Bundle) {
        if (Build.VERSION.SDK_INT < 31) {
            val kind = WidgetKind.entries.first { it.receiver == javaClass }
            manager.updateAppWidget(appWidgetId,ScoreWidgets.views(context,kind,ScoreWidgets.read(context),newOptions))
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ScoreWidgets.repaint(context)
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(refreshJobId) == null) {
            scheduler.schedule(JobInfo.Builder(refreshJobId,ComponentName(context,WidgetRefresh::class.java))
                .setMinimumLatency(1000L).build())
        }
    }
}
class CompactWidget : DailyWidget()
class ReadinessWidget : DailyWidget()

class WidgetRefresh : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            try {
                withContext(Dispatchers.IO) { refreshScores() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last successful same-day reading if the provider is temporarily unavailable.
            } finally {
                if (isActive) jobFinished(params,false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    private suspend fun refreshScores() {
        val manager = AppWidgetManager.getInstance(this)
        if (WidgetKind.entries.none { manager.getAppWidgetIds(it.provider(this)).isNotEmpty() }) return
        if (HealthConnectClient.getSdkStatus(this) != HealthConnectClient.SDK_AVAILABLE) return
        val client = HealthConnectClient.getOrCreate(this)
        if (backgroundRead !in client.permissionController.getGrantedPermissions()) return
        val data = client.snapshot(widgetOnly = true)
        if (data.missing.isNotEmpty()) return
        val prefs = getSharedPreferences("training",MODE_PRIVATE)
        val today = LocalDate.now()
        val days = data.days(today,prefs.getInt("goal",480))
        val day = days.getValue(today)
        fun energy(date: LocalDate) = prefs.getString("energy:$date", null)?.let(Energy::valueOf)
        val low = (0L..6L).count { energy(today.minusDays(it)) == Energy.LOW }
        val start = prefs.getString("start",null)?.let(LocalDate::parse) ?: today
        val sleep = signal(days.mapNotNull { (d,entry) -> entry.night?.asleep?.let { d to it.toDouble() } }.toMap(),today)
        val scene = outlook(day,start,energy(today),low,sleep,prefs.getString("restDay",null) == today.toString()).second.scene
        ScoreWidgets.publish(this,WidgetReading.from(day,scene,data.readAt ?: return,energy(today)))
    }
}
