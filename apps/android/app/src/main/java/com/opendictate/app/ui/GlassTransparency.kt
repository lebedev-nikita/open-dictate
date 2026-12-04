package com.opendictate.app.ui

import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.opendictate.app.R
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.StatusBanner
import com.opendictate.app.model.StatusBannerKind
import com.opendictate.app.model.StatusBannerStage
import com.opendictate.app.overlay.DictationOverlayView
import com.opendictate.app.overlay.GlassBackdrop
import com.opendictate.app.overlay.OverlayMotion
import com.opendictate.app.overlay.OverlayPalette
import com.opendictate.app.overlay.StatusBannerView
import com.opendictate.app.service.DictationState
import com.opendictate.app.service.OpenDictateAccessibilityService
import kotlin.math.roundToInt

/** Shows the overlay's own windows over an area of the screen; false when it cannot, and to take them away. */
internal class GlassSampleHost(val show: (Rect) -> Boolean, val hide: () -> Unit) {
    companion object {
        /** The accessibility service, which owns the overlay's windows; without it the sample is drawn here. */
        val Service = GlassSampleHost(
            show = { area -> OpenDictateAccessibilityService.running?.showGlassSample(area) == true },
            hide = { OpenDictateAccessibilityService.running?.hideGlassSample() },
        )
        val None = GlassSampleHost(show = { false }, hide = {})
    }
}

/**
 * How clear Liquid Glass is: one choice for the button, its menu and the banner. The sample stays
 * in place above the rest of the screen, which scrolls under it: the overlay's windows lie over it
 * and do not follow a moving one closely.
 */
@Composable
internal fun GlassTransparencyScreen(
    transparency: Int,
    appearance: DictationButtonAppearance,
    onChange: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sampleHost: GlassSampleHost = GlassSampleHost.Service,
) {
    val title = stringResource(R.string.glass_transparency_title)
    val value = stringResource(R.string.glass_transparency_value, transparency)
    Box(modifier.fillMaxSize().background(SettingsCanvas).statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            ScreenHeader(title, onBack)
            Box(Modifier.padding(horizontal = 16.dp)) { GlassSample(transparency, appearance, sampleHost) }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)) {
                SettingsGroup {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Slider(
                            value = transparency.toFloat(),
                            // Whole steps without the slider's marks for them: twenty dots crowd the track.
                            onValueChange = { onChange((it / STEP).roundToInt() * STEP) },
                            valueRange = 0f..100f,
                            modifier = Modifier.fillMaxWidth().semantics {
                                contentDescription = title
                                stateDescription = value
                            },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.glass_transparency_denser), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                            Text(value, style = MaterialTheme.typography.bodyMedium, color = SettingsText)
                            Text(stringResource(R.string.glass_transparency_clearer), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                        }
                    }
                }
                Text(stringResource(R.string.glass_transparency_hint), Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                TextButton(
                    onClick = { onChange(OverlayPalette.DEFAULT_GLASS_TRANSPARENCY) },
                    enabled = transparency != OverlayPalette.DEFAULT_GLASS_TRANSPARENCY,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Outlined.Replay, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dictation_button_reset))
                }
            }
        }
    }
}

/**
 * The banner and the button of this glass over a sketch of an app in the settings' theme, which
 * the overlay follows. While the screen is in front, [host] puts the overlay's own windows over
 * the sketch, so Android blurs it under them exactly as it blurs other apps. Where it cannot,
 * without the accessibility service for one, the same views are drawn here over a blurred copy
 * of the sketch.
 */
@Composable
private fun GlassSample(transparency: Int, appearance: DictationButtonAppearance, host: GlassSampleHost) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val label = stringResource(R.string.glass_transparency_preview)
    val view = LocalView.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var area by remember { mutableStateOf<Rect?>(null) }
    var live by remember { mutableStateOf(false) }
    // The overlay's windows lie over every app, so they go as soon as this screen is not the one in front.
    LifecycleResumeEffect(area, appearance, focused) {
        live = focused && area?.let(host.show) == true
        onPauseOrDispose {
            host.hide()
            live = false
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(SAMPLE_HEIGHT).clip(RoundedCornerShape(12.dp))
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                val window = IntArray(2).also(view::getLocationOnScreen)
                val next = Rect(window[0] + bounds.left.roundToInt(), window[1] + bounds.top.roundToInt() + (SAMPLE_INSET.value * view.resources.displayMetrics.density).roundToInt(),
                    window[0] + bounds.right.roundToInt(), window[1] + bounds.bottom.roundToInt())
                if (next != area) area = next
            }
            .clearAndSetSemantics { contentDescription = label },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawApp(dark) }
        if (!live) DrawnSample(dark, transparency, appearance)
    }
}

