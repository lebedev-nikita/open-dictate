package com.opendictate.app.model

import org.json.JSONArray
import org.json.JSONObject

/** What a phone button can run. Every action except [AGENT_COMMAND] works in the focused text field. */
enum class ButtonAction {
    DICTATION,
    /** Dictation with post-processing set the other way than for ordinary dictation. */
    ALTERNATE_DICTATION,
    VOICE_EDIT,
    AGENT_COMMAND,
    /** Opens the menu of the button above the keyboard, as holding that button does, or closes it. */
    MENU,
    ;

    val needsField: Boolean get() = this != AGENT_COMMAND
}

/**
 * How a button runs its action. A press starts the action and the next press of a bound button
 * finishes it; a hold runs the action until the button comes up. A swipe along the fingerprint
 * sensor starts its action, and the next bound swipe finishes it.
 */
enum class ButtonGesture {
    PRESS, HOLD, DOUBLE_PRESS, SWIPE_DOWN, SWIPE_UP, SWIPE_LEFT, SWIPE_RIGHT;

    companion object {
        val TAPS: Set<ButtonGesture> = setOf(PRESS, HOLD, DOUBLE_PRESS)
        val SWIPES: Set<ButtonGesture> = setOf(SWIPE_DOWN, SWIPE_UP, SWIPE_LEFT, SWIPE_RIGHT)
    }
}

/**
 * A phone button: a key Android reports to the app, one found by its line in the system log, or a
 * trigger that Android itself recognizes and passes to the app's accessibility services.
 */
sealed interface PhoneButton {
    data class Key(val keyCode: Int) : PhoneButton
    data class Log(val signature: LogButtonSignature) : PhoneButton

    /**
     * Android's accessibility button, gesture or volume-key shortcut, assigned in Android's settings
     * to the OpenDictate shortcut service. Android reports each use, never a release.
     */
    data object AccessibilityShortcut : PhoneButton

    /** Swipes along the fingerprint sensor, on phones whose sensor reports them. */
    data object FingerprintSensor : PhoneButton

    /**
     * Gestures the button can tell apart. A hold needs the release, which some log buttons and
     * the accessibility shortcut do not report. Volume keys keep their short press for the volume,
     * so they offer only a hold.
     */
    val gestures: Set<ButtonGesture>
        get() = when {
            this is Key && DictationKeys.holdsBeforeStart(keyCode) -> setOf(ButtonGesture.HOLD)
            this is Log && !signature.releaseLogged || this == AccessibilityShortcut ->
                setOf(ButtonGesture.PRESS, ButtonGesture.DOUBLE_PRESS)
            this == FingerprintSensor -> ButtonGesture.SWIPES
            else -> ButtonGesture.TAPS
        }

    /** Android recognizes the trigger without a key event or a log line, so it works anywhere. */
    val isSystemTrigger: Boolean get() = this == AccessibilityShortcut || this == FingerprintSensor

    /** A short press still does what the key does without the app. */
    val keepsShortPress: Boolean get() = this is Key && DictationKeys.holdsBeforeStart(keyCode)
}

data class ButtonBinding(val action: ButtonAction, val button: PhoneButton, val gesture: ButtonGesture)

/**
 * Which button and gesture run each action. An action has at most one; a button's gesture runs one
 * action. A button found in the log has no name of its own, so the user can give it one in [logNames];
 * a name lasts while the button is bound.
 */
