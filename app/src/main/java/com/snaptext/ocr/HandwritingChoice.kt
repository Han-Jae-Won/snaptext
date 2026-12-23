package com.snaptext.ocr

/** How the camera's 인쇄/손글씨 switch is set. */
enum class ReadMode(val label: String) {
    /** Printed text first; a poor reading is tried again as handwriting. */
    AUTO("자동"),
    PRINT("인쇄"),
    HANDWRITING("손글씨"),
}

/** Decides when a photo is read again as handwriting, and which of the two readings to show. */
object HandwritingChoice {
    /**
     * Mean ML Kit confidence below which the photo may be handwriting. Measured: 8 handwriting photos gave
     * 0 to 0.48; printed text 0.63 (moiré on a monitor) and up.
     */
    private const val PRINT_SURE = 0.55f
    /** With this little text the confidence says nothing. */
    private const val FEW_LETTERS = 5
    /** Handwriting confidence below which too much is wrong. Measured: neat memos 0.88 and up, a marker photo with a third wrong 0.72. */
    private const val HAND_READABLE = 0.75f

    /** Whether the print reading [print] is poor enough to try the handwriting model. */
    fun shouldTry(mode: ReadMode, lang: OcrLanguage, print: OcrResult): Boolean = when (mode) {
        ReadMode.PRINT -> false
        ReadMode.HANDWRITING -> true
        ReadMode.AUTO -> lang == OcrLanguage.KOREAN && (letters(print) < FEW_LETTERS || confidence(print) < PRINT_SURE)
    }

    /** The reading to show. With the switch on 손글씨 the user has already chosen, unless nothing was read. */
    fun better(mode: ReadMode, print: OcrResult, hand: OcrResult): OcrResult = when {
        hand.text.isBlank() -> print
        print.text.isBlank() || mode == ReadMode.HANDWRITING -> hand
        else -> if (score(hand) > score(print)) hand else print
    }

    /** The handwriting could not really be read: better to say so than to show a guess as if it were the text. */
    fun isHardToRead(result: OcrResult) = result.handwriting && confidence(result) < HAND_READABLE

    /** Letters read, weighted by how sure they are. */
    fun score(r: OcrResult): Float = letters(r) * confidence(r)

    private fun letters(r: OcrResult) = r.pieces.sumOf { p -> p.text.count { !it.isWhitespace() } }

    /** Mean confidence over the letters read, 0 when there are none. */
    fun confidence(r: OcrResult): Float {
        val n = letters(r)
        if (n == 0) return 0f
        return r.pieces.sumOf { p -> p.box.score.toDouble() * p.text.count { !it.isWhitespace() } }.toFloat() / n
    }
}