/** The overlay's own views over a blurred copy of the sketch, where its windows cannot be shown. */
@Composable
private fun BoxWithConstraintsScope.DrawnSample(dark: Boolean, transparency: Int, appearance: DictationButtonAppearance) {
    val palette = OverlayPalette.of(dark, glass = true, blurred = true, transparency = transparency)
    val context = LocalContext.current
    val density = LocalDensity.current
    val banner = remember(context) {
        StatusBannerView(context, {}, {}).apply { content = StatusBanner(StatusBannerKind.DICTATION, StatusBannerStage.LISTENING) }
    }
    // The banner: its window is as wide as the sample, with room for the card's shadow around the card.
    val side = StatusBannerView.SHADOW_SIDE_DP.dp
    val cardTop = SAMPLE_INSET + StatusBannerView.SHADOW_TOP_DP.dp
    val cardHeight = with(density) { banner.cardHeightPx(constraints.maxWidth).toDp() }
    val cardRadius = with(density) { banner.cardCornerRadiusPx.toDp() }
    BlurredApp(dark, RoundedCornerShape(cardRadius), x = side, y = cardTop, width = maxWidth - side * 2, height = cardHeight)
    AndroidView({ banner }, Modifier.padding(top = SAMPLE_INSET).fillMaxWidth().wrapContentHeight()) { it.palette = palette }

    // The button: its window holds the disc inside the touch target and the room for its shadow.
    val scale = density.density
    val window = with(density) {
        DpSize(OverlayMotion.primaryWindowWidthPx(scale, appearance).toDp(), OverlayMotion.primaryWindowHeightPx(scale, appearance).toDp())
    }
    val disc = OverlayMotion.buttonGlassFrame(windowX = 0, windowY = 0, scale, appearance)
    val windowX = maxWidth - window.width
    val windowY = SAMPLE_HEIGHT - window.height
    val discSize = with(density) { disc.width.toDp() }
    BlurredApp(dark, CircleShape, x = windowX + with(density) { disc.x.toDp() },
        y = windowY + window.height - with(density) { disc.y.toDp() } - discSize, width = discSize, height = discSize)
    AndroidView({ DictationOverlayView(it, {}, {}, {}, {}) }, Modifier.padding(start = windowX, top = windowY).size(window)) {
        it.setPalette(palette)
        it.setAppearance(appearance)
        it.render(DictationState())
        it.setMenuState(available = false, expanded = false)
    }
    // A picture, not controls: the views underneath get no touches.
    Box(Modifier.fillMaxSize().pointerInput(Unit) {})
}

/** The sketch as Android would blur it under a glass surface of [shape] at [x] and [y] of the sample. */
@Composable
private fun BlurredApp(dark: Boolean, shape: Shape, x: Dp, y: Dp, width: Dp, height: Dp) {
    Canvas(Modifier.padding(start = x, top = y).size(width, height).clip(shape).blur(GlassBackdrop.BLUR_RADIUS_DP.dp)) {
        translate(-x.toPx(), -y.toPx()) { drawApp(dark) }
    }
}

/** Messages of an app, colored and lined with text, so that both the tint and the blur have something to show. */
private fun DrawScope.drawApp(dark: Boolean) {
    drawRect(if (dark) Color(0xFF101114) else Color(0xFFF2F2F5))
    val quiet = if (dark) Color(0xFF24262C) else Color(0xFFE2E4EA)
    val bubbles = listOf(Color(0xFF3478F6), quiet, Color(0xFF30B06E), Color(0xFFF6A334))
    bubbles.forEachIndexed { index, color ->
        // The first lies under the banner and the last under the button, so both show what glass does to color.
        val mine = index == 0 || index == bubbles.lastIndex
        val top = (10 + index * 46).dp.toPx()
        val width = 236.dp.toPx()
        // On any screen the last message reaches under the button in the sample's corner.
        val left = if (mine) (size.width - width - 40.dp.toPx()).coerceAtLeast(14.dp.toPx()) else 14.dp.toPx()
        drawRoundRect(color, Offset(left, top), Size(width, 38.dp.toPx()), CornerRadius(14.dp.toPx()))
        val line = if (mine || dark) Color(0xDCFFFFFF) else Color(0xC8141418)
        for (row in 0..1) {
            drawRoundRect(line, Offset(left + 12.dp.toPx(), top + (10 + row * 12).dp.toPx()),
                Size(if (row == 1) 120.dp.toPx() else width - 24.dp.toPx(), 5.dp.toPx()), CornerRadius(2.5.dp.toPx()))
        }
    }
}

/** The slider moves in steps of this many percent. */
private const val STEP = 5
private val SAMPLE_HEIGHT = 212.dp
private val SAMPLE_INSET = 8.dp
