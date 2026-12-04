package com.opendictate.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.opendictate.app.R
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.model.StatusBannerKind
import com.opendictate.app.model.StatusBannerStage
import com.opendictate.app.model.StatusBannerSwipe
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The banner at the top of the screen: a card in the app's theme with the session's icon and its stage. A tap
 * finishes the recording; a swipe up or aside cancels the session.
 */
@SuppressLint("ViewConstructor")
class StatusBannerView(
    context: Context,
    private val onStop: () -> Unit,
    private val onSwipe: () -> Unit,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val stageIcon = StatusIconView(context)
    private val title = TextView(context).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val stopIcon = icon(R.drawable.ic_stop_rounded_24)
    private val stopBackground = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private val stopButton = ImageView(context).apply {
        setImageDrawable(stopIcon)
        background = stopBackground
        val inset = dp(STOP_ICON_INSET_DP)
        setPadding(inset, inset, inset, inset)
    }
    private val cardBackground = OverlaySurfaceDrawable(density, CORNER_DP * density)
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = cardBackground
        minimumHeight = dp(MIN_HEIGHT_DP)
        // The icon's box and the stop button are one size, as far from the card's ends as from its top.
        setPadding(dp(END_INSET_DP), dp(4), dp(END_INSET_DP), dp(4))
    }
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var swipeArmed = false
    /** Fading out after a dismissal: a touch must not bring the card back. */
    private var leaving = false

    var palette: OverlayPalette = OverlayPalette.LIGHT
        set(value) {
            if (field == value) return
            field = value
            applyPalette()
        }

    var content: StatusBanner = StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING)
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    /** The card moved or faded inside the window; the blur under glass follows it. */
    var onCardChange: (() -> Unit)? = null

    val cardOffsetX: Int get() = card.translationX.roundToInt()
    val cardOffsetY: Int get() = card.translationY.roundToInt()
    val cardAlpha: Float get() = card.alpha
    val cardCornerRadiusPx: Float get() = CORNER_DP * density

    /** The card's height in a window [windowWidthPx] wide, known before the window exists. */
    fun cardHeightPx(windowWidthPx: Int): Int {
        measure(MeasureSpec.makeMeasureSpec(windowWidthPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return card.measuredHeight
    }

    init {
        clipChildren = false
        clipToPadding = false
        setPadding(dp(SHADOW_SIDE_DP), dp(SHADOW_TOP_DP), dp(SHADOW_SIDE_DP), dp(SHADOW_BOTTOM_DP))
        card.addView(stageIcon, LinearLayout.LayoutParams(dp(DISC_DP), dp(DISC_DP)))
        card.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(11)
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
        card.addView(stopButton, LinearLayout.LayoutParams(dp(DISC_DP), dp(DISC_DP)).apply { marginStart = dp(10) })
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        for (child in listOf(card, stageIcon, title, stopButton)) child.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        card.animate().setUpdateListener { onCardChange?.invoke() }
        applyPalette()
        render()
    }

    private fun applyPalette() {
        cardBackground.palette = palette
        // The shadow of an elevated view shows through translucent glass, which draws its own.
        card.elevation = if (palette.translucent) 0f else ELEVATION_DP * density
        title.setTextColor(palette.ink)
        stopIcon.setTint(palette.ink)
        stopBackground.setColor(palette.stopSurface)
        stageIcon.palette = palette
    }

    fun appear() {
        leaving = false
        card.alpha = 0f
        card.translationY = -dp(16).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    /** A touch or another animation can cancel the fade, and [then] with it. */
    fun disappear(then: () -> Unit) {
        leaving = true
        swipeArmed = false
        dragging = false
        card.animate().alpha(0f).translationY(card.translationY - dp(16)).setDuration(DISAPPEAR_MS).withEndAction(then).start()
    }

    fun stopAnimations() {
        card.animate().cancel()
    }

    private fun render() {
        val titleText = context.getString(titleOf(content))
        title.text = titleText
        stopButton.visibility = if (content.acceptsStop) VISIBLE else GONE
        stageIcon.render(content)
        val hint = if (content.acceptsStop) R.string.status_banner_hint_stop else R.string.status_banner_hint_cancel
        contentDescription = "$titleText. ${context.getString(hint)}"
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (leaving) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                dragging = false
                card.animate().cancel()
                // Glass darkens under the finger instead of shrinking: its blur keeps the card's full size.
                if (palette.translucent) cardBackground.veil = palette.pressedSurface
                else card.animate().scaleX(PRESSED_SCALE).scaleY(PRESSED_SCALE).setDuration(70).start()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && StatusBannerSwipe.distancePx(dx, dy) > touchSlop) dragging = true
                if (dragging) followFinger(dx, dy)
            }
            MotionEvent.ACTION_UP -> {
                val armed = swipeArmed
                val isTap = !dragging && abs(event.rawX - downX) < touchSlop && abs(event.rawY - downY) < touchSlop
                if (armed) flingAway(event.rawX - downX, event.rawY - downY) else settle()
                if (isTap) performClick()
            }
            MotionEvent.ACTION_CANCEL -> settle()
        }
        return true
    }

    private fun followFinger(dx: Float, dy: Float) {
        val sideways = StatusBannerSwipe.isSideways(dx, dy)
        card.translationX = if (sideways) dx else 0f
        card.translationY = if (sideways) 0f else dy.coerceAtMost(0f)
        val progress = StatusBannerSwipe.progress(dx, dy, density)
        card.alpha = 1f - FADED_ALPHA * progress
        onCardChange?.invoke()
        val wasArmed = swipeArmed
        swipeArmed = StatusBannerSwipe.isArmed(dx, dy, density)
        if (swipeArmed && !wasArmed) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun flingAway(dx: Float, dy: Float) {
        swipeArmed = false
        dragging = false
        cardBackground.veil = 0
        val animation = card.animate().alpha(0f).scaleX(1f).scaleY(1f).setDuration(140)
        if (StatusBannerSwipe.isSideways(dx, dy)) animation.translationX(if (dx < 0) -width.toFloat() else width.toFloat())
        else animation.translationY(-card.height.toFloat())
        animation.start()
        onSwipe()
    }

    private fun settle() {
        swipeArmed = false
        dragging = false
        cardBackground.veil = 0
        card.animate().translationX(0f).translationY(0f).alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (content.acceptsStop) onStop()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (!content.acceptsStop) info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        info.isClickable = content.acceptsStop
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.accessibility_action_dismiss_overlay,
            context.getString(R.string.status_banner_cancel)))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action != R.id.accessibility_action_dismiss_overlay) return super.performAccessibilityAction(action, arguments)
        onSwipe()
        return true
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private fun icon(resourceId: Int): Drawable = requireNotNull(ContextCompat.getDrawable(context, resourceId)).mutate()

    companion object {
        /** A phone-wide card; wider screens keep it at a readable width. */
        const val MAX_CARD_WIDTH_DP = 480
        const val SHADOW_SIDE_DP = 12
        const val SHADOW_TOP_DP = 4
        const val SHADOW_BOTTOM_DP = 14
        const val DISAPPEAR_MS = 150L
        private const val MIN_HEIGHT_DP = 52
        private const val CORNER_DP = 22f
        private const val ELEVATION_DP = 6f
        private const val DISC_DP = 34
        private const val END_INSET_DP = (MIN_HEIGHT_DP - DISC_DP) / 2
        /** Leaves the stop icon the size of the session's icon. */
        private const val STOP_ICON_INSET_DP = 8
        private const val PRESSED_SCALE = 0.98f
        private const val FADED_ALPHA = 0.6f

        fun titleOf(content: StatusBanner): Int = when (content.stage) {
            StatusBannerStage.LISTENING -> when (content.kind) {
                StatusBannerKind.DICTATION -> R.string.status_banner_dictation_listening
                StatusBannerKind.VOICE_EDIT -> R.string.status_banner_edit_listening
            }
            StatusBannerStage.TRANSCRIBING -> R.string.status_banner_transcribing
            StatusBannerStage.PROCESSING -> when (content.kind) {
                StatusBannerKind.DICTATION -> R.string.status_banner_postprocessing
                StatusBannerKind.VOICE_EDIT -> R.string.status_banner_editing
            }
        }
    }
}

