@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.overlay.OverlayPalette
import kotlin.math.roundToInt

/** How clear Liquid Glass is: one choice for the button, its menu and the banner. */
@Composable
internal fun GlassTransparencySheet(transparency: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsSurface,
    ) {
        GlassTransparencyContent(transparency, onChange, onDismiss)
    }
}

/** The sheet's content, apart from its window for pictures drawn on the JVM. */
@Composable
internal fun GlassTransparencyContent(transparency: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    val title = stringResource(R.string.glass_transparency_title)
    val value = stringResource(R.string.glass_transparency_value, transparency)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, stringResource(R.string.glass_transparency_close), tint = SettingsMuted)
            }
        }
        GlassSample(transparency)
        Column {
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
                Text(value, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.glass_transparency_clearer), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            }
        }
        Text(stringResource(R.string.glass_transparency_hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = { onChange(OverlayPalette.DEFAULT_GLASS_TRANSPARENCY) },
                enabled = transparency != OverlayPalette.DEFAULT_GLASS_TRANSPARENCY,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.Replay, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dictation_button_reset))
            }
            Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_done)) }
        }
    }
}

/**
 * The banner and the button of this glass over a sketch of an app in the settings' theme, as the
 * overlay follows it. The sketch is drawn once more, blurred, inside each surface: glass blurs
 * what lies under it, which the sheet itself cannot show.
 */
@Composable
private fun GlassSample(transparency: Int) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = OverlayPalette.of(dark, glass = true, blurred = true, transparency = transparency)
    val label = stringResource(R.string.glass_transparency_preview)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(SAMPLE_HEIGHT).clip(RoundedCornerShape(12.dp))
            .clearAndSetSemantics { contentDescription = label },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawApp(dark) }
        val banner = RoundedCornerShape(BANNER_HEIGHT / 2)
        Glass(palette, dark, banner, x = SAMPLE_INSET, y = SAMPLE_INSET,
            Modifier.padding(start = SAMPLE_INSET, top = SAMPLE_INSET, end = SAMPLE_INSET).fillMaxWidth().height(BANNER_HEIGHT)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_mic_chatgpt_24), null, Modifier.size(18.dp), tint = Color(palette.ink))
                Spacer(Modifier.width(19.dp))
                Text(stringResource(R.string.status_banner_dictation_listening), color = Color(palette.ink),
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
        val buttonX = maxWidth - SAMPLE_INSET - BUTTON_SIZE
        val buttonY = SAMPLE_HEIGHT - SAMPLE_INSET - BUTTON_SIZE
        Glass(palette, dark, CircleShape, x = buttonX, y = buttonY,
            Modifier.padding(start = buttonX, top = buttonY).size(BUTTON_SIZE)) {
            Icon(painterResource(R.drawable.ic_mic_chatgpt_24), null, Modifier.align(Alignment.Center).size(24.dp), tint = Color(palette.ink))
        }
    }
}

/** One glass surface at [x] and [y] of the sample: the blurred sketch under it, then its tint and content. */
@Composable
private fun Glass(
    palette: OverlayPalette, dark: Boolean, shape: androidx.compose.ui.graphics.Shape, x: Dp, y: Dp, modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Box(modifier.clip(shape)) {
        Canvas(Modifier.fillMaxSize().blur(BLUR)) { translate(-x.toPx(), -y.toPx()) { drawApp(dark) } }
        Box(Modifier.fillMaxSize().background(Color(palette.surface)), content = content)
    }
}

/** Messages of an app, colored and lined with text, so that both the tint and the blur have something to show. */
private fun DrawScope.drawApp(dark: Boolean) {
    drawRect(if (dark) Color(0xFF101114) else Color(0xFFF2F2F5))
    val quiet = if (dark) Color(0xFF24262C) else Color(0xFFE2E4EA)
    val bubbles = listOf(Color(0xFF3478F6), quiet, Color(0xFF30B06E), Color(0xFFF6A334))
    bubbles.forEachIndexed { index, color ->
        val mine = index % 2 == 0
        val top = (10 + index * 46).dp.toPx()
        val left = if (mine) 96.dp.toPx() else 14.dp.toPx()
        val width = 236.dp.toPx()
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
private val SAMPLE_HEIGHT = 196.dp
private val SAMPLE_INSET = 12.dp
private val BANNER_HEIGHT = 52.dp
private val BUTTON_SIZE = 52.dp
private val BLUR = 16.dp
