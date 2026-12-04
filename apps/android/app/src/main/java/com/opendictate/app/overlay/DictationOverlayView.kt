package com.opendictate.app.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import com.opendictate.app.R
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.service.DictationOperation
import com.opendictate.app.service.DictationPhase
import com.opendictate.app.service.DictationProcessingStage
import com.opendictate.app.service.DictationState
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class DictationOverlayView(
    context: Context,
    onDictationClick: () -> Unit,
    onOperationCancel: () -> Unit,
    onDismiss: () -> Unit,
    onMenuToggle: () -> Unit,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val dictationButton = OverlayPrimaryActionView(
        context = context,
        onClick = onDictationClick,
        onCancel = onOperationCancel,
        onDismiss = onDismiss,
        onMenuToggle = onMenuToggle,
    )

    init {
        gravity = Gravity.END
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(
            OverlayMotion.horizontalShadowInsetPx(density),
            OverlayMotion.verticalShadowInsetPx(density),
            OverlayMotion.horizontalShadowInsetPx(density),
            OverlayMotion.verticalShadowInsetPx(density),
        )
        clipChildren = false
        clipToPadding = false
        addView(
            dictationButton,
            LayoutParams(OverlayMotion.widthPx(density), OverlayMotion.actionHeightPx(density)),
        )
        setMenuState(available = true, expanded = false)
    }

    fun setAppearance(appearance: DictationButtonAppearance) {
        val diameter = appearance.touchDiameterPx(density)
        if (dictationButton.layoutParams.width != diameter) {
            dictationButton.layoutParams = LayoutParams(diameter, diameter)
        }
        dictationButton.visibleDiameterPx = appearance.diameterPx(density)
        dictationButton.gestureDirection = appearance.gestureDirection
    }

    fun render(state: DictationState) = dictationButton.render(state)

    fun setPalette(palette: OverlayPalette) {
        dictationButton.palette = palette
    }

    /** How far a swipe has moved the button inside its window, for the blur under glass to follow. */
    val buttonOffsetPx: Int get() = dictationButton.translationX.roundToInt()

    var onButtonOffsetChange: (() -> Unit)?
        get() = dictationButton.onOffsetChange
        set(value) {
            dictationButton.onOffsetChange = value
        }

    /** Without a line for the focused field, a long press opens nothing. */
    fun setMenuState(available: Boolean, expanded: Boolean) {
        dictationButton.setMenuState(available = available, expanded = expanded)
    }
}

