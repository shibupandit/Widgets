package app.dotwidgets

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.time.Instant
import kotlin.concurrent.thread

/** Add widgets, give access, and connect services. */
class MainActivity : Activity() {
    private lateinit var t: Tone; private lateinit var s: Store; private lateinit var page: LinearLayout; private lateinit var scroll: ScrollView
    /** Typed but not saved yet, so leaving to copy a key loses nothing. */
    private val drafts = HashMap<String, String>(); private val marks = HashMap<Section, View>(); private val face by lazy { Render.font(this) }
    private fun Int.dp() = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); s = Store(this)
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES; t = if (dark) Tone.DARK else Tone.LIGHT
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { setBackgroundColor(if (dark) 0xFF000000.toInt() else 0xFFE2E2DF.toInt()); clipToPadding = false; addView(page)
            setOnApplyWindowInsetsListener { v, i -> val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout()); v.setPadding(x.left, x.top + 16.dp(), x.right, x.bottom + 24.dp()); WindowInsets.CONSUMED } }
        setContentView(scroll)
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; window.insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
        build(); go(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); go(i) }
    override fun onRestart() { super.onRestart(); val y = scroll.scrollY; build(); scroll.post { scroll.scrollTo(0, y) }; redraw() }
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); if (g.any { it != 0 } && !shouldShowRequestPermissionRationale(p[0])) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))); rebuild() }
    private fun go(i: Intent) { i.action?.takeIf { it.startsWith("setup:") }?.let { a -> scroll.post { marks[Section.valueOf(a.substringAfter(':'))]?.let { scroll.smoothScrollTo(0, it.top) } } } }
    private fun redraw() { val c = applicationContext; thread { Render.update(c) } }
    private fun rebuild() { val y = scroll.scrollY; build(); scroll.post { scroll.scrollTo(0, y) }; redraw() }
    private fun say(m: String) = runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }

    // ---- pieces
    private fun words(x: String, size: Float = 15f, col: Int = t.f) = TextView(this).apply { text = x; textSize = size; setTextColor(col); typeface = face }
    private fun shape(col: Int, r: Int) = GradientDrawable().apply { setColor(col); cornerRadius = r.dp().toFloat() }
    private fun tap(col: Int, r: Int) = RippleDrawable(ColorStateList.valueOf(t.h), shape(col, r), shape(-1, r))
    private fun LinearLayout.gap(h: Int) = addView(View(context), LinearLayout.LayoutParams(1, h.dp()))
    private fun button(x: String, strong: Boolean = true, f: () -> Unit) = words(x, 15f, if (strong) t.s else t.f).apply { gravity = Gravity.CENTER; minHeight = 48.dp(); setPadding(20.dp(), 0, 20.dp(), 0); background = tap(if (strong) t.f else t.k, 24); setOnClickListener { f() }; isFocusable = true }
    private fun card(title: String, sub: String, mark: Section? = null, fill: LinearLayout.() -> Unit) {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = shape(t.s, 28); setPadding(18.dp(), 18.dp(), 18.dp(), 18.dp()); addView(words(title, 17f).apply { isAccessibilityHeading = true }); if (sub.isNotEmpty()) addView(words(sub, 13f, t.m)); gap(14); fill() }
        page.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(16.dp(), 0, 16.dp(), 12.dp()) }); mark?.let { marks[it] = v }
    }
    private fun LinearLayout.field(label: String, now: String, hint: String = "", secret: Boolean = false, lines: Int = 1): EditText {
        addView(words(label, 13f, t.m))
        val e = EditText(context).apply { setText(drafts[label] ?: now); this.hint = hint; textSize = 15f; typeface = face; setTextColor(t.f); setHintTextColor(t.m); background = shape(t.k, 14); setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp()); contentDescription = label
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or (if (secret && lines == 1) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0) or (if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            typeface = face; maxLines = lines; minimumHeight = 48.dp(); minHeight = 48.dp(); if (secret) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
        e.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(x: Editable) { drafts[label] = x.toString() }; override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {} })
        addView(e, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 4.dp(); bottomMargin = 12.dp() }); return e
    }
    private fun LinearLayout.access(name: String, why: String, ok: Boolean, f: () -> Unit) = addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 6.dp(), 0, 6.dp())
        addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(words(name)); addView(words(why, 13f, t.m)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = 12.dp() })
        addView(if (ok) words("Allowed", 13f, t.m) else button("Allow", f = f)) })
    private fun LinearLayout.state(vararg l: Source) = l.forEach { x -> val why = s.trouble(x); val name = x.name.lowercase().replaceFirstChar(Char::uppercase).replace("Wordpress", "WordPress")
        addView(words(name + ": " + when { why == Trouble.SETUP -> "not connected"; why != null -> why.text.lowercase(); else -> "updated " + Parse.ago(Instant.ofEpochMilli(s.readAt(x)), Instant.now()).lowercase() }, 13f, if (why == Trouble.REFUSED || why == Trouble.OFFLINE) t.r else t.m)) }
    private fun LinearLayout.save(vararg l: Source, f: () -> String?) = addView(button("Save") {
        val bad = f(); if (bad != null) return@button say(bad)
        forgetDrafts(); say("Saved. Checking now"); val c = applicationContext; Timing.start(c)
        thread { Net.refresh(c, l.toList(), true); Render.update(c); runOnUiThread { if (!isDestroyed) rebuild() } }
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 8.dp() })
    private fun LinearLayout.forgetDrafts() { for (i in 0 until childCount) (getChildAt(i) as? EditText)?.let { drafts.remove(it.contentDescription.toString()) } }
    /** A secret already saved is never shown again; leaving the box empty keeps it. */
    private fun LinearLayout.secret(label: String, k: String, lines: Int = 1) = field(label, "", if (s.hasSecret(k)) "Saved. Type to replace" else "", true, lines)
    private fun keep(k: String, e: EditText) { e.text.toString().trim().takeIf { it.isNotEmpty() }?.let { s.putSecret(k, it) } }

    private fun build() {
        page.removeAllViews(); marks.clear(); marks[Section.TOP] = page
        page.addView(words("Dot Widgets", 28f).apply { setPadding(24.dp(), 8.dp(), 24.dp(), 16.dp()); isAccessibilityHeading = true })
        for (g in W.entries.groupBy { it.group }) gallery(g.key, g.value)
        card("Colours", "") { addView(LinearLayout(context).apply { listOf("System", "Dark", "Light").forEachIndexed { i, n -> addView(button(n, s.theme == i) { s.theme = i; rebuild() }.apply { isSelected = s.theme == i }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = 8.dp() }) } }) }
        card("Access", "Each one is optional.", Section.ACCESS) {
            access("Calendar", "For Next event", s.calendarAllowed) { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1) }
            access("Notification access", "Android needs this for Music. It also keeps battery and ringer up to date. Your notifications are not read", s.musicAllowed) { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, MusicService.name(context).flattenToString()), Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            access("Silent mode", "Lets Ringer switch to silent", getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), Settings.ACTION_SETTINGS) }
            if (android.os.Build.VERSION.SDK_INT >= 33) access("Notifications", "Shows a way to turn the torch off", s.allowed(Manifest.permission.POST_NOTIFICATIONS)) { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) }
        }
        card("Weather", "Weather data by Open-Meteo.com", Section.WEATHER) {
            val city = field("City", s.str("city"), "For example, Prague"); state(Source.WEATHER)
            addView(button("Save") { val q = city.text.toString().trim(); if (q.isEmpty()) return@button say("Type a city first"); val c = applicationContext
                thread { val hit = try { Net.findCity(q) } catch (e: Exception) { return@thread say("No connection. Try again") } ?: return@thread say("No city called $q")
                    s.p.edit().putString("city", hit.first).putString("lat", "${hit.second}").putString("lon", "${hit.third}").apply(); s.forget(Source.WEATHER); runOnUiThread { drafts.remove("City") }; Net.refresh(c, listOf(Source.WEATHER), true); Timing.start(c); runOnUiThread { if (!isDestroyed) rebuild() } }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 8.dp() })
        }
        card("Lists", "", Section.LISTS) {
            val now = s.tasks(); val e = List(3) { field("Task ${it + 1}", now.getOrNull(it)?.name.orEmpty()) }; val h = field("Habit", s.str("habitName").ifEmpty { "Reading" })
            save { s.saveTasks(e.map { it.text.toString().trim() }.filter { it.isNotEmpty() }.map { n -> Task(n, now.firstOrNull { it.name == n }?.done ?: false) }); s.put("habitName", h.text.toString().trim()); null }
        }
        card("Website", "Uptime and domain expiry need only the address. Uptime is checked from this phone about every 15 minutes.", Section.SITE) {
            val e = field("Address", s.str("site"), "https://example.com"); state(Source.UPTIME, Source.DOMAIN)
            save(*Source.entries.filter { it !in listOf(Source.WEATHER, Source.COMMITS, Source.DEPLOY, Source.VISITORS) }.toTypedArray()) { val v = e.text.toString().trim().trimEnd('/').let { if (it.isEmpty() || it.contains("://")) it else "https://$it" }
                if (v.isNotEmpty() && (!v.startsWith("https://") || runCatching { java.net.URL(v).host.contains('.') }.getOrDefault(false).not())) "Use an address that starts with https://" else { if (v != s.str("site")) Source.entries.filter { it != Source.WEATHER && it != Source.COMMITS && it != Source.DEPLOY }.forEach(s::forget); s.put("site", v); null } }
        }
        card("Page speed and web vitals", "Needs a free PageSpeed Insights API key from Google Cloud.") { val e = secret("API key", "psi"); state(Source.SPEED); save(Source.SPEED) { keep("psi", e); null } }
        card("Google Search and Analytics", "Needs a service account key file. Give that account read access to your Search Console site and your Analytics property.") {
            val k = secret("Key file contents (JSON)", "google", 4); val g = field("Analytics property number", s.str("ga4"), "For Visitors, for example 123456789"); state(Source.SEARCH, Source.VISITORS)
            save(Source.SEARCH, Source.VISITORS) { val v = k.text.toString().trim(); val num = g.text.toString().trim()
                if (v.isNotEmpty() && runCatching { JSONObject(v).run { getString("client_email"); getString("private_key") } }.isFailure) "That is not a service account key file" else if (num.any { !it.isDigit() }) "The property number has only digits" else { keep("google", k); s.put("ga4", num); null } }
        }
        card("WordPress", "Needs the Dot Widgets plugin on your site, and an application password from your WordPress profile.") {
            val u = field("Username", s.str("wpuser")); val k = secret("Application password", "wppass"); state(Source.WORDPRESS); save(Source.WORDPRESS) { s.put("wpuser", u.text.toString().trim()); keep("wppass", k); null }
        }
        card("GitHub", "Needs a token that can read your repository and its Actions.") {
            val r = field("Repository for deploys", s.str("repo"), "owner/name"); val k = secret("Token", "github"); state(Source.COMMITS, Source.DEPLOY)
            save(Source.COMMITS, Source.DEPLOY) { val v = r.text.toString().trim(); if (v.isNotEmpty() && !Regex("[\\w.-]+/[\\w.-]+").matches(v)) "Write the repository as owner/name" else { if (v != s.str("repo")) s.forget(Source.DEPLOY); s.put("repo", v); keep("github", k); null } }
        }
    }

    private fun open(i: Intent, other: String) { runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(other)) } } }

    private fun gallery(name: String, list: List<W>) {
        page.addView(words(name, 17f).apply { setPadding(24.dp(), 4.dp(), 24.dp(), 10.dp()); isAccessibilityHeading = true })
        val row = LinearLayout(this).apply { setPadding(16.dp(), 0, 16.dp(), 0); gravity = Gravity.BOTTOM }
        for (w in list) row.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(8.dp(), 8.dp(), 8.dp(), 8.dp()); background = tap(0, 28); contentDescription = "Add ${w.title}"; isFocusable = true
            addView(ImageView(context).apply { setImageResource(resources.getIdentifier("preview_" + w.name.lowercase(), "drawable", packageName)) }, LinearLayout.LayoutParams((w.designW * .62f).toInt().dp(), (w.designH * .62f).toInt().dp()))
            addView(words(w.title, 13f, t.m).apply { setPadding(0, 8.dp(), 0, 0); isSingleLine = true; gravity = Gravity.CENTER; minWidth = 92.dp() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            setOnClickListener { val m = AppWidgetManager.getInstance(context); if (!m.isRequestPinAppWidgetSupported || !m.requestPinAppWidget(ComponentName(packageName, "app.dotwidgets.${w.name}"), null, null)) say("Hold an empty spot on your home screen and choose Widgets") } })
        page.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = 16.dp() })
    }
}
