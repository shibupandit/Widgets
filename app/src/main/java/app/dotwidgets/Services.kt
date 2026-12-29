package app.dotwidgets

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.concurrent.thread

private val work = Executors.newSingleThreadExecutor()

/** Base of every widget on the home screen; the small classes in Providers.kt only name them. */
abstract class Provider(private val w: W) : AppWidgetProvider() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            AppWidgetManager.ACTION_APPWIDGET_UPDATE, AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED -> {
                val r = goAsync()
                work.execute { try { Render.update(c, listOf(w)); Timing.start(c); w.source?.let { if (Store(c).age(it) > it.everyMinutes * 60_000) Timing.now(c, it) } } finally { r.finish() } }
            }
            AppWidgetManager.ACTION_APPWIDGET_DELETED -> if (Render.placed(c).isEmpty()) Timing.stop(c)
        }
    }
}

object Timing {
    private const val REGULAR = 1
    fun start(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(REGULAR) == null) js.schedule(JobInfo.Builder(REGULAR, ComponentName(c, RefreshJob::class.java)).setPeriodic(15 * 60_000L).setPersisted(true).build())
        next(c)
    }
    /** Redraws just after each half hour, when the day line moves. Never wakes a sleeping phone. */
    fun next(c: Context) {
        val half = 30 * 60_000L; val at = (System.currentTimeMillis() / half + 1) * half + 500
        c.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, at, 10 * 60_000L, alarm(c, 1, "tick")); minute(c)
    }
    /** The dot clocks change on the minute. This never wakes a sleeping phone; a missed one arrives as the screen comes on. */
    fun minute(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = alarm(c, 2, "minute")
        if (W.EACH_MINUTE.all { Render.ids(c, it).isEmpty() }) { am.cancel(pi); return }
        val at = (System.currentTimeMillis() / 60_000 + 1) * 60_000
        if (am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi) else am.set(AlarmManager.RTC, at, pi)
    }
    fun stop(c: Context) { c.getSystemService(JobScheduler::class.java).cancelAll(); c.getSystemService(AlarmManager::class.java).let { it.cancel(alarm(c, 1, "tick")); it.cancel(alarm(c, 2, "minute")) } }
    fun now(c: Context, s: Source) {
        val js = c.getSystemService(JobScheduler::class.java)
        fun job(fast: Boolean) = JobInfo.Builder(100 + s.ordinal, ComponentName(c, RefreshJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExpedited(fast).setExtras(PersistableBundle().apply { putString("s", s.name) }).build()
        // Android allows only so many fast jobs a day; after that an ordinary one still gets there.
        if (js.schedule(job(true)) != JobScheduler.RESULT_SUCCESS) js.schedule(job(false))
    }
    private fun alarm(c: Context, code: Int, a: String) = PendingIntent.getBroadcast(c, code, Intent(c, TapReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

class RefreshJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        val one = p.extras.getString("s")?.let(Source::valueOf)
        thread { try {
            if (one != null) Net.refresh(this, listOf(one), true) else { val placed = Render.placed(this); Render.update(this, W.TIMED); Net.refresh(this, placed.mapNotNull { it.source }.distinct(), false) }
        } finally { jobFinished(p, false) } }
        return true
    }
    override fun onStopJob(p: JobParameters) = true
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val started = i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!started && i.action != Intent.ACTION_TIME_CHANGED && i.action != Intent.ACTION_TIMEZONE_CHANGED) return
        val r = goAsync(); if (started) Store(c).torch = false; work.execute { try { if (Render.placed(c).isNotEmpty()) { Render.update(c); Timing.start(c) } } finally { r.finish() } } }
}

class TapReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val r = goAsync(); work.execute { try { act(c, i.action.orEmpty()) } catch (e: Exception) { android.util.Log.e("DotWidgets", "Tap failed", e) } finally { r.finish() } } }

    private fun act(c: Context, a: String) {
        val s = Store(c); val arg = a.substringAfter(':', "")
        when (a.substringBefore(':')) {
            "minute" -> { Timing.minute(c); Render.update(c, W.EACH_MINUTE) }
            "tick" -> { Render.update(c, W.TIMED); Timing.next(c) }
            "disc" -> { s.discFace = (s.discFace + 1) % 3; Render.update(c, listOf(W.DISC)) }
            "water" -> { s.water += arg.toInt(); Render.update(c, listOf(W.WATER)) }
            "habit" -> { val t = LocalDate.now(); val d = s.habitDays().filter { it > t.minusDays(400) }.toSet(); s.saveHabit(if (t in d) d - t else d + t); Render.update(c, listOf(W.HABIT)) }
            "task" -> { s.saveTasks(s.tasks().mapIndexed { k, t -> if (k == arg.toInt()) t.copy(done = !t.done) else t }); Render.update(c, listOf(W.TASKS)) }
            "volume" -> { val am = c.getSystemService(AudioManager::class.java); val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC); val cur = Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 10f / max)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round((cur + arg.toInt()).coerceIn(0, 10) * max / 10f), 0); Render.update(c, listOf(W.VOLUME)) }
            "ringer" -> { val am = c.getSystemService(AudioManager::class.java); val silentOk = c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
                am.ringerMode = when (am.ringerMode) { AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE; AudioManager.RINGER_MODE_VIBRATE -> if (silentOk) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL; else -> AudioManager.RINGER_MODE_NORMAL }
                Render.update(c, listOf(W.RINGER)) }
            "prev", "play", "next" -> { MusicService.press(c, a); Thread.sleep(400); Render.update(c, listOf(W.MUSIC)) }
            "refresh" -> Timing.now(c, Source.valueOf(arg))
        }
    }
}

/** Android turns the light off when the app that lit it goes away, so a service stays for as long as it is on. */
class TorchService : Service() {
    private val cam by lazy { getSystemService(CameraManager::class.java) }
    private val id by lazy { runCatching { cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && cam.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } }.getOrNull() }
    private var known: Boolean? = null; private var pending = false
    private val watch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != id) return
            known = enabled
            if (pending) { pending = false; toggle() } else { show(enabled); if (!enabled) stopSelf() }
        }
        override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == id) { show(false); stopSelf() } }
    }
    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("torch", "Torch", NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(i: Intent?, f: Int, n: Int): Int {
        val note = android.app.Notification.Builder(this, "torch").setSmallIcon(R.drawable.ic_dots).setContentTitle("Torch on").setContentText("Tap to turn it off").setContentIntent(Actions.pending(this, "torch")).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, note)
        if (id == null) { stopSelf(); return START_NOT_STICKY }
        if (known == null) { pending = true; cam.registerTorchCallback(watch, Handler(Looper.getMainLooper())) } else toggle()
        return START_NOT_STICKY
    }
    private fun toggle() { runCatching { cam.setTorchMode(id!!, known != true) }.onFailure { show(false); stopSelf() } }
    private fun show(on: Boolean) { Store(this).torch = on; val c = applicationContext; work.execute { Render.update(c, listOf(W.TORCH)) } }
    override fun onDestroy() { cam.unregisterTorchCallback(watch); show(false) }
}

