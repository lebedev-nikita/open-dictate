@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.SmartButton
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsAccessibility
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opendictate.app.BuildConfig
import com.opendictate.app.R
import com.opendictate.app.data.MAX_DICTIONARY_LENGTH
import com.opendictate.app.data.normalizeDictionaryTerms
import com.opendictate.app.model.DictationKeys
import com.opendictate.app.model.DictationLanguage
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ModelCatalog
import com.opendictate.app.model.offered
import com.opendictate.app.model.DictationButtonPosition
import com.opendictate.app.model.DictationChoice
import com.opendictate.app.model.OnDeviceStatus
import com.opendictate.app.model.SettingsPlace
import com.opendictate.app.model.SettingsSearch
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.network.TextRoute
import com.opendictate.app.service.DictationPhase
import com.opendictate.app.service.DictationState

@Composable
internal fun SettingsScreen(
    state: MainUiState,
    dictation: DictationState,
    scrollState: ScrollState,
    maximumDisplayRefreshRate: Float,
    onHistory: () -> Unit,
    onErrorHistory: () -> Unit = {},
    onApiKey: () -> Unit,
    onMicrophone: () -> Unit,
    onAccessibility: () -> Unit,
    onAppFilter: () -> Unit,
    onHardwareButton: () -> Unit,
    onOverlayButton: () -> Unit,
    onOverlayMenu: () -> Unit = {},
    onPostProcessing: () -> Unit,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    advancedOpen: Boolean = false,
    onAdvancedOpenChange: (Boolean) -> Unit = {},
    glassSupport: GlassSupport = rememberGlassSupport(),
) {
    var setupToggled by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var replacementsOpen by rememberSaveable { mutableStateOf(false) }
    var glassTransparencyOpen by rememberSaveable { mutableStateOf(false) }
    var dictionaryOpen by rememberSaveable { mutableStateOf(false) }
    var languagesOpen by rememberSaveable { mutableStateOf(false) }
    var timeoutOpen by rememberSaveable { mutableStateOf(false) }
    var textApiOpen by rememberSaveable { mutableStateOf(false) }
    var themeMenuOpen by remember { mutableStateOf(false) }
    var languageMenuOpen by remember { mutableStateOf(false) }
    // A setting found on this screen is scrolled to and lit for a moment once the search closes.
    var revealed by remember { mutableStateOf<SettingsPlace?>(null) }
    val targets = remember { mutableMapOf<SettingsPlace, LayoutCoordinates>() }
    var listCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val searching = searchQuery.isNotBlank()
    val advancedVisible = remember { MutableTransitionState(advancedOpen) }.apply { targetState = advancedOpen }
    val replacements by viewModel.replacements.state.collectAsStateWithLifecycle()
    val syncState by viewModel.driveSync.state.collectAsStateWithLifecycle()
    val chatGPT by viewModel.chatGPT.state.collectAsStateWithLifecycle()
    // On-device dictation works without a key, which then only unlocks the OpenAI models.
    val keyReady = state.hasApiKey || state.model == TranscriptionModel.ON_DEVICE
    val onDeviceOffered = state.onDeviceSpeech.offered
    val ready = keyReady && state.microphoneGranted && state.accessibilityEnabled
    val missingSteps = listOf(keyReady, state.microphoneGranted, state.accessibilityEnabled).count { !it }
    val colors = MaterialTheme.colorScheme
    val highlight = colors.primary.copy(alpha = 0.12f)
    val density = LocalDensity.current
    val setupExpanded = setupToggled ?: !ready
    // The key shows the same status in the setup steps and in its row under Advanced.
    val keyStatus = when {
        state.hasApiKey -> R.string.api_key_saved
        keyReady -> R.string.api_key_optional_on_device
        onDeviceOffered -> R.string.api_key_needed_or_on_device
        else -> R.string.api_key_needed
    }
    fun open(place: SettingsPlace) { when (place) {
        SettingsPlace.MICROPHONE -> onMicrophone()
        SettingsPlace.ACCESSIBILITY -> onAccessibility()
        SettingsPlace.API_KEY -> onApiKey()
        SettingsPlace.LANGUAGES -> languagesOpen = true
        SettingsPlace.DICTIONARY -> { viewModel.sortPrompt(); dictionaryOpen = true }
        SettingsPlace.REPLACEMENTS -> replacementsOpen = true
        SettingsPlace.POST_PROCESSING -> onPostProcessing()
        SettingsPlace.OVERLAY_BUTTON -> onOverlayButton()
        SettingsPlace.OVERLAY_MENU -> onOverlayMenu()
        SettingsPlace.PHONE_BUTTONS -> onHardwareButton()
        SettingsPlace.APP_FILTER -> onAppFilter()
        SettingsPlace.TEXT_API -> textApiOpen = true
        SettingsPlace.TRANSCRIPTION_TIMEOUT -> timeoutOpen = true
        SettingsPlace.HISTORY -> onHistory()
        SettingsPlace.ERROR_HISTORY -> onErrorHistory()
        SettingsPlace.THEME -> themeMenuOpen = true
        SettingsPlace.APP_LANGUAGE -> languageMenuOpen = true
        SettingsPlace.DICTATION_MODEL, SettingsPlace.EXTERNAL_DICTATION, SettingsPlace.TEXT_MODEL, SettingsPlace.LIQUID_GLASS,
        SettingsPlace.CHATGPT, SettingsPlace.DRIVE_SYNC, SettingsPlace.REFRESH_MODELS, SettingsPlace.TEST_FIELD -> {
            onSearchQueryChange("")
            if (place in AdvancedPlaces) onAdvancedOpenChange(true)
            revealed = place
        }
    } }
    fun Modifier.target(place: SettingsPlace) = onPlaced { targets[place] = it }
        .drawWithContent {
            drawContent()
            if (revealed == place) drawRect(highlight)
        }
    BackHandler(enabled = searching) { onSearchQueryChange("") }
    LaunchedEffect(revealed) {
        val place = revealed ?: return@LaunchedEffect
        withFrameNanos {}
        // A row under Advanced has its place once the section has opened.
        if (place in AdvancedPlaces) snapshotFlow { advancedVisible.isIdle && advancedVisible.currentState }.first { it }
        val list = listCoordinates
        val row = targets[place]
        if (list != null && row != null && list.isAttached && row.isAttached) {
            scrollState.animateScrollTo((list.localPositionOf(row, Offset.Zero).y - with(density) { RevealMargin.toPx() }).toInt().coerceAtLeast(0))
        }
        delay(1500)
        revealed = null
    }

    Box(modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 32.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_mic_chatgpt_24), null, Modifier.size(24.dp), tint = SettingsText)
                Spacer(Modifier.width(12.dp))
                Text("OpenDictate", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                    role = Role.Button,
                    onClick = onHistory,
                    onLongClickLabel = stringResource(R.string.error_history_open),
                    onLongClick = onErrorHistory,
                ), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Article, stringResource(R.string.history_open), tint = SettingsMuted)
                }
                AppThemeSwitcher(state.theme, viewModel::selectTheme, themeMenuOpen) { themeMenuOpen = it }
                AppLanguageSwitcher(languageMenuOpen) { languageMenuOpen = it }
            }
            SettingsSyncRefresh(syncState, viewModel.driveSync::requestSync,
                Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scrollState)
                        .preferredFrameRate(if (scrollState.isScrollInProgress) maximumDisplayRefreshRate else 0f)
                        .padding(horizontal = 16.dp)
                        .onPlaced { listCoordinates = it },
                ) {
                    Spacer(Modifier.height(8.dp))
                    SettingsSearchField(searchQuery, onSearchQueryChange)
                    if (searching) {
                        SettingsSearchResults(SettingsSearch.find(settingsEntries(state), searchQuery), ::open)
                    } else {
                        Spacer(Modifier.height(16.dp))
                        SettingsGroup {
                            Surface(onClick = { setupToggled = !setupExpanded }, color = SettingsSurface) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.Tune, null, Modifier.size(24.dp), tint = colors.primary)
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        val status = when (dictation.phase) {
                                            DictationPhase.CONNECTING -> R.string.settings_connecting
                                            DictationPhase.LISTENING -> R.string.settings_listening
                                            DictationPhase.PROCESSING -> R.string.settings_processing
                                            else -> if (ready) R.string.settings_ready else R.string.settings_setup
                                        }
                                        Text(stringResource(status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            when (dictation.phase) {
                                                DictationPhase.CONNECTING, DictationPhase.LISTENING -> stringResource(R.string.settings_active_hint)
                                                DictationPhase.PROCESSING -> stringResource(R.string.settings_processing_hint)
                                                else -> if (ready) stringResource(R.string.settings_ready_hint)
                                                    else stringResource(R.string.settings_setup_steps, missingSteps)
                                            },
                                            style = MaterialTheme.typography.bodyMedium, color = SettingsMuted,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(if (setupExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = SettingsMuted)
                                }
                            }
                            AnimatedVisibility(setupExpanded) {
                                Column {
                                    SettingsDivider()
                                    SetupStepRow(Icons.Outlined.Key, state.hasApiKey, stringResource(R.string.api_key_title),
                                        stringResource(keyStatus), onApiKey)
                                    SettingsDivider()
                                    SetupStepRow(Icons.Outlined.MicNone, state.microphoneGranted, stringResource(R.string.microphone_title),
                                        stringResource(if (state.microphoneGranted) R.string.microphone_granted else R.string.microphone_usage), onMicrophone)
                                    SettingsDivider()
                                    SetupStepRow(Icons.Outlined.SettingsAccessibility, state.accessibilityEnabled, stringResource(R.string.keyboard_button_title),
                                        stringResource(if (state.accessibilityEnabled) R.string.accessibility_enabled else R.string.accessibility_enable_hint), onAccessibility)
                                }
                            }
                        }

                        SectionTitle(stringResource(R.string.settings_dictation))
                        SettingsGroup {
                            val dictationChoice = DictationChoice.selected(state.model, state.liveModelId, state.accurateModelId)
                            val onDeviceTitle = stringResource(R.string.dictation_model_on_device)
                            val choiceDescriptions = mapOf(
                                TranscriptionModel.ACCURATE to stringResource(R.string.model_accurate_description),
                                TranscriptionModel.LIVE to stringResource(R.string.model_live_description),
                                TranscriptionModel.ON_DEVICE to stringResource(R.string.model_on_device_description),
                            )
                            // The section names the setting, so the row leads with the chosen model and what it does.
                            Box(Modifier.target(SettingsPlace.DICTATION_MODEL)) {
                                OptionPicker(Icons.Outlined.GraphicEq, dictationChoice.title ?: onDeviceTitle, dictationChoice,
                                    DictationChoice.options(state.modelCatalog, onDeviceOffered, dictationChoice), viewModel::selectDictation,
                                    title = { it.title ?: onDeviceTitle }, description = { choiceDescriptions[it.mode] },
                                    summary = choiceDescriptions[dictationChoice.mode].orEmpty())
                            }
                            onDeviceProblem(state.model, state.onDeviceSpeech)?.let { problem ->
                                Text(stringResource(problem), Modifier.padding(start = SettingsRowTextStart, end = 16.dp, bottom = 16.dp),
                                    style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                            }
                            SettingsDivider()
                            ActionRow(Icons.Outlined.Language, stringResource(R.string.dictation_languages_title),
                                state.languages.summary(), { languagesOpen = true })
                            SettingsDivider()
                            ActionRow(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.settings_dictionary),
                                if (state.prompt.isBlank()) stringResource(R.string.settings_dictionary_empty)
                                else stringResource(R.string.settings_dictionary_count, state.prompt.lineSequence().count { it.isNotBlank() }),
                                { viewModel.sortPrompt(); dictionaryOpen = true })
                            SettingsDivider()
                            ActionRow(Icons.Outlined.FindReplace, stringResource(R.string.replacements_title),
                                stringResource(R.string.replacements_summary, replacements.document.rules.size), { replacementsOpen = true })
                        }

                        // The text model and what it does to dictated text. The row names the plan or the own API once one
                        // takes the requests; the key, the default, goes unnamed.
                        SectionTitle(stringResource(R.string.settings_text_processing))
                        SettingsGroup {
                            val route = state.textRoute(chatGPT.connected)
                            Box(Modifier.target(SettingsPlace.TEXT_MODEL)) {
                                InfoRow(Icons.Outlined.AutoAwesome,
                                    if (route == null) stringResource(R.string.text_model_missing)
                                    else com.opendictate.app.model.TextProcessingModel.title(state.activeTextModel),
                                    stringResource(when (route) {
                                        is TextRoute.Own -> R.string.text_model_route_own
                                        is TextRoute.ChatGPT -> R.string.text_model_route_chatgpt
                                        is TextRoute.OpenAiKey -> R.string.text_model_route_key
                                        null -> R.string.text_model_missing_hint
                                    }))
                            }
                            // Live has no final pass to post-process.
                            if (state.model.postProcesses) {
                                SettingsDivider()
                                ActionRow(Icons.Outlined.Spellcheck, stringResource(R.string.postprocessing_title),
                                    stringResource(if (state.postProcessing.enabled) R.string.postprocessing_summary_on
                                        else R.string.postprocessing_summary_off), onPostProcessing)
                            }
                        }

                        SectionTitle(stringResource(R.string.settings_button))
                        SettingsGroup {
                            ActionRow(Icons.Outlined.Keyboard, stringResource(R.string.floating_button_title),
                                stringResource(when {
                                    !state.floatingButtonVisible -> R.string.floating_button_hidden
                                    state.dictationButtonAppearance.position == DictationButtonPosition.LEFT -> R.string.floating_button_shown_left
                                    else -> R.string.floating_button_shown_right
                                }), onOverlayButton)
                            SettingsDivider()
                            // Holding the button opens the actions menu, so it sits beside it.
                            val menuItems = state.overlayMenu.items.size
                            ActionRow(Icons.AutoMirrored.Outlined.List, stringResource(R.string.overlay_menu_title),
                                if (menuItems == 0) stringResource(R.string.overlay_menu_empty_summary)
                                else pluralStringResource(R.plurals.overlay_menu_count, menuItems, menuItems), onOverlayMenu)
                            // Glass is what the button, its menu and the banner of a hidden button are all made of.
                            if (glassSupport != GlassSupport.NONE) {
                                SettingsDivider()
                                ToggleRow(Icons.Outlined.BlurOn, stringResource(R.string.liquid_glass_title),
                                    stringResource(if (state.liquidGlass && glassSupport == GlassSupport.OPAQUE) R.string.liquid_glass_blur_off
                                        else R.string.liquid_glass_subtitle), state.liquidGlass, viewModel::setLiquidGlass,
                                    modifier = Modifier.target(SettingsPlace.LIQUID_GLASS))
                                if (state.liquidGlass) {
                                    SettingsDivider()
                                    ActionRow(Icons.Outlined.Opacity, stringResource(R.string.glass_transparency_title),
                                        stringResource(R.string.glass_transparency_value, state.glassTransparency),
                                        { glassTransparencyOpen = true })
                                }
                            }
                        }

                        // What the user signs in to: the plan that takes text requests and the drive that syncs settings.
                        SectionTitle(stringResource(R.string.settings_accounts))
                        SettingsGroup {
                            Box(Modifier.target(SettingsPlace.CHATGPT)) {
                                ChatGPTSettings(viewModel, state.hasApiKey, dictation.isActive, ownApiActive = state.textApi.usable)
                            }
                            SettingsDivider()
                            Box(Modifier.target(SettingsPlace.DRIVE_SYNC)) { GoogleDriveSyncSettings() }
                        }

                        // What few users set up stays folded: other ways to start, the key, the own text API and service settings.
                        Spacer(Modifier.height(32.dp))
                        SettingsGroup {
                            Surface(onClick = { onAdvancedOpenChange(!advancedOpen) }, color = SettingsSurface, modifier = Modifier.semantics {
                                if (advancedOpen) collapse { onAdvancedOpenChange(false); true }
                                else expand { onAdvancedOpenChange(true); true }
                            }) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.MoreHoriz, null, Modifier.size(24.dp), tint = SettingsMuted)
                                    Spacer(Modifier.width(16.dp))
                                    RowCopy(stringResource(R.string.advanced_settings_title),
                                        stringResource(R.string.advanced_settings_summary), Modifier.weight(1f))
                                    Spacer(Modifier.width(8.dp))
                                    Icon(if (advancedOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = SettingsMuted)
                                }
                            }
                            AnimatedVisibility(advancedVisible) {
                                Column {
                                    SettingsDivider()
                                    ActionRow(Icons.Outlined.SmartButton, stringResource(R.string.dictation_key_title),
                                        hardwareButtonSummary(LocalContext.current.resources, state.buttonBindings), onHardwareButton)
                                    SettingsDivider()
                                    Column(Modifier.target(SettingsPlace.EXTERNAL_DICTATION)) {
                                        ExternalDictationSettings(state.externalDictationEnabled, state.externalDictationApps,
                                            viewModel::setExternalDictationEnabled, viewModel::revokeExternalDictation)
                                    }
                                    SettingsDivider()
                                    ActionRow(Icons.Outlined.Key, stringResource(R.string.api_key_title), stringResource(keyStatus), onApiKey)
                                    SettingsDivider()
                                    ActionRow(Icons.Outlined.Dns, stringResource(R.string.text_api_title), textApiSummary(state.textApi), { textApiOpen = true })
                                    SettingsDivider()
                                    ActionRow(Icons.Outlined.Timer, stringResource(R.string.transcription_timeout_title),
                                        state.transcriptionResponseTimeoutSeconds?.let { stringResource(R.string.transcription_timeout_value, it) }
                                            ?: stringResource(R.string.transcription_timeout_unlimited), { timeoutOpen = true })
                                    SettingsDivider()
                                    Surface(
                                        onClick = { viewModel.refreshModelCatalog(force = true) },
                                        modifier = Modifier.target(SettingsPlace.REFRESH_MODELS),
                                        enabled = state.hasApiKey && !state.modelsLoading,
                                        color = SettingsSurface,
                                    ) {
                                        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (state.modelsLoading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                            else Icon(Icons.Outlined.Refresh, null, Modifier.size(24.dp), tint = SettingsMuted)
                                            Spacer(Modifier.width(16.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(stringResource(R.string.settings_refresh_models), style = MaterialTheme.typography.bodyLarge)
                                                Text(stringResource(when {
                                                    state.modelsLoading -> R.string.models_loading
                                                    state.modelsError -> R.string.settings_models_retry
                                                    !state.hasApiKey -> R.string.api_key_needed
                                                    else -> R.string.settings_models_hint
                                                }), style = MaterialTheme.typography.bodySmall, color = if (state.modelsError) colors.error else SettingsMuted)
                                                if (state.newModelCount > 0 && !state.modelsLoading && !state.modelsError) {
                                                    Text(stringResource(R.string.models_new, state.newModelCount), style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val testFieldLabel = stringResource(R.string.test_field_label)
                        SectionTitle(testFieldLabel)
                        var testText by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = testText, onValueChange = { testText = it },
                            modifier = Modifier.fillMaxWidth().keepFullBoundsInView().target(SettingsPlace.TEST_FIELD)
                                .semantics { contentDescription = testFieldLabel },
                            placeholder = { Text(stringResource(R.string.test_field_placeholder)) },
                            minLines = 3, maxLines = 5, shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = SettingsSurface, focusedContainerColor = SettingsSurface,
                                unfocusedBorderColor = colors.outlineVariant),
                        )
                        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 32.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.Lock, null, Modifier.padding(top = 2.dp).size(16.dp), tint = SettingsMuted)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.privacy_note), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                        }
                        Text("OpenDictate · ${BuildConfig.VERSION_NAME}",
                            Modifier.fillMaxWidth().padding(start = 40.dp, bottom = 32.dp), style = MaterialTheme.typography.labelSmall, color = SettingsMuted)
                    }
                }
            }
        }
    }
    if (replacementsOpen) ReplacementSheet(viewModel.replacements) { replacementsOpen = false }
    if (glassTransparencyOpen) {
        GlassTransparencySheet(state.glassTransparency, state.dictationButtonAppearance, viewModel::setGlassTransparency) {
            glassTransparencyOpen = false
        }
    }
    if (languagesOpen) LanguagesSheet(state.languages, viewModel::toggleLanguage, viewModel::useAutomaticLanguageDetection) { languagesOpen = false }
    if (dictionaryOpen) DictionarySheet(state.prompt, viewModel::savePrompt, state.selectionDictionaryActionEnabled,
        viewModel::setSelectionDictionaryActionEnabled) { viewModel.sortPrompt(); dictionaryOpen = false }
    if (textApiOpen) TextApiSheet(state.textApi, state.textApiHasKey, state.textApiModels,
        onLoadModels = viewModel::loadTextApiModels, onClearModels = viewModel::clearTextApiModels,
        onSave = { api, key -> viewModel.saveTextApi(api, key); textApiOpen = false },
        onDelete = { viewModel.deleteTextApi(); textApiOpen = false },
        onDismiss = { viewModel.clearTextApiModels(); textApiOpen = false })
    if (timeoutOpen) TranscriptionTimeoutDialog(state.transcriptionResponseTimeoutSeconds,
        onDismiss = { timeoutOpen = false }, onSave = { viewModel.setTranscriptionResponseTimeout(it); timeoutOpen = false })
}