/** The actions menu: the lines the user chose, in their order, that the focused field allows. */
@SuppressLint("ViewConstructor")
class DictationOverlayMenuView(
    context: Context,
    private val onAction: (MenuAction, alternatePostProcessing: Boolean) -> Unit,
    private val onPrompt: (MenuItem.Prompt) -> Unit,
) : ScrollView(context) {
    private val density = resources.displayMetrics.density
    private val actions = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private var shownItems: List<MenuItem> = emptyList()
    private val views = mutableMapOf<String, OverlayMenuActionView>()
    private var alternatePostProcessingEnabled = true
    private var lastState = DictationState()
    private var palette = OverlayPalette.LIGHT

    /** The menu scrolled inside its window; the blurs under glass lines follow them. */
    var onScroll: (() -> Unit)? = null

    init {
        isHorizontalScrollBarEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val horizontalShadowInset = OverlayMotion.horizontalShadowInsetPx(density)
        val verticalShadowInset = OverlayMotion.verticalShadowInsetPx(density)
        setPadding(
            horizontalShadowInset,
            verticalShadowInset,
            horizontalShadowInset,
            verticalShadowInset,
        )
        clipChildren = false
        clipToPadding = false
        addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** Shows [items] top to bottom; views of lines that stay are reused. */
    fun setItems(items: List<MenuItem>) {
        if (items == shownItems) return
        shownItems = items
        actions.removeAllViews()
        views.keys.retainAll(items.map { it.key }.toSet())
        items.forEachIndexed { index, item ->
            val view = views[item.key]?.takeIf { it.item == item } ?: createView(item).also { views[item.key] = it }
            view.palette = palette
            view.render(lastState)
            // Lines fill the window, which is the menu's width.
            actions.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                OverlayMotion.actionHeightPx(density),
            ).apply { if (index < items.lastIndex) bottomMargin = OverlayMotion.gapPx(density) })
        }
    }

    fun render(state: DictationState) {
        lastState = state
        views.values.forEach { it.render(state) }
    }

    fun setPalette(palette: OverlayPalette) {
        if (this.palette == palette) return
        this.palette = palette
        views.values.forEach { it.palette = palette }
    }

    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        onScroll?.invoke()
    }

    fun setPrimaryPostProcessingEnabled(enabled: Boolean) {
        alternatePostProcessingEnabled = !enabled
        views[MenuAction.ALTERNATE_DICTATION.id]?.setLabel(context.getString(alternateLabel()))
    }

    private fun alternateLabel(): Int =
        if (alternatePostProcessingEnabled) R.string.overlay_with_postprocessing else R.string.overlay_without_postprocessing

    private fun createView(item: MenuItem): OverlayMenuActionView = when (item) {
        is MenuItem.Prompt -> OverlayMenuActionView(context, item, { onPrompt(item) }, R.drawable.ic_edit_note_24, item.title, item.title)
        is MenuItem.Action -> {
            val action = item.action
            val (icon, label, description) = when (action) {
                MenuAction.LAST_DICTATION -> Triple(R.drawable.ic_mic_chatgpt_24, R.string.overlay_last_dictation,
                    R.string.overlay_last_dictation_description)
                MenuAction.PASTE_LAST -> Triple(R.drawable.ic_content_paste_rounded_24, R.string.overlay_paste_last,
                    R.string.overlay_paste_last_description)
                MenuAction.VOICE_EDIT -> Triple(R.drawable.ic_auto_fix_high_rounded_24, R.string.overlay_edit_text,
                    R.string.overlay_start_transformation)
                MenuAction.ADD_TO_DICTIONARY -> Triple(R.drawable.ic_menu_book_24, R.string.overlay_add_to_dictionary,
                    R.string.dictionary_add_action)
                MenuAction.ALTERNATE_DICTATION -> Triple(R.drawable.ic_speech_to_text_rounded_24, alternateLabel(), alternateLabel())
            }
            OverlayMenuActionView(context, item, { onAction(action, alternatePostProcessingEnabled) }, icon,
                context.getString(label), context.getString(description))
        }
    }
}

private const val ELEVATION_DP = 5f

