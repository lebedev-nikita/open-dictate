package com.opendictate.app.scenario

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.FingerprintGestureController
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import com.opendictate.app.MainActivity
import com.opendictate.app.OpenDictateApplication
import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.data.SettingsStore
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBinding
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.LogButtonEdge
import com.opendictate.app.model.LogButtonSignature
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.McpTool
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.model.PostProcessingSettings
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.overlay.DictationOverlayMenuView
import com.opendictate.app.overlay.DictationOverlayView
import com.opendictate.app.overlay.MenuScrimView
import com.opendictate.app.overlay.StatusBannerView
import com.opendictate.app.service.AgentCommandTileService
import com.opendictate.app.service.DictationCommandReceiver
import com.opendictate.app.service.DictationForegroundService
import com.opendictate.app.service.DictationPhase
import com.opendictate.app.service.DictationState
import com.opendictate.app.service.DictationStateBus
import com.opendictate.app.service.ExternalDictationBus
import com.opendictate.app.service.ExternalDictationComponents
import com.opendictate.app.service.LogButtonEvent
import com.opendictate.app.service.OpenDictateAccessibilityService
import com.opendictate.app.ui.AgentCommandActivity
import com.opendictate.app.ui.AssistantActivity
import com.opendictate.app.ui.DictationCommandActivity
import com.opendictate.app.ui.ExternalDictationActivity
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.shadows.ShadowRoleManager
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * A phone for scenario tests. The app's own services, overlay, recorder and OpenAI client run
 * unchanged on the JVM. The phone supplies what Android and the world around the app provide: a
 * text field with a keyboard, a microphone, buttons, and OpenAI on a local server. A scenario acts
 * through the entry points the user and other apps have, and looks at what the user sees.
 *
 * The phone's clock is the test's: [advance] moves it, and [await] moves it while the app works
 * on other threads, so the app's own pauses and timeouts take no real time.
 */
internal class ScenarioPhone : AutoCloseable {
    val app = RuntimeEnvironment.getApplication() as OpenDictateApplication
    val settings = SettingsStore(app)
    val openAi = FakeOpenAi()
    val microphone = FakeMicrophone()
    val onDevice = FakeOnDeviceSpeech()
    private val looper = shadowOf(Looper.getMainLooper())
    private val accessibilityController: ServiceController<OpenDictateAccessibilityService>
    private var dictation: ServiceController<DictationForegroundService>? = null
    private var startId = 0
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    /** Every state the session went through, for a failed scenario's message. */
    private val trail = CopyOnWriteArrayList<String>()

    val accessibility: OpenDictateAccessibilityService
    val screen: FakeScreen

    init {
        FakeAndroidKeyStore.install()
        DictationStateBus.set(DictationState())
        scope.launch { DictationStateBus.state.collect { trail += it.phase.name + (it.failure?.let { failure -> "($failure)" } ?: "") } }
        ExternalDictationBus.awaitedRequestId?.let(ExternalDictationBus::release)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowAudioRecord.setSourceProvider(microphone)
        app.openAiTransport = openAi.transport
        app.onDeviceTranscriber = onDevice
        SecureApiKeyStore(app).save(API_KEY)
        settings.model = TranscriptionModel.ACCURATE
        settings.postProcessing = PostProcessingSettings(enabled = false)
        accessibilityController = Robolectric.buildService(OpenDictateAccessibilityService::class.java).create()
        accessibility = accessibilityController.get()
        // Android calls this once the user has turned the service on.
        AccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(accessibility)
        screen = FakeScreen(accessibility)
        settle()
    }

    override fun close() {
        scope.cancel()
        dictation?.destroy()
        dictation = null
        accessibilityController.destroy()
        looper.idle()
        DictationStateBus.set(DictationState())
        ShadowAudioRecord.clearSource()
        openAi.close()
    }

    // Time

    /** Lets [millis] pass on the phone. */
    fun advance(millis: Long) {
        var left = millis
        while (left > 0) {
            val step = minOf(left, STEP_MS)
            settle()
            looper.idleFor(Duration.ofMillis(step))
            left -= step
        }
        settle()
    }

