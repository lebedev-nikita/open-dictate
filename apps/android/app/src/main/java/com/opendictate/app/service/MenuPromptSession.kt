package com.opendictate.app.service

import android.os.SystemClock
import com.opendictate.app.OpenDictateApplication
import com.opendictate.app.data.SettingsStore
import com.opendictate.app.model.DictationError
import com.opendictate.app.model.ErrorOperation
import com.opendictate.app.model.ErrorStage
import com.opendictate.app.network.TextRoute
import com.opendictate.app.ui.userMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A request the user wrote in the long-press menu, run on the field's text. It records nothing, so
 * it runs in the accessibility service without the microphone's foreground service, and publishes
 * the same states as voice editing: the button shows its progress, and the accessibility service
 * inserts the result and cancels it.
 */
internal class MenuPromptSession(private val app: OpenDictateApplication, private val scope: CoroutineScope) {
    private var job: Job? = null
    private var sessionId = 0L

    /** Whether [state] is this session's, so stop and cancel belong here rather than to the foreground service. */
    fun owns(state: DictationState): Boolean = sessionId != 0L && state.sessionId == sessionId

    /** Rewrites [sourceText] by [instruction]; [onMessage] shows what the model said instead of a result. */
    fun start(route: TextRoute, sourceText: String, instruction: String, onMessage: (String) -> Unit) {
        val settings = SettingsStore(app)
        val model = settings.model
        val id = SystemClock.elapsedRealtimeNanos()
        sessionId = id
        val operation = DictationOperation.TRANSFORMATION
        DictationStateBus.set(DictationState(sessionId = id, phase = DictationPhase.PROCESSING, operation = operation,
            model = model, processingStage = DictationProcessingStage.TRANSFORMATION))
        val diagnostics = DictationDiagnostics(app.errorHistoryStore, model, ErrorOperation.VOICE_EDIT)
        val modelId = route.model(settings.textProcessingModel)
        diagnostics.stage(ErrorStage.TRANSFORMATION, route.errorRoute, modelId)
        job?.cancel()
        job = scope.launch {
            val failure = app.openAiClient()
                .transformText(route, sourceText, instruction, modelId, settings.textProcessingServiceTier)
                .fold({ it }, { result ->
                    when {
                        result.message != null -> {
                            if (isCurrent(id)) onMessage(result.message)
                            clear(id)
                            null
                        }
                        result.text.isBlank() -> DictationError.EmptyTransformation
                        else -> {
                            publish(id, DictationState(sessionId = id, phase = DictationPhase.COMPLETED,
                                operation = operation, model = model, transcript = result.text))
                            delay(1_200)
                            clear(id)
                            null
                        }
                    }
                }) ?: return@launch
            diagnostics.record(failure.failureDetails)
            if (!isCurrent(id)) return@launch
            DictationStateBus.set(DictationState(sessionId = id, phase = DictationPhase.ERROR, operation = operation,
                model = model, message = failure.userMessage(app.resources), failure = failure,
                diagnostics = diagnostics.context))
            delay(3_000)
            clear(id)
        }
    }

    /** Cancels the running request; the field keeps its text. */
    fun cancel() {
        job?.cancel()
        job = null
        clear(sessionId)
    }

    private fun isCurrent(id: Long): Boolean = DictationStateBus.state.value.acceptsActiveUpdate(id)

    private fun publish(id: Long, state: DictationState) {
        if (isCurrent(id)) DictationStateBus.set(state)
    }

    private fun clear(id: Long) {
        val state = DictationStateBus.state.value
        if (id != 0L && state.sessionId == id) {
            DictationStateBus.set(state.copy(phase = DictationPhase.IDLE, transcript = "", processingStage = null,
                message = null, failure = null))
        }
    }
}
