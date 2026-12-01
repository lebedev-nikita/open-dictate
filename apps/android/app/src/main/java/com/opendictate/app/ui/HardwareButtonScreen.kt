@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.opendictate.app.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SmartButton
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opendictate.app.R
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DoublePressWindow
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.service.LogButton
import com.opendictate.app.service.SystemTriggers

/** The one-line summary of the bound phone buttons for the settings list. */
internal fun hardwareButtonSummary(resources: Resources, bindings: ButtonBindings): String {
    val count = bindings.bindings.size
    return if (count == 0) resources.getString(R.string.phone_buttons_none)
    else resources.getQuantityString(R.plurals.phone_buttons_summary, count, count)
}

private fun ButtonAction.icon(): ImageVector = when (this) {
    ButtonAction.DICTATION -> Icons.Outlined.Mic
    ButtonAction.ALTERNATE_DICTATION -> Icons.Outlined.RecordVoiceOver
    ButtonAction.VOICE_EDIT -> Icons.Outlined.EditNote
    ButtonAction.AGENT_COMMAND -> Icons.Outlined.SmartToy
    ButtonAction.MENU -> Icons.Outlined.MoreHoriz
}

/**
 * Every action a phone button can run, each with the button and gesture that runs it. A button
 * Android hides from apps can be bound only after log access was granted through adb; nothing else
 * on the screen mentions the log until such a button is bound.
 */
@Composable
internal fun HardwareButtonScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onBind: (ButtonAction, PhoneButton, ButtonGesture) -> Unit,
    onUnbind: (ButtonAction) -> Unit,
    onRenameLogButton: (PhoneButton.Log, String) -> Unit,
    onRemoveButton: (PhoneButton) -> Unit,
    onAgent: () -> Unit,
    onDoublePressWindow: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var openAction by rememberSaveable { mutableStateOf<ButtonAction?>(null) }
    var openHidden by remember { mutableStateOf<PhoneButton.Log?>(null) }
    val logStatus by LogButton.status.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val bindings = state.buttonBindings
    val commands = state.mcpServers.any { it.activeTools.isNotEmpty() }
    val postProcessing = state.postProcessing.forMode(state.model).enabled
    val hiddenButtons = bindings.buttons.filterIsInstance<PhoneButton.Log>()

    Box(modifier.fillMaxSize().background(SettingsCanvas).statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            ScreenHeader(stringResource(R.string.dictation_key_title), onBack)
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(if (state.logButtonPermitted) R.string.phone_buttons_intro_any else R.string.phone_buttons_intro),
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    ButtonAction.entries.forEachIndexed { index, action ->
                        if (index > 0) SettingsDivider()
                        val binding = bindings.forAction(action)
                        ActionRow(action.icon(), stringResource(action.labelRes(postProcessing)), when {
                            action == ButtonAction.AGENT_COMMAND && !commands -> stringResource(R.string.agent_command_needs_server)
                            binding == null -> stringResource(R.string.dictation_key_none)
                            else -> stringResource(R.string.phone_button_binding, phoneButtonName(resources, binding.button, bindings),
                                stringResource(binding.gesture.labelRes()))
                        }) { openAction = action }
                    }
                }
                if (bindings.bindings.any { it.gesture == ButtonGesture.DOUBLE_PRESS }) {
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup { DoublePressWindowSetting(state.doublePressWindowMs, onDoublePressWindow) }
                }
                if (hiddenButtons.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.phone_buttons_hidden_title))
                    SettingsGroup {
                        hiddenButtons.forEachIndexed { index, button ->
                            if (index > 0) SettingsDivider()
                            ActionRow(Icons.Outlined.SmartButton, phoneButtonName(resources, button, bindings),
                                if (logStatus == LogButton.Status.ACTIVE) stringResource(R.string.hardware_button_log_active, button.signature.tag)
                                else stringResource(R.string.log_button_needs_access)) { openHidden = button }
                        }
                    }
                }
            }
        }
    }
    openHidden?.takeIf { it in bindings.buttons }?.let { button ->
        HiddenButtonDialog(
            name = phoneButtonName(resources, button, bindings),
            defaultName = phoneButtonName(resources, button, bindings.rename(button, "")),
            customName = bindings.nameOf(button).orEmpty(),
            tag = button.signature.tag,
            onSave = { name ->
                onRenameLogButton(button, name)
                openHidden = null
            },
            onRemove = {
                onRemoveButton(button)
                openHidden = null
            },
            onDismiss = { openHidden = null },
        )
    }
    openAction?.let { action ->
        ActionBindingSheet(
            action = action,
            title = stringResource(action.labelRes(postProcessing)),
            state = state,
            commandsAvailable = commands,
            onBind = { button, gesture -> onBind(action, button, gesture) },
            onUnbind = { onUnbind(action) },
            onAgent = {
                openAction = null
                onAgent()
            },
            onDismiss = { openAction = null },
        )
    }
}

