package app.dotwidgets

import app.dotwidgets.Face.Companion.COUNT
import app.dotwidgets.Face.Companion.DISC
import app.dotwidgets.Face.Companion.PAD
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Where a tap on an empty widget leads inside the app. */
enum class Section { TOP, ACCESS, WEATHER, SITE, LISTS }

/** Every widget, with its size on the design grid. tools/gen.py reads this list to write the manifest entries. */
enum class W(val title: String, val cols: Int, val rows: Int, val group: String, val source: Source? = null, val draw: Face.(Data) -> Unit) {
    CLOCK("Clock", 4, 2, "Daily", draw = Face::clock),
    TALL("Tall clock", 1, 2, "Daily", draw = Face::tall),
    ANALOG("Analog clock", 2, 2, "Daily", draw = Face::analog),
    WEATHER("Weather", 2, 2, "Daily", Source.WEATHER, Face::weather),
    DISC("Battery disc", 2, 2, "Daily", draw = Face::disc),
    MUSIC("Music", 4, 2, "Daily", draw = Face::music),
    EVENT("Next event", 2, 1, "Daily", draw = Face::event),
    TORCH("Torch", 1, 1, "Daily", draw = Face::torch),
    RINGER("Ringer", 1, 1, "Daily", draw = Face::ringer),
    VOLUME("Volume", 4, 1, "Daily", draw = Face::volume),
    YEAR("Year progress", 4, 2, "Daily", draw = Face::year),
    MONTH("Month", 2, 2, "Daily", draw = Face::month),
    TASKS("Tasks", 2, 2, "Daily", draw = Face::tasks),
    WATER("Water", 2, 2, "Daily", draw = Face::water),
    HABIT("Habit", 4, 1, "Daily", draw = Face::habit),
    UPTIME("Uptime", 4, 2, "Websites", Source.UPTIME, Face::uptime),
    VISITORS("Visitors", 4, 2, "Websites", Source.VISITORS, Face::visitors),
    COMMITS("Commits", 4, 2, "Websites", Source.COMMITS, Face::commits),
    SPEED("Page speed", 2, 2, "Websites", Source.SPEED, Face::speed),
    VITALS("Web vitals", 2, 2, "Websites", Source.SPEED, Face::vitals),
    CLICKS("Search clicks", 2, 2, "Websites", Source.SEARCH, Face::clicks),
    RANK("Keyword rank", 2, 2, "Websites", Source.SEARCH, Face::rank),
    UPDATES("Site updates", 2, 2, "Websites", Source.WORDPRESS, Face::updates),
    LOAD("Server load", 2, 2, "Websites", Source.WORDPRESS, Face::load),
    LEADS("New leads", 2, 2, "Websites", Source.WORDPRESS, Face::leads),
    DOMAIN("Domain expiry", 2, 2, "Websites", Source.DOMAIN, Face::domain),
    DEPLOY("Deploy status", 2, 1, "Websites", Source.DEPLOY, Face::deploy),
    TALK("Talk to Claude", 1, 1, "Claude", draw = Face::talk),
    ORB("Talk disc", 2, 2, "Claude", draw = Face::orb),
    ASK("Ask bar", 4, 1, "Claude", draw = Face::ask),
    STARTERS("Talk starters", 2, 2, "Claude", draw = Face::starters);

    val designW get() = cols * 98f - 12
    val designH get() = rows * 98f - 12
    val isRound get() = this in ROUND

