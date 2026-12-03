package com.opendictate.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMenuTest {
    private val all = MenuContext(hasText = true, hasSelection = true)
    private val polite = MenuItem.Prompt("p", "Polite", "make it polite")

    @Test fun `the default menu keeps the order it had before it could be changed`() {
        assertEquals(listOf(MenuAction.LAST_DICTATION, MenuAction.PASTE_LAST, MenuAction.VOICE_EDIT,
            MenuAction.ADD_TO_DICTIONARY, MenuAction.ALTERNATE_DICTATION),
            OverlayMenu().items.map { (it as MenuItem.Action).action })
        assertTrue(OverlayMenu().removedActions.isEmpty())
    }

    @Test fun `lines that need text or a selection appear only with them`() {
        val menu = OverlayMenu(OverlayMenu.DEFAULT_ITEMS + polite)
        assertEquals(menu.items, menu.visible(all))
        assertEquals(listOf(MenuAction.LAST_DICTATION.id, MenuAction.PASTE_LAST.id, MenuAction.ALTERNATE_DICTATION.id),
            menu.visible(MenuContext(hasText = false, hasSelection = false)).map { it.key })
        assertEquals(listOf(MenuAction.LAST_DICTATION.id, MenuAction.PASTE_LAST.id, MenuAction.VOICE_EDIT.id,
            MenuAction.ALTERNATE_DICTATION.id, polite.key),
            menu.visible(MenuContext(hasText = true, hasSelection = false)).map { it.key })
    }

    @Test fun `a removed action can be added back once, at the end`() {
        val removed = OverlayMenu().remove(MenuAction.PASTE_LAST.id)
        assertEquals(listOf(MenuAction.PASTE_LAST), removed.removedActions)
        val added = removed.add(MenuAction.PASTE_LAST)
        assertEquals(MenuItem.Action(MenuAction.PASTE_LAST), added.items.last())
        assertSame(added, added.add(MenuAction.PASTE_LAST))
    }

    @Test fun `moving a line shifts the lines between`() {
        val menu = OverlayMenu().move(0, 2)
        assertEquals(listOf(MenuAction.PASTE_LAST, MenuAction.VOICE_EDIT, MenuAction.LAST_DICTATION),
            menu.items.take(3).map { (it as MenuItem.Action).action })
        assertEquals(OverlayMenu(), menu.move(2, 0))
        assertSame(menu, menu.move(0, 99))
    }

    @Test fun `a request is added at the end, edited in place and never saved blank`() {
        val added = OverlayMenu().savePrompt(null, "  Polite ", " make it polite ")
        val prompt = added.items.last() as MenuItem.Prompt
        assertEquals("Polite" to "make it polite", prompt.title to prompt.instruction)
        val edited = added.move(added.items.lastIndex, 0).savePrompt(prompt.id, "Kind", "make it kind")
        assertEquals(MenuItem.Prompt(prompt.id, "Kind", "make it kind"), edited.items.first())
        assertEquals(added.items.size, edited.items.size)
        assertSame(added, added.savePrompt(null, " ", "x"))
        assertSame(added, added.savePrompt(prompt.id, "x", ""))
        val long = OverlayMenu().savePrompt(null, "t".repeat(100), "i".repeat(5_000)).items.last() as MenuItem.Prompt
        assertEquals(OverlayMenu.MAX_TITLE_CHARS, long.title.length)
        assertEquals(OverlayMenu.MAX_INSTRUCTION_CHARS, long.instruction.length)
    }

    @Test fun `a stored menu reads back, skipping unknown, repeated and retired lines`() {
        val menu = OverlayMenu(listOf(polite, MenuItem.Action(MenuAction.PASTE_LAST)))
        assertEquals(menu, OverlayMenu.fromJson(menu.toJson()))
        assertEquals(OverlayMenu(emptyList()), OverlayMenu.fromJson("[]"))
        val stored = """[{"action":"paste_last"},{"action":"future"},{"other":1},{"action":"paste_last"},
            {"prompt":"p","title":"Polite","instruction":"make it polite"},{"prompt":"q","title":"","instruction":"x"},
            {"prompt":"p","title":"Again","instruction":"again"},
            {"prompt":"f","title":"Future","instruction":"x","kind":"future"}]"""
        assertEquals(OverlayMenu(listOf(MenuItem.Action(MenuAction.PASTE_LAST), polite)), OverlayMenu.fromJson(stored))
        assertEquals("The retired AI agent's lines are dropped", OverlayMenu(listOf(polite)), OverlayMenu.fromJson(
            """[{"action":"agent_command","placement":"no_field"},
            {"prompt":"s","title":"Shopping","instruction":"add it","kind":"agent","placement":"anywhere"},
            {"prompt":"p","title":"Polite","instruction":"make it polite","kind":"text"}]"""))
        assertNull(OverlayMenu.fromJson(null))
        assertNull(OverlayMenu.fromJson("not json"))
    }

    @Test fun `the earlier switch for voice editing becomes the menu`() {
        assertEquals(OverlayMenu(), OverlayMenu.legacy(voiceEditShown = true))
        assertEquals(listOf(MenuAction.VOICE_EDIT), OverlayMenu.legacy(voiceEditShown = false).removedActions)
    }
}
