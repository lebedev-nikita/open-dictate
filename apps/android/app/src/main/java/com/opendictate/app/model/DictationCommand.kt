package com.opendictate.app.model

/**
 * Broadcast commands from automation apps. Commands cannot name a sender, so they never return
 * text: dictation results go to the focused field, and an [agent] command is spoken by the user
 * under the agent's banner and reports to them.
 */
enum class DictationCommand(val action: String, val agent: Boolean = false) {
    START("com.opendictate.app.action.DICTATION_START"),
    STOP("com.opendictate.app.action.DICTATION_STOP"),
    TOGGLE("com.opendictate.app.action.DICTATION_TOGGLE"),
    CANCEL("com.opendictate.app.action.DICTATION_CANCEL"),
    AGENT_START("com.opendictate.app.action.AGENT_START", agent = true),
    AGENT_STOP("com.opendictate.app.action.AGENT_STOP", agent = true),
    AGENT_TOGGLE("com.opendictate.app.action.AGENT_TOGGLE", agent = true),
    AGENT_CANCEL("com.opendictate.app.action.AGENT_CANCEL", agent = true),
    ;

    /** For an [agent] command, [sessionActive] means that a command is being recorded. */
    fun effect(sessionActive: Boolean): DictationCommandEffect = when (this) {
        START, AGENT_START -> if (sessionActive) DictationCommandEffect.NONE else DictationCommandEffect.START
        STOP, AGENT_STOP -> if (sessionActive) DictationCommandEffect.STOP else DictationCommandEffect.NONE
        TOGGLE, AGENT_TOGGLE -> if (sessionActive) DictationCommandEffect.STOP else DictationCommandEffect.START
        CANCEL, AGENT_CANCEL -> if (sessionActive) DictationCommandEffect.CANCEL else DictationCommandEffect.NONE
    }

    companion object {
        fun fromAction(action: String?): DictationCommand? = entries.firstOrNull { it.action == action }
    }
}

enum class DictationCommandEffect { START, STOP, CANCEL, NONE }