    companion object {
        val ROUND = setOf(ANALOG, DISC, TORCH, RINGER, SPEED, TALK, ORB)
        /** Widgets that change with the time of day, not with a download. */
        val EACH_MINUTE = listOf(CLOCK, TALL)
        val TIMED = listOf(CLOCK, TALL, ANALOG, DISC, EVENT, YEAR, MONTH, WATER, HABIT, UPTIME, DOMAIN, VOLUME, RINGER)
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private fun group(n: Int) = String.format(Locale.UK, "%,d", n)
private fun short(n: Int) = when { n < 10_000 -> "$n"; n < 1_000_000 -> "${n / 1000}k"; else -> "999k" }
private fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

// ---------------------------------------------------------------- time

/** The time as text; the second pattern is for phones set to the 12-hour clock. */
private fun Data.time(f24: String, f12: String = f24) = now.format(java.time.format.DateTimeFormatter.ofPattern(if (h24) f24 else f12, java.util.Locale.ENGLISH))

/** Drawn as dots each minute: Android ignores an app's own fonts inside widgets, so a TextClock cannot show them. */
private fun Face.clock(d: Data) {
    card()
    val i = d.now.hour * 2 + d.now.minute / 30
    num(d.time("HH:mm", "h:mm"), PAD, PAD, pitch = 9f)
    text(d.time("EEE d MMM"), right, PAD, align = 2)
    d.alarm?.let { small(it, right, PAD + 20, 2, 110f) }
    wide(49, 1, bottom - 26) { c, _ -> if (c < i) ON else if (c == i) HOT else OFF }
    spread(listOf("00", "06", "12", "18", "24"))
    whole("open:clock", d.time("HH:mm", "h:mm a") + ", " + d.now.format(DAY))
}

private fun Face.tall(d: Data) {
    card()
    val x = (w - 66) / 2; val gap = (h - 2 * PAD - 122) / 2
    num(d.time("HH", "hh"), x, PAD); num(d.time("mm"), x, PAD + 42 + gap)
    text(d.time("EEE"), w / 2, bottom - 38, align = 1); small(d.time("d MMM"), w / 2, bottom - 18, 1)
    whole("open:clock", d.time("HH:mm", "h:mm a") + ", " + d.now.format(DAY))
}

/** The face only. The hands are drawn by [hand] and turned by the home screen's own clock. */
private fun Face.analog(d: Data) {
    round()
    val r = min(w, h) / 2; val k = r / 92
    for (i in 0 until 60) { val a = i / 30.0 * PI
        dot(w / 2 + (Math.sin(a) * 78 * k).toFloat(), h / 2 - (cos(a) * 78 * k).toFloat(), (if (i % 5 == 0) 5.6f else 3.4f) * k, if (i % 5 == 0) t.h else t.o) }
    whole("open:clock", "Analog clock")
}

/** 0 hour, 1 minute, 2 second. Points at twelve. */
fun Face.hand(which: Int) {
    val k = min(w, h) / 184
    when (which) {
        0 -> for (r in 0..44 step 11) dot(w / 2, h / 2 - r * k, 9.6f * k, t.f)
        1 -> for (r in 0..63 step 7) dot(w / 2, h / 2 - r * k, 5.6f * k, t.f)
        else -> dot(w / 2, h / 2 - 78 * k, 9.6f * k, t.r)
    }
}

private fun Face.year(d: Data) {
    card()
    val len = d.now.toLocalDate().lengthOfYear(); val day = d.now.dayOfYear
    head("${d.now.year}", if (day == len) "Last day" else plural(len - day, "day") + " left", inner / 2)
    num("${day * 100 / len}%", right, PAD, fromRight = true)
    wide(49, 8, bottom) { c, r -> val i = r * 49 + c + 1; if (i > len) NONE else if (i < day) ON else if (i == day) HOT else OFF }
    whole("open:calendar", "Day $day of $len")
}

private fun Face.month(d: Data) {
    card()
    val date = d.now.toLocalDate(); val len = date.lengthOfMonth(); val first = date.withDayOfMonth(1).dayOfWeek.value - 1
    topLine(d.now.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), if (len == date.dayOfMonth) "Last day" else "${len - date.dayOfMonth} left")
    val weeks = (first + len + 6) / 7; val px = inner / 7; val py = min(22f, (h - 2 * PAD - 32) / weeks); val top = bottom - weeks * py + (py - COUNT) / 2
    for (n in 1..len) { val k = first + n - 1
        dot(PAD + (k % 7 + .5f) * px, top + (k / 7 + .5f) * py, COUNT, if (n < date.dayOfMonth) t.f else if (n == date.dayOfMonth) t.r else t.o) }
    whole("open:calendar", "Day ${date.dayOfMonth} of $len")
}

private fun Face.event(d: Data) {
    card()
    val e = d.event
    dot(PAD + 5, PAD + 9, DISC, if (e?.soon == true) t.r else t.o)
    small(if (!d.calendarAllowed) "Calendar" else e?.whenText ?: "Next 7 days", PAD + 18, PAD, max = inner - 18)
    text(if (!d.calendarAllowed) "Tap to allow" else e?.title ?: "No more events", PAD, bottom - 22, 17f)
    whole(if (d.calendarAllowed) "open:calendar" else "setup:ACCESS", if (e == null) "No more events" else "${e.title}, ${e.whenText}")
}

// ---------------------------------------------------------------- shared 2x2 and 4x2 shapes

/** Shown until a source has delivered its first reading. */
private fun Face.waiting(title: String, d: Data, s: Source, section: Section = Section.SITE) {
    card()
    val why = d.trouble[s] ?: Trouble.WAITING
    head(title, why.text); num("--", if (w > 250) right else PAD, if (w > 250) PAD else numberY, col = t.o, fromRight = w > 250)
    if (w > 250) wide(49, 5, bottom - 26) { _, _ -> OFF } else wide(21, 4, bottom) { _, _ -> OFF }
    whole(if (why == Trouble.SETUP || why == Trouble.REFUSED) "setup:$section" else "refresh:$s", "$title. ${why.text}")
}

/** The line under the title: the normal note, or why the reading is old. */
private fun Data.note(s: Source, normal: String) = trouble[s]?.takeIf { it != Trouble.WAITING }?.text ?: normal

private fun Face.numberCard(title: String, sub: String, n: String, unit: String = "", bars: (Int, Int) -> Int) {
    card(); head(title, sub)
    val used = num(n, PAD, numberY, inner - if (unit.isEmpty()) 0f else width(unit, 13f) + 8)
    if (unit.isNotEmpty()) small(unit, PAD + used + 8, numberY + 26)
    wide(21, 4, bottom, bars)
}

private fun levels(v: List<Int>, rows: Int, floor: Int = 0): List<Int> {
    val top = max(1, v.maxOrNull() ?: 1); return v.map { if (it <= 0) floor else max(1, (it.toFloat() / top * rows).roundToInt()) }
}

private fun Face.list(title: String, side: String, rows: List<Pair<String, String>>) {
    card(); topLine(title, side)
    rows.take(3).forEachIndexed { i, (a, b) -> val y = bottom - 20 - (min(rows.size, 3) - 1 - i) * 32
        val bw = min(width(b, 15f), inner / 2); text(b, right, y, col = t.m, align = 2, max = inner / 2); text(a, PAD, y, max = inner - bw - 8) }
}

private fun Face.countDots(n: Int, of: Int = 8, last: Int = ON) {
    val px = inner / of; for (i in 0 until of) dot(PAD + (i + .5f) * px, bottom - 7, COUNT, color(if (i < n - 1 || (i < n && last == ON)) ON else if (i < n) last else OFF))
}

// ---------------------------------------------------------------- daily

private const val CLOUD = "000111000,001000100,011000011,100000001,111111111"
private const val SUN = "0001000,0100010,0011100,1011101,0011100,0100010,0001000"
private const val SPRINKLE = "010010010,100100100"
private const val FLAKES = "100010001,001000100"
private const val BOLT = "000110000,000100000"
private const val FOG = "111111100,000000000,001111111,000000000,111111100"

private fun Face.weather(d: Data) {
    val x = d.weather ?: return waiting("Weather", d, Source.WEATHER, Section.WEATHER)
    card(); head(x.city, d.note(Source.WEATHER, x.note), inner - 44)
    val cx = right - 18; val cy = PAD + 10
    when (x.code) {
        0, 1 -> bits(SUN, right - 14, PAD + 14, t.f)
        2, 3 -> bits(CLOUD, cx, cy, t.f)
        45, 48 -> bits(FOG, cx, cy, t.f)
        else -> { bits(CLOUD, cx, cy, t.f); bits(if (x.code in 71..77 || x.code in 85..86) FLAKES else if (x.code >= 95) BOLT else SPRINKLE, cx, PAD + 28, if (x.code in 71..86 && x.code !in 80..82) t.f else t.r) }
    }
    num("${x.temp}°", PAD, numberY)
    ends("Low ${x.low}°".replace('-', '−'), "High ${x.high}°".replace('-', '−'))
    whole("refresh:WEATHER", "${x.city}, ${x.temp} degrees, ${x.note}")
}

private val SMALL = listOf("111,101,101,101,111", "010,110,010,010,111", "111,001,111,100,111", "111,001,111,001,111", "101,101,111,001,001", "111,100,111,001,111",
    "111,100,111,101,111", "111,001,001,001,001", "111,101,111,101,111", "111,101,111,001,111").map { it.split(',') }

private fun digits(n: Int): Set<Pair<Int, Int>> {
    val s = "$n"; val x0 = (6 - (s.length * 4 - 2) / 2f).roundToInt()
    return buildSet { s.forEachIndexed { k, ch -> SMALL[ch - '0'].forEachIndexed { r, l -> l.forEachIndexed { c, b -> if (b == '1') add(x0 + k * 4 + c - 6 to r - 2) } } } }
}

/** The 137-dot disc, the same dots as the phone's own Glyph Matrix. */
private fun Face.disc137(f: (x: Int, y: Int, q: Int) -> Int) {
    round(); val k = min(w, h) / 184; val s = 12 * k
    grid(w / 2 - 6.5f * s, h / 2 - 6.5f * s, 13, 13, s, s, DISC * k) { c, r -> val x = c - 6; val y = r - 6; val q = x * x + y * y; if (q > 42) NONE else f(x, y, q) }
}
private fun turn(x: Int, y: Int) = ((atan2(x.toDouble(), -y.toDouble()) / (2 * PI)) + 1) % 1

private fun Face.disc(d: Data) {
    val lv = d.battery; val dig = digits(lv); val low = lv <= 20 && !d.charging
    val days = Duration.between(LocalDateTime.of(2000, 1, 6, 18, 14), d.now).toMinutes() / 1440.0; val ph = (days % 29.5306) / 29.5306; val mins = d.now.minute / 60.0
    when (d.discFace) {
        0 -> disc137 { x, y, _ -> if ((x to y) in dig) (if (low) HOT else ON) else if ((6.5 - y) / 13 <= lv / 100.0) MID else OFF }
        1 -> disc137 { x, y, _ -> val e = sqrt(42.0 - y * y) * cos(2 * PI * ph); if (if (ph < .5) x >= e else x <= -e) ON else OFF }
        else -> disc137 { x, y, q -> if (q >= 26) (if (turn(x, y) <= mins) ON else OFF) else if (q == 0) HOT else OFF }
    }
    whole("disc", listOf("Battery $lv percent", "Moon phase", "Minutes past the hour")[d.discFace] + ". Tap for the next face")
}

private const val I_TORCH = "0111111110,0100000010,0111111110,0111111110,0011111100,0001111000,0001001000,0001001000,0001111000,0001111000"
private const val I_BELL = "0000110000,0001111000,0011111100,0011111100,0011111100,0011111100,0111111110,1111111111,0000000000,0000110000"
private const val I_VIBRATE = "0001111000,0001111000,0101111010,0101111010,1101111011,1101111011,0101111010,0101111010,0001111000,0001111000"
private const val I_MIC = "0000110000,0001111000,0001111000,0101111010,0101111010,0100110010,0110000110,0011111100,0000110000,0001111000"
private val I_MUTE = I_BELL.split(',').mapIndexed { r, l -> l.mapIndexed { c, b -> if (c == r) '1' else if (c == r + 1) '0' else b }.joinToString("") }.joinToString(",")

private fun Face.icon(bits: String, col: Int) { val k = min(w, h) / 86; bits(bits, w / 2, h / 2, col, 4 * k, 3.4f * k) }

private fun Face.torch(d: Data) { round(d.torch); icon(I_TORCH, if (d.torch) t.s else t.f); whole("torch", if (d.torch) "Torch on" else "Torch off") }
private fun Face.ringer(d: Data) {
    round(); icon(listOf(I_BELL, I_VIBRATE, I_MUTE)[d.ringer], if (d.ringer == 2) t.r else t.f)
    whole("ringer", listOf("Ring", "Vibrate", "Silent")[d.ringer] + ". Tap to change")
}

private fun clock(ms: Long) = (ms / 1000).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }

private fun Face.music(d: Data) {
    card()
    val m = d.music; val on = m?.playing == true; val eq = intArrayOf(2, 4, 3, 5, 2, 3, 4, 1, 3, 2, 1)
    text(m?.title?.ifBlank { "Unknown title" } ?: "Nothing playing", PAD, PAD, 17f, max = inner - 93)
    small(m?.artist ?: if (d.musicAllowed) "Tap play to resume" else "Tap to allow access", PAD, PAD + 22, max = inner - 93)
    if (!d.musicAllowed) hot(0f, 0f, w, PAD + 44, "setup:ACCESS", "Allow access to music controls") else hot(0f, 0f, w, PAD + 44, "open:music", m?.title ?: "Open music")
    grid(right - 77, PAD, 11, 5, 7f) { c, r -> if (on && 5 - r <= eq[c]) ON else OFF }
    val cy = bottom - 24; val midY = (PAD + 44 + cy - 24) / 2
    val at = if (m != null && m.length > 0) (m.position * 49 / m.length).toInt().coerceIn(0, 48) else -1
    grid(PAD, midY - 3.5f, 49, 1, inner / 49, 7f) { c, _ -> if (c < at) ON else if (c == at) HOT else OFF }
    if (m != null && m.length > 0) { small(clock(m.position), PAD, cy - 9); small(clock(m.length), right, cy - 9, 2) }
    button(w / 2 - 60, cy, "prev", "prev", "Previous track"); button(w / 2, cy, if (on) "pause" else "play", "play", if (on) "Pause" else "Play", true); button(w / 2 + 60, cy, "next", "next", "Next track")
}