    /** Waits for something the app does on its own: recording, a network answer, a banner. */
    fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + Duration.ofSeconds(AWAIT_SECONDS).toNanos()
        while (true) {
            settle()
            if (condition()) return
            if (System.nanoTime() > deadline) throw AssertionError("Timed out waiting for $what. ${describe()}")
            // Recording and requests run on other threads; the phone's clock moves while they work.
            Thread.sleep(2)
            looper.idleFor(Duration.ofMillis(STEP_MS))
        }
    }

    /** Runs what is due now, and starts and stops the dictation service as Android would. */
    private fun settle() {
        do {
            looper.idle()
            var worked = destroyStoppedDictation()
            while (true) {
                val intent = shadowOf(app).nextStartedService ?: break
                check(intent.component?.className == DictationForegroundService::class.java.name) { "Unexpected service: $intent" }
                val controller = dictation
                    ?: Robolectric.buildService(DictationForegroundService::class.java, intent).create().also { dictation = it }
                controller.get().onStartCommand(intent, 0, ++startId)
                destroyStoppedDictation()
                worked = true
            }
        } while (worked)
    }

    private fun destroyStoppedDictation(): Boolean {
        val controller = dictation?.takeIf { shadowOf(it.get()).isStoppedBySelf } ?: return false
        controller.destroy()
        dictation = null
        return true
    }

    private fun describe(): String = "field=${screen.field}, keyboard=${screen.keyboardShown}, phase=${state.phase}, external=${state.external}, button=$buttonLabel, " +
        "banner=$banner, toast=$toast, recording=${microphone.isRecording}, states=$trail, requests=${openAi.requestCount}"

    /**
     * The user says [words] into the microphone. Whoever transcribes the session hears them: the
     * phone itself in the on-device mode, otherwise OpenAI.
     */
    fun say(words: String) {
        awaitListening()
        if (state.model == TranscriptionModel.ON_DEVICE) onDevice.say(words) else openAi.say(words, state.sessionId)
        settle()
    }

    // What the user sees

    val state: DictationState get() = DictationStateBus.state.value
    val phase: DictationPhase get() = state.phase

    /** The accessibility label of the button above the keyboard, or null while it is hidden. */
    val buttonLabel: String? get() = button?.contentDescription?.toString()

    /** What the banner at the top shows: its title, then its words; null without a banner. */
    val banner: String?
        get() = bannerView?.let { view ->
            view.descendants().filterIsInstance<TextView>().filter { it.isShown && it.text.isNotEmpty() }.joinToString(". ") { it.text }
        }

    /** The latest message shown at the bottom of the screen. */
    val toast: String? get() = ShadowToast.getTextOfLatestToast()

    val clipboard: String?
        get() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    /** Whether the app opened its own window, as it does to ask for a key or the microphone. */
    fun openedApp(): Boolean = generateSequence { shadowOf(app).nextStartedActivity }
        .any { it.component?.className == MainActivity::class.java.name }

    fun text(resource: Int): String = app.getString(resource)

    /** The latest transcript kept in the history. */
    val lastTranscript: String? get() = app.transcriptHistoryStore.getLatestText()

    /** Texts of the notifications on [channel]. */
    fun notifications(channel: String): List<String> = shadowOf(app.getSystemService(NotificationManager::class.java))
        .allNotifications.filter { it.channelId == channel }
        .map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }

    fun awaitListening() = await("the microphone to record") { phase == DictationPhase.LISTENING && microphone.isRecording }

    fun awaitButton(label: Int) = await("the button \"${text(label)}\"") { buttonLabel == text(label) }

    /** The session is over and the microphone is free again. */
    fun awaitIdle() = await("the session to end") { !state.isActive && phase == DictationPhase.IDLE && dictation == null && !microphone.isRecording }

    fun awaitBanner(title: Int) = await("the banner \"${text(title)}\"") { banner?.startsWith(text(title)) == true }

    // The button above the keyboard and its menu

    fun tapButton() {
        requireNotNull(button) { "The button above the keyboard is not shown" }.performClick()
        settle()
    }

    /** The swipe that cancels a session, through its accessibility action. */
    fun cancelFromButton() {
        check(requireNotNull(button).performAccessibilityAction(R.id.accessibility_action_cancel_dictation, null) ||
            requireNotNull(button).performAccessibilityAction(R.id.accessibility_action_cancel_transformation, null))
        settle()
    }

    /** The swipe that hides the idle button until the keyboard closes, through its accessibility action. */
    fun dismissButton() {
        check(requireNotNull(button).performAccessibilityAction(R.id.accessibility_action_dismiss_overlay, null))
        settle()
    }

    fun openMenu() {
        check(requireNotNull(button) { "The button above the keyboard is not shown" }.performLongClick())
        advance(100)
    }

    /** Labels of the actions in the open actions menu, top to bottom. */
    val menu: List<String>
        get() = menuActions().map { it.contentDescription.toString() }

    fun tapMenu(label: Int) = tapMenu(text(label))

    /**
     * A tap anywhere outside the open menu: on the dimmed screen under a menu opened without a field,
     * which also reports it to the menu's window as Android does, or on the app beside the keyboard.
     */
    fun touchOutsideMenu() {
        val now = SystemClock.uptimeMillis()
        val scrim = windows().filterIsInstance<MenuScrimView>().singleOrNull()
        val menu = windows().filterIsInstance<DictationOverlayMenuView>().single()
        if (scrim != null) {
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
            scrim.dispatchTouchEvent(down)
            down.recycle()
        }
        val outside = MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0)
        menu.dispatchTouchEvent(outside)
        outside.recycle()
        settle()
    }

    /** Whether the screen is dimmed under a menu that stands alone. */
    val screenDimmed: Boolean
        get() = windows().any { it is MenuScrimView }

    /** Taps the line named [label], such as a request the user wrote. */
    fun tapMenu(label: String) {
        val action = menuActions().firstOrNull { it.contentDescription == label }
        requireNotNull(action) { "The menu has no \"$label\": $menu" }.performClick()
        settle()
    }

    // Phone buttons

    fun bind(action: ButtonAction, button: PhoneButton, gesture: ButtonGesture) {
        val updated = settings.buttonBindings.bind(action, button, gesture)
        check(updated.forAction(action) == ButtonBinding(action, button, gesture)) { "$button cannot run $action with $gesture" }
        settings.buttonBindings = updated
        settle()
    }

    /** Sets the double press interval on the phone buttons screen. */
    fun setDoublePressWindow(windowMs: Long) {
        settings.doublePressWindowMs = windowMs
        settle()
    }

    /** A key goes down; false when the app leaves the key to Android. */
    fun keyDown(keyCode: Int): Boolean = key(KeyEvent.ACTION_DOWN, keyCode)

    fun keyUp(keyCode: Int): Boolean = key(KeyEvent.ACTION_UP, keyCode)

    /** A short press of [button]. */
    fun press(button: PhoneButton) {
        down(button)
        advance(TAP_MS)
        up(button)
    }

    /** Holds [button] down past the hold threshold; [up] releases it. */
    fun hold(button: PhoneButton) {
        down(button)
        advance(HOLD_MS)
    }

    fun down(button: PhoneButton) = when (button) {
        is PhoneButton.Key -> keyDown(button.keyCode).let { }
        is PhoneButton.Log -> log(button, LogButtonEdge.PRESS)
        PhoneButton.AccessibilityShortcut -> accessibility.onAccessibilityShortcut().also { settle() }
        PhoneButton.FingerprintSensor -> error("The fingerprint sensor is swiped")
    }

    fun up(button: PhoneButton) = when (button) {
        is PhoneButton.Key -> keyUp(button.keyCode).let { }
        is PhoneButton.Log -> if (button.signature.releaseLogged) log(button, LogButtonEdge.RELEASE) else Unit
        // Android reports each use of its shortcut, never a release.
        PhoneButton.AccessibilityShortcut -> Unit
        PhoneButton.FingerprintSensor -> error("The fingerprint sensor is swiped")
    }

    /** A swipe along the fingerprint sensor, as Android reports it to the service. */
    fun swipeFingerprint(gesture: Int) {
        FingerprintGestureController::class.java.getDeclaredMethod("onGesture", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(accessibility.fingerprintGestureController, gesture)
        settle()
    }

    private fun key(action: Int, keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val handled = AccessibilityService::class.java.getDeclaredMethod("onKeyEvent", KeyEvent::class.java)
            .apply { isAccessible = true }.invoke(accessibility, KeyEvent(now, now, action, keyCode, 0)) as Boolean
        settle()
        return handled
    }

    private fun log(button: PhoneButton.Log, edge: LogButtonEdge) {
        accessibility.onLogButton(LogButtonEvent(button.signature, edge, SystemClock.uptimeMillis()))
        settle()
    }

    // Other apps and Android

    /** A command broadcast by an automation app. */
    fun broadcast(command: DictationCommand) {
        DictationCommandReceiver().onReceive(app, Intent(command.action))
        settle()
    }

    /** The same command from an app that can only open activities; opening one closes the keyboard. */
    fun openCommandActivity(command: DictationCommand) {
        screen.hideKeyboard()
        Robolectric.buildActivity(DictationCommandActivity::class.java, Intent(command.action)).create()
        settle()
    }

    fun tapQuickSettingsTile() {
        Robolectric.buildService(AgentCommandTileService::class.java).create().get().onClick()
        settle()
    }

    fun tapLauncherShortcut() {
        Robolectric.buildActivity(AgentCommandActivity::class.java, Intent(AgentCommandActivity.ACTION_SHORTCUT)).create()
        settle()
    }

    /** Android's assistant gesture; it reaches the app whether or not the user chose it as the assistant. */
    fun assistantGesture() {
        Robolectric.buildActivity(AssistantActivity::class.java, Intent(Intent.ACTION_ASSIST)).create()
        settle()
    }

    /** Another app asks for speech with RECOGNIZE_SPEECH, after the user allowed it, and waits for the text. */
    fun requestSpeech(caller: String = "com.example.launcher"): SpeechRequest {
        ExternalDictationComponents.setEnabled(app, true)
        settings.externalDictationPackages = settings.externalDictationPackages + caller
        val controller = Robolectric.buildActivity(ExternalDictationActivity::class.java, Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
        shadowOf(controller.get()).setCallingPackage(caller)
        // The panel is not drawn: its buttons are covered by Compose tests, and frames cost seconds here.
        controller.create().start().resume()
        settle()
        return SpeechRequest(controller.get())
    }

    /** What the asking app gets back. */
    class SpeechRequest(private val panel: ExternalDictationActivity) {
        val answered: Boolean get() = panel.isFinishing
        val resultCode: Int get() = shadowOf(panel).resultCode
        val text: String? get() = shadowOf(panel).resultIntent?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.singleOrNull()
    }

    fun lock() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceLocked(true)
    }

    fun chooseAsAssistant() {
        ShadowRoleManager.addRoleHolder(RoleManager.ROLE_ASSISTANT, app.packageName, Process.myUserHandle())
    }

    /** Gives the agent a server with one tool, without which it has nothing to do. */
    fun addAgentServer() {
        settings.mcpServers = listOf(McpServer(id = "tasks", name = "Tasks", url = "https://mcp.invalid/mcp")
            .withTools(listOf(McpTool("add_task", "Adds a task", """{"type":"object","properties":{"title":{"type":"string"}}}"""))))
        settle()
    }

    /** The banner's own controls: a tap stops the recording, a swipe up or aside acts on its stage. */
    fun tapBanner() {
        requireNotNull(bannerView) { "No banner is shown" }.performClick()
        settle()
    }

    fun swipeBannerUp() {
        check(requireNotNull(bannerView) { "No banner is shown" }.performAccessibilityAction(R.id.accessibility_action_dismiss_overlay, null))
        settle()
    }

    // Views

    private fun windows(): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(accessibility.getSystemService(WindowManager::class.java)).views

    private val button: View?
        get() = windows().filterIsInstance<DictationOverlayView>().firstOrNull()?.getChildAt(0)

    private val bannerView: StatusBannerView?
        get() = windows().filterIsInstance<StatusBannerView>().lastOrNull()

    private fun menuActions(): List<View> = windows().filterIsInstance<DictationOverlayMenuView>()
        .flatMap { it.descendants() }
        .filter { it.contentDescription != null && it.isClickable && it.isShown }
        .sortedBy { it.top }

    private fun View.descendants(): List<View> =
        if (this is ViewGroup) (0 until childCount).map(::getChildAt).flatMap { listOf(it) + it.descendants() } else emptyList()

    companion object {
        const val API_KEY = "scenario-key"
        /** A button named by its line in the system log, as the OnePlus Plus Key is. */
        val LOG_BUTTON = PhoneButton.Log(LogButtonSignature("PlusKey", "pressed", releaseLogged = true))
        val SIDE_KEY = PhoneButton.Key(KeyEvent.KEYCODE_STEM_PRIMARY)
        private const val STEP_MS = 10L
        private const val TAP_MS = 60L
        private const val HOLD_MS = 600L
        private const val AWAIT_SECONDS = 15L
    }
}