/** Room above a revealed setting, so its section title stays in view. */
private val RevealMargin = 48.dp

/** The settings on this screen that sit under Advanced, which opens to show one of them. */
private val AdvancedPlaces = setOf(SettingsPlace.EXTERNAL_DICTATION, SettingsPlace.REFRESH_MODELS)

@Composable
internal fun AppThemeSwitcher(theme: AppTheme, onSelect: (AppTheme) -> Unit, expanded: Boolean, onExpandedChange: (Boolean) -> Unit) {
    val themeLabel = stringResource(theme.titleResource())
    Box {
        IconButton(onClick = { onExpandedChange(true) }, modifier = Modifier.semantics { stateDescription = themeLabel }) {
            Icon(theme.icon(), stringResource(R.string.theme_switcher_description), tint = SettingsMuted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            AppTheme.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.titleResource())) },
                    onClick = { onExpandedChange(false); onSelect(option) },
                    leadingIcon = { Icon(option.icon(), null) },
                    trailingIcon = { if (option == theme) Icon(Icons.Outlined.Check, null) },
                    modifier = Modifier.semantics { selected = option == theme },
                )
            }
        }
    }
}

private fun AppTheme.titleResource(): Int = when (this) {
    AppTheme.SYSTEM -> R.string.theme_system
    AppTheme.LIGHT -> R.string.theme_light
    AppTheme.DARK -> R.string.theme_dark
}