/** The longest pause between the presses of a double press, saved as the slider moves. */
@Composable
private fun DoublePressWindowSetting(windowMs: Long, onChange: (Long) -> Unit) {
    val title = stringResource(R.string.double_press_window_title)
    val value = stringResource(R.string.double_press_window_value, windowMs.toInt())
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Timer, null, Modifier.size(24.dp), tint = SettingsMuted)
            Spacer(Modifier.width(16.dp))
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(12.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
        }
        Slider(
            value = windowMs.toFloat(),
            onValueChange = { onChange(DoublePressWindow.snap(it)) },
            valueRange = DoublePressWindow.MIN_MS.toFloat()..DoublePressWindow.MAX_MS.toFloat(),
            steps = DoublePressWindow.STEPS,
            modifier = Modifier.fillMaxWidth().padding(start = SettingsRowTextStart - 16.dp).semantics {
                contentDescription = title
                stateDescription = value
            },
        )
        Text(stringResource(R.string.double_press_window_hint), Modifier.padding(start = SettingsRowTextStart - 16.dp),
            style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
    }
}

/** Chooses the button and the gesture that run one action. Each choice is saved at once. */
@Composable
internal fun ActionBindingSheet(
    action: ButtonAction,
    title: String,
    state: MainUiState,
    commandsAvailable: Boolean,
    onBind: (PhoneButton, ButtonGesture) -> Unit,
    onUnbind: () -> Unit,
    onAgent: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsSurface,
    ) {
        ActionBinding(action, title, state, commandsAvailable, onBind, onUnbind, onAgent, onDismiss)
    }
}

/**
 * What [ActionBindingSheet] shows. Only what works on this phone can be chosen: the fingerprint
 * sensor is offered where it reports swipes, and Android's accessibility shortcut opens its setup
 * until the user has turned it on in Android's settings, then is chosen for them.
 */
