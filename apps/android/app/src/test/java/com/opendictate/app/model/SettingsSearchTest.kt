package com.opendictate.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchTest {
    private val buttons = SettingsEntry(SettingsPlace.PHONE_BUTTONS, "Кнопки и жесты телефона", listOf("Запуск"), "громкость, клавиша")
    private val overlay = SettingsEntry(SettingsPlace.OVERLAY_BUTTON, "Кнопка над клавиатурой", listOf("Запуск"))
    private val punctuation = SettingsEntry(SettingsPlace.POST_PROCESSING, "Correct punctuation", listOf("Dictation", "Post-processing"))
    private val postProcessing = SettingsEntry(SettingsPlace.POST_PROCESSING, "Post-processing", listOf("Dictation"))
    private val theme = SettingsEntry(SettingsPlace.THEME, "Тема приложения", terms = "тёмная, светлая")
    private val entries = listOf(buttons, overlay, punctuation, postProcessing, theme)

    private fun find(query: String) = SettingsSearch.find(entries, query)

    @Test fun `an empty query finds nothing`() {
        assertEquals(emptyList<SettingsEntry>(), find(""))
        assertEquals(emptyList<SettingsEntry>(), find("  ·  "))
    }

    @Test fun `a word finds titles that start with it, ignoring case`() {
        assertEquals(listOf(punctuation), find("PUNCT"))
    }

    @Test fun `every typed word must match`() {
        assertEquals(listOf(overlay), find("кнопка клавиатуры"))
        assertEquals(emptyList<SettingsEntry>(), find("кнопка пунктуация"))
    }

    @Test fun `another form of the word finds the setting`() {
        assertEquals(listOf(buttons, overlay), find("кнопку"))
        assertEquals(listOf(buttons), find("жестов"))
    }

    @Test fun `«е» finds «ё»`() {
        assertEquals(listOf(theme), find("темная"))
    }

    @Test fun `the middle of a word matches from three letters`() {
        assertEquals(listOf(punctuation), find("tuation"))
        assertEquals(emptyList<SettingsEntry>(), find("ua"))
    }

    @Test fun `a match in the title ranks above one in the terms and then the path`() {
        // "Post-processing" is the second entry's path and the third entry's title.
        assertEquals(listOf(postProcessing, punctuation), find("post"))
        // "Запуск" is only the path; "громкость" only the terms.
        assertEquals(listOf(buttons, overlay), find("запуск"))
        assertEquals(listOf(buttons), find("громк"))
    }
}
