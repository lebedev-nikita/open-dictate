package com.opendictate.app.service

/**
 * Cases the first letter of dictated text by the text before the cursor. A transcript arrives as
 * a whole sentence, so it is lowercased inside an unfinished sentence and uppercased after a
 * sentence end or a line break. An empty field, a colon, an opening quote or a symbol leave the
 * model's casing alone, as do acronyms and the English "I".
 */
object SentenceCase {
    private const val SENTENCE_ENDS = ".!?…"
    private const val CLOSING = "\"'»”’)]}"
    private const val CONTINUING = ",;("
    private const val DASHES = "-–—"

    fun fit(before: String, transcript: String): String {
        val index = transcript.indexOfFirst { !it.isWhitespace() }
        if (index < 0 || !transcript[index].isLetter()) return transcript
        val first = transcript[index]
        val cased = when (context(before)) {
            Context.START -> first.uppercaseChar()
            Context.CONTINUATION -> if (keepsCapital(transcript, index)) first else first.lowercaseChar()
            null -> first
        }
        return if (cased == first) transcript
        else transcript.substring(0, index) + cased + transcript.substring(index + 1)
    }

    private enum class Context { START, CONTINUATION }

    private fun context(before: String): Context? {
        var end = before.length
        var lineBreak = false
        while (end > 0 && before[end - 1].isWhitespace()) {
            if (before[end - 1] == '\n') lineBreak = true
            end--
        }
        if (end == 0) return null
        if (lineBreak) return Context.START
        var last = end - 1
        while (last > 0 && before[last] in CLOSING) last--
        val char = before[last]
        return when {
            char in SENTENCE_ENDS -> Context.START
            char.isLetterOrDigit() || char in CONTINUING -> Context.CONTINUATION
            // A dash opening a line marks a list item or a dialogue line, not a pause in a sentence.
            char in DASHES && !opensLine(before, last) -> Context.CONTINUATION
            else -> null
        }
    }

    private fun opensLine(text: String, index: Int): Boolean {
        val lineStart = text.lastIndexOf('\n', index - 1) + 1
        return (lineStart until index).all { text[it].isWhitespace() }
    }

    private fun keepsCapital(transcript: String, index: Int): Boolean {
        val next = transcript.getOrNull(index + 1)
        val acronym = next != null && next.isUpperCase()
        val pronounI = transcript[index] == 'I' && (next == null || !next.isLetter())
        return acronym || pronounI
    }
}
