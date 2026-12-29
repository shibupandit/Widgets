package app.dotwidgets

import java.time.LocalDate
import java.time.LocalDateTime

/** Everything a widget can show. Null means "no reading yet", never a made-up value. */
data class Data(
    val now: LocalDateTime, val h24: Boolean = true,
    val alarm: String? = null,
    val battery: Int = 0,
    val charging: Boolean = false,
    val discFace: Int = 0,
    val torch: Boolean = false,
    /** 0 ring, 1 vibrate, 2 silent */
    val ringer: Int = 0,
    val volume: Int = 0,
    val weather: Weather? = null,
    val music: Music? = null,
    val musicAllowed: Boolean = false,
    val event: Event? = null,
    val calendarAllowed: Boolean = false,
    val water: Int = 0,
    val habitName: String = "Reading",
    val habitDays: Set<LocalDate> = emptySet(),
    val tasks: List<Task> = emptyList(),
    val site: String? = null,
    val uptime: Uptime? = null,
    val speed: Speed? = null,
    val clicks: Clicks? = null,
    val ranks: List<Pair<String, String>>? = null,
    val visitors: Visitors? = null,
    val wp: WpStatus? = null,
    val deploy: Deploy? = null,
    val commits: Commits? = null,
    val domain: Domain? = null,
    /** Per source: why it has nothing fresh to show. Absent means fine. */
    val trouble: Map<Source, Trouble> = emptyMap(),
)

enum class Source(val everyMinutes: Long) {
    WEATHER(30), UPTIME(15), SPEED(720), SEARCH(360), VISITORS(30), WORDPRESS(15), DEPLOY(15), COMMITS(60), DOMAIN(1440)
}

enum class Trouble(val text: String) { SETUP("Tap to set up"), WAITING("Checking"), OFFLINE("No connection"), REFUSED("Check settings") }

data class Weather(val city: String, val temp: Int, val low: Int, val high: Int, val code: Int, val note: String)
data class Music(val title: String, val artist: String, val position: Long, val length: Long, val playing: Boolean)
data class Event(val title: String, val whenText: String, val soon: Boolean)
data class Task(val name: String, val done: Boolean)
/** One entry per day, oldest first, today last: good checks and failed checks. */
data class Uptime(val days: List<Pair<Int, Int>>, val up: Boolean)
data class Speed(val score: Int, val lcp: String, val middleName: String, val middle: String, val cls: String, val verdict: String)
data class Clicks(val week: Int, val change: String, val days: List<Int>)
data class Visitors(val total: Int, val hours: List<Int>)
data class WpStatus(val updates: Int, val load: Int?, val loadHistory: List<Int>, val leadsWeek: Int?, val leadsToday: Int)
data class Deploy(val text: String, val ago: String, val failed: Boolean)
data class Commits(val total: Int, val days: List<Int>)
data class Domain(val name: String, val daysLeft: Int)

/** Example readings for the widget picker and the tests. Never shown on a placed widget. */
object Sample {
    val data = Data(
        now = LocalDateTime.of(2026, 12, 29, 8, 8, 20), alarm = "Alarm 07:00", battery = 78, volume = 6,
        weather = Weather("Prague", 6, 2, 8, 61, "Rain later"),
        music = Music("Blinding Lights", "The Weeknd", 77_000, 200_000, true), musicAllowed = true,
        event = Event("Client call", "In 25 min", true), calendarAllowed = true, water = 5,
        habitDays = (1L..27L).filter { it !in listOf(12L, 18L, 24L) }.map { LocalDate.of(2026, 12, 29).minusDays(it) }.toSet(),
        tasks = listOf(Task("Send invoice", true), Task("Fix header", false), Task("Book train", false)),
        site = "shop.example",
        uptime = Uptime(List(49) { if (it == 31) 60 to 30 else 96 to 0 }, true),
        speed = Speed(98, "1.8 s", "INP", "120 ms", "0.02", "All pass"),
        clicks = Clicks(342, "+18% this week", listOf(20, 22, 19, 30, 24, 33, 36, 31, 25, 34, 38, 47, 40, 49, 52, 41, 50, 53, 66, 58, 70)),
        ranks = listOf("wp developer" to "4", "bricks expert" to "2", "site speed" to "9"),
        visitors = Visitors(1280, listOf(20, 12, 10, 14, 40, 90, 180, 260, 210)),
        wp = WpStatus(7, 31, listOf(20, 31, 22, 40, 41, 24, 38, 60, 41, 36, 22, 24, 40, 42, 58, 41, 38, 22, 44, 40, 31), 5, 2),
        deploy = Deploy("Deployed to live", "4 min ago", false),
        commits = Commits(612, kotlin.random.Random(5).let { r -> List(338) { i -> if (i % 7 == 0 || i % 7 == 6 || r.nextInt(4) == 0) 0 else 1 + r.nextInt(6) } }),
        domain = Domain("shop.example", 24),
    )
}
