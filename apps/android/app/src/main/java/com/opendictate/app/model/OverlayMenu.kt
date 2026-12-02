package com.opendictate.app.model

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** An action of the app that the actions menu can hold. [id] is stored. */
enum class MenuAction(val id: String) {
    LAST_DICTATION("last_dictation"),
    PASTE_LAST("paste_last"),
    VOICE_EDIT("voice_edit"),
    ADD_TO_DICTIONARY("add_to_dictionary"),
    /** Dictation with post-processing set the other way than for ordinary dictation. */
    ALTERNATE_DICTATION("alternate_dictation"),
    AGENT_COMMAND("agent_command"),
    ;

    /** Whether the action works in a focused field; only the agent's command works anywhere. */
    val needsField: Boolean get() = this != AGENT_COMMAND

    /** Where a new line of the action shows: the agent's command in the menu opened without a field. */
    val defaultPlacement: MenuPlacement get() = if (needsField) MenuPlacement.FIELD else MenuPlacement.NO_FIELD

    companion object {
        fun fromId(id: String): MenuAction? = entries.firstOrNull { it.id == id }
    }
}

/** What a request the user wrote does. [id] is stored. */
enum class PromptKind(val id: String) {
    /** The text model rewrites the field's selection, or its whole text. */
    TEXT("text"),
    /** The AI agent carries it out with the user's tools, as it does a spoken command. */
    AGENT("agent"),
    ;

    /** Where a new request shows: one for the agent in the menu opened without a field. */
    val defaultPlacement: MenuPlacement get() = if (this == AGENT) MenuPlacement.NO_FIELD else MenuPlacement.FIELD

