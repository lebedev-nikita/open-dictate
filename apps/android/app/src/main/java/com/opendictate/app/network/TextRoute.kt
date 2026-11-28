package com.opendictate.app.network

import com.opendictate.app.model.ErrorRoute
import com.opendictate.app.model.TextApi

/** Where text processing, voice editing and agent commands send the text model's requests. */
sealed interface TextRoute {
    data class OpenAiKey(val apiKey: String) : TextRoute
    data class ChatGPT(val account: String) : TextRoute
    /** The user's own server; [key] is null for one that takes none. */
    data class Own(val api: TextApi, val key: String?) : TextRoute

    /** The model a request names: the user's own server takes the model chosen for it. */
    fun model(chosen: String): String = if (this is Own) api.model else chosen

    val errorRoute: ErrorRoute
        get() = when (this) {
            is OpenAiKey -> ErrorRoute.OPENAI_API
            is ChatGPT -> ErrorRoute.CHATGPT
            is Own -> ErrorRoute.OWN_API
        }

    companion object {
        /**
         * The user's own server wins while it is on, then the ChatGPT plan, then the OpenAI key;
         * null when there is no way to reach a text model.
         */
        fun resolve(own: TextApi, ownKey: String?, chatGPTAccount: String?, apiKey: String?): TextRoute? = when {
            own.usable -> Own(own, ownKey?.takeIf(String::isNotBlank))
            apiKey.isNullOrBlank() -> null
            chatGPTAccount != null -> ChatGPT(chatGPTAccount)
            else -> OpenAiKey(apiKey)
        }
    }
}
