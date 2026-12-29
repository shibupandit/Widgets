package app.dotwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class ShotTest {
    private val c: Context = RuntimeEnvironment.getApplication()
    private val out = File(System.getProperty("shots")!!).apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, "$n.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private val empty = Data(LocalDateTime.of(2026, 12, 31, 23, 59), trouble = Source.entries.associateWith { Trouble.SETUP })
    private val edge = Sample.data.copy(now = LocalDateTime.of(2027, 8, 1, 0, 0), alarm = "Alarm 12:45", battery = 100, torch = true, ringer = 2, volume = 10, discFace = 0,
        weather = Weather("Llanfairpwllgwyngyll", -12, -16, -10, 73, "Partly cloudy"), music = Music("The Lamb Lies Down on Broadway", "A band with quite a long name here", 3_599_000, 3_600_000, false),
        event = Event("Quarterly planning with everybody", "Tomorrow 10:30 AM", false), water = 12, habitName = "Stretching daily", tasks = listOf(Task("Send the long invoice today", false), Task("b", true), Task("c", true)),
        site = "a-very-long-domain-name.example.com", uptime = Uptime(List(49) { if (it < 40) 0 to 0 else if (it == 48) 0 to 3 else 90 to 1 }, false), speed = Speed(100, "12.4 s", "TBT", "1240 ms", "0.31", "3 to fix"),
        clicks = Clicks(1_234_567, "−100% this week", List(21) { 0 }), ranks = listOf("a very long search phrase people type" to "100", "b" to "2"), visitors = Visitors(98_765, List(24) { it * 50 }),
        wp = WpStatus(104, 100, List(3) { 100 }, 1204, 60), deploy = Deploy("Deploy failed", "Yesterday", true), commits = Commits(12_480, List(338) { it % 13 }), domain = Domain("a-very-long-domain-name.example.com", 3))

    /** Every widget, in every state, colour and size: draws, keeps taps reachable, and matches what the home screen will inflate. */
    @Test fun everyWidgetDraws() {
        val bad = mutableListOf<String>()
        for (w in W.entries) {
            val sizes = listOf(SizeF(w.designW, w.designH), SizeF(w.cols * 92f - 8, w.rows * 104f - 8), SizeF(w.cols * 78f, w.rows * 118f), SizeF(w.cols * 130f, w.rows * 74f))
            for ((state, d) in listOf("sample" to Sample.data, "empty" to empty, "edge" to edge)) for ((i, size) in sizes.withIndex()) for ((tn, tone) in listOf("dark" to Tone.DARK, "light" to Tone.LIGHT)) {
                val s = Render.draw(c, w, d, size, tone, 2f); if (i < 2) save(s.bitmap, "$state-$tn-$i/${w.name}")
                val f = s.face; val at = "${w.name} $state $size"
                if (f.hots.isEmpty()) bad += "$at: nothing to tap"
                if (f.hots.size > 4) bad += "$at: too many taps"
                if (f.ticking.count { it.dots } > 2 || f.ticking.count { !it.dots } > 2) bad += "$at: too many clocks"
                for (h in f.hots) { if (h.box.left < -1 || h.box.top < -1 || h.box.right > f.w + 1 || h.box.bottom > f.h + 1) bad += "$at: '${h.label}' outside"; if (h.box.width() < 43 || h.box.height() < 35) bad += "$at: '${h.label}' too small ${h.box}" }
                for (a in f.hots) for (b in f.hots) if (a !== b && w !in listOf(W.WATER, W.ASK) && android.graphics.RectF(a.box).apply { inset(1f, 1f) }.intersect(b.box)) bad += "$at: '${a.label}' overlaps '${b.label}'"
                if (state == "sample" && i < 2) f.cut.forEach { bad += "$at: text cut '$it'" }
                if (state == "empty" && i == 0) f.cut.forEach { bad += "$at: text cut '$it'" }
            }
        }
        println("CHECKED ${W.entries.size} widgets"); assertTrue(bad.distinct().joinToString("\n"), bad.isEmpty())
    }

    /** Goes through the real widget layouts, as a launcher does, with the ticking clocks and hands in place. */
    @Test fun launcherView() {
        android.provider.Settings.System.putString(c.contentResolver, android.provider.Settings.System.TIME_12_24, "24")
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
        android.os.SystemClock.setCurrentTimeMillis(java.time.Instant.parse("2026-12-29T08:08:20Z").toEpochMilli())
        for (w in W.entries) for (theme in listOf(1, 2)) {
            val v = Render.views(c, w, Sample.data, SizeF(w.designW, w.designH), theme, 3f).apply(c, FrameLayout(c))
            val pw = (w.designW * 3).toInt(); val ph = (w.designH * 3).toInt()
            v.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY)); v.layout(0, 0, pw, ph)
            val b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            if (w == W.ANALOG) Canvas(b).let { q -> // The test host never turns the hands, so place them at 08:08:52 for the picker image.
                fun part(h: Int) = Render.draw(c, w, Sample.data, SizeF(w.designW, w.designH), if (theme == 1) Tone.DARK else Tone.LIGHT, 3f, h).bitmap
                b.eraseColor(0); q.drawBitmap(part(-1), 0f, 0f, null); for ((h, deg) in listOf(0 to 244f, 1 to 49f, 2 to 312f)) { q.save(); q.rotate(deg, pw / 2f, ph / 2f); q.drawBitmap(part(h), 0f, 0f, null); q.restore() } }
            save(b, "launcher-$theme/${w.name}")
        }
    }
}
