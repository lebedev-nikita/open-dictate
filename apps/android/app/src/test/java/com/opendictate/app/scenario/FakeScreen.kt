package com.opendictate.app.scenario

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.opendictate.app.service.OpenDictateAccessibilityService
import org.robolectric.Shadows.shadowOf

/**
 * A text field of another app as the accessibility service sees it. Setting the text or the
 * selection through accessibility actions changes it, as a native editor would.
 */
internal class FakeField(
    private val app: String = "com.example.notes",
    text: String = "",
    cursor: Int = text.length,
    selectionEnd: Int = cursor,
    private val password: Boolean = false,
) : AccessibilityNodeInfo() {
    var value: String = text
        private set
    var selectionStart: Int = cursor
        private set
    var selectionEnd: Int = selectionEnd
        private set
    var hasFocus = true
    /** A field that refuses text, as some custom editors do. */
    var readOnly = false

    override fun isEditable(): Boolean = true
    override fun isPassword(): Boolean = password
    override fun isFocused(): Boolean = hasFocus
    override fun isShowingHintText(): Boolean = false
    override fun getHintText(): CharSequence? = null
    override fun getClassName(): CharSequence = "android.widget.EditText"
    override fun getPackageName(): CharSequence = app
    override fun getText(): CharSequence = value
    override fun getTextSelectionStart(): Int = selectionStart
    override fun getTextSelectionEnd(): Int = selectionEnd
    override fun getChildCount(): Int = 0
    override fun getActionList(): List<AccessibilityAction> = listOf(AccessibilityAction.ACTION_SET_TEXT, AccessibilityAction.ACTION_SET_SELECTION)
    override fun getBoundsInScreen(outBounds: Rect) = outBounds.set(0, 400, 1080, 520)
    override fun findFocus(focus: Int): AccessibilityNodeInfo? = takeIf { hasFocus }

    override fun performAction(action: Int): Boolean = performAction(action, null)

    override fun performAction(action: Int, arguments: Bundle?): Boolean {
        when (action) {
            ACTION_SET_TEXT -> {
                if (readOnly) return false
                value = arguments?.getCharSequence(ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)?.toString().orEmpty()
                // A native editor leaves the cursor at the end of text set this way.
                selectionStart = value.length
                selectionEnd = value.length
            }
            ACTION_SET_SELECTION -> {
                selectionStart = requireNotNull(arguments).getInt(ACTION_ARGUMENT_SELECTION_START_INT).coerceIn(0, value.length)
                selectionEnd = arguments.getInt(ACTION_ARGUMENT_SELECTION_END_INT).coerceIn(0, value.length)
            }
            else -> return false
        }
        return true
    }

    // Android answers each query with a new object for the same view; here one field is one object.
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
    override fun toString(): String = "FakeField($app, \"$value\")"
}

/** The content of an app's window: its focused text field, if it has one. */
private class FakeWindowContent(private val app: String, private val field: FakeField?) : AccessibilityNodeInfo() {
    override fun getPackageName(): CharSequence = app
    override fun isEditable(): Boolean = false
    override fun isFocused(): Boolean = false
    override fun getClassName(): CharSequence = "android.widget.FrameLayout"
    override fun getActionList(): List<AccessibilityAction> = emptyList()
    override fun getChildCount(): Int = if (field == null) 0 else 1
    override fun getChild(index: Int): AccessibilityNodeInfo? = field
    override fun findFocus(focus: Int): AccessibilityNodeInfo? = field?.takeIf { it.hasFocus }
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/** What is on the phone's screen: the app in front, its text field and the keyboard. */
internal class FakeScreen(private val service: OpenDictateAccessibilityService) {
    var keyboardShown = false
        private set
    private var content: FakeWindowContent? = null
    /** The field in front, for a failed scenario's message. */
    var field: FakeField? = null
        private set

    /** The user taps [field]: its app is in front, the field has focus and the keyboard opens. */
    fun focus(field: FakeField, keyboard: Boolean = true) {
        field.hasFocus = true
        this.field = field
        content = FakeWindowContent(field.packageName.toString(), field)
        keyboardShown = keyboard
        publish()
    }

    /** An app without a text field comes to the front, as the home screen does; the keyboard closes. */
    fun open(app: String = "com.example.launcher") {
        content = FakeWindowContent(app, null)
        field = null
        keyboardShown = false
        publish()
    }

    fun hideKeyboard() {
        keyboardShown = false
        publish()
    }

    fun showKeyboard() {
        keyboardShown = true
        publish()
    }

    private fun publish() {
        val windows = buildList {
            // The app's content is the root of the active window; Robolectric's windows hand out only copies of a root.
            if (content != null) add(AccessibilityWindowInfo().also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION) })
            if (keyboardShown) {
                add(AccessibilityWindowInfo().also {
                    shadowOf(it).setType(AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                    shadowOf(it).setBoundsInScreen(Rect(0, 1500, 1080, 2400))
                })
            }
        }
        shadowOf(service).setWindows(windows)
        shadowOf(service).setRootInActiveWindow(content)
        service.onAccessibilityEvent(null)
    }
}