data class ButtonBindings(
    val bindings: List<ButtonBinding> = emptyList(),
    val logNames: Map<LogButtonSignature, String> = emptyMap(),
) {
    fun forAction(action: ButtonAction): ButtonBinding? = bindings.firstOrNull { it.action == action }

    /** The name the user gave [button], or null for the default one. */
    fun nameOf(button: PhoneButton.Log): String? = logNames[button.signature]

    /** Names a bound [button]; a blank [name] restores the default one. */
    fun rename(button: PhoneButton.Log, name: String): ButtonBindings {
        if (button !in buttons) return this
        val cleaned = cleanName(name)
        return copy(logNames = if (cleaned == null) logNames - button.signature else logNames + (button.signature to cleaned))
    }

    /** Removes [button] with every action it runs. */
    fun remove(button: PhoneButton): ButtonBindings = withBindings(bindings.filter { it.button != button })

    fun actionFor(button: PhoneButton, gesture: ButtonGesture): ButtonAction? =
        bindings.firstOrNull { it.button == button && it.gesture == gesture }?.action

    /** Buttons in the order they were first bound. */
    val buttons: List<PhoneButton> get() = bindings.map { it.button }.distinct()

    val logSignatures: List<LogButtonSignature> get() = buttons.filterIsInstance<PhoneButton.Log>().map { it.signature }

    val keyCodes: Set<Int> get() = buttons.filterIsInstance<PhoneButton.Key>().mapTo(HashSet()) { it.keyCode }

    /** Gestures of [button] that run an action other than [action]. */
    fun takenGestures(button: PhoneButton, action: ButtonAction): Map<ButtonGesture, ButtonAction> =
        bindings.filter { it.button == button && it.action != action }.associate { it.gesture to it.action }

    /**
     * The gesture to use when [action] moves to [button]: [preferred] when the button offers it and
     * no other action uses it, otherwise the first such gesture, or null when none is left.
     */
    fun freeGesture(action: ButtonAction, button: PhoneButton, preferred: ButtonGesture?): ButtonGesture? {
        val free = button.gestures - takenGestures(button, action).keys
        return preferred?.takeIf { it in free } ?: ButtonGesture.entries.firstOrNull { it in free }
    }

    /** Returns the bindings with [action] on [button] and [gesture], or these when that is not possible. */
    fun bind(action: ButtonAction, button: PhoneButton, gesture: ButtonGesture): ButtonBindings {
        if (gesture !in button.gestures || gesture in takenGestures(button, action)) return this
        val binding = ButtonBinding(action, button, gesture)
        val index = bindings.indexOfFirst { it.action == action }
        return withBindings(if (index < 0) bindings + binding else bindings.toMutableList().also { it[index] = binding })
    }

    fun unbind(action: ButtonAction): ButtonBindings = withBindings(bindings.filter { it.action != action })

    /** Names of buttons that are no longer bound go with them. */
    private fun withBindings(updated: List<ButtonBinding>): ButtonBindings {
        val bound = updated.mapNotNullTo(HashSet()) { (it.button as? PhoneButton.Log)?.signature }
        return ButtonBindings(updated, logNames.filterKeys { it in bound })
    }

    fun toJson(): String = JSONArray(bindings.map { binding ->
        JSONObject()
            .put("action", binding.action.name)
            .put("gesture", binding.gesture.name)
            .apply {
                when (val button = binding.button) {
                    is PhoneButton.Key -> put("key", button.keyCode)
                    is PhoneButton.Log -> put("logTag", button.signature.tag)
                        .put("logMessage", button.signature.message)
                        .put("logRelease", button.signature.releaseLogged)
                        .apply { logNames[button.signature]?.let { put("logName", it) } }
                    PhoneButton.AccessibilityShortcut -> put("system", SYSTEM_ACCESSIBILITY_SHORTCUT)
                    PhoneButton.FingerprintSensor -> put("system", SYSTEM_FINGERPRINT)
                }
            }
    }).toString()

    companion object {
        private const val SYSTEM_ACCESSIBILITY_SHORTCUT = "accessibilityShortcut"
        private const val SYSTEM_FINGERPRINT = "fingerprint"
        const val MAX_NAME_LENGTH = 40

        /** Trimmed to one line of [MAX_NAME_LENGTH] characters; null when nothing is left. */
        fun cleanName(name: String): String? =
            name.replace(Regex("""\s+"""), " ").trim().take(MAX_NAME_LENGTH).trimEnd().ifEmpty { null }

        fun fromJson(json: String?): ButtonBindings {
            val array = runCatching { JSONArray(json ?: return ButtonBindings()) }.getOrNull() ?: return ButtonBindings()
            val names = HashMap<LogButtonSignature, String>()
            val parsed = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val action = ButtonAction.entries.firstOrNull { it.name == item.optString("action") } ?: return@mapNotNull null
                val gesture = ButtonGesture.entries.firstOrNull { it.name == item.optString("gesture") } ?: return@mapNotNull null
                val button = when {
                    item.has("key") -> PhoneButton.Key(item.optInt("key")).takeIf { DictationKeys.isBindable(it.keyCode) }
                    item.has("logTag") -> LogButtonSignature(item.optString("logTag"), item.optString("logMessage"),
                        item.optBoolean("logRelease")).takeIf { LogButtonSignature.isFilterableTag(it.tag) }?.let(PhoneButton::Log)
                    else -> when (item.optString("system")) {
                        SYSTEM_ACCESSIBILITY_SHORTCUT -> PhoneButton.AccessibilityShortcut
                        SYSTEM_FINGERPRINT -> PhoneButton.FingerprintSensor
                        else -> null
                    }
                } ?: return@mapNotNull null
                if (button is PhoneButton.Log) cleanName(item.optString("logName"))?.let { names[button.signature] = it }
                ButtonBinding(action, button, gesture)
            }
            // Bound and named through the same rules, so stored data cannot break them.
            val bound = parsed.fold(ButtonBindings()) { bindings, binding -> bindings.bind(binding.action, binding.button, binding.gesture) }
            return names.entries.fold(bound) { bindings, (signature, name) -> bindings.rename(PhoneButton.Log(signature), name) }
        }

        /**
         * The bindings of the single button bound before actions were chosen: a key dictated while
         * held, and a log button dictated with a press and dictated a command when held or, if it
         * cannot be held, pressed twice.
         */
        fun fromLegacy(keyCode: Int, signature: LogButtonSignature?): ButtonBindings = when {
            signature != null -> {
                val button = PhoneButton.Log(signature)
                ButtonBindings()
                    .bind(ButtonAction.DICTATION, button, ButtonGesture.PRESS)
                    .bind(ButtonAction.AGENT_COMMAND, button,
                        if (signature.releaseLogged) ButtonGesture.HOLD else ButtonGesture.DOUBLE_PRESS)
            }
            DictationKeys.isBindable(keyCode) -> ButtonBindings().bind(ButtonAction.DICTATION, PhoneButton.Key(keyCode), ButtonGesture.HOLD)
            else -> ButtonBindings()
        }
    }
}