private fun Face.volume(d: Data) {
    card(); val y = h / 2
    text("Volume", PAD, y - 19, max = 88f); small(if (d.volume == 0) "Muted" else "${d.volume * 10}%", PAD, y + 1, max = 88f)
    val x = PAD + 100; val px = min(14f, (right - 108 - 12 - x) / 10)
    grid(x, y - 12, 10, 2, px, 12f, DISC) { c, _ -> if (c < d.volume) ON else OFF }
    button(right - 84, y, "minus", "volume:-1", "Volume down"); button(right - 24, y, "plus", "volume:1", "Volume up", true)
}

private fun Face.tasks(d: Data) {
    card(); val left = d.tasks.count { !it.done }
    topLine("Today", if (d.tasks.isEmpty()) "" else if (left == 0) "All done" else "$left left")
    if (d.tasks.isEmpty()) { text("Add your tasks", PAD, bottom - 22, 17f); return whole("setup:LISTS", "Add your tasks") }
    d.tasks.take(3).forEachIndexed { i, k ->
        val cy = bottom - 10 - (2 - i) * 44; val col = if (k.done) t.m else t.f
        bits(if (k.done) "00000,00001,10010,01100,00000" else "11111,10001,10001,10001,11111", PAD + 10, cy, col)
        text(k.name, PAD + 32, cy - 10, col = col, max = inner - 32)
        hot(0f, cy - 22, w, min(h, cy + 22), "task:$i", k.name + if (k.done) ", done" else ", not done")
    }
}

