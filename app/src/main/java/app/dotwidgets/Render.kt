package app.dotwidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns a widget plus its data into what the home screen shows. */
object Render {
    private val HOTS = intArrayOf(R.id.hot1, R.id.hot2, R.id.hot3, R.id.hot4)
    private val CLOCKS = intArrayOf(R.id.dots1, R.id.dots2, R.id.text1, R.id.text2)

    class Shot(val bitmap: Bitmap, val face: Face, val scale: Float)

    fun font(c: Context): Typeface = c.resources.getFont(R.font.host_grotesk)

    /** Design units to dp: grow or shrink with the space, but keep text close to its designed size. */
    fun scale(w: W, size: SizeF) = min(size.width / w.designW, size.height / w.designH).coerceIn(.5f, 1.35f)

    fun draw(c: Context, w: W, d: Data, size: SizeF, tone: Tone, density: Float, hand: Int = -1): Shot {
        val s = scale(w, size)
        val bmp = Bitmap.createBitmap(max(1, (size.width * density).roundToInt()), max(1, (size.height * density).roundToInt()), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp).apply { scale(s * density, s * density) }
        val corner = (c.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / c.resources.displayMetrics.density).coerceIn(16f, 32f)
        val face = Face(canvas, size.width / s, size.height / s, tone, font(c), corner / s)
        if (hand >= 0) face.hand(hand) else w.draw(face, d)
        return Shot(bmp, face, s)
    }

    fun views(c: Context, w: W, d: Data, size: SizeF, theme: Int, density: Float = c.resources.displayMetrics.density): RemoteViews {
        val v = RemoteViews(c.packageName, if (w == W.ANALOG) R.layout.widget_analog else R.layout.widget)
        val day = if (theme == 1) Tone.DARK else Tone.LIGHT; val night = if (theme == 2) Tone.LIGHT else Tone.DARK
        fun put(id: Int, method: String, hand: Int = -1): Shot {
            val a = draw(c, w, d, size, night, density, hand); val dark = Icon.createWithBitmap(a.bitmap)
            if (day === night) v.setIcon(id, method, dark) else v.setIcon(id, method, Icon.createWithBitmap(draw(c, w, d, size, day, density, hand).bitmap), dark)
            return a
        }
        val shot = put(R.id.face, "setImageIcon")
        if (w == W.ANALOG) { put(R.id.clock, "setDial"); put(R.id.clock, "setHourHand", 0); put(R.id.clock, "setMinuteHand", 1); put(R.id.clock, "setSecondHand", 2) }
        val s = shot.scale; val dp = TypedValue.COMPLEX_UNIT_DIP
        fun place(id: Int, l: Float, t: Float, wd: Float, h: Float) {
            v.setViewLayoutMargin(id, RemoteViews.MARGIN_LEFT, l * s, dp); v.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, t * s, dp)
            v.setViewLayoutWidth(id, wd * s, dp); v.setViewLayoutHeight(id, h * s, dp); v.setViewVisibility(id, View.VISIBLE)
        }
        shot.face.hots.forEachIndexed { i, h -> val id = HOTS[i]
            place(id, h.box.left, h.box.top, h.box.width(), h.box.height())
            v.setContentDescription(id, h.label); v.setOnClickPendingIntent(id, Actions.pending(c, h.action)) }
        var dots = 0; var text = 2
        for (k in shot.face.ticking) {
            val id = CLOCKS[if (k.dots) dots++ else text++]; val wd = 240f
            place(id, k.x - wd * k.align / 2, k.y, wd, if (k.dots) k.size else Face.lineHeight(k.size))
            v.setTextViewTextSize(id, dp, k.size * s)
            v.setInt(id, "setGravity", intArrayOf(android.view.Gravity.LEFT, android.view.Gravity.CENTER_HORIZONTAL, android.view.Gravity.RIGHT)[k.align] or android.view.Gravity.CENTER_VERTICAL)
            v.setCharSequence(id, "setFormat24Hour", k.f24); v.setCharSequence(id, "setFormat12Hour", k.f12)
            v.setColorInt(id, "setTextColor", if (k.muted) day.m else day.f, if (k.muted) night.m else night.f)
        }
        return v
    }

    fun sizes(c: Context, w: W, o: Bundle): List<SizeF> {
        val exact = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.filter { it.width > 20 && it.height > 20 }?.distinct()
        if (!exact.isNullOrEmpty()) return exact.take(4)
        val wd = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return listOf(if (wd > 20 && h > 20) SizeF(wd.toFloat(), h.toFloat()) else SizeF(w.designW, w.designH))
    }

    fun ids(c: Context, w: W): IntArray = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c.packageName, "app.dotwidgets.${w.name}"))

    fun placed(c: Context) = W.entries.filter { ids(c, it).isNotEmpty() }

    @Synchronized
    fun update(c: Context, which: Collection<W> = W.entries) {
        val live = which.filter { ids(c, it).isNotEmpty() }; if (live.isEmpty()) return
        val m = AppWidgetManager.getInstance(c); val d = Store(c).data(); val theme = Store(c).theme
        for (w in live) for (id in ids(c, w)) runCatching {
            m.updateAppWidget(id, RemoteViews(sizes(c, w, m.getAppWidgetOptions(id)).associateWith { views(c, w, d, it, theme) }))
        }.onFailure { android.util.Log.e("DotWidgets", "Could not draw ${w.name}", it) }
    }
}

object Actions {
    fun pending(c: Context, action: String): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT; val code = action.hashCode()
        return when {
            action == "torch" -> PendingIntent.getForegroundService(c, code, Intent(c, TorchService::class.java).setAction(action), flags)
            action.startsWith("setup:") -> PendingIntent.getActivity(c, code, Intent(c, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags)
            action.startsWith("open:") || action.startsWith("claude") -> PendingIntent.getActivity(c, code, Intent(c, OpenActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
            else -> PendingIntent.getBroadcast(c, code, Intent(c, TapReceiver::class.java).setAction(action), flags)
        }
    }
}
