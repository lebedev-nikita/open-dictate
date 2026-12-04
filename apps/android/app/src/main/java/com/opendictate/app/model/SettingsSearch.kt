package com.opendictate.app.model

import java.text.Normalizer

/** A place in the settings that a search result opens or shows. */
enum class SettingsPlace {
    MICROPHONE, ACCESSIBILITY,
    DICTATION_MODEL, TEXT_MODEL, LANGUAGES, DICTIONARY, REPLACEMENTS, POST_PROCESSING,
    OVERLAY_BUTTON, APP_FILTER, OVERLAY_MENU, LIQUID_GLASS,
    CHATGPT, DRIVE_SYNC,
    PHONE_BUTTONS, EXTERNAL_DICTATION, API_KEY, TEXT_API, TRANSCRIPTION_TIMEOUT, REFRESH_MODELS, TEST_FIELD,
    HISTORY, ERROR_HISTORY, THEME, APP_LANGUAGE,
}

/**
 * One setting as search sees it: the [title] it shows under, the screens and sections above it in
 * [path], and [terms] that search reads without showing them, such as the row's hint and synonyms.
 */
data class SettingsEntry(
    val place: SettingsPlace,
    val title: String,
    val path: List<String> = emptyList(),
    val terms: String = "",
)

/**
 * Finds settings by words the user types. Every typed word must match a word of an entry, ignoring
 * case, accents and the difference between «е» and «ё». A typed word matches the start of a word,
 * then the same word in another form («кнопки» finds «Кнопка»), then, from three letters, the middle
 * of a word. A match in the title ranks above one in the terms, which ranks above the path; entries
 * that rank alike keep the screen's order.
 */
object SettingsSearch {
    fun find(entries: List<SettingsEntry>, query: String): List<SettingsEntry> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return entries.mapNotNull { entry -> rank(entry, words)?.let { entry to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun rank(entry: SettingsEntry, query: List<String>): Int? {
        val fields = listOf(words(entry.title), words(entry.terms), entry.path.flatMap(::words))
        return query.sumOf { word ->
            fields.withIndex().mapNotNull { (index, field) ->
                field.mapNotNull { match(word, it) }.minOrNull()?.let { index * 3 + it }
            }.minOrNull() ?: return null
        }
    }

    /** 0 for the start of [candidate], 1 for another form of the same word, 2 for its middle. */
    private fun match(word: String, candidate: String): Int? = when {
        candidate.startsWith(word) -> 0
        word.length >= 4 && candidate.commonPrefixWith(word).length >= maxOf(4, word.length - 2) -> 1
        word.length >= 3 && word in candidate -> 2
        else -> null
    }

    internal fun words(text: String): List<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .split(SEPARATORS)
            .filter(String::isNotEmpty)

    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")
}