private fun AppTheme.icon(): ImageVector = when (this) {
    AppTheme.SYSTEM -> Icons.Outlined.Contrast
    AppTheme.LIGHT -> Icons.Outlined.LightMode
    AppTheme.DARK -> Icons.Outlined.DarkMode
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 32.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = SettingsMuted, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = SettingsSurface, modifier = Modifier.fillMaxWidth()) {
        Column(content = content)
    }
}

@Composable
internal fun SettingsDivider(startInset: Dp = SettingsRowTextStart) {
    HorizontalDivider(Modifier.padding(start = startInset, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
}

@Composable
private fun RowCopy(title: String, subtitle: String, modifier: Modifier = Modifier, titleColor: Color = Color.Unspecified) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
        if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
    }
}

@Composable
internal fun ActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) = ActionRow(icon, title, subtitle, dimmed = false, onClick)

@Composable
private fun ActionRow(icon: ImageVector, title: String, subtitle: String, dimmed: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, color = SettingsSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
            Spacer(Modifier.width(16.dp))
            RowCopy(title, subtitle, Modifier.weight(1f), titleColor = if (dimmed) SettingsMuted else Color.Unspecified)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = SettingsMuted)
        }
    }
}

@Composable
internal fun ToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean,
    onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 72.dp).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
        Spacer(Modifier.width(16.dp))
        RowCopy(title, subtitle, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Setup steps show completion in the icon slot so pending work stands out from finished work. */
@Composable
private fun SetupStepRow(icon: ImageVector, done: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = SettingsSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (done) Icons.Outlined.CheckCircle else icon, null, Modifier.size(24.dp),
                tint = if (done) MaterialTheme.colorScheme.primary else SettingsMuted)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = if (done) SettingsMuted else SettingsText)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            }
            Spacer(Modifier.width(12.dp))
            if (!done) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = SettingsMuted)
        }
    }
}

