package com.opendictate.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMenuTest {
    private val all = MenuContext(hasText = true, hasSelection = true, agentAvailable = true)
    private val polite = MenuItem.Prompt("p", "Polite", "make it polite")
    private val shopping = MenuItem.Prompt("s", "Shopping", "add this to my shopping list", PromptKind.AGENT, MenuPlacement.ANYWHERE)
    private val noField = MenuContext.withoutField(agentAvailable = true)

    @Test fun `the default menu keeps the order it had before it could be changed`() {
        assertEquals(listOf(MenuAction.LAST_DICTATION, MenuAction.PASTE_LAST, MenuAction.VOICE_EDIT,
            MenuAction.ADD_TO_DICTIONARY, MenuAction.ALTERNATE_DICTATION, MenuAction.AGENT_COMMAND),
            OverlayMenu().items.map { (it as MenuItem.Action).action })
        assertTrue(OverlayMenu().removedActions.isEmpty())
    }

    @Test fun `the agent's command shows by default only without a field`() {
        assertEquals(MenuPlacement.NO_FIELD, OverlayMenu().items.single { it.isAgent }.placement)
        assertEquals(OverlayMenu.DEFAULT_ITEMS.filterNot { it.isAgent }, OverlayMenu().visible(all))
        assertEquals(listOf(MenuAction.AGENT_COMMAND.id), OverlayMenu().visible(noField).map { it.key })
    }

    @Test fun `lines that need text, a selection or the agent appear only with them`() {
        val menu = OverlayMenu(OverlayMenu.DEFAULT_ITEMS + polite).place(MenuAction.AGENT_COMMAND.id, MenuPlacement.ANYWHERE)
        assertEquals(menu.items, menu.visible(all))
        assertEquals(listOf(MenuAction.LAST_DICTATION.id, MenuAction.PASTE_LAST.id, MenuAction.ALTERNATE_DICTATION.id),
            menu.visible(MenuContext(hasText = false, hasSelection = false, agentAvailable = false)).map { it.key })
        assertEquals(listOf(MenuAction.LAST_DICTATION.id, MenuAction.PASTE_LAST.id, MenuAction.VOICE_EDIT.id,
            MenuAction.ALTERNATE_DICTATION.id, polite.key),
            menu.visible(MenuContext(hasText = true, hasSelection = false, agentAvailable = false)).map { it.key })
    }

    @Test fun `without a field only the agent's command stays`() {
        val menu = OverlayMenu(OverlayMenu.DEFAULT_ITEMS + polite)
        assertEquals(listOf(MenuAction.AGENT_COMMAND.id), menu.visible(noField).map { it.key })
        assertTrue(menu.visible(MenuContext.withoutField(agentAvailable = false)).isEmpty())
        assertTrue(OverlayMenu().remove(MenuAction.AGENT_COMMAND.id).visible(MenuContext.withoutField(agentAvailable = true)).isEmpty())
    }

    @Test fun `an agent request needs the agent's tools, not text or a field`() {
        val menu = OverlayMenu(listOf(polite, shopping))
        assertEquals(listOf(shopping.key),
            menu.visible(MenuContext(hasText = false, hasSelection = false, agentAvailable = true)).map { it.key })
        assertEquals(listOf(shopping.key), menu.visible(MenuContext.withoutField(agentAvailable = true)).map { it.key })
        assertEquals(listOf(polite.key), menu.visible(all.copy(agentAvailable = false)).map { it.key })
    }

    @Test fun `the agent's lines show in the field's menu, the one without a field, or both`() {
        val command = MenuItem.Action(MenuAction.AGENT_COMMAND)
        val menu = OverlayMenu(listOf(polite, command, shopping))
        assertEquals(listOf(polite.key, shopping.key), menu.visible(all).map { it.key })
        assertEquals(listOf(command.key, shopping.key), menu.visible(noField).map { it.key })

        val placed = menu.place(command.key, MenuPlacement.FIELD).place(shopping.key, MenuPlacement.NO_FIELD)
        assertEquals(listOf(polite.key, command.key), placed.visible(all).map { it.key })
        assertEquals(listOf(shopping.key), placed.visible(noField).map { it.key })
        assertEquals(listOf(polite.key, command.key, shopping.key), placed.items.map { it.key })
    }

    @Test fun `lines that type stay in the field's menu wherever they are placed`() {
        val paste = MenuItem.Action(MenuAction.PASTE_LAST)
        val menu = OverlayMenu(listOf(polite, paste))
        assertSame(menu.items[0], menu.place(polite.key, MenuPlacement.NO_FIELD).items[0])
        assertEquals(menu, menu.place(paste.key, MenuPlacement.ANYWHERE))
        assertTrue(OverlayMenu(listOf(MenuItem.Action(MenuAction.PASTE_LAST, MenuPlacement.NO_FIELD))).visible(noField).isEmpty())
    }

    @Test fun `a new agent request shows without a field, and editing keeps where it shows`() {
        val added = OverlayMenu(emptyList()).savePrompt(null, "Lights", "turn on the lights", PromptKind.AGENT)
        val prompt = added.items.single() as MenuItem.Prompt
        assertEquals(MenuPlacement.NO_FIELD, prompt.placement)
        val placed = added.place(prompt.key, MenuPlacement.ANYWHERE)
        val edited = placed.savePrompt(prompt.id, "Lamp", "turn on the lamp", PromptKind.AGENT).items.single()
        assertEquals(MenuPlacement.ANYWHERE, edited.placement)
        assertEquals(MenuPlacement.FIELD, OverlayMenu(emptyList()).savePrompt(null, "Polite", "make it polite").items.single().placement)
    }

    @Test fun `an agent request gets the field's text after its instruction, marked as such`() {
        assertEquals("add this to my shopping list", shopping.agentCommand(null))
        assertEquals("add this to my shopping list", shopping.agentCommand("  "))
        val command = shopping.agentCommand("milk, bread")
        assertTrue(command.startsWith("add this to my shopping list\n\n"))
        assertTrue(command.endsWith("\"\"\"\nmilk, bread\n\"\"\""))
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
        val agent = added.savePrompt(prompt.id, "Polite", "make it polite", PromptKind.AGENT).items.last() as MenuItem.Prompt
        assertEquals(PromptKind.AGENT, agent.kind)
        val long = OverlayMenu().savePrompt(null, "t".repeat(100), "i".repeat(5_000)).items.last() as MenuItem.Prompt
        assertEquals(OverlayMenu.MAX_TITLE_CHARS, long.title.length)
        assertEquals(OverlayMenu.MAX_INSTRUCTION_CHARS, long.instruction.length)
    }

    @Test fun `a stored menu reads back, skipping unknown and repeated lines`() {
        val menu = OverlayMenu(listOf(polite, MenuItem.Action(MenuAction.AGENT_COMMAND), shopping,
            shopping.copy(id = "f", placement = MenuPlacement.FIELD)))
        assertEquals(menu, OverlayMenu.fromJson(menu.toJson()))
        assertEquals(OverlayMenu(emptyList()), OverlayMenu.fromJson("[]"))
        val stored = """[{"action":"agent_command"},{"action":"future"},{"other":1},{"action":"agent_command"},
            {"prompt":"p","title":"Polite","instruction":"make it polite"},{"prompt":"q","title":"","instruction":"x"},
            {"prompt":"p","title":"Again","instruction":"again"},
            {"prompt":"f","title":"Future","instruction":"x","kind":"future"}]"""
        assertEquals("The agent's lines stored before the menu had two places show in both",
            OverlayMenu(listOf(MenuItem.Action(MenuAction.AGENT_COMMAND, MenuPlacement.ANYWHERE), polite)), OverlayMenu.fromJson(stored))
        assertEquals("A line that types stays in the field's menu", OverlayMenu(listOf(polite)),
            OverlayMenu.fromJson("""[{"prompt":"p","title":"Polite","instruction":"make it polite","placement":"no_field"}]"""))
        assertNull(OverlayMenu.fromJson(null))
        assertNull(OverlayMenu.fromJson("not json"))
    }

    @Test fun `the earlier switch for voice editing becomes the menu`() {
        assertEquals(OverlayMenu(), OverlayMenu.legacy(voiceEditShown = true))
        assertEquals(listOf(MenuAction.VOICE_EDIT), OverlayMenu.legacy(voiceEditShown = false).removedActions)
    }
}
