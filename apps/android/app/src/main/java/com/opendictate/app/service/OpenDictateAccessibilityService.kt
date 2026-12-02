package com.opendictate.app.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.FingerprintGestureController
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.opendictate.app.MainActivity
import com.opendictate.app.OpenDictateApplication
import com.opendictate.app.R
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.model.OnDeviceModels
import com.opendictate.app.data.SettingsStore
import com.opendictate.app.data.addToDictionary
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.ButtonGestureRecognizer
import com.opendictate.app.model.DoublePressWindow
import com.opendictate.app.model.ButtonSignal
import com.opendictate.app.model.DictationCommand
import com.opendictate.app.model.DictationCommandEffect
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.FieldFocus
import com.opendictate.app.model.FieldFocusGrace
import com.opendictate.app.model.LogButtonEdge
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuContext
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.PromptKind
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.overlay.DictationOverlayMenuView
import com.opendictate.app.overlay.DictationOverlayView
import com.opendictate.app.overlay.MenuScrimView
import com.opendictate.app.overlay.OverlayMotion
import com.opendictate.app.overlay.OverlayPositionMotion
import com.opendictate.app.overlay.OverlayVisibilitySession
import com.opendictate.app.overlay.StatusBannerWindow
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class OpenDictateAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val pendingTextRestoration = PendingEditableTextRestoration()
    private var textRestorationScheduled = false
    private lateinit var windowManager: WindowManager
    private lateinit var settings: SettingsStore
    private var appFilter = AppFilter()
    private var appFilterObserver: Closeable? = null
    private var buttonBindingsObserver: Closeable? = null
    private var doublePressWindowObserver: Closeable? = null
    private var doublePressWindowMs = DoublePressWindow.DEFAULT_MS
    private var buttonBindings = ButtonBindings()
    private val buttonChannels = HashMap<PhoneButton, ButtonChannel>()
    /** A double press waits for the session its first press started to end before its own begins. */
    private var replacingStart: Job? = null
    private var buttonAppearanceObserver: Closeable? = null
    private var overlay: DictationOverlayView? = null
    private var overlayMenu: DictationOverlayMenuView? = null
    private var overlayAttached = false
    private var overlayMenuAttached = false
    /** Dims the screen under the menu opened without a field. */
    private var menuScrim: MenuScrimView? = null
    private var overlayMenuLayoutParams: WindowManager.LayoutParams? = null
    private var overlayWindowOffsetY: Int? = null
    private val overlayVisibleDisplayFrame = Rect()
    private var overlayTopInsetPx = 0
    private var overlayLayoutParams: WindowManager.LayoutParams? = null
    private var overlayPositionMotion: OverlayPositionMotion? = null
    private var overlayPositionAnimationScheduled = false
    private var lastOverlayPositionFrameNanos = 0L
    private var overlayUpdateScheduled = false
    private val overlayVisibilitySession = OverlayVisibilitySession()
    private var overlayMenuExpanded = false
    /** Whether the open menu has no field: it stands alone above the bottom of the screen with the agent's lines. */
    private var menuWithoutField = false
    /** The menu as the user arranged it, and the lines of it the focused field allows now. */
    private var menuSettings = OverlayMenu()
    private var menuSettingsObserver: Closeable? = null
    private var menuItems: List<MenuItem> = emptyList()
    private var menuPrompt: MenuPromptSession? = null
    private var overlayTargetPackage: CharSequence? = null
    private var editableSnapshot: EditableTextSnapshot? = null
    private var targetPackage: CharSequence? = null
    private var activeSessionId = 0L
    private var ignoredSessionId = 0L
    private val transcriptDelivery = TranscriptDeliveryTracker()
    /** Keeps the hidden button visible between a command and the service publishing its session. */
    private var commandStartPending = false
    private val clearCommandStartPending = Runnable {
        commandStartPending = false
        cancelStartingSession = false
        if (!DictationStateBus.state.value.isFieldSession()) clearKeyboardFreeTarget()
        scheduleOverlayUpdate()
    }
    private var cancelStartingSession = false
    /** What [showNoFieldHint] says: a button's action needs a focused field. */
    private var noFieldHint = R.string.command_no_field
    private val showNoFieldHint = Runnable { Toast.makeText(this, noFieldHint, Toast.LENGTH_SHORT).show() }
    /** The field of a session started by an activity command, which continues without a keyboard. */
    private var keyboardFreeTarget: AccessibilityNodeInfo? = null
    private val keyboardFreeFocus = FieldFocusGrace()
    private var commandSession: CommandSession? = null
    /** Shows a field session at the top of the screen while the button above the keyboard is off. */
    private var fieldBanner: StatusBannerWindow? = null
    /** Whether the session a command is starting edits the field instead of dictating into it. */
    private var commandStartsVoiceEdit = false
    private val recheckKeyboardFreeTarget = Runnable { scheduleOverlayUpdate() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WindowManager::class.java)
        settings = SettingsStore(this)
        appFilter = settings.appFilter
        appFilterObserver = settings.observeAppFilter { filter ->
            appFilter = filter
            scheduleOverlayUpdate()
        }
        buttonAppearanceObserver = settings.observeDictationButtonAppearance {
            overlay?.setAppearance(it)
            scheduleOverlayUpdate()
        }
        menuSettings = settings.overlayMenu
        menuSettingsObserver = settings.observeOverlayMenu {
            menuSettings = it
            scheduleOverlayUpdate()
        }
        buttonBindings = settings.buttonBindings
        buttonBindingsObserver = settings.observeButtonBindings { bindings ->
            buttonBindings = bindings
            resetButtons()
            updateServiceFlags()
        }
        doublePressWindowMs = settings.doublePressWindowMs
        doublePressWindowObserver = settings.observeDoublePressWindow { windowMs ->
            if (windowMs != doublePressWindowMs) {
                doublePressWindowMs = windowMs
                resetButtons()
            }
        }
        fingerprintGestureController.registerFingerprintGestureCallback(fingerprintCallback, handler)
        running = this
        commandSession = CommandSession(this, windowManager, settings, scope)
        overlay = DictationOverlayView(
            context = this,
            onDictationClick = ::onOverlayTapped,
            onOperationCancel = ::onOverlayCancelled,
            onDismiss = ::onOverlayDismissed,
            onMenuToggle = ::onOverlayMenuToggled,
        )
        overlayMenu = DictationOverlayMenuView(
            context = this,
            onAction = ::onMenuActionTapped,
            onPrompt = ::onMenuPromptTapped,
            onOutsideTouch = ::onMenuOutsideTouched,
        )
        menuPrompt = MenuPromptSession(application as OpenDictateApplication, scope)
        scope.launch {
            var wasFieldSession = false
            DictationStateBus.state.collectLatest { state ->
                overlay?.render(state)
                overlayMenu?.render(state)
                if (state.isFieldSession()) fieldBanner?.content = fieldBannerContent(state)
                handleTranscriptState(state)
                val fieldSession = state.isFieldSession()
                if (fieldSession) {
                    commandStartPending = false
                    handler.removeCallbacks(clearCommandStartPending)
                    if (cancelStartingSession) {
                        cancelStartingSession = false
                        onOverlayCancelled()
                    }
                }
                if (wasFieldSession && !fieldSession) clearKeyboardFreeTarget()
                // A hidden button shows and hides with the session it indicates.
                if (fieldSession != wasFieldSession) scheduleOverlayUpdate()
                wasFieldSession = fieldSession
            }
        }
        scope.launch {
            DictationKeyCapture.active.collect {
                resetButtons()
                updateServiceFlags()
            }
        }
        scheduleOverlayUpdate()
    }

    /**
     * Key events reach the service only while a key is bound or being learned in settings, and
     * fingerprint swipes only while one is bound: while the service takes them, Android performs
     * none of its own fingerprint gestures.
     */
    private fun updateServiceFlags() {
        val info = serviceInfo ?: return
        val filterKeys = buttonBindings.keyCodes.isNotEmpty() || DictationKeyCapture.active.value
        val fingerprint = PhoneButton.FingerprintSensor in buttonBindings.buttons
        var flags = info.flags.withFlag(AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS, filterKeys)
        flags = flags.withFlag(AccessibilityServiceInfo.FLAG_REQUEST_FINGERPRINT_GESTURES, fingerprint)
        if (flags != info.flags) {
            info.flags = flags
            serviceInfo = info
        }
        SystemTriggers.fingerprintAvailable.value = if (fingerprint) fingerprintGestureController.isGestureDetectionAvailable else null
    }

    private fun Int.withFlag(flag: Int, on: Boolean): Int = if (on) this or flag else this and flag.inv()

    private val fingerprintCallback = object : FingerprintGestureController.FingerprintGestureCallback() {
        override fun onGestureDetected(gesture: Int) {
            onFingerprintSwipe(when (gesture) {
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_DOWN -> ButtonGesture.SWIPE_DOWN
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_UP -> ButtonGesture.SWIPE_UP
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_LEFT -> ButtonGesture.SWIPE_LEFT
                FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_RIGHT -> ButtonGesture.SWIPE_RIGHT
                else -> return
            })
        }

        override fun onGestureDetectionAvailabilityChanged(available: Boolean) {
            if (PhoneButton.FingerprintSensor in buttonBindings.buttons) SystemTriggers.fingerprintAvailable.value = available
        }
    }

    /** A swipe on the sensor starts its action; any bound swipe finishes a running session. */
    private fun onFingerprintSwipe(gesture: ButtonGesture) {
        val button = PhoneButton.FingerprintSensor
        if (gesture !in availableGestures(button)) return
        if (buttonSessionActive()) return stopButtonSession()
        val action = buttonBindings.actionFor(button, gesture) ?: return
        startButtonAction(action, held = false, noFieldHintDelayMs = 0, systemTrigger = true)
    }

    /** A use of Android's accessibility shortcut, passed on by [AccessibilityShortcutService]. */
    internal fun onAccessibilityShortcut() {
        val button = PhoneButton.AccessibilityShortcut
        when {
            button !in buttonBindings.buttons -> Toast.makeText(this, R.string.accessibility_shortcut_unbound, Toast.LENGTH_LONG).show()
            availableGestures(button).isEmpty() -> Toast.makeText(this, R.string.agent_command_needs_server_hint, Toast.LENGTH_LONG).show()
            else -> {
                val channel = buttonChannel(button)
                performButtonSignal(channel, buttonDown(channel, SystemClock.uptimeMillis()))
            }
        }
    }

    /**
     * Runs an agent command from another app, the launcher shortcut or Android's assistant gesture.
     * Start toggles like a button press; stop and cancel act on a command being recorded.
     */
    internal fun performAgentCommand(command: DictationCommand) {
        val session = commandSession ?: return
        when (command.effect(session.isListening)) {
            DictationCommandEffect.START -> startButtonAction(ButtonAction.AGENT_COMMAND, held = false,
                noFieldHintDelayMs = 0, systemTrigger = true)
            DictationCommandEffect.STOP -> session.stop()
            DictationCommandEffect.CANCEL -> session.cancel()
            DictationCommandEffect.NONE -> Unit
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (DictationKeyCapture.active.value) {
            if (!DictationKeys.isBindable(keyCode)) return false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) DictationKeyCapture.report(keyCode)
            return true
        }
        if (keyCode !in buttonBindings.keyCodes) return false
        val channel = buttonChannel(PhoneButton.Key(keyCode))
        val signal = when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount > 0) channel.recognizer.onRepeat() else buttonDown(channel, event.eventTime)
            KeyEvent.ACTION_UP -> channel.recognizer.onUp(event.eventTime)
            else -> ButtonSignal.Pass
        }
        performButtonSignal(channel, signal)
        return signal != ButtonSignal.Pass
    }

    /** A press or release of a bound button found in the system log. */
    internal fun onLogButton(event: LogButtonEvent) {
        val channel = buttonChannel(PhoneButton.Log(event.signature))
        performButtonSignal(channel, when (event.edge) {
            LogButtonEdge.PRESS -> buttonDown(channel, event.timeMs)
            LogButtonEdge.RELEASE -> channel.recognizer.onUp(event.timeMs)
        })
    }

    /** One bound button: its gestures in progress and the action its hold runs. */
    private inner class ButtonChannel(val button: PhoneButton) {
        val recognizer = ButtonGestureRecognizer(doublePressWindowMs)
        var heldAction: ButtonAction? = null
        /** Whether the menu was open when the last press started its action, which may close it. */
        var menuOpenAtPress = false
        val holdTimeout = Runnable { performButtonSignal(this, recognizer.onHoldTimeout()) }
    }

    private fun buttonChannel(button: PhoneButton): ButtonChannel = buttonChannels.getOrPut(button) { ButtonChannel(button) }

    private fun resetButtons() {
        buttonChannels.values.forEach { handler.removeCallbacks(it.holdTimeout) }
        buttonChannels.clear()
    }

    /** Gestures of [button] whose actions can run; a command needs a server tool to call. */
    private fun availableGestures(button: PhoneButton): Set<ButtonGesture> = button.gestures.filterTo(HashSet()) { gesture ->
        val action = buttonBindings.actionFor(button, gesture)
        action != null && (action != ButtonAction.AGENT_COMMAND || settings.assistantCommandsAvailable)
    }

    private fun buttonDown(channel: ButtonChannel, timeMs: Long): ButtonSignal {
        val button = channel.button
        val gestures = availableGestures(button)
        val sessionActive = buttonSessionActive()
        // A key keeps its usual behavior when none of its actions can start; only a fresh press with
        // no session queries the focused field, keeping repeats cheap.
        val startable = button !is PhoneButton.Key || sessionActive ||
            gestures.any { gesture -> buttonBindings.actionFor(button, gesture)?.let(::worksWithoutField) == true } ||
            hasReadyField()
        return channel.recognizer.onDown(timeMs, gestures, button.keepsShortPress, sessionActive, startable)
    }

    private fun buttonSessionActive(): Boolean {
        val state = DictationStateBus.state.value
        return state.isActive || commandStartPending || ExternalDictationBus.awaitedRequestId != null ||
            commandSession?.isListening == true
    }

    private fun performButtonSignal(channel: ButtonChannel, signal: ButtonSignal) {
        if (signal != ButtonSignal.WaitForHold) handler.removeCallbacks(channel.holdTimeout)
        when (signal) {
            is ButtonSignal.Start -> {
                val action = buttonBindings.actionFor(channel.button, signal.gesture) ?: return
                val held = signal.gesture == ButtonGesture.HOLD
                if (held) channel.heldAction = action
                if (!signal.replacesPress) {
                    // A press that a double press can still replace keeps quiet about a missing field meanwhile.
                    val hintDelay = if (signal.gesture == ButtonGesture.PRESS && ButtonGesture.DOUBLE_PRESS in availableGestures(channel.button)) {
                        doublePressWindowMs
                    } else {
                        0L
                    }
                    if (signal.gesture == ButtonGesture.PRESS) channel.menuOpenAtPress = overlayMenuExpanded
                    startButtonAction(action, held, hintDelay, channel.button.isSystemTrigger)
                    return
                }
                handler.removeCallbacks(showNoFieldHint)
                when (buttonBindings.actionFor(channel.button, ButtonGesture.PRESS)) {
                    ButtonAction.AGENT_COMMAND -> commandSession?.cancel()
                    ButtonAction.MENU -> setOverlayMenuExpanded(false)
                    // A start still on its way to the service is cancelled once its session appears.
                    else -> if (!cancelFromCommand()) cancelStartingSession = commandStartPending
                }
                // The command itself waits for the replaced session to end.
                val systemTrigger = channel.button.isSystemTrigger
                when {
                    action == ButtonAction.AGENT_COMMAND -> startButtonAction(action, held, 0, systemTrigger)
                    // The menu toggles from how it was before the replaced press, which closed it.
                    action == ButtonAction.MENU && channel.menuOpenAtPress -> setOverlayMenuExpanded(false)
                    else -> startAfterSessionEnds { startButtonAction(action, held, 0, systemTrigger) }
                }
            }
            ButtonSignal.Stop -> stopButtonSession()
            ButtonSignal.Release -> {
                val action = channel.heldAction ?: return
                channel.heldAction = null
                if (action == ButtonAction.AGENT_COMMAND) {
                    commandSession?.release()
                } else if (commandStartPending || DictationStateBus.state.value.isFieldSession()) {
                    // The service handles a stop queued behind its start, so a quick release still ends it.
                    stopDictation()
                }
            }
            ButtonSignal.WaitForHold -> handler.postDelayed(channel.holdTimeout, ButtonGestureRecognizer.HOLD_THRESHOLD_MS)
            ButtonSignal.ReplayShortPress -> (channel.button as? PhoneButton.Key)?.let { replayVolumeKey(it.keyCode) }
            ButtonSignal.Consume, ButtonSignal.Pass -> Unit
        }
    }

    /**
     * A [systemTrigger] also works on the lock screen, where Android's shortcuts and the assistant
     * gesture stay available, so it does not give the agent commands there.
     */
    private fun startButtonAction(action: ButtonAction, held: Boolean, noFieldHintDelayMs: Long, systemTrigger: Boolean = false) {
        if (action == ButtonAction.AGENT_COMMAND) {
            if (!settings.assistantCommandsAvailable) {
                return Toast.makeText(this, R.string.agent_command_needs_server_hint, Toast.LENGTH_LONG).show()
            }
            if (systemTrigger && SystemTriggers.isLocked(this)) {
                return Toast.makeText(this, R.string.agent_command_locked, Toast.LENGTH_LONG).show()
            }
        }
        when (action) {
            ButtonAction.DICTATION -> startFromCommand(keyboardOptional = true, noFieldHintDelayMs = noFieldHintDelayMs)
            ButtonAction.ALTERNATE_DICTATION -> startFromCommand(keyboardOptional = true, noFieldHintDelayMs = noFieldHintDelayMs,
                postProcessingOverride = !settings.postProcessing.forMode(settings.model).enabled)
            ButtonAction.VOICE_EDIT -> startFromCommand(keyboardOptional = true, noFieldHintDelayMs = noFieldHintDelayMs, transformation = true)
            ButtonAction.AGENT_COMMAND -> commandSession?.start(held)
            ButtonAction.MENU -> toggleMenuFromButton(noFieldHintDelayMs)
        }
    }

    /** Whether [action] does something with no field focused: the agent's command, and the menu while it holds that command. */
    private fun worksWithoutField(action: ButtonAction): Boolean = when (action) {
        ButtonAction.AGENT_COMMAND -> true
        ButtonAction.MENU -> overlayMenuExpanded || !SystemTriggers.isLocked(this) && menuItemsWithoutField().isNotEmpty()
        ButtonAction.DICTATION, ButtonAction.ALTERNATE_DICTATION, ButtonAction.VOICE_EDIT -> false
    }

    /**
     * Opens the actions menu, as holding the button above the keyboard does, or closes it. The button
     * shows with its menu even where the user hid it, and goes again when the menu closes.
     */
    private fun toggleMenuFromButton(noFieldHintDelayMs: Long) {
        if (DictationStateBus.state.value.isActive) return
        when {
            overlayMenuExpanded -> setOverlayMenuExpanded(false)
            hasReadyField() -> setOverlayMenuExpanded(true)
            else -> openMenuWithoutField(noFieldHintDelayMs)
        }
    }

    /**
     * Without a field the menu offers only what works anywhere, the agent's command, and stands
     * alone at the bottom of the screen. A locked phone gets no menu, as it gets no command.
     */
    private fun openMenuWithoutField(noFieldHintDelayMs: Long) {
        if (menuItemsWithoutField().isEmpty()) return postNoFieldHint(R.string.menu_no_field, noFieldHintDelayMs)
        if (SystemTriggers.isLocked(this)) return postNoFieldHint(R.string.agent_command_locked, noFieldHintDelayMs)
        menuWithoutField = true
        setOverlayMenuExpanded(true)
    }

    private fun menuItemsWithoutField(): List<MenuItem> =
        menuSettings.visible(MenuContext.withoutField(agentAvailable = settings.assistantCommandsAvailable))

    private fun postNoFieldHint(message: Int, delayMs: Long) {
        handler.removeCallbacks(showNoFieldHint)
        noFieldHint = message
        handler.postDelayed(showNoFieldHint, delayMs)
    }

    private fun startAfterSessionEnds(start: () -> Unit) {
        replacingStart?.cancel()
        replacingStart = scope.launch {
            withTimeoutOrNull(REPLACED_SESSION_WAIT_MS) {
                // A start still on its way appears as a session first.
                if (commandStartPending && !DictationStateBus.state.value.isActive) DictationStateBus.state.first { it.isActive }
                DictationStateBus.state.first { !it.isActive }
            }
            if (!DictationStateBus.state.value.isActive) start()
        }
    }

    /** Finishes the running session: in the field, a spoken command, or for another app's panel. */
    private fun stopButtonSession() {
        val state = DictationStateBus.state.value
        val command = commandSession?.takeIf { it.isListening }
        when {
            command != null -> command.stop()
            !state.isFieldSession() && ExternalDictationBus.awaitedRequestId != null ->
                DictationCommands.perform(this, DictationCommand.STOP, keyboardOptional = true)
            // The service handles a stop queued behind its start.
            commandStartPending || state.isFieldSession() -> stopDictation()
        }
    }

    /** Performs the volume change a short press would have made; other keys cannot be replayed. */
    private fun replayVolumeKey(keyCode: Int) {
        val direction = when (keyCode) {
            DictationKeys.VOLUME_UP -> AudioManager.ADJUST_RAISE
            DictationKeys.VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            DictationKeys.VOLUME_MUTE -> AudioManager.ADJUST_TOGGLE_MUTE
            else -> return
        }
        runCatching {
            getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(
                direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI,
            )
        }
    }

    private fun hasReadyField(): Boolean {
        if (windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return false
        val focused = findFocusedEditable() ?: return false
        return focused.isTextInput() && appFilter.allows(focused.packageName)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        scheduleEditableSnapshotRestoration()
        scheduleOverlayUpdate()
    }

    override fun onInterrupt() {
        if (!DictationStateBus.state.value.external) stopDictation()
    }

    override fun onDestroy() {
        if (running === this) running = null
        appFilterObserver?.close()
        buttonBindingsObserver?.close()
        doublePressWindowObserver?.close()
        buttonAppearanceObserver?.close()
        menuSettingsObserver?.close()
        fingerprintGestureController.unregisterFingerprintGestureCallback(fingerprintCallback)
        SystemTriggers.fingerprintAvailable.value = null
        handler.removeCallbacksAndMessages(null)
        removeOverlay()
        fieldBanner?.removeNow()
        fieldBanner = null
        commandSession?.close()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    private fun scheduleOverlayUpdate() {
        if (overlayUpdateScheduled) return
        overlayUpdateScheduled = true
        handler.postDelayed(updateOverlayRunnable, OVERLAY_UPDATE_DELAY_MS)
    }

    private val updateOverlayRunnable = Runnable {
        overlayUpdateScheduled = false
        val ime = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val fieldSessionActive = commandStartPending || DictationStateBus.state.value.isFieldSession()
        val keyboardFree = keyboardFreeTarget?.takeIf { fieldSessionActive }
        // Node queries can block the main thread; without an IME only a keyboard-free session has a target.
        val focused = if (ime != null || keyboardFree != null) findFocusedEditable() else null
        val hasEligibleTarget = ime != null && focused?.isTextInput() == true &&
            appFilter.allows(focused.packageName)
        val keyboardFreeState = keyboardFree?.let { target ->
            val held = hasEligibleTarget || ime == null && focused?.isFocused == true && focused == target
            keyboardFreeFocus.check(held, SystemClock.elapsedRealtime())
        }
        val hasTarget = hasEligibleTarget || keyboardFreeState == FieldFocus.Held
        if (overlayMenuExpanded && menuWithoutField) {
            // A field, a session or a locked screen closes the menu opened without a field.
            if (!hasTarget && !fieldSessionActive && showMenuWithoutField()) return@Runnable
            setOverlayMenuExpanded(false)
        }
        if (overlayVisibilitySession.shouldShow(hasTarget, settings.floatingButtonVisible, fieldSessionActive || overlayMenuExpanded)) {
            showSessionIndicator(ime, requireNotNull(focused))
        } else if (keyboardFreeState is FieldFocus.Waiting) {
            // Keep the indicator while the command's task switch briefly moves focus.
            handler.removeCallbacks(recheckKeyboardFreeTarget)
            handler.postDelayed(recheckKeyboardFreeTarget, keyboardFreeState.remainingMs)
        } else {
            if (!hasEligibleTarget) {
                overlayMenuExpanded = false
                menuItems = emptyList()
                overlayTargetPackage = null
                overlay?.setMenuState(available = true, expanded = false)
            }
            removeOverlay()
            hideFieldBanner()
            // Another app's session has its own panel and does not depend on a focused field.
            val state = DictationStateBus.state.value
            if (!hasTarget && state.isActive && !state.external) {
                if (ime == null || keyboardFreeState == FieldFocus.Lost) onOverlayCancelled() else stopDictation()
            }
        }
    }

    /** The button above the keyboard, or the banner when that button is off and only a session shows. */
    private fun showSessionIndicator(ime: AccessibilityWindowInfo?, focused: AccessibilityNodeInfo) {
        // A phone button can open the menu of a hidden button, which shows with it.
        if (settings.floatingButtonVisible || overlayMenuExpanded) {
            hideFieldBanner()
            showOrMoveOverlay(ime, focused)
            return
        }
        removeOverlay()
        if (fieldBanner != null) return
        val banner = StatusBannerWindow(this, windowManager, onStop = ::stopDictation, onSwipe = { onFieldBannerSwiped() })
        if (banner.show(fieldBannerContent(DictationStateBus.state.value))) fieldBanner = banner
    }

    private fun fieldBannerContent(state: DictationState): StatusBanner =
        if (!state.isFieldSession()) {
            StatusBanner.field(voiceEdit = commandStartsVoiceEdit, processing = false, textStage = false)
        } else {
            val stage = state.activeProcessingStage
            StatusBanner.field(voiceEdit = state.operation == DictationOperation.TRANSFORMATION,
                processing = stage != null, textStage = stage != null && stage != DictationProcessingStage.TRANSCRIPTION)
        }

    private fun hideFieldBanner() {
        fieldBanner?.dismiss()
        fieldBanner = null
    }

    /** Cancels like the button's swipe; a session still starting is cancelled once it appears. */
    private fun onFieldBannerSwiped() {
        if (!cancelFromCommand()) cancelStartingSession = commandStartPending
    }

    private fun showOrMoveOverlay(
        ime: AccessibilityWindowInfo?,
        focused: AccessibilityNodeInfo,
    ) {
        val view = overlay ?: return
        view.setAppearance(settings.dictationButtonAppearance)
        if (view.isAttachedToWindow) {
            // WindowManager clamps floating windows below system decorations. Keep our requested
            // button position inside the same frame so menu offsets use the rendered anchor.
            view.getWindowVisibleDisplayFrame(overlayVisibleDisplayFrame)
            overlayTopInsetPx = overlayVisibleDisplayFrame.top.coerceAtLeast(0)
        }
        val captured = focused.captureEditableText()
        menuItems = menuSettings.visible(MenuContext(hasText = captured.hasText,
            hasSelection = !focused.isPassword && captured.selectedText() != null,
            agentAvailable = settings.assistantCommandsAvailable))
        if (menuItems.isEmpty()) overlayMenuExpanded = false
        overlayTargetPackage = focused.packageName
        val showMenu = overlayMenuExpanded
        view.setMenuState(available = menuItems.isNotEmpty(), expanded = showMenu)
        val params = overlayParams(ime, focused)
        if (overlayAttached) {
            val currentParams = overlayLayoutParams ?: return
            if (currentParams.width != params.width || currentParams.height != params.height ||
                currentParams.x != params.x
            ) {
                val previousWidth = currentParams.width
                val previousHeight = currentParams.height
                val previousX = currentParams.x
                currentParams.width = params.width
                currentParams.height = params.height
                currentParams.x = params.x
                runCatching { windowManager.updateViewLayout(view, currentParams) }
                    .onFailure {
                        currentParams.width = previousWidth
                        currentParams.height = previousHeight
                        currentParams.x = previousX
                        Log.w(TAG, "Could not resize accessibility overlay", it)
                    }
            }
            val motion = overlayPositionMotion ?: OverlayPositionMotion(
                overlayWindowOffsetY ?: params.y,
            ).also { overlayPositionMotion = it }
            motion.retarget(params.y)
            if (!motion.isAtRest) scheduleOverlayPositionAnimation()
        } else {
            runCatching {
                windowManager.addView(view, params)
                overlayAttached = true
                overlayWindowOffsetY = params.y
                overlayLayoutParams = params
                overlayPositionMotion = OverlayPositionMotion(params.y)
                // The visible frame becomes available only after the overlay is attached.
                view.post { if (overlayAttached) scheduleOverlayUpdate() }
            }.onFailure { Log.w(TAG, "Could not add accessibility overlay", it) }
        }
        if (showMenu && overlayAttached) {
            showOrMoveMenuOverlay(primaryOffsetY = requireNotNull(overlayLayoutParams).y)
        } else {
            removeMenuOverlay()
        }
    }

    /** Shows the menu opened without a field, with what it offers now; false when it offers nothing. */
    private fun showMenuWithoutField(): Boolean {
        if (SystemTriggers.isLocked(this)) return false
        menuItems = menuItemsWithoutField()
        if (menuItems.isEmpty()) return false
        // The button of a field that has just gone leaves; the menu stands alone.
        if (overlayAttached) removeOverlay()
        showOrMoveMenuOverlay(primaryOffsetY = null)
        return true
    }

    /**
     * Places the menu beside the button at [primaryOffsetY], or, without one, centred at the bottom
     * of a dimmed screen.
     */
    private fun showOrMoveMenuOverlay(primaryOffsetY: Int?) {
        val view = overlayMenu ?: return
        view.setPrimaryPostProcessingEnabled(settings.postProcessing.forMode(settings.model).enabled)
        view.setItems(menuItems)
        val density = resources.displayMetrics.density
        val displayWidth = resources.displayMetrics.widthPixels
        val displayHeight = resources.displayMetrics.heightPixels
        val width: Int
        val height: Int
        val x: Int
        val y: Int
        if (primaryOffsetY == null) {
            val layout = OverlayMotion.standaloneMenuWindowLayout(displayWidth, displayHeight, density, menuItems.size, overlayTopInsetPx)
            width = layout.width
            height = layout.height
            x = layout.x
            y = layout.offsetY
            if (!overlayMenuAttached) showMenuScrim()
        } else {
            val layout = OverlayMotion.menuWindowLayout(
                primaryOffsetY = primaryOffsetY,
                displayHeightPx = displayHeight,
                density = density,
                actions = menuItems.size,
                appearance = settings.dictationButtonAppearance,
                topInsetPx = overlayTopInsetPx,
            )
            width = OverlayMotion.windowWidthPx(density, showMenu = true)
            height = layout.height
            x = OverlayMotion.windowLeftPx(displayWidth, width, settings.dictationButtonAppearance.position)
            y = layout.offsetY
        }
        val currentParams = overlayMenuLayoutParams
        if (overlayMenuAttached && currentParams != null) {
            if (currentParams.width == width && currentParams.height == height &&
                currentParams.y == y && currentParams.x == x
            ) return
            currentParams.width = width
            currentParams.height = height
            currentParams.y = y
            currentParams.x = x
            runCatching { windowManager.updateViewLayout(view, currentParams) }
                .onFailure { Log.w(TAG, "Could not update accessibility menu", it) }
        } else {
            val params = WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    // The menu without a field has no button to close it; a touch elsewhere does.
                    (if (primaryOffsetY == null) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.LEFT or Gravity.BOTTOM
                this.x = x
                this.y = y
            }
            runCatching {
                windowManager.addView(view, params)
                overlayMenuAttached = true
                overlayMenuLayoutParams = params
            }.onFailure { Log.w(TAG, "Could not add accessibility menu", it) }
        }
    }

    /** Dims the whole screen, system bars too, under the menu that is about to be added above it. */
    private fun showMenuScrim() {
        if (menuScrim != null) return
        val scrim = MenuScrimView(this, onDismiss = ::onMenuOutsideTouched)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) params.fitInsetsTypes = 0
        runCatching {
            windowManager.addView(scrim, params)
            menuScrim = scrim
            scrim.appear()
        }.onFailure { Log.w(TAG, "Could not add the menu scrim", it) }
    }

    private fun removeMenuScrim() {
        val scrim = menuScrim ?: return
        menuScrim = null
        runCatching { windowManager.removeView(scrim) }
            .onFailure { Log.w(TAG, "Could not remove the menu scrim", it) }
    }

    private fun removeMenuOverlay() {
        removeMenuScrim()
        if (!overlayMenuAttached) return
        overlayMenu?.let { view ->
            runCatching { windowManager.removeView(view) }
                .onFailure { Log.w(TAG, "Could not remove accessibility menu", it) }
        }
        overlayMenuAttached = false
        overlayMenuLayoutParams = null
    }

    private fun scheduleOverlayPositionAnimation() {
        if (overlayPositionAnimationScheduled) return
        val view = overlay ?: return
        overlayPositionAnimationScheduled = true
        view.postOnAnimation(updateOverlayPositionRunnable)
    }

    private val updateOverlayPositionRunnable = Runnable {
        overlayPositionAnimationScheduled = false
        val view = overlay
        val params = overlayLayoutParams
        val motion = overlayPositionMotion
        if (!overlayAttached || view == null || params == null || motion == null) {
            lastOverlayPositionFrameNanos = 0L
            return@Runnable
        }

        val frameNanos = SystemClock.elapsedRealtimeNanos()
        val elapsedMillis = if (lastOverlayPositionFrameNanos == 0L) {
            DEFAULT_FRAME_MILLIS
        } else {
            (frameNanos - lastOverlayPositionFrameNanos) / NANOS_PER_MILLISECOND
        }
        lastOverlayPositionFrameNanos = frameNanos
        val nextOffsetY = motion.advanceByMillis(elapsedMillis)
        if (params.y != nextOffsetY) {
            params.y = nextOffsetY
            val moved = runCatching { windowManager.updateViewLayout(view, params) }
                .fold(
                    onSuccess = {
                        overlayWindowOffsetY = nextOffsetY
                        true
                    },
                    onFailure = {
                        Log.w(TAG, "Could not move accessibility overlay", it)
                        false
                    },
                )
            if (!moved) {
                lastOverlayPositionFrameNanos = 0L
                return@Runnable
            }
        }

        if (overlayMenuExpanded && !menuWithoutField) {
            showOrMoveMenuOverlay(nextOffsetY)
        }

        if (motion.isAtRest) {
            lastOverlayPositionFrameNanos = 0L
        } else {
            scheduleOverlayPositionAnimation()
        }
    }

    private fun overlayParams(
        ime: AccessibilityWindowInfo?,
        focused: AccessibilityNodeInfo,
    ): WindowManager.LayoutParams {
        val density = resources.displayMetrics.density
        val displayHeight = resources.displayMetrics.heightPixels
        val imeBounds = Rect()
        ime?.getBoundsInScreen(imeBounds)
        val focusedBounds = Rect()
        focused.getBoundsInScreen(focusedBounds)
        val keyboardTop = if (!imeBounds.isEmpty) {
            imeBounds.top
        } else {
            displayHeight - (DEFAULT_KEYBOARD_HEIGHT_DP * density).toInt()
        }
        return WindowManager.LayoutParams(
            OverlayMotion.primaryWindowWidthPx(density, settings.dictationButtonAppearance),
            OverlayMotion.primaryWindowHeightPx(density, settings.dictationButtonAppearance),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.LEFT or Gravity.BOTTOM
            x = OverlayMotion.windowLeftPx(resources.displayMetrics.widthPixels, width,
                settings.dictationButtonAppearance.position)
            y = OverlayMotion.windowOffsetY(
                displayHeightPx = displayHeight,
                keyboardTopPx = keyboardTop,
                focusedFieldTopPx = focusedBounds.takeUnless(Rect::isEmpty)?.top,
                density = density,
                showMenu = false,
                appearance = settings.dictationButtonAppearance,
                topInsetPx = overlayTopInsetPx,
            )
        }
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        overlayTargetPackage = null
        removeMenuOverlay()
        view.removeCallbacks(updateOverlayPositionRunnable)
        overlayPositionAnimationScheduled = false
        lastOverlayPositionFrameNanos = 0L
        if (overlayAttached) {
            runCatching { windowManager.removeView(view) }
            overlayAttached = false
            overlayWindowOffsetY = null
            overlayTopInsetPx = 0
            overlayLayoutParams = null
            overlayPositionMotion = null
        }
    }

    private fun onOverlayTapped() {
        // A spoken command or another app's session has its own indicator, not this button.
        if (DictationStateBus.state.value.let { it.isActive && it.external }) return
        if (DictationStateBus.state.value.isActive) {
            stopDictation()
            return
        }
        startOrdinaryDictation()
    }

    /**
     * Starts dictation into the focused field for [DictationCommands], like a button tap. An activity
     * command closes the keyboard by switching tasks, so with [keyboardOptional] a focused field is
     * enough and the session continues without a keyboard while that field keeps focus.
     */
    internal fun startFromCommand(keyboardOptional: Boolean = false, noFieldHintDelayMs: Long = 0,
        postProcessingOverride: Boolean? = null, transformation: Boolean = false) {
        if (DictationStateBus.state.value.isActive) return
        val ime = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val focused = when {
            ime != null -> findFocusedEditable()
            keyboardOptional -> findFocusedEditable()?.takeIf { it.isFocused }
            else -> null
        }
        if (focused?.isTextInput() != true || !appFilter.allows(focused.packageName)) {
            postNoFieldHint(R.string.command_no_field, noFieldHintDelayMs)
            return
        }
        // Show the indicator before the microphone starts; Android requires a visible window.
        commandStartPending = true
        handler.removeCallbacks(clearCommandStartPending)
        handler.postDelayed(clearCommandStartPending, COMMAND_START_TIMEOUT_MS)
        if (keyboardOptional) {
            keyboardFreeTarget = focused
            keyboardFreeFocus.reset()
        }
        commandStartsVoiceEdit = transformation
        showSessionIndicator(ime, focused)
        val started = if (transformation) {
            startTransformation { message -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
        } else {
            startOrdinaryDictation(postProcessingOverride)
        }
        if (!started) clearCommandStartPending.run()
    }

    private fun clearKeyboardFreeTarget() {
        keyboardFreeTarget = null
        keyboardFreeFocus.reset()
        handler.removeCallbacks(recheckKeyboardFreeTarget)
    }

    /** Cancels a field session as the overlay does, restoring text already inserted by Live. */
    internal fun cancelFromCommand(): Boolean {
        val state = DictationStateBus.state.value
        if (!state.isFieldSession()) return false
        onOverlayCancelled()
        return true
    }

    private fun DictationState.isFieldSession(): Boolean = isActive && !external

    private fun onAlternateDictationTapped(postProcessingEnabled: Boolean) {
        if (DictationStateBus.state.value.isActive) return
        startOrdinaryDictation(postProcessingEnabled)
    }

    /** The menu starts a spoken command; its banner at the top takes the second tap. */
    private fun onAgentCommandTapped() {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(false)
        commandSession?.start(held = false)
    }

    /**
     * The Quick Settings tile starts a spoken command, or finishes the one it is listening to. The
     * shade covers the command's banner, so it closes first.
     */
    internal fun toggleAgentCommandFromTile() {
        dismissNotificationShade()
        val session = commandSession ?: return
        if (session.isListening) session.stop() else session.start(held = false)
    }

    internal val agentCommandListening: Boolean
        get() = commandSession?.isListening == true

    @SuppressLint("MissingPermission")
    private fun dismissNotificationShade() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        } else {
            // Android 12 restricted this broadcast; before it, any app could send it without a permission.
            @Suppress("DEPRECATION")
            sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        }
    }

    private fun startOrdinaryDictation(postProcessingOverride: Boolean? = null): Boolean {
        setOverlayMenuExpanded(false)
        // Choosing post-processing for one session switches it to the Accurate path.
        if (!isReadyToStart(cloudText = postProcessingOverride != null)) return false
        val focused = findFocusedEditable()
        if (focused?.isTextInput() != true) return false
        if (!appFilter.allows(focused.packageName)) return false
        editableSnapshot = focused.captureEditableText()
        clearPendingTextRestoration()
        targetPackage = focused.packageName
        activeSessionId = 0L
        ignoredSessionId = 0L
        transcriptDelivery.reset()
        val intent = Intent(this, DictationForegroundService::class.java)
            .setAction(DictationForegroundService.ACTION_START)
        postProcessingOverride?.let { intent.putExtra(DictationForegroundService.EXTRA_POST_PROCESSING_ENABLED, it) }
        return try {
            ContextCompat.startForegroundService(this, intent)
            true
        } catch (_: IllegalStateException) {
            // Android can refuse a background microphone start; never retry through a workaround.
            Toast.makeText(this, R.string.command_microphone_unavailable, Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun onTransformationTapped() {
        if (DictationStateBus.state.value.isActive) {
            stopDictation()
            return
        }
        startTransformation(::showOverlayError)
    }

    /** Starts voice editing of the focused field; [showError] explains a field that cannot be edited. */
    private fun startTransformation(showError: (Int) -> Unit): Boolean {
        setOverlayMenuExpanded(false)
        if (!isReadyToStart(cloudText = true)) return false
        val focused = findFocusedEditable()
        if (focused?.isTextInput() != true) return false
        if (!appFilter.allows(focused.packageName)) return false
        val target = editTarget(focused, showError) ?: return false
        editableSnapshot = target.replacementSnapshot
        clearPendingTextRestoration()
        targetPackage = focused.packageName
        activeSessionId = 0L
        ignoredSessionId = 0L
        transcriptDelivery.reset()
        val intent = Intent(this, DictationForegroundService::class.java)
            .setAction(DictationForegroundService.ACTION_START_TRANSFORMATION)
            .putExtra(DictationForegroundService.EXTRA_SOURCE_TEXT, target.sourceText)
        return try {
            ContextCompat.startForegroundService(this, intent)
            true
        } catch (_: IllegalStateException) {
            // Android can refuse a background microphone start; never retry through a workaround.
            Toast.makeText(this, R.string.command_microphone_unavailable, Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun onMenuActionTapped(action: MenuAction, alternatePostProcessing: Boolean) = when (action) {
        MenuAction.LAST_DICTATION -> onLastDictationTapped()
        MenuAction.PASTE_LAST -> onPasteLastTapped()
        MenuAction.VOICE_EDIT -> onTransformationTapped()
        MenuAction.ADD_TO_DICTIONARY -> onAddToDictionaryTapped()
        MenuAction.ALTERNATE_DICTATION -> onAlternateDictationTapped(alternatePostProcessing)
        MenuAction.AGENT_COMMAND -> onAgentCommandTapped()
    }

    private fun onMenuPromptTapped(prompt: MenuItem.Prompt) = when (prompt.kind) {
        PromptKind.TEXT -> onTextPromptTapped(prompt)
        PromptKind.AGENT -> onAgentPromptTapped(prompt)
    }

    /**
     * Gives the agent the user's own command, with the selection or the field's text when the menu
     * opened from a field; nothing is recorded, and the outcome shows in the banner, not the field.
     */
    private fun onAgentPromptTapped(prompt: MenuItem.Prompt) {
        if (DictationStateBus.state.value.isActive) return
        val fromField = !menuWithoutField
        setOverlayMenuExpanded(false)
        val focused = findFocusedEditable()?.takeIf {
            fromField && it.isTextInput() && it.isFocused && !it.isPassword && appFilter.allows(it.packageName)
        }
        val text = focused?.captureEditableText()?.transformationTarget()?.sourceText
        if (text != null && text.length > MAX_TRANSFORMATION_CHARS) return showOverlayError(R.string.error_text_too_long)
        commandSession?.startWritten(prompt.title, prompt.agentCommand(text))
    }

    /** Rewrites the selection, or the whole text, by the user's own request; nothing is recorded. */
    private fun onTextPromptTapped(prompt: MenuItem.Prompt) {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(false)
        val route = (application as OpenDictateApplication).textRoute()
        if (route == null) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val focused = findFocusedEditable()
        if (focused?.isTextInput() != true || !focused.isFocused || !appFilter.allows(focused.packageName)) return
        val target = editTarget(focused, ::showOverlayError) ?: return
        editableSnapshot = target.replacementSnapshot
        clearPendingTextRestoration()
        targetPackage = focused.packageName
        activeSessionId = 0L
        ignoredSessionId = 0L
        transcriptDelivery.reset()
        menuPrompt?.start(route, target.sourceText, prompt.instruction) { message ->
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    /** The text an edit replaces: the selection, or the whole field. [showError] explains a field that has none. */
    private fun editTarget(focused: AccessibilityNodeInfo, showError: (Int) -> Unit): TextTransformationTarget? {
        if (focused.isPassword) {
            showError(R.string.error_password_field_transformation)
            return null
        }
        val target = focused.captureEditableText().transformationTarget()
        if (target == null) {
            showError(R.string.error_nothing_to_transform)
            return null
        }
        if (target.sourceText.length > MAX_TRANSFORMATION_CHARS) {
            showError(R.string.error_text_too_long)
            return null
        }
        return target
    }

    private fun onAddToDictionaryTapped() {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(false)
        val focused = findFocusedEditable()
        val selected = focused
            ?.takeIf {
                it.isTextInput() && it.isFocused && !it.isPassword &&
                    appFilter.allows(it.packageName) &&
                    it.packageName == overlayTargetPackage
            }
            ?.captureEditableText()
            ?.selectedText()
        Toast.makeText(
            this,
            settings.addToDictionary(selected),
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun onPasteLastTapped() {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(false)
        val target = findFocusedEditable()
        if (target == null || !target.isTextInput() || !target.isFocused) {
            Toast.makeText(this, R.string.overlay_paste_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        if (!appFilter.allows(target.packageName)) return
        if (target.isPassword) {
            Toast.makeText(this, R.string.overlay_paste_password, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val latest = try {
                withContext(Dispatchers.IO) {
                    (application as OpenDictateApplication).transcriptHistoryStore.getLatestText()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(
                    this@OpenDictateAccessibilityService,
                    R.string.overlay_paste_load_error,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            if (latest == null) {
                Toast.makeText(
                    this@OpenDictateAccessibilityService,
                    R.string.overlay_no_transcripts,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            val focused = findFocusedEditable()
            if (DictationStateBus.state.value.isActive ||
                windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ||
                focused == null || !focused.isFocused || focused != target ||
                focused.packageName != target.packageName || focused.isPassword
            ) {
                Toast.makeText(
                    this@OpenDictateAccessibilityService,
                    R.string.overlay_paste_unavailable,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            val snapshot = focused.captureEditableText()
            val text = snapshot.continuing(latest)
            val cursor = snapshot.cursorAfter(text)
            val inserted = replaceFocusedText(
                text = snapshot.compose(text),
                selectionStart = cursor,
                selectionEnd = cursor,
                expectedPackage = target.packageName,
                expectedNode = target,
            )
            Toast.makeText(
                this@OpenDictateAccessibilityService,
                if (inserted) R.string.overlay_pasted else R.string.overlay_paste_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun onLastDictationTapped() {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(false)
        val focused = findFocusedEditable()
        if (focused?.isTextInput() != true || !focused.isFocused ||
            !appFilter.allows(focused.packageName)
        ) {
            Toast.makeText(this, R.string.overlay_paste_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        if (!SecureApiKeyStore(this).hasKey()) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        scope.launch {
            val exists = try {
                withContext(Dispatchers.IO) {
                    (application as OpenDictateApplication).lastDictationAudioStore.latestFile() != null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(this@OpenDictateAccessibilityService,
                    R.string.error_transcription_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (!exists) {
                Toast.makeText(this@OpenDictateAccessibilityService,
                    R.string.error_no_last_dictation, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val current = findFocusedEditable()
            if (DictationStateBus.state.value.isActive ||
                windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ||
                current == null || !current.isFocused || current != focused ||
                !appFilter.allows(current.packageName)
            ) return@launch
            editableSnapshot = current.captureEditableText()
            clearPendingTextRestoration()
            targetPackage = current.packageName
            activeSessionId = 0L
            ignoredSessionId = 0L
            transcriptDelivery.reset()
            ContextCompat.startForegroundService(
                this@OpenDictateAccessibilityService,
                Intent(this@OpenDictateAccessibilityService, DictationForegroundService::class.java)
                    .setAction(DictationForegroundService.ACTION_RETRY_LAST),
            )
        }
    }

    private fun onOverlayDismissed() {
        if (DictationStateBus.state.value.isActive) return
        overlayVisibilitySession.dismiss()
        overlayMenuExpanded = false
        overlay?.setMenuState(available = menuItems.isNotEmpty(), expanded = false)
        removeOverlay()
    }

    private fun onOverlayMenuToggled() {
        if (DictationStateBus.state.value.isActive) return
        setOverlayMenuExpanded(!overlayMenuExpanded)
    }

    /** A touch elsewhere closes the menu opened without a field; beside the keyboard the menu stays. */
    private fun onMenuOutsideTouched() {
        if (menuWithoutField) setOverlayMenuExpanded(false)
    }

    private fun setOverlayMenuExpanded(expanded: Boolean) {
        if (overlayMenuExpanded == expanded) return
        overlayMenuExpanded = expanded
        if (!expanded) menuWithoutField = false
        if (expanded) overlayMenu?.scrollTo(0, 0)
        overlay?.setMenuState(available = menuItems.isNotEmpty(), expanded = overlayMenuExpanded)
        if (!expanded) removeMenuOverlay()
        scheduleOverlayUpdate()
    }

    private fun isReadyToStart(cloudText: Boolean): Boolean {
        if (
            (!OnDeviceModels.requiresApiKey(SettingsStore(this).model, cloudText) || SecureApiKeyStore(this).hasKey()) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return false
    }

    private fun showOverlayError(message: Int) {
        val sessionId = SystemClock.elapsedRealtimeNanos()
        activeSessionId = sessionId
        DictationStateBus.set(
            DictationState(
                sessionId = sessionId,
                phase = DictationPhase.ERROR,
                operation = DictationOperation.TRANSFORMATION,
                message = getString(message),
            ),
        )
        handler.postDelayed(
            {
                if (DictationStateBus.state.value.sessionId == sessionId) {
                    DictationStateBus.set(
                        DictationState(
                            sessionId = sessionId,
                            phase = DictationPhase.IDLE,
                            operation = DictationOperation.TRANSFORMATION,
                        ),
                    )
                }
            },
            ERROR_DISPLAY_DURATION_MS,
        )
    }

    private fun stopDictation() {
        // A request from the menu has nothing to stop; it finishes or is cancelled.
        if (menuPrompt?.owns(DictationStateBus.state.value) == true) return
        startService(
            Intent(this, DictationForegroundService::class.java)
                .setAction(DictationForegroundService.ACTION_STOP),
        )
    }

    private fun onOverlayCancelled() {
        val state = DictationStateBus.state.value
        if (!state.isActive) return
        ignoredSessionId = state.sessionId
        if (menuPrompt?.owns(state) == true) {
            menuPrompt?.cancel()
            return
        }
        if (state.shouldRestoreTextOnCancellation()) {
            editableSnapshot?.let(pendingTextRestoration::begin)
            restoreEditableSnapshot()
        }
        startService(
            Intent(this, DictationForegroundService::class.java)
                .setAction(DictationForegroundService.ACTION_CANCEL)
                .putExtra(DictationForegroundService.EXTRA_SESSION_ID, state.sessionId),
        )
    }

    private fun handleTranscriptState(state: DictationState) {
        if (state.external) return
        if (state.sessionId != 0L && state.sessionId == ignoredSessionId) return
        if (state.sessionId != 0L && activeSessionId == 0L) activeSessionId = state.sessionId
        if (state.sessionId != activeSessionId || state.transcript.isBlank()) return
        if (transcriptDelivery.wasDelivered(state.transcript)) return
        val shouldInsert = if (state.operation == DictationOperation.TRANSFORMATION) {
            state.phase == DictationPhase.COMPLETED
        } else {
            state.phase == DictationPhase.LISTENING ||
                state.phase == DictationPhase.PROCESSING ||
                state.phase == DictationPhase.COMPLETED
        }
        if (shouldInsert) {
            insertTranscript(state.transcript, state.phase, state.operation != DictationOperation.TRANSFORMATION)
        }
    }

    private fun insertTranscript(transcript: String, phase: DictationPhase, dictated: Boolean) {
        val snapshot = editableSnapshot ?: return
        // A voice edit replaces its source as a whole; dictation joins the sentence around the cursor.
        val text = if (dictated) snapshot.continuing(transcript) else transcript
        val inserted = replaceFocusedText(
            text = snapshot.compose(text),
            selectionStart = snapshot.cursorAfter(text),
            selectionEnd = snapshot.cursorAfter(text),
        )
        when (transcriptDelivery.record(transcript, phase, inserted)) {
            TranscriptDeliveryOutcome.COPY_TO_CLIPBOARD -> {
                copyTranscript(transcript)
                val diagnostics = DictationStateBus.state.value.diagnostics
                if (diagnostics != null) (application as com.opendictate.app.OpenDictateApplication).recordError(
                    diagnostics.copy(stage = com.opendictate.app.model.ErrorStage.DELIVERY,
                        route = com.opendictate.app.model.ErrorRoute.DEVICE, model = null),
                    com.opendictate.app.model.FailureDetails(com.opendictate.app.model.ErrorReason.DELIVERY_REJECTED),
                )
            }
            TranscriptDeliveryOutcome.INSERTED,
            TranscriptDeliveryOutcome.PENDING,
            -> Unit
        }
    }

    private fun copyTranscript(transcript: String) {
        val clip = ClipData.newPlainText(
            getString(R.string.clipboard_transcript_label),
            transcript,
        ).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, R.string.transcript_copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }

    private fun restoreEditableSnapshot() {
        val focused = findFocusedEditable()
        if (
            focused != null &&
            focused.isTextInput() &&
            focused.packageName == targetPackage &&
            pendingTextRestoration.confirmApplied(
                displayedText = focused.captureEditableText().original,
                selectionStart = focused.textSelectionStart,
                selectionEnd = focused.textSelectionEnd,
            )
        ) {
            transcriptDelivery.reset()
            return
        }
        val update = pendingTextRestoration.nextAttempt() ?: return
        // Cancellation may still restore our own partial text after the app is disabled.
        replaceFocusedText(update.text, update.selectionStart, update.selectionEnd, restoringSnapshot = true)
        scheduleEditableSnapshotRestoration()
    }

    private val restoreEditableSnapshotRunnable = Runnable {
        textRestorationScheduled = false
        restoreEditableSnapshot()
    }

    private fun scheduleEditableSnapshotRestoration() {
        if (!pendingTextRestoration.isPending || textRestorationScheduled) return
        textRestorationScheduled = true
        handler.postDelayed(restoreEditableSnapshotRunnable, RESTORE_RETRY_DELAY_MS)
    }

    private fun clearPendingTextRestoration() {
        handler.removeCallbacks(restoreEditableSnapshotRunnable)
        textRestorationScheduled = false
        pendingTextRestoration.clear()
    }

    private fun replaceFocusedText(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        expectedPackage: CharSequence? = targetPackage,
        expectedNode: AccessibilityNodeInfo? = null,
        restoringSnapshot: Boolean = false,
    ): Boolean {
        val focused = findFocusedEditable() ?: return false
        if (
            !focused.isTextInput() ||
            focused.packageName != expectedPackage ||
            !restoringSnapshot && !appFilter.allows(focused.packageName) ||
            expectedNode != null && focused != expectedNode
        ) return false
        val setText = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setText)) {
            val selection = Bundle().apply {
                putInt(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,
                    selectionStart,
                )
                putInt(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                    selectionEnd,
                )
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection)
            return true
        }
        return false
    }

    private fun findFocusedEditable(): AccessibilityNodeInfo? {
        val roots = buildList {
            rootInActiveWindow?.let(::add)
            windows.asSequence()
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { it.root }
                .forEach(::add)
        }
        roots.forEach { root ->
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?.takeIf { it.isTextInput() }
                ?.let { return it }
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            var editableFallback: AccessibilityNodeInfo? = null
            while (queue.isNotEmpty() && visited++ < MAX_NODE_SCAN) {
                val node = queue.removeFirst()
                if (node.isTextInput()) {
                    if (node.isFocused) return node
                    editableFallback = node
                }
                repeat(node.childCount) { index -> node.getChild(index)?.let(queue::addLast) }
            }
            if (editableFallback != null) return editableFallback
        }
        return null
    }

    private fun AccessibilityNodeInfo.isTextInput(): Boolean =
        isEditable ||
            className == "android.widget.EditText" ||
            actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }

    private fun AccessibilityNodeInfo.captureEditableText(): EditableTextSnapshot =
        EditableTextSnapshot.capture(
            displayedText = text,
            hintText = hintText,
            selectionStart = textSelectionStart.coerceAtLeast(0),
            selectionEnd = textSelectionEnd.coerceAtLeast(0),
            isShowingHintText = isShowingHintText,
            supportsTextSelection = actionList.any {
                it.id == AccessibilityNodeInfo.ACTION_SET_SELECTION
            },
        )

    companion object {
        /** The connected service, used by [DictationCommandReceiver] in the same process. */
        internal var running: OpenDictateAccessibilityService? = null
            private set
        private const val COMMAND_START_TIMEOUT_MS = 3_000L
        private const val REPLACED_SESSION_WAIT_MS = 1_500L
        private const val TAG = "OpenDictateA11y"
        private const val MAX_NODE_SCAN = 200
        private const val DEFAULT_KEYBOARD_HEIGHT_DP = 300
        private const val OVERLAY_UPDATE_DELAY_MS = 32L
        private const val DEFAULT_FRAME_MILLIS = 16L
        private const val NANOS_PER_MILLISECOND = 1_000_000L
        private const val ERROR_DISPLAY_DURATION_MS = 3_000L
        private const val RESTORE_RETRY_DELAY_MS = 80L
        private const val MAX_TRANSFORMATION_CHARS = 80_000
    }
}