@SuppressLint("ViewConstructor")
private class OverlayPrimaryActionView(
    context: Context,
    private val onClick: () -> Unit,
    private val onCancel: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onMenuToggle: () -> Unit,
) : View(context) {
    var visibleDiameterPx: Int = (52 * resources.displayMetrics.density).roundToInt()
        set(value) {
            if (field == value) return
            field = value
            invalidateOutline()
            invalidate()
        }
    var gestureDirection: Int = 1
        set(value) {
            if (field == value) return
            field = value
            updateContentDescription()
        }
    var palette: OverlayPalette = OverlayPalette.LIGHT
        set(value) {
            if (field == value) return
            field = value
            // The shadow of an elevated view shows through translucent glass, which draws its own.
            elevation = if (value.translucent) 0f else ELEVATION_DP * density
            invalidate()
        }
    var onOffsetChange: (() -> Unit)? = null
    /** Glass under the finger, drawn with the veil of what is pressed. */
    private var held = false
    private val density = resources.displayMetrics.density
    private val idleIcon = icon(R.drawable.ic_mic_chatgpt_24)
    private val stopIcon = icon(R.drawable.ic_stop_rounded_24)
    private val closeIcon = icon(R.drawable.ic_close_rounded_24)
    private val transcriptionIcon = icon(R.drawable.ic_speech_to_text_rounded_24)
    private val textProcessingIcon = icon(R.drawable.ic_auto_fix_high_rounded_24)
    private val painter = OverlaySurfacePainter(density)
    private val spinner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.5f * density
    }
    private val bounds = RectF()
    private var phase = DictationPhase.IDLE
    private var operation = DictationOperation.DICTATION
    private var processingStage = DictationProcessingStage.TRANSCRIPTION
    private var showProcessingIcon = false
    private var menuAvailable = false
    private var menuExpanded = false
    private var downX = 0f
    private var downY = 0f
    private var cancelDragOffsetPx = 0f
    private var dismissDragOffsetPx = 0f
    private var dragStartedActive = false
    private var cancelArmed = false
    private var dismissArmed = false
    private var longPressTriggered = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private var dragReturnAnimator: ValueAnimator? = null
    private val longPressRunnable = Runnable {
        if (!isActionActive() && menuAvailable) {
            longPressTriggered = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            performLongClick()
        }
    }

    init {
        elevation = ELEVATION_DP * density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val inset = (view.width - visibleDiameterPx) / 2
                outline.setOval(inset, inset, inset + visibleDiameterPx, inset + visibleDiameterPx)
            }
        }
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        updateContentDescription()
    }

    fun render(state: DictationState) {
        processingStage = state.activeProcessingStage ?: DictationProcessingStage.TRANSCRIPTION
        showProcessingIcon = state.showsProcessingIcon
        // Another app's session has its own indicator; the button stays idle.
        if (state.isActive && !state.external) {
            phase = state.phase
            operation = state.operation
        } else {
            phase = DictationPhase.IDLE
            operation = DictationOperation.DICTATION
        }
        if (!isActionActive() && cancelDragOffsetPx > 0f) settleDrags()
        updateContentDescription()
        invalidate()
    }

    fun setMenuState(available: Boolean, expanded: Boolean) {
        menuAvailable = available
        menuExpanded = available && expanded
        isLongClickable = menuAvailable
        updateContentDescription()
        invalidate()
    }

    private fun updateContentDescription() {
        contentDescription = context.getString(
            when {
                phase.isProcessing -> when (processingStage) {
                    DictationProcessingStage.TRANSCRIPTION ->
                        if (gestureDirection == -1) R.string.overlay_processing_description_left
                        else R.string.overlay_processing_description
                    DictationProcessingStage.POST_PROCESSING ->
                        if (gestureDirection == -1) R.string.overlay_postprocessing_description_left
                        else R.string.overlay_postprocessing_description
                    DictationProcessingStage.TRANSFORMATION ->
                        if (gestureDirection == -1) R.string.overlay_transforming_description_left
                        else R.string.overlay_transforming_description
                }
                isActionActive() && operation == DictationOperation.TRANSFORMATION ->
                    if (gestureDirection == -1) R.string.overlay_active_transformation_description_left
                    else R.string.overlay_active_transformation_description
                isActionActive() -> if (gestureDirection == -1) R.string.overlay_active_dictation_description_left
                    else R.string.overlay_active_dictation_description
                menuExpanded -> R.string.overlay_close_menu
                menuAvailable -> if (gestureDirection == -1) R.string.overlay_start_dictation_with_actions_left
                    else R.string.overlay_start_dictation_with_actions
                else -> R.string.overlay_start_dictation_with_dismiss
            },
        )
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        dragReturnAnimator?.cancel()
        dragReturnAnimator = null
        resetGesture()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cancelProgress = OverlaySwipeToCancel.progress(cancelDragOffsetPx, density)
        val inset = (width - visibleDiameterPx) / 2f
        bounds.set(inset, inset, inset + visibleDiameterPx, inset + visibleDiameterPx)
        painter.draw(canvas, bounds, visibleDiameterPx / 2f, palette,
            OverlayPalette.blend(palette.surface, palette.cancelSurface, cancelProgress), outlined = cancelProgress == 0f,
            veil = if (held) palette.pressedSurface else 0)
        val active = isActionActive()
        val isDraggingToCancel = active && cancelDragOffsetPx > touchSlop
        when {
            isDraggingToCancel -> drawIcon(
                canvas,
                closeIcon,
                if (cancelArmed) palette.cancelInk else palette.ink,
            )
            phase.isProcessing -> {
                drawSpinner(canvas)
                if (showProcessingIcon) drawIcon(canvas, if (processingStage == DictationProcessingStage.TRANSCRIPTION) {
                    transcriptionIcon
                } else textProcessingIcon, activeColor())
            }
            active -> drawIcon(canvas, stopIcon, activeColor())
            menuExpanded -> drawIcon(canvas, closeIcon, palette.ink)
            else -> drawIcon(canvas, idleIcon, palette.ink)
        }
    }

    private fun drawIcon(canvas: Canvas, icon: Drawable, color: Int) {
        val size = (visibleDiameterPx * 24f / DictationButtonAppearance.DEFAULT_DIAMETER_DP).roundToInt()
        val centerX = width / 2
        val centerY = height / 2
        val left = centerX - size / 2
        val top = centerY - size / 2
        icon.setTint(color)
        icon.setBounds(left, top, left + size, top + size)
        icon.draw(canvas)
    }

    private fun drawSpinner(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = visibleDiameterPx * (if (showProcessingIcon) 18f else 10f) /
            DictationButtonAppearance.DEFAULT_DIAMETER_DP
        val rotation = SystemClock.uptimeMillis() % SPINNER_PERIOD_MS *
            360f / SPINNER_PERIOD_MS
        spinner.color = activeColor()
        canvas.drawArc(
            centerX - radius,
            centerY - radius,
            centerX + radius,
            centerY + radius,
            rotation,
            SPINNER_SWEEP_DEGREES,
            false,
            spinner,
        )
        postInvalidateOnAnimation()
    }

    private fun icon(resourceId: Int): Drawable = requireNotNull(
        ContextCompat.getDrawable(context, resourceId),
    ).mutate()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragReturnAnimator?.cancel()
                removeCallbacks(longPressRunnable)
                downX = event.rawX
                downY = event.rawY
                dragStartedActive = isActionActive()
                cancelArmed = false
                dismissArmed = false
                longPressTriggered = false
                if (!dragStartedActive && menuAvailable) {
                    postDelayed(longPressRunnable, longPressTimeout)
                }
                press(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val horizontalDistance = abs(event.rawX - downX)
                val verticalDistance = abs(event.rawY - downY)
                if (horizontalDistance >= touchSlop || verticalDistance >= touchSlop) {
                    removeCallbacks(longPressRunnable)
                }
                if (dragStartedActive) {
                    updateCancelDrag(event)
                } else {
                    updateDismissDrag(event)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                press(false)
                val shouldCancel = dragStartedActive && cancelArmed
                val shouldDismiss = !dragStartedActive && dismissArmed
                val isTap = !longPressTriggered &&
                    abs(event.rawX - downX) < touchSlop &&
                    abs(event.rawY - downY) < touchSlop
                resetGesture(keepOffsets = true)
                when {
                    shouldCancel -> {
                        settleDrags()
                        onCancel()
                    }
                    shouldDismiss -> onDismiss()
                    isTap -> {
                        settleDrags()
                        performClick()
                    }
                    else -> settleDrags()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                press(false)
                resetGesture(keepOffsets = true)
                settleDrags()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateCancelDrag(event: MotionEvent) {
        val nextOffset = OverlaySwipeToCancel.dragOffsetPx(
            downRawX = downX * gestureDirection,
            currentRawX = event.rawX * gestureDirection,
            density = density,
        )
        val wasArmed = cancelArmed
        cancelArmed = OverlaySwipeToCancel.isArmed(
            downRawX = downX * gestureDirection,
            downRawY = downY,
            currentRawX = event.rawX * gestureDirection,
            currentRawY = event.rawY,
            density = density,
        )
        setCancelDragOffset(nextOffset)
        if (!wasArmed && cancelArmed) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun updateDismissDrag(event: MotionEvent) {
        val nextOffset = OverlaySwipeToDismiss.dragOffsetPx(
            downRawX = downX * gestureDirection,
            currentRawX = event.rawX * gestureDirection,
            density = density,
        )
        val wasArmed = dismissArmed
        dismissArmed = OverlaySwipeToDismiss.isArmed(
            downRawX = downX * gestureDirection,
            downRawY = downY,
            currentRawX = event.rawX * gestureDirection,
            currentRawY = event.rawY,
            density = density,
        )
        setDismissDragOffset(nextOffset)
        if (!wasArmed && dismissArmed) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (menuExpanded && !isActionActive()) {
            onMenuToggle()
        } else {
            onClick()
        }
        return true
    }

    override fun performLongClick(): Boolean {
        if (isActionActive() || !menuAvailable) return false
        super.performLongClick()
        onMenuToggle()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (isActionActive()) {
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    cancelAccessibilityActionId(),
                    context.getString(cancelAccessibilityLabelId()),
                ),
            )
        } else {
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    R.id.accessibility_action_dismiss_overlay,
                    context.getString(R.string.overlay_hide_for_now),
                ),
            )
            if (menuAvailable) {
                info.addAction(
                    AccessibilityNodeInfo.AccessibilityAction(
                        R.id.accessibility_action_toggle_overlay_menu,
                        context.getString(
                            if (menuExpanded) {
                                R.string.overlay_close_menu
                            } else {
                                R.string.overlay_open_menu
                            },
                        ),
                    ),
                )
            }
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        when {
            action == cancelAccessibilityActionId() && isActionActive() -> {
                onCancel()
                return true
            }
            action == R.id.accessibility_action_dismiss_overlay && !isActionActive() -> {
                onDismiss()
                return true
            }
            action == R.id.accessibility_action_toggle_overlay_menu &&
                !isActionActive() && menuAvailable -> {
                onMenuToggle()
                return true
            }
        }
        return super.performAccessibilityAction(action, arguments)
    }

    private fun cancelAccessibilityActionId(): Int =
        if (operation == DictationOperation.TRANSFORMATION) {
            R.id.accessibility_action_cancel_transformation
        } else {
            R.id.accessibility_action_cancel_dictation
        }

    private fun cancelAccessibilityLabelId(): Int =
        if (operation == DictationOperation.TRANSFORMATION) {
            R.string.overlay_cancel_transformation
        } else {
            R.string.overlay_cancel_dictation
        }

    private fun isActionActive(): Boolean = phase.isActive

    private fun activeColor(): Int = palette.ink

    private fun setCancelDragOffset(value: Float) {
        if (cancelDragOffsetPx == value) return
        cancelDragOffsetPx = value
        invalidate()
    }

    private fun setDismissDragOffset(value: Float) {
        if (dismissDragOffsetPx == value) return
        dismissDragOffsetPx = value
        moveTo(value * gestureDirection)
    }

    /**
     * The button gives under the finger: an opaque one shrinks, and glass darkens instead. Shrunk
     * glass would leave a ring of its blur around it, since the blur keeps the button's full size.
     */
    private fun press(down: Boolean) {
        val veiled = down && palette.translucent
        if (held != veiled) {
            held = veiled
            invalidate()
        }
        val scale = if (down && !palette.translucent) PRESSED_SCALE else 1f
        animate().scaleX(scale).scaleY(scale).setDuration(if (down) 70 else 100).start()
    }

    private fun moveTo(offsetPx: Float) {
        if (translationX == offsetPx) return
        translationX = offsetPx
        onOffsetChange?.invoke()
    }

    private fun settleDrags() {
        dragReturnAnimator?.cancel()
        if (cancelDragOffsetPx == 0f && dismissDragOffsetPx == 0f) return
        val initialCancelOffset = cancelDragOffsetPx
        val initialDismissOffset = dismissDragOffsetPx
        dragReturnAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 180
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                val fraction = it.animatedValue as Float
                cancelDragOffsetPx = initialCancelOffset * fraction
                dismissDragOffsetPx = initialDismissOffset * fraction
                moveTo(dismissDragOffsetPx * gestureDirection)
                invalidate()
            }
            start()
        }
    }

    private fun resetGesture(keepOffsets: Boolean = false) {
        if (!keepOffsets) {
            cancelDragOffsetPx = 0f
            dismissDragOffsetPx = 0f
            moveTo(0f)
        }
        dragStartedActive = false
        cancelArmed = false
        dismissArmed = false
        longPressTriggered = false
    }

    private companion object {
        const val PRESSED_SCALE = 0.96f
        const val SPINNER_PERIOD_MS = 900L
        const val SPINNER_SWEEP_DEGREES = 270f
    }
}