private fun Face.water(d: Data) {
    card(); head("Water", if (d.water >= 8) "Goal reached" else "${8 - d.water} to go", inner - 52)
    num("${d.water}", PAD, numberY); countDots(d.water)
    hot(0f, 60f, w, h, "water:-1", "${d.water} glasses. Tap to take one away")
    button(right - 19, PAD + 19, "plus", "water:1", "Add a glass", true)
}

private fun Face.habit(d: Data) {
    card(); val y = h / 2; val today = d.now.toLocalDate(); val done = today in d.habitDays
    var run = 0; var day = if (done) today else today.minusDays(1); while (day in d.habitDays) { run++; day = day.minusDays(1) }
    text(d.habitName, PAD, y - 19, max = 92f); small(if (run == 0) "Start today" else "$run day streak", PAD, y + 1, max = 92f)
    val x = PAD + 104; val px = min(14f, (right - 48 - 14 - x) / 14)
    grid(x, y - 12, 14, 2, px, 12f, min(DISC, px * .82f)) { c, r -> val i = 27 - (c * 2 + r); if (today.minusDays(i.toLong()) in d.habitDays) ON else if (i == 0) HOT else OFF }
    button(right - 24, y, "check", "habit", if (done) "Done today" else "Mark today as done", done)
}

// ---------------------------------------------------------------- websites

private fun Face.uptime(d: Data) {
    val u = d.uptime ?: return waiting("Uptime", d, Source.UPTIME)
    card()
    val ok = u.days.sumOf { it.first }; val bad = u.days.sumOf { it.second }; val pct = ok * 1000L / max(1, ok + bad)
    head(d.site ?: "Uptime", if (!u.up) "Down now" else d.note(Source.UPTIME, "All good"), inner - 160)
    num(if (pct == 1000L) "100%" else "${pct / 10}.${pct % 10}%", right, PAD, 150f, if (u.up) t.f else t.r, fromRight = true)
    wide(49, 5, bottom - 26) { c, r -> val (g, b) = u.days.getOrElse(c - (49 - u.days.size)) { 0 to 0 }
        val red = if (b == 0) 0 else max(1, (b * 5f / (g + b)).roundToInt()); if (g + b == 0) OFF else if (5 - r <= red) HOT else ON }
    val out = u.days.count { it.second > 0 }
    spread(listOf("49 days ago", if (out == 0) "No outages" else plural(out, "day") + " with outages", "Today"))
    whole("open:site", "Uptime ${pct / 10.0} percent, ${if (u.up) "up now" else "down now"}")
}

