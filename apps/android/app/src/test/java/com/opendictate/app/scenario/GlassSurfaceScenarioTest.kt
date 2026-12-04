package com.opendictate.app.scenario

import android.graphics.Rect
import com.opendictate.app.R
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.scenario.ScenarioPhone.Companion.SIDE_KEY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * With Liquid Glass on, every surface of the overlay lies over a blur of the app underneath. The
 * blur is a window of its own: it goes under the surface, leaves with it, and takes neither
 * touches nor the keyboard's focus, so dictation works as on the opaque surface.
 */
internal class GlassSurfaceScenarioTest : PhoneScenario() {
    private val field = FakeField(text = "Note: ")

    @Test fun `the opaque surface has no blur`() {
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        phone.openMenu()

        assertEquals(listOf("button", "menu"), phone.overlayWindows)
    }

    @Test fun `dictation from a glass button works over a blur that leaves with the keyboard`() {
        phone.settings.liquidGlass = true
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertEquals("The blur is under the button, or it would blur the button too", listOf("blur", "button"), phone.overlayWindows)
        assertFalse("The blur must leave touches and the keyboard to the app", phone.blurs.any(phone::interferes))

        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
        assertEquals(listOf("blur", "button"), phone.overlayWindows)

        phone.screen.hideKeyboard()
        phone.await("the overlay to leave with the keyboard") { phone.overlayWindows.isEmpty() }
    }

    @Test fun `every line of the glass menu is an island over its own blur, which closes with the menu`() {
        phone.settings.liquidGlass = true
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)

        phone.openMenu()
        val lines = phone.menu.size
        assertTrue("The menu has several lines", lines > 1)
        assertEquals("The blurs are under the menu, or they would blur its lines too",
            listOf("blur", "button") + List(lines) { "blur" } + "menu", phone.overlayWindows)
        assertFalse(phone.blurs.any(phone::interferes))
        val button = phone.blurs.first()
        val islands = phone.blurs.drop(1).sortedBy { it.y }
        assertEquals("The button's blur is a circle", button.width, button.height)
        assertTrue("The lines lie beside the button, not over it", islands.all { it.y >= button.y + button.height || it.y + it.height <= button.y })
        assertTrue("The lines are apart from each other", islands.zipWithNext().all { (lower, upper) -> upper.y > lower.y + lower.height })

        phone.tapMenu(R.string.overlay_paste_last_description)
        phone.await("the menu to close") { phone.overlayWindows == listOf("blur", "button") }
    }

    @Test fun `the glass banner of a hidden button has a blur that leaves with it`() {
        phone.settings.liquidGlass = true
        phone.settings.floatingButtonVisible = false
        phone.bind(ButtonAction.DICTATION, SIDE_KEY, ButtonGesture.PRESS)
        phone.screen.focus(field)
        assertTrue(phone.overlayWindows.isEmpty())

        phone.press(SIDE_KEY)
        phone.awaitBanner(R.string.status_banner_dictation_listening)
        assertEquals(listOf("blur", "banner"), phone.overlayWindows)
        assertFalse(phone.blurs.any(phone::interferes))
        phone.say("buy milk")

        phone.tapBanner()
        awaitText(field, "Note: buy milk")
        phone.awaitIdle()
        phone.await("the banner and its blur to leave") { phone.overlayWindows.isEmpty() }
    }

    @Test fun `when Android turns its blur off, glass becomes opaque and the blur windows go`() {
        phone.settings.liquidGlass = true
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertEquals(listOf("blur", "button"), phone.overlayWindows)

        // Battery saver.
        phone.windowBlur.enabled = false
        phone.await("the button without a blur") { phone.overlayWindows == listOf("button") }

        phone.windowBlur.enabled = true
        phone.await("the blur back under the button") { phone.overlayWindows == listOf("blur", "button") }
    }

    @Test fun `changing the glass's transparency repaints the button over the blur it has`() {
        phone.settings.liquidGlass = true
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        val blur = phone.blurs.single()

        phone.settings.glassTransparency = 90
        phone.advance(100)

        assertEquals(listOf("blur", "button"), phone.overlayWindows)
        assertTrue("The blur window stays, so the button does not flicker", phone.blurs.single() === blur)
        phone.tapButton()
        phone.say("buy milk")
        phone.tapButton()
        awaitText(field, "Note: buy milk")
    }

    @Test fun `the settings' glass sample is the overlay's own banner and button over their blurs`() {
        phone.settings.liquidGlass = true
        phone.advance(100)
        val area = Rect(48, 300, 1032, 936)

        assertTrue(phone.accessibility.showGlassSample(area))
        assertEquals("Each blur is under its surface", listOf("blur", "blur", "banner", "button"), phone.overlayWindows)
        assertFalse("The sample is a picture: its blurs take no touches", phone.blurs.any(phone::interferes))
        val (card, disc) = phone.blurs
        assertTrue("The banner lies along the top of the sample", card.y in area.top until area.top + 60 && card.x > area.left)
        assertTrue("The button sits in its lower right corner",
            disc.x + disc.width <= area.right && disc.y + disc.height <= area.bottom && disc.y > area.centerY())

        // The slider changes the glass of the windows that are there.
        phone.settings.glassTransparency = 90
        phone.advance(100)
        assertEquals(listOf("blur", "blur", "banner", "button"), phone.overlayWindows)

        phone.accessibility.hideGlassSample()
        assertTrue(phone.overlayWindows.isEmpty())
    }

    @Test fun `without Android's blur the settings draw the glass sample themselves`() {
        phone.settings.liquidGlass = true
        phone.windowBlur.enabled = false
        phone.advance(100)

        assertFalse(phone.accessibility.showGlassSample(Rect(48, 300, 1032, 936)))
        assertTrue(phone.overlayWindows.isEmpty())
    }

    @Test fun `turning Liquid Glass off returns the opaque button`() {
        phone.settings.liquidGlass = true
        phone.screen.focus(field)
        phone.awaitButton(R.string.overlay_start_dictation_with_actions)
        assertEquals(listOf("blur", "button"), phone.overlayWindows)

        phone.settings.liquidGlass = false
        phone.await("the opaque button") { phone.overlayWindows == listOf("button") }
    }
}
