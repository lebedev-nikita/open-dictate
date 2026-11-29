package com.opendictate.app

import android.app.Application
import com.opendictate.app.audio.LastDictationAudioStore
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.data.TranscriptHistoryStore
import com.opendictate.app.network.TextRoute
import com.opendictate.app.model.ErrorContext
import com.opendictate.app.model.FailureDetails
import com.opendictate.app.service.ExternalDictationComponents
import com.opendictate.app.service.LogButton
import com.opendictate.app.service.SystemTriggers
import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OpenDictateApplication : Application() {
    private val errorHistoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun recordError(context: ErrorContext, failure: FailureDetails) {
        errorHistoryScope.launch { runCatching { errorHistoryStore.add(context, failure) } }
    }
    val replacementStore: com.opendictate.app.data.ReplacementStore by lazy {
        com.opendictate.app.data.ReplacementStore(this).apply { onChange = { driveSync.replacementsChanged() } }
    }
    val driveSync: com.opendictate.app.data.GoogleDriveSync by lazy { com.opendictate.app.data.GoogleDriveSync(this, replacementStore) }

    override fun onCreate() {
        super.onCreate()
        driveSync
        ExternalDictationComponents.sync(this)
        LogButton.attach(this)
        val settings = com.opendictate.app.data.SettingsStore(this)
        SystemTriggers.syncAgentShortcut(this, settings.assistantCommandsAvailable)
        // Preferences hold listeners weakly, so the application keeps this one.
        agentShortcutObserver = settings.observeAssistantCommandsAvailable { SystemTriggers.syncAgentShortcut(this, it) }
    }
    private var agentShortcutObserver: Closeable? = null
    val chatGPT by lazy { com.opendictate.app.chatgpt.ChatGPTSession(this) }

    /** Carries every dictation and command request to OpenAI; scenario tests answer on it themselves. */
    internal var openAiTransport: okhttp3.OkHttpClient? = null

    internal fun openAiClient() = com.opendictate.app.network.OpenAiTranscriptionClient(chatGPT, openAiTransport)

    /** Recognizes speech on the phone. ML Kit needs a real phone, so scenario tests recognize in its place. */
    internal var onDeviceTranscriber = com.opendictate.app.ondevice.OnDeviceTranscriber(com.opendictate.app.ondevice.OnDeviceSpeech::transcribe)
    val transcriptHistoryStore by lazy { TranscriptHistoryStore(this) }
    val errorHistoryStore by lazy { com.opendictate.app.data.ErrorHistoryStore(this) }
    val lastDictationAudioStore by lazy { LastDictationAudioStore(filesDir) }

    /** How the text model is reached now; null without a key, a plan or the user's own server. Reads the keystore. */
    fun textRoute(apiKey: String? = SecureApiKeyStore(this).get()): TextRoute? {
        val settings = com.opendictate.app.data.SettingsStore(this)
        val own = settings.textApi
        val ownKey = if (own.usable) SecureApiKeyStore(this, com.opendictate.app.data.SettingsStore.TEXT_API_KEY_NAMESPACE).get() else null
        return TextRoute.resolve(own, ownKey, chatGPT.activeAccount(), apiKey)
    }
}