private fun Face.visitors(d: Data) {
    val v = d.visitors ?: return waiting("Visitors", d, Source.VISITORS)
    card(); head("Visitors", d.note(Source.VISITORS, "Today"), inner - 170); num(short(v.total), right, PAD, 160f, fromRight = true)
    val top = max(1, v.hours.maxOrNull() ?: 1)
    wide(49, 7, bottom - 26) { c, r -> val hr = c / 2; val n = v.hours.getOrElse(hr) { 0 }; val lv = if (n == 0) 0 else max(1, (n * 7f / top).roundToInt())
        if (hr <= d.now.hour && 7 - r <= lv) (if (hr == d.now.hour && 7 - r == lv) HOT else ON) else OFF }
    spread(listOf("00", "06", "12", "18", "24")); whole("refresh:VISITORS", "${v.total} visitors today")
}

private fun Face.commits(d: Data) {
    val v = d.commits ?: return waiting("Commits", d, Source.COMMITS)
    card(); head("Commits", d.note(Source.COMMITS, "Last 49 weeks"), inner - 170); num(short(v.total), right, PAD, 160f, fromRight = true)
    val busy = v.days.filter { it > 0 }.sorted().let { if (it.isEmpty()) 1 else it[it.size / 2] }
    wide(49, 7, bottom) { c, r -> val n = v.days.getOrElse(c * 7 + r) { -1 }; if (n < 0) NONE else if (n == 0) OFF else if (n < busy) MID else ON }
    whole("refresh:COMMITS", "${v.total} commits in the last 49 weeks")
}

private fun Face.speed(d: Data) {
    val v = d.speed; val dig = digits(v?.score ?: 0)
    disc137 { x, y, q -> if (q >= 26) (if (dig.size > 25 && abs(y) <= 3) (if ((x to y) in dig) ON else NONE) else if (v != null && turn(x, y) <= v.score / 100.0) (if (v.score < 50) HOT else ON) else OFF) else if (v == null) (if (y == 0 && abs(x) in 1..2) MID else NONE) else if ((x to y) in dig) ON else NONE }
    val why = d.trouble[Source.SPEED]
    whole(if (v == null && why != Trouble.OFFLINE) "setup:SITE" else "refresh:SPEED", if (v == null) "Page speed. ${(why ?: Trouble.WAITING).text}" else "Page speed ${v.score} out of 100")
}

private fun Face.vitals(d: Data) {
    val v = d.speed ?: return waiting("Vitals", d, Source.SPEED)
    list("Vitals", v.verdict, listOf("LCP" to v.lcp, v.middleName to v.middle, "CLS" to v.cls)); whole("refresh:SPEED", "Web vitals. ${v.verdict}")
}

private fun Face.clicks(d: Data) {
    val v = d.clicks ?: return waiting("Clicks", d, Source.SEARCH)
    val lv = levels(v.days.takeLast(21), 4); numberCard("Clicks", d.note(Source.SEARCH, v.change), short(v.week)) { c, r -> if (4 - r <= lv.getOrElse(c - (21 - lv.size)) { 0 }) ON else OFF }
    whole("refresh:SEARCH", "${v.week} search clicks in 7 days, ${v.change}")
}

private fun Face.rank(d: Data) {
    val v = d.ranks ?: return waiting("Ranking", d, Source.SEARCH)
    if (v.isEmpty()) { card(); head("Ranking", "No searches yet") } else list("Ranking", "Top ${min(3, v.size)}", v)
    whole("refresh:SEARCH", "Keyword ranking. " + v.joinToString { "${it.first} ${it.second}" })
}

private fun Face.updates(d: Data) {
    val v = d.wp ?: return waiting("Updates", d, Source.WORDPRESS)
    card(); head("Updates", d.note(Source.WORDPRESS, if (v.updates == 0) "All up to date" else "Ready to install")); num("${v.updates}", PAD, numberY); countDots(v.updates)
    whole("open:updates", plural(v.updates, "site update"))
}

