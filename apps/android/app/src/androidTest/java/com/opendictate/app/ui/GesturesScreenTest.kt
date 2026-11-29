package com.opendictate.app.ui

import android.app.UiAutomation
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.opendictate.app.MainActivity
import com.opendictate.app.R
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import java.io.File

/**
 * The guide to the button above the keyboard. With `gesturesCaptures` set, screenshots of the
 * button's screen and of the guide go to that directory under the app's cache, named by the
 * app's language; run once per language after `adb shell cmd locale set-app-locales <package> --locales ru`.
 */
class GesturesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun settingsSheetShowsOnlyGesturesAndSurvivesRecreation() {
        val context = compose.activity
        // The setup steps name the button too; the row that opens its screen comes after them.
        compose.onAllNodesWithText(context.getString(R.string.floating_button_title)).onLast().performScrollTo().performClick()
        capture("dictation-button-group")
        compose.onNodeWithText(context.getString(R.string.gestures_title)).performScrollTo().performClick()
        capture("button-guide")
        compose.activityRule.scenario.recreate()
        val titleStarts = listOf(
            R.string.gestures_menu_action,
            R.string.gestures_cancel_action,
            R.string.gestures_hide_action,
        ).map { title ->
            val node = compose.onNodeWithText(context.getString(title)).performScrollTo().assertIsDisplayed()
                .fetchSemanticsNode()
            node.boundsInRoot.left
        }
        titleStarts.drop(1).forEach { assertEquals(titleStarts.first(), it, 0.5f) }
        listOf(R.string.gestures_hold_hint, R.string.gestures_cancel_left_hint,
            R.string.gestures_hide_right_hint, R.string.gestures_keyboard_recovery).forEach { hint ->
            compose.onNodeWithText(context.getString(hint)).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText(context.getString(R.string.settings_done)).assertDoesNotExist()
        listOf(
            R.string.overlay_last_dictation,
            R.string.overlay_paste_last,
            R.string.overlay_edit_text,
            R.string.overlay_add_to_dictionary,
        ).forEach { title ->
            compose.onNodeWithText(context.getString(title)).assertDoesNotExist()
        }
        compose.onNodeWithContentDescription(context.getString(R.string.gestures_close)).performClick()
        compose.onNodeWithText(context.getString(R.string.gestures_title)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.gestures_close)).assertIsDisplayed()
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.floating_button_show)).assertIsDisplayed()
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = InstrumentationRegistry.getArguments().getString("gesturesCaptures") ?: return
        compose.waitForIdle()
        // Let the sheet finish entering before recording it.
        android.os.SystemClock.sleep(600)
        val screenshot = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        val language = compose.activity.resources.configuration.locales[0].language
        val folder = File(compose.activity.cacheDir, directory).apply { mkdirs() }
        File(folder, "$language-$name.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