/** The on-device choice explains a download or a missing model; ML Kit reports both. */
private fun onDeviceProblem(model: TranscriptionModel, onDevice: OnDeviceStatus?): Int? = when {
    model != TranscriptionModel.ON_DEVICE -> null
    onDevice == OnDeviceStatus.UNAVAILABLE -> R.string.model_on_device_unavailable
    onDevice == OnDeviceStatus.DOWNLOADABLE || onDevice == OnDeviceStatus.DOWNLOADING -> R.string.model_on_device_downloading
    else -> null
}

/**
 * A row that names the chosen option and opens a menu of [options], each with an optional description.
 * [summary] is the row's second line, the chosen option's title unless the label already names it.
 */
@Composable
internal fun <T> OptionPicker(icon: ImageVector, label: String, selected: T, options: List<T>, onSelect: (T) -> Unit,
    title: (T) -> String, description: @Composable (T) -> String? = { null }, summary: String = title(selected)) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, color = SettingsSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
                Spacer(Modifier.width(16.dp))
                RowCopy(label, summary, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Icon(Icons.Outlined.UnfoldMore, null, Modifier.size(20.dp), tint = SettingsMuted)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val detail = description(option)
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = if (detail == null) 0.dp else 4.dp)) {
                            Text(title(option))
                            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SettingsMuted) }
                        }
                    },
                    onClick = { onSelect(option); expanded = false },
                    leadingIcon = { if (option == selected) Icon(Icons.Outlined.Check, null) else Spacer(Modifier.size(24.dp)) })
            }
        }
    }
}

