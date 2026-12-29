package app.dotwidgets

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.min

/** The two approved colour sets. Red is only for now, today, a peak, a warning. */
class Tone(val s: Int, val f: Int, val m: Int, val o: Int, val h: Int, val r: Int, val k: Int) {
    companion object {
        private fun c(v: Long) = (0xFF000000 or v).toInt()
        val DARK = Tone(c(0x141414), c(0xFFFFFF), c(0xA6A6A6), c(0x363636), c(0x5A5A5A), c(0xFF4B2B), c(0x262626))
        val LIGHT = Tone(c(0xF4F4F2), c(0x111111), c(0x5C5C5C), c(0xCFCFCC), c(0xABABA7), c(0xCF2A0A), c(0xE4E4E1))
    }
}

/** A place on the widget that does something when tapped. */
class Hot(val box: RectF, val action: String, val label: String)

/** Text the home screen keeps up to date by itself, with no work from this app. */
class Ticking(val x: Float, val y: Float, val size: Float, val dots: Boolean, val f24: String, val f12: String, val align: Int, val muted: Boolean)

const val NONE = -1; const val OFF = 0; const val MID = 1; const val ON = 2; const val HOT = 3

/** Draws one widget in design units. [w] and [h] are the space available, never less than the design size. */
class Face(private val c: Canvas, val w: Float, val h: Float, val t: Tone, private val font: Typeface, private val radius: Float) {
    val hots = mutableListOf<Hot>()
    val ticking = mutableListOf<Ticking>()
    /** Texts that had to be shortened; the tests look at this. */
    val cut = mutableListOf<String>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font }

    val right get() = w - PAD
    val bottom get() = h - PAD
    val inner get() = w - 2 * PAD

    fun hot(l: Float, top: Float, r: Float, b: Float, action: String, label: String) { hots += Hot(RectF(l, top, r, b), action, label) }
    fun whole(action: String, label: String) = hot(0f, 0f, w, h, action, label)
    fun color(v: Int) = when (v) { OFF -> t.o; MID -> t.h; ON -> t.f; else -> t.r }

    fun card() { p.color = t.s; c.drawRoundRect(0f, 0f, w, h, radius, radius, p) }
    fun round(on: Boolean = false) { p.color = if (on) t.f else t.s; c.drawCircle(w / 2, h / 2, min(w, h) / 2, p) }

    fun dot(x: Float, y: Float, d: Float, col: Int) { p.color = col; c.drawCircle(x, y, d / 2, p) }

    inline fun grid(x: Float, y: Float, cols: Int, rows: Int, pitchX: Float, pitchY: Float = pitchX, d: Float = DATA, f: (Int, Int) -> Int) {
        for (i in 0 until cols) for (j in 0 until rows) { val v = f(i, j); if (v != NONE) dot(x + (i + .5f) * pitchX, y + (j + .5f) * pitchY, d, color(v)) }
    }

    /** Dots across the full inner width, standing on [bottomY]. */
    inline fun wide(cols: Int, rows: Int, bottomY: Float, f: (Int, Int) -> Int) = grid(PAD, bottomY - rows * 7f, cols, rows, inner / cols, 7f, DATA, f)

    fun num(s: String, x: Float, y: Float, max: Float = inner, col: Int = t.f, pitch: Float = 6f, fromRight: Boolean = false): Float {
        val cols = s.sumOf { glyph(it)[0].length + 1 } - 1
        val q = min(pitch, max / cols); var cx = if (fromRight) x - cols * q else x
        for (ch in s) { val g = glyph(ch)
            g.forEachIndexed { r, l -> l.forEachIndexed { i, b -> if (b == '1') dot(cx + (i + .5f) * q, y + (r + .5f) * q, q * 5.2f / 6, col) } }
            cx += (g[0].length + 1) * q }
        return cols * q
    }

    fun width(s: String, size: Float): Float { tp.textSize = size; return tp.measureText(s) }

    /** [y] is the top of the text line. align: 0 left, 1 centre, 2 right. */
    fun text(s: String, x: Float, y: Float, size: Float = 15f, col: Int = t.f, align: Int = 0, max: Float = inner) {
        tp.textSize = size; tp.color = col
        val lh = lineHeight(size); val out = TextUtils.ellipsize(s, tp, max, TextUtils.TruncateAt.END).toString(); if (out != s) cut += s
        val tw = tp.measureText(out); val fm = tp.fontMetrics
        c.drawText(out, x - tw * align / 2, y + (lh - fm.descent + fm.ascent) / 2 - fm.ascent, tp)
    }
    fun small(s: String, x: Float, y: Float, align: Int = 0, max: Float = inner, col: Int = t.m) = text(s, x, y, 13f, col, align, max)

    fun head(title: String, sub: String, max: Float = inner) { text(title, PAD, PAD, max = max); small(sub, PAD, PAD + 20, max = max) }
    fun topLine(title: String, side: String) { val sw = min(width(side, 13f), inner * .6f); small(side, right, PAD + 1, 2, inner * .6f); text(title, PAD, PAD, max = inner - sw - 8) }
    /** Top of the number line, midway between header and footer on every 2x2 card. */
    val numberY get() = PAD + 38 + (h - 2 * PAD - 108) / 2
    fun ends(l: String, r: String, y: Float = bottom - 18) { small(l, PAD, y, max = inner * .6f); small(r, right, y, 2, inner * .5f) }
    fun spread(labels: List<String>, y: Float = bottom - 18) = labels.forEachIndexed { i, s ->
        val a = if (i == 0) 0 else if (i == labels.lastIndex) 2 else 1; small(s, PAD + inner * i / (labels.size - 1), y, a) }

    fun bits(s: String, cx: Float, cy: Float, col: Int, pitch: Float = 4f, d: Float = 3.4f) {
        val rows = s.split(','); val x = cx - rows[0].length * pitch / 2; val y = cy - rows.size * pitch / 2
        rows.forEachIndexed { r, l -> l.forEachIndexed { i, b -> if (b == '1') dot(x + (i + .5f) * pitch, y + (r + .5f) * pitch, d, col) } }
    }

    fun button(cx: Float, cy: Float, icon: String, action: String, label: String, strong: Boolean = false, d: Float = 48f) {
        p.color = if (strong) t.f else t.k; c.drawCircle(cx, cy, d / 2, p); glyphIcon(icon, cx, cy, if (strong) t.s else t.f)
        hot(cx - d / 2, cy - d / 2, cx + d / 2, cy + d / 2, action, label)
    }

    private fun glyphIcon(name: String, cx: Float, cy: Float, col: Int) {
        p.color = col; line.color = col; c.save(); c.translate(cx - 10, cy - 10)
        fun poly(vararg q: Float) = c.drawPath(Path().apply { moveTo(q[0], q[1]); for (i in 2 until q.size step 2) lineTo(q[i], q[i + 1]); close() }, p)
        fun open(vararg q: Float) = c.drawPath(Path().apply { moveTo(q[0], q[1]); for (i in 2 until q.size step 2) lineTo(q[i], q[i + 1]) }, line)
        when (name) {
            "plus" -> { open(10f, 3f, 10f, 17f); open(3f, 10f, 17f, 10f) }
            "minus" -> open(3f, 10f, 17f, 10f)
            "check" -> open(4f, 10.5f, 8f, 14.5f, 16f, 5.5f)
            "play" -> poly(6f, 3.5f, 6f, 16.5f, 17f, 10f)
            "pause" -> { c.drawRect(5f, 4f, 9f, 16f, p); c.drawRect(11f, 4f, 15f, 16f, p) }
            "prev" -> { c.drawRect(4f, 4f, 6f, 16f, p); poly(16f, 4f, 16f, 16f, 7f, 10f) }
            "next" -> { c.drawRect(14f, 4f, 16f, 16f, p); poly(4f, 4f, 4f, 16f, 13f, 10f) }
            "mic" -> { c.drawRoundRect(7.2f, 2.5f, 12.8f, 12.5f, 2.8f, 2.8f, line); c.drawArc(4.5f, 4f, 15.5f, 15f, 0f, 180f, false, line); open(10f, 15f, 10f, 18f) }
            "keys" -> { c.drawRect(2f, 5f, 18f, 15f, line); for (i in 0..3) c.drawCircle(5.5f + 3 * i, 8.5f, 1f, p); open(7f, 12f, 13f, 12f) }
        }
        c.restore()
    }

    companion object {
        const val PAD = 18f; const val DATA = 5.6f; const val DISC = 9.6f; const val COUNT = 14f
        fun lineHeight(size: Float) = when (size) { 13f -> 18f; 15f -> 20f; else -> 22f }
        private val GLYPHS = mapOf(
            '0' to "01110,10001,10011,10101,11001,10001,01110", '1' to "00100,01100,00100,00100,00100,00100,01110", '2' to "01110,10001,00001,00110,01000,10000,11111",
            '3' to "11110,00001,00001,01110,00001,00001,11110", '4' to "00010,00110,01010,10010,11111,00010,00010", '5' to "11111,10000,11110,00001,00001,10001,01110",
            '6' to "00110,01000,10000,11110,10001,10001,01110", '7' to "11111,00001,00010,00100,01000,01000,01000", '8' to "01110,10001,10001,01110,10001,10001,01110",
            '9' to "01110,10001,10001,01111,00001,00010,01100", ':' to "0,0,1,0,1,0,0", '°' to "010,101,010,000,000,000,000", '-' to "000,000,000,111,000,000,000",
            '.' to "0,0,0,0,0,0,1", '%' to "11001,11001,00010,00100,01000,10011,10011", 'k' to "1000,1000,1001,1010,1100,1010,1001",
        ).mapValues { it.value.split(',') }
        fun glyph(ch: Char) = GLYPHS[ch] ?: GLYPHS.getValue('-')
    }
}
