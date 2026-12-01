package com.opendictate.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsAccessibility
import androidx.compose.material.icons.outlined.SmartButton
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.SettingsEntry
import com.opendictate.app.model.SettingsPlace
import com.opendictate.app.model.SettingsPlace.*
import com.opendictate.app.model.TranscriptionModel

/**
 * Every setting the search finds, in the order the settings screen shows them. Settings on the
 * screens behind a row carry that row in their path and open its screen. A setting the screen hides
 * in the current state, such as post-processing outside the accurate mode, is left out too.
 */
@Composable
internal fun settingsEntries(state: MainUiState): List<SettingsEntry> {
    @Composable fun s(id: Int) = stringResource(id)
    val setup = s(R.string.settings_search_getting_started)
    val dictation = s(R.string.settings_dictation)
    val agent = s(R.string.agent_title)
    val start = s(R.string.settings_start)
    val overlay = s(R.string.floating_button_title)
    val phoneButtons = s(R.string.dictation_key_title)
    val textModel = s(R.string.settings_text_model)
    val advanced = s(R.string.advanced_settings_title)
    val postProcessing = s(R.string.postprocessing_title)
    val dictionary = s(R.string.settings_dictionary)
    val menu = s(R.string.overlay_menu_title)
    val agentCommands = s(R.string.agent_commands_title)
    return buildList {
        // Finished setup steps leave the screen, and the key has its row under the text model.
        if (!state.microphoneGranted) add(SettingsEntry(MICROPHONE, s(R.string.microphone_title), listOf(setup),
            "${s(R.string.settings_search_terms_microphone)} ${s(R.string.microphone_usage)}"))
        if (!state.accessibilityEnabled) add(SettingsEntry(ACCESSIBILITY, s(R.string.keyboard_button_title), listOf(setup),
            "${s(R.string.settings_search_terms_accessibility)} ${s(R.string.accessibility_enable_hint)}"))

        add(SettingsEntry(DICTATION_MODEL, s(R.string.settings_search_dictation_model), listOf(dictation), listOf(
            s(R.string.settings_search_terms_dictation_model), s(R.string.dictation_model_on_device),
            s(R.string.model_accurate_description), s(R.string.model_live_description),
            s(R.string.model_on_device_description)).joinToString(" ")))
        add(SettingsEntry(LANGUAGES, s(R.string.dictation_languages_title), listOf(dictation),
            s(R.string.dictation_languages_automatic)))
        add(SettingsEntry(DICTIONARY, dictionary, listOf(dictation),
            "${s(R.string.settings_dictionary_empty)} ${s(R.string.dictionary_supporting)}"))
        add(SettingsEntry(DICTIONARY, s(R.string.settings_selection_dictionary), listOf(dictation, dictionary),
            s(R.string.dictionary_selection_action_subtitle)))
        add(SettingsEntry(REPLACEMENTS, s(R.string.replacements_title), listOf(dictation),
            s(R.string.settings_search_terms_replacements)))
        if (state.model == TranscriptionModel.ACCURATE) {
            add(SettingsEntry(POST_PROCESSING, postProcessing, listOf(dictation)))
            val inPostProcessing = listOf(dictation, postProcessing)
            add(SettingsEntry(POST_PROCESSING, s(R.string.postprocessing_default_enabled), inPostProcessing))
            add(SettingsEntry(POST_PROCESSING, s(R.string.postprocessing_punctuation), inPostProcessing))
            add(SettingsEntry(POST_PROCESSING, s(R.string.postprocessing_values), inPostProcessing))
            add(SettingsEntry(POST_PROCESSING, s(R.string.postprocessing_value_rules), inPostProcessing))
        }

        add(SettingsEntry(AGENT, agentCommands, listOf(agent),
            "${s(R.string.settings_search_terms_agent)} ${s(R.string.agent_intro)}"))
        val inAgent = listOf(agent, agentCommands)
        add(SettingsEntry(AGENT, s(R.string.mcp_server_add), inAgent))
        add(SettingsEntry(AGENT, s(R.string.agent_model_title), inAgent))
        add(SettingsEntry(AGENT, s(R.string.agent_trigger_button), inAgent + s(R.string.agent_triggers_title)))
        add(SettingsEntry(AGENT, s(R.string.quick_tile_title), inAgent + s(R.string.agent_triggers_title),
            s(R.string.quick_tile_hint)))
        add(SettingsEntry(AGENT, s(R.string.assistant_title), inAgent + s(R.string.agent_triggers_title)))
        add(SettingsEntry(AGENT, s(R.string.mcp_try_title), inAgent))

        add(SettingsEntry(OVERLAY_BUTTON, overlay, listOf(start), s(R.string.settings_search_terms_overlay)))
        add(SettingsEntry(OVERLAY_BUTTON, s(R.string.floating_button_show), listOf(start, overlay),
            s(R.string.floating_button_subtitle)))
        add(SettingsEntry(OVERLAY_BUTTON, s(R.string.dictation_button_appearance), listOf(start, overlay),
            "${s(R.string.dictation_button_size)} ${s(R.string.dictation_button_position)}"))
        add(SettingsEntry(OVERLAY_BUTTON, s(R.string.gestures_title), listOf(start, overlay), s(R.string.gestures_summary)))
        add(SettingsEntry(PHONE_BUTTONS, phoneButtons, listOf(start),
            "${s(R.string.settings_search_terms_phone_buttons)} ${s(R.string.phone_buttons_intro)}"))
        add(SettingsEntry(PHONE_BUTTONS, s(R.string.button_action_menu), listOf(start, phoneButtons),
            s(R.string.button_gesture_menu_hint)))
        if (state.buttonBindings.bindings.any { it.gesture == ButtonGesture.DOUBLE_PRESS }) {
            add(SettingsEntry(PHONE_BUTTONS, s(R.string.double_press_window_title), listOf(start, phoneButtons),
                s(R.string.double_press_window_hint)))
        }
        add(SettingsEntry(OVERLAY_MENU, menu, listOf(start),
            "${s(R.string.settings_search_terms_overlay_menu)} ${s(R.string.overlay_menu_intro)}"))
        val inMenu = listOf(start, menu)
        add(SettingsEntry(OVERLAY_MENU, s(R.string.overlay_edit_text), inMenu, s(R.string.overlay_menu_with_text)))
        add(SettingsEntry(OVERLAY_MENU, s(R.string.overlay_menu_new_prompt), inMenu,
            "${s(R.string.overlay_menu_new_prompt_hint)} ${s(R.string.overlay_menu_prompt_instruction)}"))
        add(SettingsEntry(APP_FILTER, s(R.string.app_filter_title), listOf(start), s(R.string.settings_search_terms_app_filter)))
        add(SettingsEntry(EXTERNAL_DICTATION, s(R.string.external_dictation_title), listOf(start),
            s(R.string.external_dictation_subtitle)))

        add(SettingsEntry(TEXT_MODEL, textModel, listOf(textModel), s(R.string.settings_search_terms_text_model)))
        add(SettingsEntry(API_KEY, s(R.string.api_key_title), listOf(textModel),
            "${s(R.string.settings_search_terms_api_key)} ${s(R.string.api_key_dialog_description)}"))
        add(SettingsEntry(CHATGPT, "ChatGPT", listOf(textModel),
            "${s(R.string.settings_search_terms_chatgpt)} ${s(R.string.chatgpt_text_hint)}"))
        add(SettingsEntry(TEXT_API, s(R.string.text_api_title), listOf(textModel), s(R.string.settings_search_terms_text_api)))

        add(SettingsEntry(DRIVE_SYNC, s(R.string.drive_sync_hint), listOf(advanced), s(R.string.settings_search_terms_drive)))
        add(SettingsEntry(TRANSCRIPTION_TIMEOUT, s(R.string.transcription_timeout_title), listOf(advanced),
            "${s(R.string.settings_search_terms_timeout)} ${s(R.string.transcription_timeout_explanation)}"))
        add(SettingsEntry(REFRESH_MODELS, s(R.string.settings_refresh_models), listOf(advanced), s(R.string.settings_models_hint)))
        add(SettingsEntry(TEST_FIELD, s(R.string.test_field_label)))

        add(SettingsEntry(HISTORY, s(R.string.history_title), terms = s(R.string.settings_search_terms_history)))
        add(SettingsEntry(ERROR_HISTORY, s(R.string.error_history_title), terms = s(R.string.settings_search_terms_errors)))
        add(SettingsEntry(THEME, s(R.string.settings_search_theme), terms = listOf(s(R.string.settings_search_terms_theme),
            s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)).joinToString(" ")))
        add(SettingsEntry(APP_LANGUAGE, s(R.string.settings_search_language), terms = listOf(s(R.string.language_system),
            s(R.string.language_russian), s(R.string.language_english), "English Русский").joinToString(" ")))
    }
}

