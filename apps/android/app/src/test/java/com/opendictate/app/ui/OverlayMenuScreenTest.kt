package com.opendictate.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.opendictate.app.R
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PromptKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Editing the actions menu in settings: removing, adding, reordering and writing requests. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w412dp-h1200dp-xhdpi")
class OverlayMenuScreenTest {
    @get:Rule val compose = createComposeRule()
    private var menu by mutableStateOf(OverlayMenu())

    private fun text(resource: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<android.content.Context>().getString(resource, *args)

    private fun show() = compose.setContent {
        OpenDictateTheme(AppTheme.LIGHT) {
            OverlayMenuScreen(menu, primaryPostProcessing = false, hasTextModel = true, agentAvailable = true, onBack = {},
                onAdd = { menu = menu.add(it) }, onRemove = { menu = menu.remove(it) },
                onMove = { from, to -> menu = menu.move(from, to) },
                onPlace = { key, placement -> menu = menu.place(key, placement) },
                onSavePrompt = { id, title, instruction, kind -> menu = menu.savePrompt(id, title, instruction, kind) })
        }
    }

    private val keys get() = menu.items.map { it.key }

    @Test fun `the agent's command can move to the field's menu or both`() {
        show()
        val agent = text(R.string.button_action_agent_command)
        compose.onNodeWithContentDescription(text(R.string.overlay_menu_placement_description, agent,
            text(R.string.overlay_menu_placement_no_field))).performClick()
        compose.onNodeWithText(text(R.string.overlay_menu_placement_anywhere)).performClick()
        compose.waitForIdle()

        assertEquals(MenuPlacement.ANYWHERE, menu.items.single { it.isAgent }.placement)
        compose.onNodeWithContentDescription(text(R.string.overlay_menu_placement_description, agent,
            text(R.string.overlay_menu_placement_anywhere))).assertExists()
        assertEquals("Lines that type have no choice", 1,
            compose.onAllNodesWithText(text(R.string.overlay_menu_placement_field)).fetchSemanticsNodes().size +
                compose.onAllNodesWithText(text(R.string.overlay_menu_placement_anywhere)).fetchSemanticsNodes().size +
                compose.onAllNodesWithText(text(R.string.overlay_menu_placement_no_field)).fetchSemanticsNodes().size)
    }

    @Test fun `a removed action moves to the add list and returns at the end`() {
        show()
        val paste = text(R.string.overlay_paste_last)

        compose.onNodeWithContentDescription(text(R.string.overlay_menu_remove_item, paste)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(MenuAction.PASTE_LAST), menu.removedActions)

        compose.onNodeWithContentDescription(text(R.string.overlay_menu_add_item, paste), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(MenuAction.PASTE_LAST.id, keys.last())
    }

    @Test fun `dragging a handle down moves the line below its neighbours`() {
        show()
        val handle = compose.onNodeWithContentDescription(text(R.string.overlay_menu_reorder, text(R.string.overlay_last_dictation)))

        // Each line is at least 64 dp; two and a half lines down passes two neighbours.
        handle.performTouchInput {
            down(center)
            repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 64.dp.toPx() * 2.5f / 20)) }
            up()
        }
        compose.waitForIdle()

        assertEquals(listOf(MenuAction.PASTE_LAST.id, MenuAction.VOICE_EDIT.id, MenuAction.LAST_DICTATION.id), keys.take(3))
    }

    @Test fun `a screen reader moves a line with its actions`() {
        show()
        val moveUp = text(R.string.overlay_menu_move_up)
        val line = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and
            hasAnyDescendant(hasText(text(R.string.overlay_edit_text))), useUnmergedTree = true)

        val action = line.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == moveUp }
        compose.runOnUiThread { action.action() }
        compose.waitForIdle()

        assertEquals(1, keys.indexOf(MenuAction.VOICE_EDIT.id))
    }

    @Test fun `a written request is added to the end of the menu`() {
        show()

        compose.onNodeWithText(text(R.string.overlay_menu_new_prompt)).performClick()
        compose.onNodeWithText(text(R.string.overlay_menu_prompt_name)).performTextInput("Polite")
        compose.onNodeWithText(text(R.string.overlay_menu_prompt_instruction)).performTextInput("make it polite")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitForIdle()

        val prompt = menu.items.last() as MenuItem.Prompt
        assertEquals("Polite" to "make it polite", prompt.title to prompt.instruction)
        assertEquals(PromptKind.TEXT, prompt.kind)
    }

    @Test fun `a written agent command is added to the end of the menu`() {
        show()

        compose.onNodeWithText(text(R.string.overlay_menu_new_agent_prompt)).performClick()
        compose.onNodeWithText(text(R.string.overlay_menu_agent_prompt_editor_title)).assertExists()
        compose.onNodeWithText(text(R.string.overlay_menu_prompt_name)).performTextInput("Shopping")
        compose.onNodeWithText(text(R.string.overlay_menu_agent_prompt_instruction)).performTextInput("add this to my shopping list")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitForIdle()

        val prompt = menu.items.last() as MenuItem.Prompt
        assertEquals("Shopping" to "add this to my shopping list", prompt.title to prompt.instruction)
        assertEquals(PromptKind.AGENT, prompt.kind)
    }
}