    companion object {
        fun fromId(id: String): PromptKind? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Which menu an agent's line shows in: the one opened from a focused field, the one a phone button
 * opens without a field, or both. Lines that type always need a field. [id] is stored.
 */
enum class MenuPlacement(val id: String) {
    FIELD("field"),
    NO_FIELD("no_field"),
    ANYWHERE("anywhere"),
    ;

    fun shows(hasField: Boolean): Boolean = when (this) {
        FIELD -> hasField
        NO_FIELD -> !hasField
        ANYWHERE -> true
    }

    companion object {
        fun fromId(id: String): MenuPlacement? = entries.firstOrNull { it.id == id }
    }
}

/** One line of the actions menu. */
sealed interface MenuItem {
    /** Unique within a menu; the settings list and the overlay keep their views by it. */
    val key: String

    /** Which menu the line shows in; the user chooses it only for the agent's lines, the rest need a field. */
    val placement: MenuPlacement

    /** Whether the line runs the agent, and so may show without a field. */
    val isAgent: Boolean

    data class Action(
        val action: MenuAction,
        override val placement: MenuPlacement = action.defaultPlacement,
    ) : MenuItem {
        override val key: String get() = action.id
        override val isAgent: Boolean get() = !action.needsField
    }

    /**
     * A request the user wrote. As [PromptKind.TEXT] the text model rewrites the field's selection,
     * or its whole text, by [instruction], as voice editing does with a spoken one. As
     * [PromptKind.AGENT] the agent carries [instruction] out as a command, given that same text when
     * the menu opened from a field.
     */
    data class Prompt(
        val id: String,
        val title: String,
        val instruction: String,
        val kind: PromptKind = PromptKind.TEXT,
        override val placement: MenuPlacement = kind.defaultPlacement,
    ) : MenuItem {
        override val key: String get() = "prompt:$id"
        override val isAgent: Boolean get() = kind == PromptKind.AGENT

        /** The command the agent gets: [instruction], then the field's [text] marked as such, if any. */
        fun agentCommand(text: String?): String =
            if (text.isNullOrBlank()) instruction else "$instruction\n\n$FIELD_TEXT_HEADER\n\"\"\"\n$text\n\"\"\""

        private companion object {
            const val FIELD_TEXT_HEADER = "The text this applies to, selected or in the field the user is typing in:"
        }
    }
}

/**
 * What the focused field offers now; some lines of the menu need it. Without a [hasField], the menu
 * opens from a phone button anywhere and offers nothing that types.
 */
data class MenuContext(
    val hasText: Boolean,
    val hasSelection: Boolean,
    val agentAvailable: Boolean,
    val hasField: Boolean = true,
) {
    companion object {
        fun withoutField(agentAvailable: Boolean) =
            MenuContext(hasText = false, hasSelection = false, agentAvailable = agentAvailable, hasField = false)
    }
}

/**
 * The lines of the actions menu in the user's order, top to bottom. Holding the button above the
 * keyboard opens it, and so can a phone button. Each action appears at most once; the user's
 * requests may be any number.
 */
data class OverlayMenu(val items: List<MenuItem> = DEFAULT_ITEMS) {
    /** Actions the user removed, which can be added back. */
    val removedActions: List<MenuAction>
        get() = MenuAction.entries.filter { action -> items.none { it is MenuItem.Action && it.action == action } }

    /**
     * The lines the menu shows for a field. Editing needs text in the field, the dictionary a
     * selection, and the agent a tool to call; the rest always work. The agent's lines show where
     * the user placed them, with or without a field; the rest need one.
     */
    fun visible(context: MenuContext): List<MenuItem> = items.filter { item ->
        val placed = if (item.isAgent) item.placement.shows(context.hasField) else context.hasField
        placed && when (item) {
            is MenuItem.Prompt -> when (item.kind) {
                PromptKind.TEXT -> context.hasText
                PromptKind.AGENT -> context.agentAvailable
            }
            is MenuItem.Action -> when (item.action) {
                MenuAction.VOICE_EDIT -> context.hasText
                MenuAction.ADD_TO_DICTIONARY -> context.hasSelection
                MenuAction.AGENT_COMMAND -> context.agentAvailable
                MenuAction.LAST_DICTATION, MenuAction.PASTE_LAST, MenuAction.ALTERNATE_DICTATION -> true
            }
        }
    }

    fun add(action: MenuAction): OverlayMenu =
        if (action in removedActions) OverlayMenu(items + MenuItem.Action(action)) else this

    /** Places the agent's line [key] in the menu with a field, without one, or in both; other lines stay in the field's menu. */
    fun place(key: String, placement: MenuPlacement): OverlayMenu = OverlayMenu(items.map { item ->
        when {
            item.key != key || !item.isAgent -> item
            item is MenuItem.Action -> item.copy(placement = placement)
            item is MenuItem.Prompt -> item.copy(placement = placement)
            else -> item
        }
    })

    fun remove(key: String): OverlayMenu = OverlayMenu(items.filterNot { it.key == key })

    /** Moves the line at [from] to [to], shifting the lines between them. */
    fun move(from: Int, to: Int): OverlayMenu {
        if (from !in items.indices || to !in items.indices || from == to) return this
        return OverlayMenu(items.toMutableList().apply { add(to, removeAt(from)) })
    }

    /**
     * Saves a request in place, keeping where it shows, or adds it at the end when [id] names none.
     * Blank fields save nothing.
     */
    fun savePrompt(id: String?, title: String, instruction: String, kind: PromptKind = PromptKind.TEXT): OverlayMenu {
        val key = id?.let { "prompt:$it" }
        val placement = items.firstOrNull { it.key == key }?.placement ?: kind.defaultPlacement
        val prompt = prompt(id ?: UUID.randomUUID().toString(), title, instruction, kind, placement) ?: return this
        val index = items.indexOfFirst { it.key == prompt.key }
        return OverlayMenu(if (index < 0) items + prompt else items.toMutableList().apply { set(index, prompt) })
    }

    fun toJson(): String = JSONArray().also { array ->
        items.forEach { item ->
            array.put(when (item) {
                is MenuItem.Action -> JSONObject().put("action", item.action.id)
                is MenuItem.Prompt -> JSONObject().put("prompt", item.id).put("title", item.title)
                    .put("instruction", item.instruction).put("kind", item.kind.id)
            }.apply { if (item.isAgent) put("placement", item.placement.id) })
        }
    }.toString()

    companion object {
        const val MAX_TITLE_CHARS = 40
        const val MAX_INSTRUCTION_CHARS = 2_000

        /** The order the menu had before it could be changed. */
        val DEFAULT_ITEMS: List<MenuItem> = listOf(MenuAction.LAST_DICTATION, MenuAction.PASTE_LAST,
            MenuAction.VOICE_EDIT, MenuAction.ADD_TO_DICTIONARY, MenuAction.ALTERNATE_DICTATION,
            MenuAction.AGENT_COMMAND).map(MenuItem::Action)

        /** The menu of a version that only let voice editing be hidden. */
        fun legacy(voiceEditShown: Boolean): OverlayMenu =
            if (voiceEditShown) OverlayMenu() else OverlayMenu().remove(MenuAction.VOICE_EDIT.id)

        /** Reads a stored menu; unknown lines and repeated actions are skipped. Null when nothing is stored or it is unreadable. */
        fun fromJson(json: String?): OverlayMenu? {
            if (json == null) return null
            val array = runCatching { JSONArray(json) }.getOrNull() ?: return null
            val items = mutableListOf<MenuItem>()
            for (index in 0 until array.length()) {
                val entry = array.optJSONObject(index) ?: continue
                // The agent's lines stored before the menu had two places showed in both.
                val placement = MenuPlacement.fromId(entry.optString("placement")) ?: MenuPlacement.ANYWHERE
                val item = when {
                    entry.has("action") -> MenuAction.fromId(entry.optString("action"))?.let { action ->
                        MenuItem.Action(action, if (action.needsField) action.defaultPlacement else placement)
                    }
                    // Requests stored before agent commands had no kind; a kind this version lacks is skipped.
                    entry.has("prompt") -> PromptKind.fromId(entry.optString("kind", PromptKind.TEXT.id))?.let { kind ->
                        prompt(entry.optString("prompt"), entry.optString("title"), entry.optString("instruction"), kind,
                            if (kind == PromptKind.AGENT) placement else kind.defaultPlacement)
                    }
                    else -> null
                } ?: continue
                if (items.none { it.key == item.key }) items += item
            }
            return OverlayMenu(items)
        }

        private fun prompt(id: String, title: String, instruction: String, kind: PromptKind, placement: MenuPlacement): MenuItem.Prompt? {
            val cleanTitle = title.trim().take(MAX_TITLE_CHARS)
            val cleanInstruction = instruction.trim().take(MAX_INSTRUCTION_CHARS)
            if (id.isBlank() || cleanTitle.isEmpty() || cleanInstruction.isEmpty()) return null
            return MenuItem.Prompt(id, cleanTitle, cleanInstruction, kind, if (kind == PromptKind.AGENT) placement else kind.defaultPlacement)
        }
    }
}