private fun Face.load(d: Data) {
    val v = d.wp ?: return waiting("Server", d, Source.WORDPRESS)
    val lv = v.loadHistory.takeLast(21).map { if (it <= 0) 0 else ((it + 24) / 25).coerceIn(1, 4) }
    val sub = when { v.load == null -> "Host hides this"; v.load >= 90 -> "Very busy"; v.load >= 60 -> "Busy"; else -> "Normal" }
    numberCard("Server", d.note(Source.WORDPRESS, sub), v.load?.let { "$it%" } ?: "--") { c, r -> val i = c - (21 - lv.size); val n = lv.getOrElse(i) { 0 }
        if (4 - r > n) OFF else if ((v.load ?: 0) >= 90 && i == lv.lastIndex) HOT else ON }
    whole("refresh:WORDPRESS", "Server load ${v.load ?: "unknown"} percent")
}

private fun Face.leads(d: Data) {
    val v = d.wp ?: return waiting("Leads", d, Source.WORDPRESS); card()
    if (v.leadsWeek == null) { head("Leads", "No form plugin"); num("--", PAD, numberY, col = t.o); countDots(0) }
    else { head("Leads, 7 days", d.note(Source.WORDPRESS, if (v.leadsToday == 0) "None today" else "${v.leadsToday} today")); num(short(v.leadsWeek), PAD, numberY); countDots(v.leadsWeek, last = if (v.leadsToday > 0) HOT else ON) }
    whole("open:admin", "${v.leadsWeek ?: 0} leads in 7 days")
}

private fun Face.domain(d: Data) {
    val v = d.domain ?: return waiting("Domain", d, Source.DOMAIN); card()
    head("Domain", d.note(Source.DOMAIN, v.name)); val soon = v.daysLeft <= 30; val n = "${max(0, v.daysLeft)}"
    val used = num(n, PAD, numberY, inner - 40, if (v.daysLeft <= 14) t.r else t.f); small("days", PAD + used + 8, numberY + 26)
    val at = 20 - (v.daysLeft.coerceIn(0, 365) * 20 / 365)
    wide(21, 1, bottom) { c, _ -> if (c < at) ON else if (c == at) (if (soon) HOT else ON) else OFF }
    whole("refresh:DOMAIN", "${v.name} expires in ${v.daysLeft} days")
}

private fun Face.deploy(d: Data) {
    card(); val v = d.deploy
    dot(PAD + 5, PAD + 9, DISC, if (v?.failed == true) t.r else t.h)
    small(v?.ago ?: "Deploy", PAD + 18, PAD, max = inner - 18); text(v?.text ?: (d.trouble[Source.DEPLOY] ?: Trouble.WAITING).text, PAD, bottom - 22, 17f)
    whole(if (v == null) "setup:SITE" else "refresh:DEPLOY", if (v == null) "Deploy status" else "${v.text}, ${v.ago}")
}

// ---------------------------------------------------------------- Claude

private fun Face.talk(@Suppress("UNUSED_PARAMETER") d: Data) { round(); icon(I_MIC, t.f); whole("claude", "Talk to Claude") }

private val DISC_MIC = "0011100,0011100,1011101,1011101,1011101,1000001,0111110,0001000,0011100".split(',')
private fun Face.orb(@Suppress("UNUSED_PARAMETER") d: Data) { disc137 { x, y, _ -> if (DISC_MIC.getOrNull(y + 4)?.getOrNull(x + 3) == '1') ON else OFF }; whole("claude", "Talk to Claude") }

private fun Face.ask(@Suppress("UNUSED_PARAMETER") d: Data) {
    card(); val y = h / 2; text("Claude", PAD, y - 19); small("Type or talk", PAD, y + 1)
    whole("claude", "Open Claude"); button(right - 84, y, "keys", "claude:new", "Type to Claude"); button(right - 24, y, "mic", "claude", "Talk to Claude", true)
}

val TOPICS = listOf("Plan my day", "Fix an error", "Draft a reply")
private fun Face.starters(@Suppress("UNUSED_PARAMETER") d: Data) {
    card(); topLine("Talk about", "Claude")
    TOPICS.forEachIndexed { i, s -> val cy = bottom - 10 - (2 - i) * 44
        text(s, PAD, cy - 10, max = inner - 24); bits("100,010,001,010,100", right - 6, cy, t.m); hot(0f, cy - 22, w, min(h, cy + 22), "claude:$i", "Talk about: $s") }
}
