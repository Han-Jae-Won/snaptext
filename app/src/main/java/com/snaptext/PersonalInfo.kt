package com.snaptext

import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox
import com.snaptext.ocr.rowsOf

/**
 * Finds numbers that identify a person in text and on a photo, so they can be covered before sharing.
 * Rules only, so it can miss some: the user checks the result and covers the rest by hand.
 */
object PersonalInfo {
    enum class Kind(val label: String) {
        ID("주민번호"),
        CARD("카드번호"),
        PHONE("전화번호"),
        ACCOUNT("계좌번호"),
        EMAIL("이메일"),
    }

    /** One hit in a text. The same number has the same [key] wherever it is found and however it is spaced. */
    data class Found(val kind: Kind, val range: IntRange, val key: String)

    /** One hit on a photo; more than one box when the reading split the number. */
    data class Spot(val kind: Kind, val key: String, val boxes: List<TextBox>)

    private const val SEP = """[\s.\-–)]{0,3}"""
    private val patterns = listOf(
        // Also when the end is starred already: the date of birth still shows.
        Kind.ID to Regex("""(?<!\d)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\s?[-–~]?\s?[1-8][\d*]{6}(?![\d*])"""),
        Kind.CARD to Regex("""(?<![\d*])\d{4}[ \-–]{0,3}[\d*]{4}[ \-–]{0,3}[\d*]{4}[ \-–]{0,3}[\d*]{3,4}(?![\d*])"""),
        Kind.CARD to Regex("""(?<!\d)3[47]\d{2}[ \-–]?\d{6}[ \-–]?\d{5}(?!\d)"""),
        Kind.PHONE to Regex("""(?<!\d)(?:\+?82$SEP\(?0?|\(?0)(?:1[016789]|2|[3-6][1-5]|70|50\d)$SEP\d{3,4}$SEP\d{4}(?!\d)"""),
        Kind.ACCOUNT to Regex("""(?:계좌|은행|뱅크|농협|수협|신협|금고|우체국|입금|예금)[^\d\n]{0,14}(\d[\d\- ]{8,20}\d)(?!\d)"""),
        Kind.ACCOUNT to Regex("""(?<![\d-])(\d{2,6}-\d{2,6}-\d{2,7}(?:-\d{1,4})?)(?![\d-])"""),
        Kind.EMAIL to Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}"""),
    )
    private val companyNumber = Regex("""\d{3}-\d{2}-\d{5}""")

    fun find(text: String): List<Found> {
        // Same length as the text, so ranges fit both.
        val plain = digitsRead(text)
        val found = mutableListOf<Found>()
        for ((kind, pattern) in patterns) {
            for (m in pattern.findAll(plain)) {
                val g = m.groups[if (m.groups.size > 1) 1 else 0] ?: continue
                if (kind == Kind.ACCOUNT && (g.value.count(Char::isDigit) < 10 || companyNumber.matches(g.value))) continue
                if (found.any { it.range.first <= g.range.last && g.range.first <= it.range.last }) continue
                val key = g.value.filter { it.isLetterOrDigit() || it == '@' || it == '*' }.lowercase()
                found += Found(kind, g.range, "${kind.name}:$key")
            }
        }
        return found.sortedBy { it.range.first }
    }

    /** [text] with letters and digits of every hit starred, except those whose key is in [keep]. */
    fun masked(text: String, keep: Set<String> = emptySet()): String {
        val out = StringBuilder(text)
        for (f in find(text)) if (f.key !in keep) {
            for (i in f.range) if (out[i].isLetterOrDigit()) out.setCharAt(i, '*')
        }
        return out.toString()
    }

    /** Where the hits are on the photo. Lines are searched row by row, since a number can be read as two pieces. */
    fun onPhoto(pieces: List<OcrPiece>): List<Spot> = rowsOf(pieces).flatMap { row ->
        val starts = IntArray(row.size)
        val text = buildString {
            row.forEachIndexed { i, piece ->
                if (i > 0) append(' ')
                starts[i] = length
                append(piece.text)
            }
        }
        find(text).map { f ->
            Spot(f.kind, f.key, row.mapIndexedNotNull { i, piece ->
                val from = maxOf(f.range.first, starts[i])
                val to = minOf(f.range.last, starts[i] + piece.text.length - 1)
                if (from > to) null else part(piece, from - starts[i], to - starts[i])
            })
        }
    }

    /** The box around characters [from]..[to] of a line, a little larger so nothing sticks out. */
    internal fun part(piece: OcrPiece, from: Int, to: Int): TextBox {
        val words = wordStarts(piece)
        if (words != null) {
            val first = words.indices.lastOrNull { words[it] <= from }
            val last = words.indices.lastOrNull { words[it] <= to }
            if (first != null && last != null) {
                val a = piece.words[first]
                val b = piece.words[last]
                val start = share(a.text, from - words[first])
                val end = share(b.text, to - words[last] + 1)
                val left = slice(a.box, start, 1f)
                val right = slice(b.box, 0f, end)
                val box = TextBox(listOf(left.corners[0], right.corners[1], right.corners[2], left.corners[3]), piece.box.score)
                return grown(box, start > 0f, end < 1f)
            }
        }
        val start = share(piece.text, from)
        val end = share(piece.text, to + 1)
        return grown(slice(piece.box, start, end), start > 0f, end < 1f)
    }

    /** Where each word starts in the line, or null when the words no longer match the (corrected) line. */
    private fun wordStarts(piece: OcrPiece): IntArray? {
        if (piece.words.isEmpty()) return null
        var at = 0
        return IntArray(piece.words.size) { i ->
            val word = piece.words[i].text
            val start = piece.text.indexOf(word, at)
            if (start < 0 || piece.text.substring(at, start).isNotBlank()) return null
            at = start + word.length
            start
        }.takeIf { piece.text.substring(at).isBlank() }
    }

    /** How far along the line the first [count] characters reach; Hangul is about twice as wide as a digit. */
    private fun share(text: String, count: Int): Float {
        fun width(s: String) = s.sumOf { c -> if (c.code >= 0x1100) 1.0 else if (c in " .,:;-'|") 0.35 else 0.55 }
        val all = width(text)
        return if (all <= 0.0) 0f else (width(text.take(count.coerceAtLeast(0))) / all).toFloat().coerceIn(0f, 1f)
    }

    private fun between(a: Pt, b: Pt, t: Float) = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun slice(box: TextBox, from: Float, to: Float): TextBox {
        val (tl, tr, br, bl) = box.corners
        return TextBox(listOf(between(tl, tr, from), between(tl, tr, to), between(bl, br, to), between(bl, br, from)), box.score)
    }

    /**
     * [box] a little larger. An end inside a word or line is only a guess from the letter widths, so it gets more room:
     * covering part of the letter before is better than showing part of a number.
     */
    private fun grown(box: TextBox, guessedStart: Boolean, guessedEnd: Boolean): TextBox {
        val (tl, tr, br, bl) = box.corners
        val w = box.width.coerceAtLeast(1f)
        val before = (if (guessedStart) 0.7f else 0.3f) * box.height / w
        val after = (if (guessedEnd) 0.7f else 0.3f) * box.height / w
        val across = 0.12f
        fun corner(p: Pt, alongTo: Pt, along: Float, acrossTo: Pt) = Pt(
            p.x - (alongTo.x - p.x) * along - (acrossTo.x - p.x) * across,
            p.y - (alongTo.y - p.y) * along - (acrossTo.y - p.y) * across,
        )
        return TextBox(listOf(corner(tl, tr, before, bl), corner(tr, tl, after, br), corner(br, bl, after, tr), corner(bl, br, before, tl)), box.score)
    }

    /** Letters often read in place of digits, swapped back where they touch a digit: O1O-1234 is a phone number too. */
    private fun digitsRead(text: String): String {
        val out = StringBuilder(text)
        fun digitAt(i: Int) = i in out.indices && out[i].isDigit()
        fun swap(i: Int) {
            val d = when (out[i]) { 'O', 'o' -> '0'; 'l', 'I', '|' -> '1'; else -> return }
            // Not inside a word: "gold1" keeps its letters.
            val left = text.getOrNull(i - 1)
            val right = text.getOrNull(i + 1)
            fun wordy(c: Char?) = c != null && c.isLetter() && c.code < 128 && c !in "OolI"
            if ((digitAt(i - 1) || digitAt(i + 1)) && !wordy(left) && !wordy(right)) out.setCharAt(i, d)
        }
        out.indices.forEach(::swap)
        out.indices.reversed().forEach(::swap)
        return out.toString()
    }
}
