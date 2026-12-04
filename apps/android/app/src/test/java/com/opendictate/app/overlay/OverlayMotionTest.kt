package com.opendictate.app.overlay

import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.DictationButtonPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMotionTest {
    @Test fun `the blur under the glass button is the visible disc inside its window`() {
        val density = 3f
        // 52 dp: the window is the disc and the room for its shadow, 14 dp to the sides and 8 dp above and below.
        val standard = OverlayMotion.buttonGlassFrame(windowX = 924, windowY = 600, density, DictationButtonAppearance())
        assertEquals(GlassFrame(OverlayMotion.OVERLAY_GRAVITY, 924 + 42, 600 + 24, 156, 156, 78f), standard)
        assertEquals(OverlayMotion.primaryWindowWidthPx(density, DictationButtonAppearance()), standard.width + 2 * 42)

        // A 24 dp disc sits in the middle of its 48 dp touch target.
        val small = OverlayMotion.buttonGlassFrame(windowX = 0, windowY = 600, density, DictationButtonAppearance(24))
        assertEquals(GlassFrame(OverlayMotion.OVERLAY_GRAVITY, 42 + 36, 600 + 24 + 36, 72, 72, 36f), small)

        // A swipe that hides the button carries the blur with it.
        assertEquals(standard.copy(x = standard.x + 90), OverlayMotion.buttonGlassFrame(924, 600, density, DictationButtonAppearance(), offsetPx = 90))
    }

    @Test fun `every line of the glass menu has a blur of its own shape`() {
        val density = 3f
        val width = OverlayMotion.windowWidthPx(density, showMenu = true)
        val height = OverlayMotion.menuWindowHeightPx(density, actions = 3)
        val frames = OverlayMotion.menuGlassFrames(windowX = 408, windowY = 900, width, height, density, lines = 3)

        // Lines are 52 dp high and 8 dp apart, inside 14 dp of room to the sides and 8 dp above and below.
        val line = GlassFrame(OverlayMotion.OVERLAY_GRAVITY, 408 + 42, 0, OverlayMotion.widthPx(density, showMenu = true), 156, 42f)
        assertEquals(listOf(line.copy(y = 900 + 24 + 2 * 180), line.copy(y = 900 + 24 + 180), line.copy(y = 900 + 24)), frames)
    }

    @Test fun `the blurs of a glass menu fade with its lines while a session runs`() {
        val density = 3f
        val width = OverlayMotion.windowWidthPx(density, showMenu = true)
        val height = OverlayMotion.menuWindowHeightPx(density, actions = 2)
        val frames = OverlayMotion.menuGlassFrames(windowX = 0, windowY = 0, width, height, density, lines = 2, disabled = true)
        assertEquals(listOf(OverlayMotion.MENU_DISABLED_ALPHA, OverlayMotion.MENU_DISABLED_ALPHA), frames.map { it.alpha })
    }

    @Test fun `the blurs of a scrolled glass menu are cut at its window and vanish beyond it`() {
        val density = 3f
        val width = OverlayMotion.windowWidthPx(density, showMenu = true)
        // A window with room for two of four lines, scrolled by a line and a half.
        val height = OverlayMotion.menuWindowHeightPx(density, actions = 2)
        val frames = OverlayMotion.menuGlassFrames(windowX = 408, windowY = 900, width, height, density, lines = 4, scrollPx = 270)

        assertEquals(0f, frames[0].alpha)
        // The second line is cut by the window's top: 24 + 180 - 270 puts 66 px of it above the edge.
        assertEquals(156 - 66, frames[1].height)
        assertEquals(900 + height - 90, frames[1].y)
        assertEquals(156, frames[2].height)
        assertEquals(1f, frames[2].alpha)
        // The fourth is cut by the window's bottom.
        assertEquals(900, frames[3].y)
        assertTrue(frames[3].height in 1 until 156)
    }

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
}
