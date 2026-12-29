package app.dotwidgets

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

private fun JSONArray.ints() = List(length()) { optInt(it) }

/** Turns stored readings into widget data, and raw answers from each service into readings. No Android, no network. */
object Parse {
    // ---- stored reading -> widget
    fun weather(o: JSONObject) = Weather(o.getString("city"), o.getInt("temp"), o.getInt("low"), o.getInt("high"), o.getInt("code"), o.getString("note"))
    fun uptime(o: JSONObject, today: LocalDate): Uptime { val d = o.getJSONObject("days")
        return Uptime(List(49) { i -> d.optJSONArray(today.minusDays(48L - i).toString())?.let { it.getInt(0) to it.getInt(1) } ?: (0 to 0) }, o.getBoolean("up")) }
    fun speed(o: JSONObject) = Speed(o.getInt("score"), o.getString("lcp"), o.getString("midName"), o.getString("mid"), o.getString("cls"), o.getString("verdict"))
    fun clicks(o: JSONObject) = Clicks(o.getInt("week"), o.getString("change"), o.getJSONArray("days").ints())
    fun ranks(o: JSONObject) = o.getJSONArray("ranks").let { a -> List(a.length()) { a.getJSONArray(it).getString(0) to a.getJSONArray(it).getString(1) } }
    fun visitors(o: JSONObject) = Visitors(o.getInt("total"), o.getJSONArray("hours").ints())
    fun wp(o: JSONObject) = WpStatus(o.getInt("updates"), if (o.isNull("load")) null else o.getInt("load"), o.getJSONArray("history").ints(), if (o.isNull("leads_week")) null else o.getInt("leads_week"), o.optInt("leads_today"))
    fun deploy(o: JSONObject, now: Instant) = Deploy(o.getString("text"), ago(Instant.parse(o.getString("at")), now), o.getBoolean("failed"))
    fun commits(o: JSONObject) = Commits(o.getInt("total"), o.getJSONArray("days").ints())
    fun domain(o: JSONObject, today: LocalDate) = Domain(o.getString("name"), ChronoUnit.DAYS.between(today, LocalDate.parse(o.getString("until"))).toInt())

    // ---- service answer -> stored reading
    private fun wet(c: Int) = c in 51..67 || c in 80..82 || c >= 95
    private fun snow(c: Int) = c in 71..77 || c in 85..86
    fun describe(c: Int) = when { c == 0 -> "Clear"; c <= 2 -> "Partly cloudy"; c == 3 -> "Cloudy"; c in 45..48 -> "Fog"; c >= 95 -> "Thunderstorm"; snow(c) -> "Snow"; wet(c) -> "Rain"; else -> "Weather" }
    fun openMeteo(city: String, o: JSONObject): JSONObject {
        val cur = o.getJSONObject("current"); val code = cur.getInt("weather_code"); val hour = LocalDateTime.parse(cur.getString("time")).hour
        val rest = o.getJSONObject("hourly").getJSONArray("weather_code").ints().drop(hour + 1).take(12); val day = o.getJSONObject("daily")
        val note = if (wet(code) || snow(code)) describe(code) else if (rest.any(::snow)) "Snow later" else if (rest.any(::wet)) "Rain later" else describe(code)
        return JSONObject().put("city", city).put("temp", cur.getDouble("temperature_2m").roundToInt()).put("low", day.getJSONArray("temperature_2m_min").getDouble(0).roundToInt())
            .put("high", day.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()).put("code", code).put("note", note)
    }

    /** Adds one check to today's tally and drops days older than the chart. */
    fun addCheck(old: JSONObject?, today: LocalDate, up: Boolean): JSONObject {
        val days = JSONObject(); val oldDays = old?.optJSONObject("days"); val first = today.minusDays(48)
        oldDays?.keys()?.forEach { if (!LocalDate.parse(it).isBefore(first)) days.put(it, oldDays.getJSONArray(it)) }
        val t = days.optJSONArray("$today")?.ints() ?: listOf(0, 0)
        return JSONObject().put("up", up).put("days", days.put("$today", JSONArray(listOf(t[0] + if (up) 1 else 0, t[1] + if (up) 0 else 1))))
    }

    private fun secs(ms: Double) = String.format(Locale.ENGLISH, "%.1f s", ms / 1000)
    fun pageSpeed(o: JSONObject): JSONObject {
        val lab = o.getJSONObject("lighthouseResult"); val a = lab.getJSONObject("audits"); val f = o.optJSONObject("loadingExperience")?.optJSONObject("metrics")
        fun field(k: String) = f?.optJSONObject(k)?.takeIf { it.has("percentile") }?.getDouble("percentile")
        val lcp = field("LARGEST_CONTENTFUL_PAINT_MS") ?: a.getJSONObject("largest-contentful-paint").getDouble("numericValue")
        val inp = field("INTERACTION_TO_NEXT_PAINT"); val mid = inp ?: a.getJSONObject("total-blocking-time").getDouble("numericValue")
        val cls = field("CUMULATIVE_LAYOUT_SHIFT_SCORE")?.div(100) ?: a.getJSONObject("cumulative-layout-shift").getDouble("numericValue")
        val misses = listOf(lcp > 2500, mid > 200, cls > .1).count { it }
        return JSONObject().put("score", (lab.getJSONObject("categories").getJSONObject("performance").getDouble("score") * 100).roundToInt()).put("lcp", secs(lcp))
            .put("midName", if (inp != null) "INP" else "TBT").put("mid", "${mid.roundToInt()} ms").put("cls", String.format(Locale.ENGLISH, "%.2f", cls)).put("verdict", if (misses == 0) "All pass" else "$misses to fix")
    }

