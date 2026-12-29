package app.dotwidgets

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParseTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Test fun weather() {
        val codes = JSONArray(List(48) { if (it == 15) 61 else 3 })
        val o = JSONObject("""{"current":{"time":"2026-12-29T08:00","temperature_2m":-0.4,"weather_code":3},"daily":{"temperature_2m_min":[-2.6],"temperature_2m_max":[8.5]}}""").put("hourly", JSONObject().put("weather_code", codes))
        assertEquals(Weather("Prague", 0, -3, 9, 3, "Rain later"), Parse.weather(Parse.openMeteo("Prague", o)))
        o.getJSONObject("current").put("time", "2026-12-29T16:00"); assertEquals("Cloudy", Parse.openMeteo("Prague", o).getString("note"))
    }

    @Test fun uptimeCountsPerDayAndForgetsOldDays() {
        var o: JSONObject? = null
        for (i in 60 downTo 0) { o = Parse.addCheck(o, today.minusDays(i.toLong()), true); if (i == 3) o = Parse.addCheck(o, today.minusDays(3), false) }
        val u = Parse.uptime(o!!, today)
        assertEquals(49, o.getJSONObject("days").length()); assertEquals(49, u.days.size); assertEquals(1 to 1, u.days[45]); assertEquals(1 to 0, u.days[48]); assertEquals(true, u.up)
    }

    private val lab = """"lighthouseResult":{"categories":{"performance":{"score":0.978}},"audits":{"largest-contentful-paint":{"numericValue":2612.3},"total-blocking-time":{"numericValue":80.4},"cumulative-layout-shift":{"numericValue":0.004}}}"""
    @Test fun pageSpeedPrefersRealVisitors() {
        assertEquals(Speed(98, "2.6 s", "TBT", "80 ms", "0.00", "1 to fix"), Parse.speed(Parse.pageSpeed(JSONObject("{$lab}"))))
        val f = """"loadingExperience":{"metrics":{"LARGEST_CONTENTFUL_PAINT_MS":{"percentile":1800},"INTERACTION_TO_NEXT_PAINT":{"percentile":120},"CUMULATIVE_LAYOUT_SHIFT_SCORE":{"percentile":2}}}"""
        assertEquals(Speed(98, "1.8 s", "INP", "120 ms", "0.02", "All pass"), Parse.speed(Parse.pageSpeed(JSONObject("{$lab,$f}"))))
    }

    @Test fun searchFillsMissingDays() {
        val days = JSONObject().put("rows", JSONArray((0..13).filter { it != 2 }.map { JSONObject("""{"keys":["${today.minusDays(3L + it)}"],"clicks":${if (it < 7) 12 else 10}}""") }))
        val q = JSONObject("""{"rows":[{"keys":["wp developer"],"clicks":9,"position":3.6}]}"""); val o = Parse.search(days, q, today)
        assertEquals(Clicks(72, "+3% this week", List(7) { 0 } + List(7) { 10 } + listOf(12, 12, 12, 12, 0, 12, 12)), Parse.clicks(o)); assertEquals(listOf("wp developer" to "4"), Parse.ranks(o))
        assertEquals(0, Parse.clicks(Parse.search(JSONObject(), JSONObject(), today)).week)
        assertEquals("−50% this week", Parse.change(5, 10)); assertEquals("Last 7 days", Parse.change(5, 0))
    }

    @Test fun analytics() {
        val v = Parse.visitors(Parse.analytics(JSONObject("""{"rows":[{"dimensionValues":[{"value":"00"}],"metricValues":[{"value":"4"}]},{"dimensionValues":[{"value":"08"}],"metricValues":[{"value":"9"}]}],"totals":[{"metricValues":[{"value":"11"}]}]}""")))
        assertEquals(11, v.total); assertEquals(4, v.hours[0]); assertEquals(9, v.hours[8]); assertEquals(0, Parse.visitors(Parse.analytics(JSONObject("{}"))).total)
    }

    @Test fun wordpressKeepsHistoryAndAcceptsNoLoad() {
        val a = Parse.wordpress(JSONObject("""{"updates":7,"load":31,"leads_week":5,"leads_today":2}"""), null); val b = Parse.wordpress(JSONObject("""{"updates":0,"load":null,"leads_week":null,"leads_today":0}"""), a)
        assertEquals(WpStatus(7, 31, listOf(31), 5, 2), Parse.wp(a)); assertEquals(WpStatus(0, null, listOf(31, 0), null, 0), Parse.wp(b))
    }

    @Test fun github() {
        val now = Instant.parse("2026-12-29T08:08:00Z")
        fun run(s: String, c: String, b: String) = Parse.deploy(Parse.actions(JSONObject("""{"workflow_runs":[{"status":"$s","conclusion":$c,"head_branch":"$b","updated_at":"2026-12-29T08:04:00Z"}]}"""))!!, now)
        assertEquals(Deploy("Deployed to live", "4 min ago", false), run("completed", "\"success\"", "main")); assertEquals("Deployed", run("completed", "\"success\"", "dev").text)
        assertEquals(true, run("completed", "\"failure\"", "main").failed); assertEquals("Deploying", run("in_progress", "null", "main").text); assertNull(Parse.actions(JSONObject("""{"workflow_runs":[]}""")))
        val week = JSONObject().put("contributionDays", JSONArray(List(7) { JSONObject("""{"contributionCount":2}""") })); val part = JSONObject("""{"contributionDays":[{"contributionCount":5}]}""")
        val o = JSONObject().put("data", JSONObject().put("viewer", JSONObject().put("contributionsCollection", JSONObject().put("contributionCalendar", JSONObject().put("weeks", JSONArray(List(52) { week } + part))))))
        val v = Parse.commits(Parse.contributions(o)); assertEquals(48 * 7 + 1, v.days.size); assertEquals(48 * 14 + 5, v.total)
    }

    @Test fun domainAndWords() {
        val o = Parse.rdap("shop.example", JSONObject("""{"events":[{"eventAction":"registration","eventDate":"2020-01-22T00:00:00Z"},{"eventAction":"expiration","eventDate":"2027-01-22T04:00:00Z"}]}"""))!!
        assertEquals(Domain("shop.example", 24), Parse.domain(o, today)); assertNull(Parse.rdap("x", JSONObject("{}")))
        val now = LocalDateTime.of(2026, 12, 29, 8, 8)
        assertEquals("In 25 min", Parse.whenText(now, now.plusMinutes(25))); assertEquals("Now", Parse.whenText(now, now.minusMinutes(5))); assertEquals("Today 13:30", Parse.whenText(now, now.withHour(13).withMinute(30)))
        assertEquals("Tomorrow 9:00 AM", Parse.whenText(now, now.plusDays(1).withHour(9).withMinute(0), false)); assertEquals("Fri 08:08", Parse.whenText(now, now.plusDays(3)))
    }
}