@Composable
internal fun ActionBinding(
    action: ButtonAction,
    title: String,
    state: MainUiState,
    commandsAvailable: Boolean,
    onBind: (PhoneButton, ButtonGesture) -> Unit,
    onUnbind: () -> Unit,
    onAgent: () -> Unit,
    onDismiss: () -> Unit,
) {
    val resources = LocalContext.current.resources
    val bindings = state.buttonBindings
    val binding = bindings.forAction(action)
    // A button whose gestures are all taken stays chosen here without being saved.
    var unsavedButton by remember { mutableStateOf<PhoneButton?>(null) }
    var bindOpen by remember { mutableStateOf(false) }
    var shortcutSetupOpen by rememberSaveable { mutableStateOf(false) }
    val button = unsavedButton ?: binding?.button
    val context = LocalContext.current
    val fingerprintAvailable by SystemTriggers.fingerprintAvailable.collectAsStateWithLifecycle()
    val shortcutEnabled = state.accessibilityShortcutEnabled
    val postProcessing = state.postProcessing.forMode(state.model).enabled
    val actionNames = ButtonAction.entries.associateWith { stringResource(it.labelRes(postProcessing)) }
    val choose: (PhoneButton) -> Unit = { chosen ->
        val gesture = bindings.freeGesture(action, chosen, binding?.gesture)
        if (gesture == null) {
            unsavedButton = chosen
        } else {
            unsavedButton = null
            onBind(chosen, gesture)
        }
    }
    val currentChoose by rememberUpdatedState(choose)
    // The user set the shortcut up to use it here, so it is chosen once they return with it on.
    LaunchedEffect(shortcutEnabled) {
        if (shortcutEnabled && shortcutSetupOpen) {
            shortcutSetupOpen = false
            currentChoose(PhoneButton.AccessibilityShortcut)
        }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel), tint = SettingsMuted)
            }
        }
        if (action == ButtonAction.AGENT_COMMAND && !commandsAvailable) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.agent_command_needs_server_hint), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
            TextButton(onAgent, Modifier.padding(start = 0.dp)) { Text(stringResource(R.string.agent_title)) }
        }
        SheetLabel(stringResource(R.string.phone_button_label))
        // Phone buttons come first; Android's own triggers are an alternative below them.
        Column(Modifier.selectableGroup()) {
            (bindings.buttons + listOfNotNull(button)).filterNot { it.isSystemTrigger }.distinct().forEach { known ->
                ButtonChoiceRow(phoneButtonName(resources, known, bindings), known == button) { choose(known) }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(false, role = Role.Button) { bindOpen = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Add, null, Modifier.padding(end = 12.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.phone_button_bind_new), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        SheetLabel(stringResource(R.string.system_triggers_label))
        Column(Modifier.selectableGroup()) {
            ButtonChoiceRow(
                name = phoneButtonName(resources, PhoneButton.AccessibilityShortcut, bindings),
                selected = button == PhoneButton.AccessibilityShortcut,
                note = stringResource(if (shortcutEnabled) R.string.accessibility_shortcut_kinds else R.string.accessibility_shortcut_off),
                onSetup = if (shortcutEnabled) null else ({ shortcutSetupOpen = true }),
            ) { choose(PhoneButton.AccessibilityShortcut) }
            // A sensor that cannot report swipes stays only where it is already chosen, to be replaced.
            if (state.fingerprintSwipes || button == PhoneButton.FingerprintSensor) {
                ButtonChoiceRow(phoneButtonName(resources, PhoneButton.FingerprintSensor, bindings),
                    button == PhoneButton.FingerprintSensor) { choose(PhoneButton.FingerprintSensor) }
            }
        }
        if (button != null) {
            val taken = bindings.takenGestures(button, action)
            val selected = binding?.gesture?.takeIf { binding.button == button }
            SheetLabel(stringResource(R.string.button_gesture_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonGesture.entries.filter { it in button.gestures }.forEach { gesture ->
                    val isSelected = gesture == selected
                    FilterChip(
                        selected = isSelected,
                        onClick = { onBind(button, gesture); unsavedButton = null },
                        label = { Text(stringResource(gesture.labelRes()), maxLines = 1) },
                        enabled = gesture !in taken,
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Outlined.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                        } else {
                            null
                        },
                    )
                }
            }
            val notes = buildList {
                when {
                    // The menu stays open until it is used, so no gesture finishes it.
                    selected != null && action == ButtonAction.MENU -> add(stringResource(R.string.button_gesture_menu_hint))
                    selected == ButtonGesture.HOLD -> add(stringResource(R.string.button_gesture_hold_hint))
                    selected == ButtonGesture.PRESS || selected == ButtonGesture.DOUBLE_PRESS ->
                        add(stringResource(R.string.button_gesture_toggle_hint))
                    selected in ButtonGesture.SWIPES -> add(stringResource(R.string.button_gesture_swipe_hint))
                    selected == null && taken.keys.containsAll(button.gestures) -> add(stringResource(R.string.button_gesture_all_taken))
                }
                taken.forEach { (gesture, other) ->
                    add(stringResource(R.string.button_gesture_taken, stringResource(gesture.labelRes()), actionNames.getValue(other)))
                }
                when {
                    button.keepsShortPress -> add(stringResource(R.string.button_gesture_volume_hold))
                    button == PhoneButton.FingerprintSensor -> {
                        if (!state.fingerprintSwipes || fingerprintAvailable == false) add(stringResource(R.string.fingerprint_gestures_unavailable))
                        add(stringResource(R.string.fingerprint_gestures_system))
                    }
                    button == PhoneButton.AccessibilityShortcut -> add(stringResource(
                        if (shortcutEnabled) R.string.accessibility_shortcut_enabled_hint
                        else R.string.accessibility_shortcut_setup_hint))
                    ButtonGesture.HOLD !in button.gestures -> add(stringResource(R.string.button_gesture_no_release))
                }
            }
            notes.forEach { note ->
                Spacer(Modifier.height(6.dp))
                Text(note, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            }
            if (button == PhoneButton.AccessibilityShortcut) {
                // Once on, Android's settings are where its button, gesture or keys are changed.
                if (shortcutEnabled) {
                    TextButton({ context.startActivity(SystemTriggers.accessibilitySettingsIntent(context)) }) {
                        Text(stringResource(R.string.accessibility_shortcut_open_settings))
                    }
                } else {
                    TextButton({ shortcutSetupOpen = true }) { Text(stringResource(R.string.accessibility_shortcut_setup_how)) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (binding != null) {
                TextButton({
                    unsavedButton = null
                    onUnbind()
                }) { Text(stringResource(R.string.dictation_key_clear)) }
            }
            Button(onDismiss) { Text(stringResource(R.string.settings_done)) }
        }
    }
    if (bindOpen) {
        ButtonBindSheet(
            accessibilityEnabled = state.accessibilityEnabled,
            logPermitted = state.logButtonPermitted,
            bindings = bindings,
            actionNames = actionNames,
            doublePressWindowMs = state.doublePressWindowMs,
            onBound = choose,
        ) { bindOpen = false }
    }
    if (shortcutSetupOpen && !shortcutEnabled) AccessibilityShortcutSetupSheet { shortcutSetupOpen = false }
}

/**
 * One button to choose. While [onSetup] is given, the button cannot be chosen yet: the row opens
 * what turns it on instead.
 */
@Composable
private fun ButtonChoiceRow(name: String, selected: Boolean, note: String? = null, onSetup: (() -> Unit)? = null, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (onSetup == null) Modifier.selectable(selected, role = Role.RadioButton, onClick = onChoose)
                else Modifier.clickable(role = Role.Button, onClick = onSetup))
            .padding(vertical = if (note == null) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, Modifier.padding(end = 12.dp), enabled = onSetup == null)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
        if (onSetup != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 12.dp).size(20.dp), tint = SettingsMuted)
    }
}

/**
 * How to turn on Android's accessibility shortcut for OpenDictate, which only the user can do, in
 * Android's settings. The caller closes the sheet when they return with the shortcut service on.
 */
@Composable
private fun AccessibilityShortcutSetupSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsSurface,
    ) {
        AccessibilityShortcutSetup(onDismiss)
    }
}

