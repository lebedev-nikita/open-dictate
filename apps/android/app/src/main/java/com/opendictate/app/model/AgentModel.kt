package com.opendictate.app.model

/**
 * The OpenAI text models offered for AI agent commands. Post-processing and text transformation
 * stay on [TextProcessingModel]. The choice is kept on the device, like the MCP servers it serves.
 */
enum class AgentModel(val id: String, val title: String) {
    LUNA(TextProcessingModel.ID, "GPT-6 Luna"),
    TERRA("gpt-6.1-terra", "GPT-6.1 Terra"),
    SOL("gpt-6.2-sol", "GPT-6.2 Sol"),
    ;

    companion object {
        val DEFAULT = LUNA

        fun fromId(id: String?): AgentModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