/** Notification access is what Android requires before an app may see and control what is playing. No notification is read. */
class MusicService : NotificationListenerService(), MediaSessionManager.OnActiveSessionsChangedListener {
    private val hand = Handler(Looper.getMainLooper()); private var watched = emptyList<MediaController>()
    private val redraw = Runnable { val c = applicationContext; work.execute { Render.update(c, listOf(W.MUSIC)) } }
    private val beat = object : Runnable { override fun run() { if (getSystemService(PowerManager::class.java).isInteractive && watched.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }) redraw.run(); hand.postDelayed(this, 5000) } }
    private val cb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(s: PlaybackState?) = soon(); override fun onMetadataChanged(m: MediaMetadata?) = soon(); override fun onSessionDestroyed() = soon()
    }
    private val phone = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { work.execute { Render.update(c.applicationContext, if (i.action == Intent.ACTION_BATTERY_CHANGED) { val b = i.getIntExtra("level", 0); if (b == lastBattery) return@execute; lastBattery = b; listOf(W.DISC) } else listOf(W.RINGER, W.VOLUME)) } } }
    @Volatile private var lastBattery = -1; private var on = false
    private fun soon() { hand.removeCallbacks(redraw); hand.postDelayed(redraw, 150) }

    override fun onListenerConnected() {
        if (on) return; on = true
        val m = getSystemService(MediaSessionManager::class.java)
        runCatching { m.addOnActiveSessionsChangedListener(this, name(this), hand); onActiveSessionsChanged(m.getActiveSessions(name(this)).toMutableList()) }
        registerReceiver(phone, IntentFilter().apply { addAction(Intent.ACTION_BATTERY_CHANGED); addAction(AudioManager.RINGER_MODE_CHANGED_ACTION); addAction("android.media.VOLUME_CHANGED_ACTION") }, if (Build.VERSION.SDK_INT >= 33) Context.RECEIVER_NOT_EXPORTED else 0)
        hand.post(beat)
    }
    override fun onListenerDisconnected() {
        if (!on) return; on = false
        hand.removeCallbacksAndMessages(null); watched.forEach { it.unregisterCallback(cb) }; watched = emptyList()
        runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(this) }; runCatching { unregisterReceiver(phone) }; redraw.run()
    }
    override fun onActiveSessionsChanged(l: MutableList<MediaController>?) { watched.forEach { it.unregisterCallback(cb) }; watched = l.orEmpty(); watched.forEach { it.registerCallback(cb, hand) }; soon() }

    companion object {
        fun name(c: Context) = ComponentName(c, MusicService::class.java)
        fun controller(c: Context): MediaController? = runCatching { c.getSystemService(MediaSessionManager::class.java).getActiveSessions(name(c)) }.getOrNull().orEmpty()
            .filter { it.metadata != null }.let { l -> l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: l.firstOrNull() }
        fun current(c: Context): Music? {
            val k = controller(c) ?: return null; val m = k.metadata ?: return null; val s = k.playbackState; val on = s?.state == PlaybackState.STATE_PLAYING; val len = m.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0)
            val at = (s?.position ?: 0L) + if (on && s != null) ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0L
            return Music(m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "", if (len > 0) at.coerceIn(0, len) else 0, len, on)
        }
        fun press(c: Context, a: String) {
            val k = controller(c)
            if (k != null) k.transportControls.run { when (a) { "prev" -> skipToPrevious(); "next" -> skipToNext(); else -> if (k.playbackState?.state == PlaybackState.STATE_PLAYING) pause() else play() } }
            else c.getSystemService(AudioManager::class.java).run { val code = when (a) { "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
                dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        }
    }
}

/** An invisible step that opens the right app for a tap, with a fallback when that app is missing. */
class OpenActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val a = intent.action.orEmpty(); val arg = a.substringAfter(':', "")
        targets(a.substringBefore(':'), arg).any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        finish()
    }
    private fun view(u: String) = Intent(Intent.ACTION_VIEW, Uri.parse(u))
    private fun targets(kind: String, arg: String): List<Intent> {
        val site = Store(this).str("site").trimEnd('/')
        return if (kind == "claude") claude(arg) else when (arg) {
            "clock" -> listOf(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "calendar" -> listOf(view("content://com.android.calendar/time/" + System.currentTimeMillis()))
            "music" -> listOfNotNull(MusicService.controller(this)?.packageName?.let(packageManager::getLaunchIntentForPackage))
            "site" -> listOf(view(site)); "updates" -> listOf(view("$site/wp-admin/update-core.php")); "admin" -> listOf(view("$site/wp-admin/"))
            else -> emptyList()
        } + Intent(this, MainActivity::class.java)
    }
    private fun claude(arg: String): List<Intent> {
        val app = "com.anthropic.claude"; val url = "https://claude.ai/new" + (arg.toIntOrNull()?.let { "?q=" + Uri.encode(TOPICS[it]) } ?: "")
        val open = packageManager.getLaunchIntentForPackage(app)
        return if (arg.isEmpty()) listOfNotNull(open, view(url)) else listOfNotNull(view(url).setPackage(app), open, view(url))
    }
}