@Composable
private fun LanguagesSheet(languages: Set<DictationLanguage>, onToggle: (DictationLanguage) -> Unit, onAutomatic: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.dictation_languages_title), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.dictation_languages_subtitle), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = SettingsMuted)
            LanguageChoice(stringResource(R.string.dictation_languages_automatic), languages.isEmpty(), onAutomatic)
            HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
            DictationLanguage.entries.forEach { language ->
                LanguageChoice(language.title(), language in languages) { onToggle(language) }
            }
        }
    }
}

@Composable
private fun LanguageChoice(title: String, checked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { onClick() })
        .heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Checkbox(checked, onCheckedChange = null)
    }
}

@Composable
private fun DictionarySheet(prompt: String, onPrompt: (String) -> Unit, selectionAction: Boolean,
    onSelectionAction: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(prompt) }
    LaunchedEffect(prompt) {
        if (normalizeDictionaryTerms(value).trim() != prompt) value = prompt
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.settings_dictionary), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.dictionary_supporting), Modifier.padding(top = 8.dp, bottom = 20.dp), color = SettingsMuted)
            OutlinedTextField(value, onValueChange = {
                value = normalizeDictionaryTerms(it).take(MAX_DICTIONARY_LENGTH)
                onPrompt(value)
            }, modifier = Modifier.fillMaxWidth().keepFullBoundsInView(),
                label = { Text(stringResource(R.string.dictionary_label)) },
                placeholder = { Text(stringResource(R.string.dictionary_placeholder)) }, minLines = 5, maxLines = 10,
                shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
            Text(stringResource(R.string.settings_saved_automatically), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            // Android's selection menu is another way into this dictionary, so its switch belongs with the words.
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(selectionAction, role = Role.Switch, onValueChange = onSelectionAction)
                .heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_selection_dictionary), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.dictionary_selection_action_subtitle), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                }
                Spacer(Modifier.width(12.dp))
                Switch(selectionAction, onCheckedChange = null)
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_done))
            }
        }
    }
}

@Composable
private fun Set<DictationLanguage>.summary(): String = when (size) {
    0 -> stringResource(R.string.dictation_languages_automatic)
    1 -> first().title()
    else -> stringResource(R.string.dictation_languages_summary_count, size)
}

private fun DictationLanguage.title(): String = when (this) {
    DictationLanguage.RUSSIAN -> "Русский"
    DictationLanguage.ENGLISH -> "English"
    DictationLanguage.UKRAINIAN -> "Українська"
    DictationLanguage.GERMAN -> "Deutsch"
    DictationLanguage.FRENCH -> "Français"
    DictationLanguage.SPANISH -> "Español"
    DictationLanguage.ITALIAN -> "Italiano"
    DictationLanguage.PORTUGUESE -> "Português"
    DictationLanguage.POLISH -> "Polski"
    DictationLanguage.TURKISH -> "Türkçe"
    DictationLanguage.CHINESE -> "中文"
    DictationLanguage.JAPANESE -> "日本語"
    DictationLanguage.KOREAN -> "한국어"
    DictationLanguage.ARABIC -> "العربية"
    DictationLanguage.HINDI -> "हिन्दी"
}
