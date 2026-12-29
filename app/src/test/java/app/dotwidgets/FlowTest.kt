package app.dotwidgets

import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class FlowTest {
    private val c: Context = RuntimeEnvironment.getApplication()
    private val s = Store(c)
    private fun place(w: W) = shadowOf(AppWidgetManager.getInstance(c)).createWidget(Class.forName("app.dotwidgets.${w.name}").asSubclass(android.appwidget.AppWidgetProvider::class.java), R.layout.widget)
    private fun wait(what: String, ok: () -> Boolean) { repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (ok()) return; Thread.sleep(50) }; throw AssertionError("Never happened: $what") }
    private fun tap(a: String) { TapReceiver().let { r -> c.registerReceiver(r, android.content.IntentFilter(a), Context.RECEIVER_NOT_EXPORTED); c.sendBroadcast(Intent(a).setPackage(c.packageName)); shadowOf(Looper.getMainLooper()).idle(); c.unregisterReceiver(r) } }

    @Test fun manifestMatchesTheList() {
        val pm = c.packageManager
        for (w in W.entries) { val i = pm.getReceiverInfo(ComponentName(c, "app.dotwidgets.${w.name}"), android.content.pm.PackageManager.GET_META_DATA.toLong().let { android.content.pm.PackageManager.ComponentInfoFlags.of(it) })
            assertTrue(w.name, i.metaData.getInt("android.appwidget.provider") != 0); assertTrue(w.name, c.resources.getIdentifier("preview_" + w.name.lowercase(), "drawable", c.packageName) != 0) }
    }

    @Test fun tapsChangeWhatIsStored() {
        tap("water:1"); wait("water") { s.water == 1 }; tap("water:-1"); wait("water back") { s.water == 0 }
        tap("habit"); wait("habit") { LocalDate.now() in s.habitDays() }; tap("habit"); wait("habit off") { s.habitDays().isEmpty() }
        s.saveTasks(listOf(Task("a", false), Task("b", false))); tap("task:1"); wait("task") { s.tasks() == listOf(Task("a", false), Task("b", true)) }
        tap("disc"); wait("disc") { s.discFace == 1 }
        val am = c.getSystemService(AudioManager::class.java); am.ringerMode = AudioManager.RINGER_MODE_NORMAL; tap("ringer"); wait("vibrate") { am.ringerMode == AudioManager.RINGER_MODE_VIBRATE }; tap("ringer"); wait("no silent without access") { am.ringerMode == AudioManager.RINGER_MODE_NORMAL }
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); repeat(3) { val v = s.data().volume; tap("volume:1"); wait("volume") { s.data().volume == v + 1 } }
    }

    @Test fun placingAWidgetStartsTheTimer() {
        val id = place(W.UPTIME); Render.update(c, listOf(W.UPTIME)); assertNotNull(shadowOf(AppWidgetManager.getInstance(c)).getViewFor(id))
        Timing.start(c); Timing.start(c); assertEquals(1, c.getSystemService(JobScheduler::class.java).allPendingJobs.count { it.id == 1 }); assertEquals(listOf(W.UPTIME), Render.placed(c))
    }

    @Test fun dotClocksRedrawOnTheMinute() {
        val am = shadowOf(c.getSystemService(android.app.AlarmManager::class.java)); org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        fun minute() = am.scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == "minute" }
        place(W.UPTIME); Timing.start(c); assertEquals("no clock, no minute alarm", 0, minute().size)
        place(W.TALL); Timing.start(c); val a = minute().single(); assertEquals(0L, a.triggerAtTime % 60_000); assertEquals("must not wake the phone", android.app.AlarmManager.RTC, a.type)
        Timing.stop(c); assertEquals(0, minute().size)
    }

    /** Android ignores an app's own fonts in widgets, so all text has to be part of the drawing. */
    @Test fun widgetsHoldNoTextViews() {
        fun all(x: View): List<View> = listOf(x) + if (x is ViewGroup) (0 until x.childCount).flatMap { all(x.getChildAt(it)) } else emptyList()
        for (l in listOf(R.layout.widget, R.layout.widget_analog)) assertTrue(all(android.view.LayoutInflater.from(c).inflate(l, null)).none { it is TextView })
    }

    @Test fun troubleIsHonest() {
        assertEquals(Trouble.SETUP, s.trouble(Source.UPTIME)); s.put("site", "https://www.shop.example"); assertEquals(Trouble.WAITING, s.trouble(Source.UPTIME)); assertEquals("shop.example", s.host)
        s.save(Source.UPTIME, Parse.addCheck(null, LocalDate.now(), true)); assertEquals(null, s.trouble(Source.UPTIME)); s.fail(Source.UPTIME, Trouble.OFFLINE)
        assertEquals(Trouble.OFFLINE, s.trouble(Source.UPTIME)); assertNotNull("the last reading stays", s.data().uptime); assertEquals(Trouble.SETUP, s.trouble(Source.COMMITS))
    }

    @Test fun setupScreen() {
        for (mode in listOf("notnight", "night")) { RuntimeEnvironment.setQualifiers("+$mode")
            val a = Robolectric.buildActivity(MainActivity::class.java, Intent().setAction("setup:SITE")).setup().get(); shadowOf(Looper.getMainLooper()).idle()
            val v = (a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0); v.measure(View.MeasureSpec.makeMeasureSpec(412 * 3, View.MeasureSpec.EXACTLY), 0); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            val b = Bitmap.createBitmap(v.width / 2, v.height / 2, Bitmap.Config.ARGB_8888); Canvas(b).apply { scale(.5f, .5f); drawColor(if (mode == "night") 0xFF000000.toInt() else 0xFFE2E2DF.toInt()) }.let(v::draw)
            File(System.getProperty("shots")!!).apply { mkdirs() }.resolve("app-$mode.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            fun all(x: View): List<View> = listOf(x) + if (x is ViewGroup) (0 until x.childCount).flatMap { all(x.getChildAt(it)) } else emptyList()
            for (x in all(v)) if (x.isClickable && x.visibility == View.VISIBLE) assertTrue("small target ${x.javaClass.simpleName} ${x.height} ${x.contentDescription} ${(x as? TextView)?.text}", x.height >= 48 * 3 - 1)
        }
    }

    @Test fun leavingToCopyAKeyKeepsWhatWasTyped() {
        val k = Robolectric.buildActivity(MainActivity::class.java).setup()
        fun field(n: String): android.widget.EditText { val o = ArrayList<View>(); k.get().window.decorView.findViewsWithText(o, n, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION); return o.filterIsInstance<android.widget.EditText>().single() }
        field("Address").setText("shop.example"); k.pause().stop().restart().start().resume(); shadowOf(Looper.getMainLooper()).idle(); assertEquals("shop.example", field("Address").text.toString())
        val o = ArrayList<View>(); (field("Address").parent as View).findViewsWithText(o, "Save", View.FIND_VIEWS_WITH_TEXT); o.single().performClick(); assertEquals("https://shop.example", s.str("site"))
    }

    /** Talks to the real services that need no key: LIVE=1 gradle test */
    @Test fun live() {
        assumeTrue(System.getenv("LIVE") == "1"); s.put("site", "https://example.com"); s.put("lat", "50.08"); s.put("lon", "14.42"); s.put("city", "Prague")
        Net.refresh(c, listOf(Source.UPTIME, Source.DOMAIN, Source.WEATHER, Source.COMMITS), true); val d = s.data()
        println("LIVE uptime=${d.uptime?.days?.last()} domain=${d.domain} weather=${d.weather} trouble=${d.trouble.filterKeys { it in listOf(Source.UPTIME, Source.DOMAIN, Source.WEATHER, Source.COMMITS) }}")
        assertEquals(1 to 0, d.uptime!!.days.last()); assertTrue(d.domain!!.daysLeft > 0)
        s.put("site", "https://no-such-site-8431.example"); s.forget(Source.UPTIME); Net.refresh(c, listOf(Source.UPTIME), true); assertEquals("a missing site counts as down", 0 to 1, s.data().uptime!!.days.last())
        val k = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private.encoded; val key = org.json.JSONObject().put("client_email", "nobody@example-none.iam.gserviceaccount.com").put("private_key", "-----BEGIN PRIVATE KEY-----\n" + java.util.Base64.getMimeEncoder().encodeToString(k) + "\n-----END PRIVATE KEY-----\n").toString()
        val e = runCatching { Net::class.java.getDeclaredMethod("google", String::class.java).apply { isAccessible = true }.invoke(Net, key) }.exceptionOrNull()?.cause
        println("LIVE google: $e"); assertTrue("$e", e is Refused && "invalid_grant" in e.message!!)
    }
}
