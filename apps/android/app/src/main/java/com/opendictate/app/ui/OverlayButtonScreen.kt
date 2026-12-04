@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.OpenDictateApplication
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.AppFilterMode
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.overlay.OverlayPalette

/** The button's size and side in one line, for the rows that lead to its appearance. */
@Composable
internal fun dictationButtonAppearanceSummary(appearance: DictationButtonAppearance): String =
    stringResource(R.string.dictation_button_appearance_summary,
        stringResource(R.string.dictation_button_pixels, appearance.diameterPx(LocalDensity.current.density)),
        stringResource(appearance.position.labelResource()))

/** Whether this phone can make the overlay of glass, and whether the glass can be translucent now. */
internal enum class GlassSupport {
    /** Android cannot blur behind windows before version 12; the choice is not offered. */
    NONE,
    /** Android has the blur off, as in battery saver, so glass is opaque for now. */
    OPAQUE,
    TRANSLUCENT,
}

/** Follows Android's blur switch while the screen is open. */
@Composable
internal fun rememberGlassSupport(sdk: Int = android.os.Build.VERSION.SDK_INT): GlassSupport {
    if (sdk < OverlayPalette.MIN_GLASS_SDK) return GlassSupport.NONE
    val context = LocalContext.current
    var blurEnabled by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val observer = (context.applicationContext as OpenDictateApplication).windowBlur.observe(context) { blurEnabled = it }
        onDispose { observer.close() }
    }
    return if (blurEnabled) GlassSupport.TRANSLUCENT else GlassSupport.OPAQUE
}

/** In how many apps dictation is offered, for the row that leads to the choice of apps. */
@Composable
internal fun appFilterSummary(appFilter: AppFilter): String {
    val apps = appFilter.selectedPackages.size
    return when {
        appFilter.mode == AppFilterMode.ONLY_SELECTED -> stringResource(R.string.app_filter_allowed_summary, apps)
        apps == 0 -> stringResource(R.string.app_filter_all_summary)
        else -> stringResource(R.string.app_filter_excluded_summary, apps)
    }
}

/**
 * The button above the keyboard. Both ways to hide it come first, everywhere and in chosen apps;
 * then how it looks and what its gestures do.
 */
@Composable
internal fun OverlayButtonScreen(
    visible: Boolean,
    appearance: DictationButtonAppearance,
    onBack: () -> Unit,
    onVisibleChange: (Boolean) -> Unit,
    onAppearanceChange: (DictationButtonAppearance) -> Unit,
    modifier: Modifier = Modifier,
    appFilter: AppFilter = AppFilter(),
    onAppFilter: () -> Unit = {},
) {
    var appearanceOpen by rememberSaveable { mutableStateOf(false) }
    var gesturesOpen by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxSize().background(SettingsCanvas).statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            ScreenHeader(stringResource(R.string.floating_button_title), onBack)
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsGroup {
                    ToggleRow(Icons.Outlined.Visibility, stringResource(R.string.floating_button_show),
                        stringResource(R.string.floating_button_subtitle), visible, onVisibleChange)
                    SettingsDivider()
                    ActionRow(Icons.Outlined.VisibilityOff, stringResource(R.string.app_filter_title),
                        appFilterSummary(appFilter), onAppFilter)
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    ActionRow(Icons.Outlined.Tune, stringResource(R.string.dictation_button_appearance),
                        dictationButtonAppearanceSummary(appearance), { appearanceOpen = true })
                    SettingsDivider()
                    ActionRow(Icons.Outlined.TouchApp, stringResource(R.string.gestures_title),
                        stringResource(R.string.gestures_summary), { gesturesOpen = true })
                }
            }
        }
    }
    if (gesturesOpen) GesturesSheet(onDismiss = { gesturesOpen = false }, mirrorGestures = appearance.gestureDirection == -1)
    if (appearanceOpen) DictationButtonAppearanceSheet(appearance, onAppearanceChange) { appearanceOpen = false }
}
