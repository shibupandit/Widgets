package app.dotwidgets

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.CalendarContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.text.format.DateFormat
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.roundToInt

/** Settings and last readings. Keys and passwords are encrypted with a key that never leaves the phone. */
class Store(private val c: Context) {
    val p = c.getSharedPreferences("dots", Context.MODE_PRIVATE)
    fun str(k: String) = p.getString(k, "").orEmpty()
    fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var theme: Int get() = p.getInt("theme", 0); set(v) = p.edit().putInt("theme", v).apply()
    var discFace: Int get() = p.getInt("disc", 0); set(v) = p.edit().putInt("disc", v).apply()
    var torch: Boolean get() = p.getBoolean("torch", false); set(v) = p.edit().putBoolean("torch", v).apply()

    // ---- secrets
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("dots", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("dots", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun secret(k: String): String = runCatching {
        val raw = Base64.decode(str("x_$k").ifEmpty { return "" }, Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)); String(doFinal(raw, 12, raw.size - 12)) }
    }.getOrDefault("")
    fun putSecret(k: String, v: String) {
        if (v.isEmpty()) return p.edit().remove("x_$k").apply()
        val ci = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        put("x_$k", Base64.encodeToString(ci.iv + ci.doFinal(v.toByteArray()), Base64.NO_WRAP))
    }
    fun hasSecret(k: String) = p.contains("x_$k")

    // ---- readings
    fun reading(s: Source): JSONObject? = str("r_$s").takeIf { it.isNotEmpty() }?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun save(s: Source, o: JSONObject) = p.edit().putString("r_$s", o.toString()).putLong("t_$s", System.currentTimeMillis()).remove("e_$s").apply()
    fun fail(s: Source, t: Trouble) = p.edit().putString("e_$s", t.name).apply()
    fun forget(s: Source) = p.edit().remove("r_$s").remove("t_$s").remove("e_$s").apply()
    fun age(s: Source) = System.currentTimeMillis() - p.getLong("t_$s", 0)
    fun readAt(s: Source) = p.getLong("t_$s", 0)

    /** Host of the site being watched, or null. */
    val host: String? get() = str("site").takeIf { it.isNotEmpty() }?.let { runCatching { java.net.URL(it).host.removePrefix("www.") }.getOrNull() }

    fun ready(s: Source) = when (s) {
        Source.WEATHER -> str("lat").isNotEmpty()
        Source.UPTIME, Source.DOMAIN -> str("site").isNotEmpty()
        Source.SPEED -> str("site").isNotEmpty() && hasSecret("psi")
        Source.SEARCH -> str("site").isNotEmpty() && hasSecret("google")
        Source.VISITORS -> str("ga4").isNotEmpty() && hasSecret("google")
        Source.WORDPRESS -> str("site").isNotEmpty() && str("wpuser").isNotEmpty() && hasSecret("wppass")
        Source.DEPLOY -> str("repo").isNotEmpty() && hasSecret("github")
        Source.COMMITS -> hasSecret("github")
    }
    fun trouble(s: Source): Trouble? = if (!ready(s)) Trouble.SETUP else str("e_$s").takeIf { it.isNotEmpty() }?.let { Trouble.valueOf(it) } ?: if (reading(s) == null) Trouble.WAITING else null

    fun tasks() = JSONArray(str("tasks").ifEmpty { "[]" }).let { a -> List(a.length()) { Task(a.getJSONObject(it).getString("n"), a.getJSONObject(it).getBoolean("d")) } }
    fun saveTasks(l: List<Task>) = put("tasks", JSONArray(l.map { JSONObject().put("n", it.name).put("d", it.done) }).toString())
    fun habitDays() = p.getStringSet("habit", emptySet()).orEmpty().map(LocalDate::parse).toSet()
    fun saveHabit(d: Set<LocalDate>) = p.edit().putStringSet("habit", d.map { it.toString() }.toSet()).apply()
    /** Glasses start again at zero each day. */
    var water: Int
        get() = if (str("waterDay") == LocalDate.now().toString()) p.getInt("water", 0) else 0
        set(v) = p.edit().putString("waterDay", LocalDate.now().toString()).putInt("water", v.coerceIn(0, 12)).apply()

    fun allowed(perm: String) = c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
    val calendarAllowed get() = allowed(Manifest.permission.READ_CALENDAR)
    val musicAllowed get() = c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(MusicService.name(c))

    fun data(): Data {
        val now = LocalDateTime.now(); val am = c.getSystemService(AudioManager::class.java); val bm = c.getSystemService(BatteryManager::class.java)
        val alarm = c.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
            ?.takeIf { it.toLocalDateTime().isBefore(now.plusDays(1)) }?.let { "Alarm " + it.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm", Locale.ENGLISH)) }
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return Data(
            now = now, h24 = DateFormat.is24HourFormat(c), alarm = alarm, battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100), charging = bm.isCharging, discFace = discFace, torch = torch,
            ringer = when (am.ringerMode) { AudioManager.RINGER_MODE_SILENT -> 2; AudioManager.RINGER_MODE_VIBRATE -> 1; else -> 0 },
            volume = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 10f / max).roundToInt(),
            music = if (musicAllowed) MusicService.current(c) else null, musicAllowed = musicAllowed, event = if (calendarAllowed) nextEvent(now) else null, calendarAllowed = calendarAllowed,
            water = water, habitName = str("habitName").ifEmpty { "Reading" }, habitDays = habitDays(), tasks = tasks(), site = host,
            weather = reading(Source.WEATHER)?.let(Parse::weather), uptime = reading(Source.UPTIME)?.let { Parse.uptime(it, now.toLocalDate()) },
            speed = reading(Source.SPEED)?.let(Parse::speed), clicks = reading(Source.SEARCH)?.let(Parse::clicks), ranks = reading(Source.SEARCH)?.let(Parse::ranks),
            visitors = reading(Source.VISITORS)?.let(Parse::visitors), wp = reading(Source.WORDPRESS)?.let(Parse::wp), deploy = reading(Source.DEPLOY)?.let { Parse.deploy(it, Instant.now()) },
            commits = reading(Source.COMMITS)?.let(Parse::commits), domain = reading(Source.DOMAIN)?.let { Parse.domain(it, now.toLocalDate()) },
            trouble = Source.entries.mapNotNull { s -> trouble(s)?.let { s to it } }.toMap(),
        )
    }

    private fun nextEvent(now: LocalDateTime): Event? = runCatching {
        val z = ZoneId.systemDefault(); val from = now.atZone(z).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, from + 7 * 86_400_000L) }.build()
        c.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END),
            "${CalendarContract.Instances.ALL_DAY}=0 AND ${CalendarContract.Instances.VISIBLE}=1 AND ${CalendarContract.Instances.SELF_ATTENDEE_STATUS}!=${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}",
            null, CalendarContract.Instances.BEGIN + " ASC")?.use { q ->
            while (q.moveToNext()) { if (q.getLong(2) <= from) continue
                return@use Event(q.getString(0)?.ifBlank { null } ?: "No title", Parse.whenText(now, Instant.ofEpochMilli(q.getLong(1)).atZone(z).toLocalDateTime(), DateFormat.is24HourFormat(c)), q.getLong(1) - from < 3_600_000) }
            null
        }
    }.getOrNull()
}
