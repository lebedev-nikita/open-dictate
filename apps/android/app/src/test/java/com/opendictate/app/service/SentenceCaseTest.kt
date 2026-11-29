package com.opendictate.app.service

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceCaseTest {
    @Test fun `continues an unfinished sentence in lowercase`() {
        assertEquals("как дела?", SentenceCase.fit("Привет, ", "Как дела?"))
        assertEquals("and more", SentenceCase.fit("Bread, milk ", "And more"))
        assertEquals("часов", SentenceCase.fit("Встреча в 5 ", "Часов"))
        assertEquals("например", SentenceCase.fit("Купить фрукты (", "Например"))
        assertEquals("столица", SentenceCase.fit("Москва — ", "Столица"))
        assertEquals("и ушёл", SentenceCase.fit("Он сказал «привет» ", "И ушёл"))
        assertEquals("я приду", SentenceCase.fit("Скажи ему, что ", "Я приду"))
    }

    @Test fun `starts a new sentence with a capital`() {
        assertEquals("Как дела?", SentenceCase.fit("Привет. ", "как дела?"))
        assertEquals("Ready", SentenceCase.fit("Done! ", "ready"))
        assertEquals("Why", SentenceCase.fit("Really?", "why"))
        assertEquals("Then", SentenceCase.fit("He said \"stop.\" ", "then"))
        assertEquals("Second line", SentenceCase.fit("First line,\n", "second line"))
        assertEquals("Далее", SentenceCase.fit("Ну…", "далее"))
    }

    @Test fun `leaves the model's casing where the context is unclear`() {
        assertEquals("Hello", SentenceCase.fit("", "Hello"))
        assertEquals("hello", SentenceCase.fit("   ", "hello"))
        assertEquals("Buy milk", SentenceCase.fit("Note: ", "Buy milk"))
        assertEquals("Привет", SentenceCase.fit("Он сказал: «", "Привет"))
        assertEquals("Купить хлеб", SentenceCase.fit("Список:\n- ", "Купить хлеб"))
        assertEquals("Привет", SentenceCase.fit("— ", "Привет"))
        assertEquals("Thanks", SentenceCase.fit("🙂 ", "Thanks"))
        assertEquals("«Привет»", SentenceCase.fit("Он сказал ", "«Привет»"))
        assertEquals("", SentenceCase.fit("Text, ", ""))
    }

    @Test fun `keeps acronyms and the English I`() {
        assertEquals("API is down", SentenceCase.fit("Sadly the ", "API is down"))
        assertEquals("I think so", SentenceCase.fit("Well, ", "I think so"))
        assertEquals("I'm late", SentenceCase.fit("Sorry, ", "I'm late"))
        assertEquals("it works", SentenceCase.fit("Sorry, ", "It works"))
    }

    @Test fun `cases only the first letter after leading spaces`() {
        assertEquals(" как дела", SentenceCase.fit("Привет,", " Как дела"))
    }

    @Test fun `a snapshot fits the transcript to the text before its selection`() {
        val snapshot = EditableTextSnapshot("Привет, мир. Пока", 8, 11)

        assertEquals("друг", snapshot.continuing("Друг"))
        assertEquals("Привет, друг. Пока", snapshot.compose(snapshot.continuing("Друг")))
    }
}
