package com.opendictate.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.opendictate.app.R
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.DictationButtonAppearance
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The button's screen gathers both ways to hide the button: everywhere, and in the apps the user chose. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w412dp-h900dp-xhdpi")
class OverlayButtonScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `hiding the button and the apps it is hidden in sit together`() {
        var visible: Boolean? = null
        var appsOpened = 0
        compose.setContent {
            OpenDictateTheme(AppTheme.LIGHT) {
                OverlayButtonScreen(visible = false, appearance = DictationButtonAppearance(), onBack = {},
                    onVisibleChange = { visible = it }, onAppearanceChange = {},
                    appFilter = AppFilter(excludedPackages = setOf("org.telegram.messenger")), onAppFilter = { appsOpened++ })
            }
        }
        val context = compose.activity

        compose.onNodeWithText(context.getString(R.string.floating_button_show)).assertIsOff().performClick()
        assertEquals(true, visible)
        compose.onNodeWithText(context.getString(R.string.app_filter_excluded_summary, 1)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.app_filter_title)).performClick()
        assertEquals(1, appsOpened)
        // Glass is chosen on the main screen: it is also what the menu and the banner are made of.
        compose.onNodeWithText(context.getString(R.string.liquid_glass_title)).assertDoesNotExist()
    }
}
