package com.opendictate.app.overlay

import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.DictationButtonPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMotionTest {
    @Test fun `five-action menu scrolls within the larger available side on short screens`() {
        for (offset in listOf(0, 90, 260, 330)) {
            val layout = OverlayMotion.menuWindowLayout(offset, 500, 2f, 5)
            assertTrue(layout.height > 0)
            assertTrue(layout.height < OverlayMotion.menuWindowHeightPx(2f, 5))
            assertTrue(layout.offsetY >= 0)
            assertTrue(500 - layout.offsetY - layout.height >= 64)
        }
    }

    @Test fun `menu follows a system-clamped button before its motion settles`() {
        val appearance = DictationButtonAppearance(96)
        val menuOffset = OverlayMotion.menuWindowOffsetY(
            primaryOffsetY = 1_944,
            displayHeightPx = 2_340,
            density = 2.75f,
            actions = 3,
            appearance = appearance,
            topInsetPx = 136,
        )
        // Actual native bounds from the reproduction: circle y=158..422, 8dp gap is 22px.
        val menuContentTop = 2_340 - menuOffset - OverlayMotion.menuWindowHeightPx(2.75f, 3) +
            OverlayMotion.verticalShadowInsetPx(2.75f)
        assertEquals(444, menuContentTop)
    }

    @Test fun `system decorations constrain both the button and menu anchor`() {
        for (density in listOf(1f, 2.625f, 2.75f, 3f)) {
            val displayHeight = 2_340
            val topInset = (50 * density).toInt()
            for (size in listOf(24, 52, 96)) {
                val appearance = DictationButtonAppearance(size)
                val primaryOffset = OverlayMotion.windowOffsetY(displayHeight, 700, 0, density,
                    showMenu = false, appearance = appearance, topInsetPx = topInset)
                val primaryWindowTop = displayHeight - primaryOffset -
                    OverlayMotion.primaryWindowHeightPx(density, appearance)
                assertEquals(topInset, primaryWindowTop)
                for (actions in 3..5) {
                    val menuOffset = OverlayMotion.menuWindowOffsetY(primaryOffset, displayHeight,
                        density, actions, appearance, topInsetPx = topInset)
                    val primaryBottom = displayHeight - primaryOffset - OverlayMotion.verticalShadowInsetPx(density)
                    val menuTop = displayHeight - menuOffset -
                        OverlayMotion.menuWindowHeightPx(density, actions) +
                        OverlayMotion.verticalShadowInsetPx(density)
                    assertEquals(OverlayMotion.gapPx(density), menuTop - primaryBottom)
                }
            }
            // A menu which clears the old 32dp margin but enters system decorations goes below.
            val appearance = DictationButtonAppearance(96)
            val menuHeight = OverlayMotion.menuWindowHeightPx(density, 3)
            val primaryOffset = displayHeight - (40 * density).toInt() - menuHeight -
                appearance.touchDiameterPx(density) - OverlayMotion.gapPx(density)
            val menuOffset = OverlayMotion.menuWindowOffsetY(primaryOffset, displayHeight, density,
                3, appearance = appearance, topInsetPx = topInset)
            assertEquals(primaryOffset - OverlayMotion.menuHeightPx(density, 3) -
                OverlayMotion.gapPx(density), menuOffset)
        }
    }

    @Test fun `custom sizes stay on screen and menus clear the entire button`() {
        for (size in listOf(24, 48, 52, 96)) for (density in listOf(1f, 2.625f, 3f)) {
            val appearance = DictationButtonAppearance(size)
            val height = 2_400
            val offset = OverlayMotion.windowOffsetY(height, 80, null, density,
                showMenu = false, appearance = appearance)
            assertEquals((32 * density).toInt(), height - offset -
                OverlayMotion.primaryWindowHeightPx(density, appearance))
            val primaryOffset = 500
            val menuOffset = OverlayMotion.menuWindowOffsetY(primaryOffset, height, density,
                actions = 5, appearance = appearance)
            assertEquals(appearance.touchDiameterPx(density) + OverlayMotion.gapPx(density),
                menuOffset - primaryOffset)
            for (position in DictationButtonPosition.entries) {
                val width = OverlayMotion.primaryWindowWidthPx(density, appearance)
                val left = OverlayMotion.windowLeftPx(1_080, width, position)
                assertTrue(left >= 0 && left + width <= 1_080)
                when (position) {
                    DictationButtonPosition.LEFT -> assertEquals(0, left)
                    DictationButtonPosition.RIGHT -> assertEquals(1_080 - width, left)
                }
            }
        }
    }

    @Test
    fun `window leaves room for shadows while keeping actions at original right edge`() {
        val density = 2f

        assertEquals(464, OverlayMotion.heightPx(density, showMenu = true))
        assertEquals(584, OverlayMotion.heightPx(density, showMenu = true, showTransformation = true))
        assertEquals(104, OverlayMotion.heightPx(density, showMenu = false))
        assertEquals(496, OverlayMotion.windowHeightPx(density, showMenu = true))
        assertEquals(616, OverlayMotion.windowHeightPx(density, showMenu = true, showTransformation = true))
        assertEquals(136, OverlayMotion.windowHeightPx(density, showMenu = false))
        assertEquals(104, OverlayMotion.widthPx(density))
        assertEquals(496, OverlayMotion.widthPx(density, showMenu = true))
        assertEquals(160, OverlayMotion.windowWidthPx(density))
        assertEquals(552, OverlayMotion.windowWidthPx(density, showMenu = true))
        assertEquals(0, OverlayMotion.windowOffsetX(density))
        val actionRightInset = OverlayMotion.windowOffsetX(density) +
            (OverlayMotion.windowWidthPx(density) - OverlayMotion.widthPx(density)) / 2
        assertEquals(28, actionRightInset)
    }

    @Test
    fun `overlay actions are square icon buttons`() {
        val density = 2f

        assertEquals(OverlayMotion.actionHeightPx(density), OverlayMotion.widthPx(density))
    }

    @Test
    fun `open menu widens the overlay without changing action height`() {
        val density = 2f

        assertEquals(496, OverlayMotion.widthPx(density, showMenu = true))
        assertEquals(464, OverlayMotion.heightPx(density, showMenu = true))
        assertEquals(104, OverlayMotion.actionHeightPx(density))
    }

    @Test
    fun `single action overlay can sit closer to the top edge`() {
        val offset = OverlayMotion.windowOffsetY(
            displayHeightPx = 600,
            keyboardTopPx = 80,
            focusedFieldTopPx = null,
            density = 2f,
            showMenu = false,
        )

        val windowTop = 600 - offset - OverlayMotion.windowHeightPx(
            density = 2f,
            showMenu = false,
        )
        assertEquals(64f, windowTop.toFloat(), 0.001f)
    }

    @Test
    fun `menu opens below a button near the top without moving the button`() {
        val density = 2f
        val displayHeight = 600
        val primaryOffset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = 80,
            focusedFieldTopPx = null,
            density = density,
            showMenu = false,
        )
        val menuOffset = OverlayMotion.menuWindowOffsetY(
            primaryOffsetY = primaryOffset,
            displayHeightPx = displayHeight,
            density = density,
            actions = 3,
        )
        val primaryBottom = displayHeight - primaryOffset -
            OverlayMotion.verticalShadowInsetPx(density)
        val menuTop = displayHeight - menuOffset -
            OverlayMotion.menuWindowHeightPx(density, 3) +
            OverlayMotion.verticalShadowInsetPx(density)

        assertEquals(OverlayMotion.gapPx(density), menuTop - primaryBottom)
        assertEquals(OverlayMotion.widthPx(density), OverlayMotion.actionHeightPx(density))
        assertEquals(344, OverlayMotion.menuHeightPx(density, 3))
    }

    @Test
    fun `menu opens above a button when there is room`() {
        val density = 3f
        val displayHeight = 2_400
        val primaryOffset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = 1_600,
            focusedFieldTopPx = 1_200,
            density = density,
            showMenu = false,
        )

        listOf(3, 4).forEach { actions ->
            val menuOffset = OverlayMotion.menuWindowOffsetY(
                primaryOffsetY = primaryOffset,
                displayHeightPx = displayHeight,
                density = density,
                actions = actions,
            )
            val primaryTop = displayHeight - primaryOffset -
                OverlayMotion.verticalShadowInsetPx(density) -
                OverlayMotion.actionHeightPx(density)
            val menuBottom = displayHeight - menuOffset -
                OverlayMotion.verticalShadowInsetPx(density)

            assertEquals(OverlayMotion.gapPx(density), primaryTop - menuBottom)
            assertTrue(
                displayHeight - menuOffset -
                    OverlayMotion.menuWindowHeightPx(density, actions) >= 0,
            )
        }
    }

    @Test
    fun `each menu line adds its height and a gap`() {
        val density = 3f
        assertEquals(0, OverlayMotion.menuHeightPx(density, 0))
        assertEquals(OverlayMotion.actionHeightPx(density), OverlayMotion.menuHeightPx(density, 1))
        for (actions in 1..12) assertEquals(
            OverlayMotion.menuHeightPx(density, actions) + OverlayMotion.actionHeightPx(density) + OverlayMotion.gapPx(density),
            OverlayMotion.menuHeightPx(density, actions + 1),
        )
        val tall = OverlayMotion.menuWindowLayout(0, 4_000, density, 6)
        assertEquals(OverlayMotion.menuWindowHeightPx(density, 6), tall.height)
    }

    @Test
    fun `swipe to cancel follows leftward motion and clamps its travel`() {
        val density = 2f

        assertEquals(0f, OverlaySwipeToCancel.dragOffsetPx(500f, 540f, density), 0.001f)
        assertEquals(80f, OverlaySwipeToCancel.dragOffsetPx(500f, 420f, density), 0.001f)
        assertEquals(208f, OverlaySwipeToCancel.dragOffsetPx(500f, 100f, density), 0.001f)
    }

    @Test
    fun `swipe arms only after a deliberate mostly horizontal pull`() {
        val density = 2f

        assertFalse(OverlaySwipeToCancel.isArmed(500f, 300f, 357f, 300f, density))
        assertTrue(OverlaySwipeToCancel.isArmed(500f, 300f, 356f, 340f, density))
        assertFalse(OverlaySwipeToCancel.isArmed(500f, 300f, 356f, 460f, density))
    }

    @Test
    fun `swipe to dismiss follows rightward motion and clamps its travel`() {
        val density = 2f

        assertEquals(0f, OverlaySwipeToDismiss.dragOffsetPx(500f, 460f, density), 0.001f)
        assertEquals(80f, OverlaySwipeToDismiss.dragOffsetPx(500f, 580f, density), 0.001f)
        assertEquals(96f, OverlaySwipeToDismiss.dragOffsetPx(500f, 700f, density), 0.001f)
    }

    @Test
    fun `dismiss arms only after a deliberate mostly horizontal pull`() {
        val density = 2f

        assertFalse(OverlaySwipeToDismiss.isArmed(500f, 300f, 563f, 300f, density))
        assertTrue(OverlaySwipeToDismiss.isArmed(500f, 300f, 564f, 330f, density))
        assertFalse(OverlaySwipeToDismiss.isArmed(500f, 300f, 564f, 380f, density))
    }

    @Test
    fun `dismissal lasts only until the current keyboard target disappears`() {
        val session = OverlayVisibilitySession()

        assertTrue(session.shouldShow(hasEligibleTarget = true))
        session.dismiss()
        assertFalse(session.shouldShow(hasEligibleTarget = true))

        assertFalse(session.shouldShow(hasEligibleTarget = false))
        assertTrue(session.shouldShow(hasEligibleTarget = true))
    }

    @Test
    fun `hidden button appears only while a field session runs`() {
        val session = OverlayVisibilitySession()

        assertFalse(session.shouldShow(hasEligibleTarget = true, alwaysVisible = false))
        assertTrue(session.shouldShow(hasEligibleTarget = true, alwaysVisible = false, needed = true))
        assertFalse(session.shouldShow(hasEligibleTarget = false, alwaysVisible = false, needed = true))
    }

    @Test
    fun `dismissed button returns as an indicator for a session started elsewhere`() {
        val session = OverlayVisibilitySession()
        session.dismiss()

        assertFalse(session.shouldShow(hasEligibleTarget = true))
        assertTrue(session.shouldShow(hasEligibleTarget = true, needed = true))
    }

    @Test
    fun `retarget preserves position and velocity`() {
        val motion = OverlayPositionMotion(initialPositionPx = 800)
        motion.retarget(980)
        motion.advanceByMillis(32)

        val positionBeforeRetarget = motion.positionPx
        val velocityBeforeRetarget = motion.velocityPxPerSecond

        motion.retarget(1_070)

        assertEquals(positionBeforeRetarget, motion.positionPx, 0.001f)
        assertEquals(velocityBeforeRetarget, motion.velocityPxPerSecond, 0.001f)
    }

    @Test
    fun `successive keyboard positions produce continuous monotonic motion`() {
        val motion = OverlayPositionMotion(initialPositionPx = 800)
        val renderedPositions = mutableListOf(motion.positionPx)

        listOf(860, 940, 1_020, 1_070).forEach { keyboardPosition ->
            motion.retarget(keyboardPosition)
            repeat(3) {
                motion.advanceByMillis(16)
                renderedPositions += motion.positionPx
            }
        }
        repeat(120) {
            if (!motion.isAtRest) {
                motion.advanceByMillis(16)
                renderedPositions += motion.positionPx
            }
        }

        renderedPositions.zipWithNext().forEach { (previous, current) ->
            assertTrue("$current moved backwards from $previous", current >= previous)
        }
        assertTrue("motion did not settle", motion.isAtRest)
        assertEquals(1_070f, renderedPositions.last(), 0.001f)
    }

    @Test
    fun `closing keyboard produces continuous downward motion`() {
        val motion = OverlayPositionMotion(initialPositionPx = 1_070)
        val renderedPositions = mutableListOf(motion.positionPx)

        listOf(1_020, 940, 860, 800).forEach { keyboardPosition ->
            motion.retarget(keyboardPosition)
            repeat(3) {
                motion.advanceByMillis(16)
                renderedPositions += motion.positionPx
            }
        }
        repeat(120) {
            if (!motion.isAtRest) {
                motion.advanceByMillis(16)
                renderedPositions += motion.positionPx
            }
        }

        renderedPositions.zipWithNext().forEach { (previous, current) ->
            assertTrue("$current moved upwards from $previous", current <= previous)
        }
        assertTrue("motion did not settle", motion.isAtRest)
        assertEquals(800f, renderedPositions.last(), 0.001f)
    }

    @Test
    fun `button sits just above the focused field`() {
        val density = 3f
        val displayHeight = 2_400
        val keyboardTop = 1_600
        val fieldTop = 1_200

        val offset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = keyboardTop,
            focusedFieldTopPx = fieldTop,
            density = density,
        )
        val buttonBottom = displayHeight - offset - OverlayMotion.verticalShadowInsetPx(density)

        assertEquals(8f * density, (fieldTop - buttonBottom).toFloat(), 0.001f)
    }

    @Test
    fun `button falls back to clearing the keyboard when field bounds are unavailable`() {
        val density = 3f
        val displayHeight = 2_400
        val keyboardTop = 1_600

        val offset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = keyboardTop,
            focusedFieldTopPx = null,
            density = density,
        )
        val buttonBottom = displayHeight - offset - OverlayMotion.verticalShadowInsetPx(density)

        assertEquals(72f * density, (keyboardTop - buttonBottom).toFloat(), 0.001f)
    }

    @Test
    fun `button ignores field bounds below the keyboard`() {
        val density = 3f
        val displayHeight = 2_400
        val keyboardTop = 1_600

        val offset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = keyboardTop,
            focusedFieldTopPx = 1_700,
            density = density,
        )
        val buttonBottom = displayHeight - offset - OverlayMotion.verticalShadowInsetPx(density)

        assertEquals(72f * density, (keyboardTop - buttonBottom).toFloat(), 0.001f)
    }

    @Test
    fun `position keeps a top margin when vertical space is tight`() {
        val density = 2f
        val displayHeight = 620
        val keyboardTop = 260

        val offset = OverlayMotion.windowOffsetY(
            displayHeightPx = displayHeight,
            keyboardTopPx = keyboardTop,
            focusedFieldTopPx = 80,
            density = density,
        )
        val windowTop = displayHeight - offset - OverlayMotion.windowHeightPx(density)

        assertEquals(32f * density, windowTop.toFloat(), 0.001f)
    }

    @Test fun `the menu without a field is centred on the screen, as wide as a phone allows`() {
        val density = 2.75f
        val phone = OverlayMotion.standaloneMenuWindowLayout(1_080, 2_340, density, 3)
        val inset = OverlayMotion.horizontalShadowInsetPx(density)
        assertEquals((1_080 - 2 * 16 * density).toInt() + 2 * inset, phone.width)
        assertEquals((1_080 - phone.width) / 2, phone.x)
        assertEquals(OverlayMotion.menuWindowHeightPx(density, 3), phone.height)
        assertEquals((2_340 - phone.height) / 2, phone.offsetY)

        val tablet = OverlayMotion.standaloneMenuWindowLayout(2_560, 1_600, 2f, 3)
        assertEquals(400 * 2 + 2 * OverlayMotion.horizontalShadowInsetPx(2f), tablet.width)
        assertEquals((2_560 - tablet.width) / 2, tablet.x)
        assertEquals((1_600 - tablet.height) / 2, tablet.offsetY)
    }

    @Test fun `the centred menu keeps clear of a status bar taller than the top margin`() {
        val density = 1f
        val layout = OverlayMotion.standaloneMenuWindowLayout(1_080, 400, density, 20, topInsetPx = 150)
        assertTrue(400 - layout.offsetY - layout.height >= 150)
        assertTrue(layout.offsetY + OverlayMotion.verticalShadowInsetPx(density) >= 16)
    }

    @Test fun `a long menu without a field scrolls within most of the screen`() {
        for (density in listOf(1f, 2f, 3.5f)) {
            for (height in listOf(800, 1_600, 2_400)) {
                val layout = OverlayMotion.standaloneMenuWindowLayout(1_080, height, density, 20)
                val inset = OverlayMotion.verticalShadowInsetPx(density)
                assertTrue(layout.height - 2 * inset <= height * 0.6f + 1)
                assertTrue(height - layout.offsetY - layout.height >= 32 * density - 1)
                assertTrue(layout.offsetY + inset >= 16 * density - 1)
            }
        }
    }
}