@SuppressLint("ViewConstructor")
private class OverlayMenuActionView(
    context: Context,
    val item: MenuItem,
    onClick: () -> Unit,
    iconResource: Int,
    label: String,
    description: String,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val icon = requireNotNull(
        ContextCompat.getDrawable(context, iconResource),
    ).mutate()
    private val painter = OverlaySurfacePainter(density)
    private val pressed = Paint(Paint.ANTI_ALIAS_FLAG)
    var palette: OverlayPalette = OverlayPalette.LIGHT
        set(value) {
            if (field == value) return
            field = value
            // The shadow of an elevated view shows through translucent glass, which draws its own.
            elevation = if (value.translucent) 0f else ELEVATION_DP * density
            labelPaint.color = value.ink
            invalidate()
        }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ink
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            14f,
            resources.displayMetrics,
        )
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val bounds = RectF()
    private var label = label
    private var renderedLabel: CharSequence = label

    init {
        elevation = ELEVATION_DP * density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, OverlayMotion.menuLineRadiusPx(density))
            }
        }
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = description
        setOnClickListener { onClick() }
    }

    fun render(state: DictationState) {
        isEnabled = !state.isActive
        alpha = if (isEnabled) 1f else OverlayMotion.MENU_DISABLED_ALPHA
        invalidate()
    }

    fun setLabel(next: String) {
        if (label == next) return
        label = next
        contentDescription = label
        updateRenderedLabel(width)
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateRenderedLabel(width)
    }

    private fun updateRenderedLabel(width: Int) {
        val availableTextWidth = width -
            (MENU_START_PADDING_DP + ICON_SIZE_DP + MENU_ICON_GAP_DP + MENU_END_PADDING_DP) * density
        renderedLabel = TextUtils.ellipsize(
            label,
            labelPaint,
            availableTextWidth.coerceAtLeast(0f),
            TextUtils.TruncateAt.END,
        )
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        val radius = OverlayMotion.menuLineRadiusPx(density)
        // An opaque line changes its color under the finger; glass gets a veil of ink over it.
        val veiled = isPressed && palette.translucent
        painter.draw(canvas, bounds, radius, palette, if (isPressed && !veiled) palette.pressedSurface else palette.surface)
        if (veiled) {
            pressed.color = palette.pressedSurface
            canvas.drawRoundRect(bounds, radius, radius, pressed)
        }

        val iconSize = (ICON_SIZE_DP * density).roundToInt()
        val iconLeft = (MENU_START_PADDING_DP * density).roundToInt()
        val iconTop = (height - iconSize) / 2
        icon.setTint(palette.ink)
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
        icon.draw(canvas)

        val textX = (MENU_START_PADDING_DP + ICON_SIZE_DP + MENU_ICON_GAP_DP) * density
        val metrics = labelPaint.fontMetrics
        val textY = height / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(renderedLabel, 0, renderedLabel.length, textX, textY, labelPaint)
    }

    private companion object {
        const val MENU_START_PADDING_DP = 16f
        const val MENU_END_PADDING_DP = 16f
        const val MENU_ICON_GAP_DP = 12f
        const val ICON_SIZE_DP = 24f
    }
}