/** A pill above the settings that narrows them to the ones whose words the user types. */
@Composable
internal fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val placeholder = stringResource(R.string.settings_search_placeholder)
    val focusManager = LocalFocusManager.current
    Surface(shape = RoundedCornerShape(28.dp), color = SettingsSurface, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, Modifier.size(24.dp), tint = SettingsMuted)
            Spacer(Modifier.width(16.dp))
            BasicTextField(query, onQueryChange,
                Modifier.weight(1f).keepFullBoundsInView().semantics { contentDescription = placeholder },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = SettingsText),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = SettingsMuted)
                        field()
                    }
                })
            if (query.isEmpty()) Spacer(Modifier.size(48.dp))
            else IconButton(onClick = { onQueryChange("") }) {
                Icon(Icons.Outlined.Close, stringResource(R.string.settings_search_clear), tint = SettingsMuted)
            }
        }
    }
}

/** The settings that match: each names where it lives, and a tap goes there. */
@Composable
internal fun SettingsSearchResults(results: List<SettingsEntry>, onOpen: (SettingsPlace) -> Unit) {
    val focusManager = LocalFocusManager.current
    Spacer(Modifier.size(16.dp))
    if (results.isEmpty()) {
        Text(stringResource(R.string.settings_search_empty), Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
        return
    }
    SettingsGroup {
        results.forEachIndexed { index, entry ->
            if (index > 0) SettingsDivider()
            // The two nearest levels fit one line; search still reads the whole path.
            ActionRow(entry.place.icon(), entry.title, entry.path.takeLast(2).joinToString(" › ")) {
                focusManager.clearFocus()
                onOpen(entry.place)
            }
        }
    }
}

private fun SettingsPlace.icon(): ImageVector = when (this) {
    MICROPHONE -> Icons.Outlined.MicNone
    ACCESSIBILITY -> Icons.Outlined.SettingsAccessibility
    DICTATION_MODEL -> Icons.Outlined.GraphicEq
    LANGUAGES -> Icons.Outlined.Language
    DICTIONARY -> Icons.AutoMirrored.Outlined.MenuBook
    REPLACEMENTS -> Icons.Outlined.FindReplace
    POST_PROCESSING -> Icons.Outlined.Spellcheck
    AGENT -> Icons.Outlined.SmartToy
    OVERLAY_BUTTON -> Icons.Outlined.Keyboard
    OVERLAY_MENU -> Icons.AutoMirrored.Outlined.List
    PHONE_BUTTONS -> Icons.Outlined.SmartButton
    APP_FILTER -> Icons.Outlined.VisibilityOff
    EXTERNAL_DICTATION -> Icons.Outlined.RecordVoiceOver
    TEXT_MODEL -> Icons.Outlined.AutoAwesome
    API_KEY -> Icons.Outlined.Key
    CHATGPT -> Icons.Outlined.AutoAwesome
    TEXT_API -> Icons.Outlined.Dns
    DRIVE_SYNC -> Icons.Outlined.CloudSync
    TRANSCRIPTION_TIMEOUT -> Icons.Outlined.Timer
    REFRESH_MODELS -> Icons.Outlined.Refresh
    TEST_FIELD -> Icons.Outlined.EditNote
    HISTORY -> Icons.Outlined.Article
    ERROR_HISTORY -> Icons.Outlined.ErrorOutline
    THEME -> Icons.Outlined.Contrast
    APP_LANGUAGE -> Icons.Outlined.Translate
}