    fun change(now: Int, before: Int) = when { before == 0 -> "Last 7 days"; now == before -> "Same as last week"
        else -> ((now - before) * 100f / before).roundToInt().let { (if (it > 0) "+" else "−") + kotlin.math.abs(it) + "% this week" } }
    fun search(byDay: JSONObject, byQuery: JSONObject, end: LocalDate): JSONObject {
        val m = HashMap<String, Int>(); byDay.optJSONArray("rows")?.let { r -> for (i in 0 until r.length()) r.getJSONObject(i).let { m[it.getJSONArray("keys").getString(0)] = it.getInt("clicks") } }
        val last = m.keys.maxOrNull()?.let(LocalDate::parse) ?: end; val days = List(21) { m["${last.minusDays(20L - it)}"] ?: 0 }
        val week = days.takeLast(7).sum(); val q = byQuery.optJSONArray("rows") ?: JSONArray()
        return JSONObject().put("week", week).put("change", change(week, days.subList(7, 14).sum())).put("days", JSONArray(days))
            .put("ranks", JSONArray(List(minOf(3, q.length())) { q.getJSONObject(it).let { r -> JSONArray(listOf(r.getJSONArray("keys").getString(0), "${r.getDouble("position").roundToInt()}")) } }))
    }

    fun analytics(o: JSONObject): JSONObject {
        val h = IntArray(24); o.optJSONArray("rows")?.let { r -> for (i in 0 until r.length()) r.getJSONObject(i).let { x ->
            x.getJSONArray("dimensionValues").getJSONObject(0).getString("value").toIntOrNull()?.takeIf { it in 0..23 }?.let { h[it] = x.getJSONArray("metricValues").getJSONObject(0).getString("value").toInt() } } }
        val total = o.optJSONArray("totals")?.optJSONObject(0)?.optJSONArray("metricValues")?.optJSONObject(0)?.optString("value")?.toIntOrNull() ?: h.sum()
        return JSONObject().put("total", total).put("hours", JSONArray(h.toList()))
    }

    fun wordpress(o: JSONObject, old: JSONObject?): JSONObject {
        val h = old?.optJSONArray("history")?.ints().orEmpty(); val load = if (o.isNull("load")) null else o.getInt("load")
        return JSONObject(o.toString()).put("history", JSONArray((h + (load ?: 0)).takeLast(21)))
    }

    fun actions(o: JSONObject): JSONObject? {
        val r = o.optJSONArray("workflow_runs")?.optJSONObject(0) ?: return null
        val end = r.optString("conclusion"); val live = r.optString("status") != "completed"
        val text = if (live) "Deploying" else when (end) { "success" -> "Deployed"; "failure", "timed_out", "startup_failure" -> "Deploy failed"; "cancelled" -> "Cancelled"; else -> "Finished" }
        return JSONObject().put("text", if (text == "Deployed" && r.optString("head_branch") in listOf("main", "master")) "Deployed to live" else text).put("at", r.getString("updated_at")).put("failed", text == "Deploy failed")
    }

    fun contributions(o: JSONObject): JSONObject {
        val w = o.getJSONObject("data").getJSONObject("viewer").getJSONObject("contributionsCollection").getJSONObject("contributionCalendar").getJSONArray("weeks")
        val days = ArrayList<Int>(); for (i in maxOf(0, w.length() - 49) until w.length()) { val d = w.getJSONObject(i).getJSONArray("contributionDays"); for (k in 0 until d.length()) days += d.getJSONObject(k).getInt("contributionCount") }
        return JSONObject().put("total", days.sum()).put("days", JSONArray(days))
    }

    fun rdap(name: String, o: JSONObject): JSONObject? {
        val e = o.optJSONArray("events") ?: return null
        for (i in 0 until e.length()) e.getJSONObject(i).let { if (it.optString("eventAction") == "expiration") return JSONObject().put("name", name).put("until", it.getString("eventDate").take(10)) }
        return null
    }

    // ---- words
    fun ago(t: Instant, now: Instant): String { val m = Duration.between(t, now).toMinutes(); return when { m < 1 -> "Just now"; m < 60 -> "$m min ago"; m < 1440 -> "${m / 60} h ago"; m < 2880 -> "Yesterday"; else -> "${m / 1440} days ago" } }
    fun whenText(now: LocalDateTime, at: LocalDateTime, h24: Boolean = true): String {
        val m = Duration.between(now, at).toMinutes(); val t = at.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.ENGLISH)); val days = ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
        return when { at <= now -> "Now"; m < 60 -> "In ${maxOf(1, m)} min"; days == 0L -> "Today $t"; days == 1L -> "Tomorrow $t"; else -> at.format(DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH)) + t }
    }
}