/** What [AccessibilityShortcutSetupSheet] shows: what the shortcut is and the steps in Android's settings. */
@Composable
internal fun AccessibilityShortcutSetup(onDismiss: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.phone_button_accessibility_shortcut), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel), tint = SettingsMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.accessibility_shortcut_setup_intro), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
        Spacer(Modifier.height(8.dp))
        SetupStep(1, stringResource(R.string.accessibility_shortcut_step_choose), stringResource(R.string.accessibility_shortcut_step_choose_hint))
        SettingsDivider(startInset = 42.dp)
        SetupStep(2, stringResource(R.string.accessibility_shortcut_step_enable), stringResource(R.string.accessibility_shortcut_step_enable_hint))
        SettingsDivider(startInset = 42.dp)
        SetupStep(3, stringResource(R.string.accessibility_shortcut_step_kind), stringResource(R.string.accessibility_shortcut_kinds))
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) }
            Button({ context.startActivity(SystemTriggers.accessibilitySettingsIntent(context)) }) {
                Text(stringResource(R.string.accessibility_shortcut_setup_open))
            }
        }
    }
}

/** A step the user takes in Android's settings, where the app cannot see how far they are. */
@Composable
private fun SetupStep(number: Int, title: String, note: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(SettingsInset), contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = SettingsText)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
    }
}

/**
 * Names a button found in the log, which Android leaves unnamed, or removes it with its actions.
 * An empty name brings back [defaultName], shown as the placeholder.
 */
@Composable
private fun HiddenButtonDialog(
    name: String,
    defaultName: String,
    customName: String,
    tag: String,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(customName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.replace('\n', ' ').take(ButtonBindings.MAX_NAME_LENGTH) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.phone_button_name_label)) },
                    placeholder = { Text(defaultName) },
                    supportingText = { Text(stringResource(R.string.phone_button_log_tag, tag)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(value) }),
                )
                TextButton(onClick = onRemove) {
                    Text(stringResource(R.string.phone_button_remove), color = SettingsSecondary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(value) },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsText, contentColor = SettingsCanvas),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        containerColor = SettingsSurface,
        titleContentColor = SettingsText,
        textContentColor = SettingsMuted,
    )
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, Modifier.padding(top = 20.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = SettingsMuted)
}

/** A settings row that only informs: same measures as an action row, without a chevron or a click. */
@Composable
internal fun InfoRow(icon: ImageVector, title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
    }
}

@Composable
internal fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.app_filter_back)) }
        Spacer(Modifier.width(8.dp))
        Text(title, color = SettingsText, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    }
}
