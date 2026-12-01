@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.model.DictationButtonAppearance

/** The button's size and side in one line, for the rows that lead to its appearance. */
@Composable
internal fun dictationButtonAppearanceSummary(appearance: DictationButtonAppearance): String =
    stringResource(R.string.dictation_button_appearance_summary,
        stringResource(R.string.dictation_button_pixels, appearance.diameterPx(LocalDensity.current.density)),
        stringResource(appearance.position.labelResource()))

/** The button above the keyboard: whether it shows, how it looks and what its gestures do. */
@Composable
internal fun OverlayButtonScreen(
    visible: Boolean,
    appearance: DictationButtonAppearance,
    onBack: () -> Unit,
    onVisibleChange: (Boolean) -> Unit,
    onAppearanceChange: (DictationButtonAppearance) -> Unit,
    menuItems: Int,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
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
                    ActionRow(Icons.Outlined.Tune, stringResource(R.string.dictation_button_appearance),
                        dictationButtonAppearanceSummary(appearance), { appearanceOpen = true })
                    SettingsDivider()
                    ActionRow(Icons.Outlined.TouchApp, stringResource(R.string.gestures_title),
                        stringResource(R.string.gestures_summary), { gesturesOpen = true })
                    SettingsDivider()
                    ActionRow(Icons.AutoMirrored.Outlined.List, stringResource(R.string.overlay_menu_title),
                        if (menuItems == 0) stringResource(R.string.overlay_menu_empty_summary)
                        else pluralStringResource(R.plurals.overlay_menu_count, menuItems, menuItems), onMenu)
                }
            }
        }
    }
    if (gesturesOpen) GesturesSheet(onDismiss = { gesturesOpen = false }, mirrorGestures = appearance.gestureDirection == -1)
    if (appearanceOpen) DictationButtonAppearanceSheet(appearance, onAppearanceChange) { appearanceOpen = false }
}