/**
 * The session's icon in the card's ink; a ring spins around it while the session works. It has no
 * disc behind it: on the banner only the stop button, which can be pressed, has one.
 */
private class StatusIconView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val spinner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2f * density
    }
    var palette: OverlayPalette = OverlayPalette.LIGHT
        set(value) {
            field = value
            spinner.color = value.ink
            invalidate()
        }
    private val icons = mutableMapOf<Int, Drawable>()
    private var iconResource = R.drawable.ic_mic_chatgpt_24
    private var working = false

    fun render(content: StatusBanner) {
        val listening = content.stage == StatusBannerStage.LISTENING
        working = content.stage == StatusBannerStage.TRANSCRIBING || content.stage == StatusBannerStage.PROCESSING
        iconResource = when {
            content.stage == StatusBannerStage.TRANSCRIBING -> R.drawable.ic_speech_to_text_rounded_24
            content.kind == StatusBannerKind.DICTATION && listening -> R.drawable.ic_mic_chatgpt_24
            else -> R.drawable.ic_auto_fix_high_rounded_24
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val iconSize = ((if (working) 14 else 18) * density).roundToInt()
        val icon = icons.getOrPut(iconResource) { requireNotNull(ContextCompat.getDrawable(context, iconResource)).mutate() }
        icon.setTint(palette.ink)
        val left = (centerX - iconSize / 2f).roundToInt()
        val top = (centerY - iconSize / 2f).roundToInt()
        icon.setBounds(left, top, left + iconSize, top + iconSize)
        icon.draw(canvas)
        if (working) {
            val ring = SPINNER_DP * density / 2f
            val rotation = SystemClock.uptimeMillis() % SPINNER_PERIOD_MS * 360f / SPINNER_PERIOD_MS
            canvas.drawArc(centerX - ring, centerY - ring, centerX + ring, centerY + ring, rotation, SPINNER_SWEEP_DEGREES, false, spinner)
        }
        if (isAttachedToWindow && working) postInvalidateOnAnimation()
    }

    private companion object {
        const val SPINNER_DP = 24f
        const val SPINNER_PERIOD_MS = 900L
        const val SPINNER_SWEEP_DEGREES = 270f
    }
}
