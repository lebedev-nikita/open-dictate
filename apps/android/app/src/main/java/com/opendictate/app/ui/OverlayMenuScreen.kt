@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.opendictate.app.R
import com.opendictate.app.model.MenuAction
import com.opendictate.app.model.MenuItem
import com.opendictate.app.model.MenuPlacement
import com.opendictate.app.model.OverlayMenu
import com.opendictate.app.model.PromptKind

/**
 * The actions menu, which holding the button above the keyboard or a phone button opens: the lines
 * it holds, in order, and what can be added. Actions removed here return in the add list; the
 * user's own requests, for the text model or the agent, are edited and deleted in their sheet.
 * Each of the agent's lines says whether it shows in a field, without one, or in both.
 */
@Composable
internal fun OverlayMenuScreen(
    menu: OverlayMenu,
    primaryPostProcessing: Boolean,
    hasTextModel: Boolean,
    agentAvailable: Boolean,
    onBack: () -> Unit,
    onAdd: (MenuAction) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onPlace: (key: String, MenuPlacement) -> Unit,
    onSavePrompt: (id: String?, title: String, instruction: String, kind: PromptKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The request open in the sheet: its id, a new one's NEW_PROMPT marker with its kind, or null when the sheet is closed.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Box(modifier.fillMaxSize().background(SettingsCanvas).statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            ScreenHeader(stringResource(R.string.overlay_menu_title), onBack)
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.overlay_menu_intro), Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
                if (menu.items.isEmpty()) {
                    Text(stringResource(R.string.overlay_menu_empty), Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
                        style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
                } else {
                    SettingsGroup {
                        ReorderableItems(menu.items, onMove) { item, index, handle ->
                            MenuItemRow(item, primaryPostProcessing, hasTextModel, agentAvailable, handle,
                                onRemove = { onRemove(item.key) },
                                onPlace = { onPlace(item.key, it) },
                                onEdit = (item as? MenuItem.Prompt)?.let { { editing = it.id } })
                            if (index < menu.items.lastIndex) SettingsDivider()
                        }
                    }
                    if (menu.items.size > 1) {
                        Text(stringResource(R.string.overlay_menu_order_hint), Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
                            style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                    }
                }
                SectionTitle(stringResource(R.string.overlay_menu_add_title))
                SettingsGroup {
                    menu.removedActions.forEach { action ->
                        val title = actionTitle(action, primaryPostProcessing)
                        AddRow(painterResource(action.iconResource()), title, actionCondition(action, hasTextModel),
                            stringResource(R.string.overlay_menu_add_item, title)) { onAdd(action) }
                        SettingsDivider()
                    }
                    val newPrompt = stringResource(R.string.overlay_menu_new_prompt)
                    AddRow(painterResource(R.drawable.ic_edit_note_24), newPrompt,
                        stringResource(if (hasTextModel) R.string.overlay_menu_new_prompt_hint else R.string.text_model_needs_key),
                        stringResource(R.string.overlay_menu_add_item, newPrompt)) { editing = NEW_PROMPT + PromptKind.TEXT.id }
                    SettingsDivider()
                    val newAgentPrompt = stringResource(R.string.overlay_menu_new_agent_prompt)
                    AddRow(painterResource(R.drawable.ic_agent_command_24), newAgentPrompt,
                        stringResource(if (agentAvailable) R.string.overlay_menu_new_agent_prompt_hint else R.string.agent_command_needs_server),
                        stringResource(R.string.overlay_menu_add_item, newAgentPrompt)) { editing = NEW_PROMPT + PromptKind.AGENT.id }
                }
            }
        }
    }
    val editingId = editing
    val prompt = menu.items.filterIsInstance<MenuItem.Prompt>().firstOrNull { it.id == editingId }
    val newKind = editingId?.takeIf { prompt == null && it.startsWith(NEW_PROMPT) }?.removePrefix(NEW_PROMPT)?.let(PromptKind::fromId)
    val kind = prompt?.kind ?: newKind
    if (kind != null) {
        ModalBottomSheet(onDismissRequest = { editing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SettingsSurface) {
            MenuPromptEditor(prompt, kind,
                onSave = { title, instruction -> onSavePrompt(prompt?.id, title, instruction, kind); editing = null },
                onDelete = prompt?.let { { onRemove(it.key); editing = null } },
                onDismiss = { editing = null })
        }
    }
}

/** Starts the sheet's key for a request not saved yet; the kind's id follows it. Stored ids are UUIDs, never this. */
private const val NEW_PROMPT = "new:"

/** Fields of a request of [kind]; the sheet that holds it is drawn around this content. */
@Composable
internal fun MenuPromptEditor(
    prompt: MenuItem.Prompt?,
    kind: PromptKind,
    onSave: (title: String, instruction: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable(prompt?.id) { mutableStateOf(prompt?.title.orEmpty()) }
    var instruction by rememberSaveable(prompt?.id) { mutableStateOf(prompt?.instruction.orEmpty()) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(when (kind) {
                PromptKind.TEXT -> R.string.overlay_menu_prompt_editor_title
                PromptKind.AGENT -> R.string.overlay_menu_agent_prompt_editor_title
            }), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel), tint = SettingsMuted) }
        }
        Text(stringResource(when (kind) {
            PromptKind.TEXT -> R.string.overlay_menu_prompt_editor_hint
            PromptKind.AGENT -> R.string.overlay_menu_agent_prompt_editor_hint
        }), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
        OutlinedTextField(title, { title = it.take(OverlayMenu.MAX_TITLE_CHARS) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.overlay_menu_prompt_name)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        OutlinedTextField(instruction, { instruction = it.take(OverlayMenu.MAX_INSTRUCTION_CHARS) }, Modifier.fillMaxWidth(),
            minLines = 3, maxLines = 8,
            label = { Text(stringResource(when (kind) {
                PromptKind.TEXT -> R.string.overlay_menu_prompt_instruction
                PromptKind.AGENT -> R.string.overlay_menu_agent_prompt_instruction
            })) },
            placeholder = { Text(stringResource(when (kind) {
                PromptKind.TEXT -> R.string.overlay_menu_prompt_instruction_example
                PromptKind.AGENT -> R.string.overlay_menu_agent_prompt_instruction_example
            })) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { onSave(title, instruction) }, enabled = title.isNotBlank() && instruction.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
            if (onDelete != null) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.overlay_menu_prompt_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * Lines that the user reorders by dragging a handle: the dragged line follows the finger and
 * changes places with a neighbour once past half of it. The new order is saved when the finger
 * lifts. Screen readers move a line with its actions instead.
 */
@Composable
private fun ReorderableItems(
    items: List<MenuItem>,
    onMove: (Int, Int) -> Unit,
    row: @Composable (item: MenuItem, index: Int, handle: @Composable (description: String) -> Unit) -> Unit,
) {
    val order = remember { mutableStateListOf<MenuItem>().apply { addAll(items) } }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<String, Int>() }
    val currentItems by rememberUpdatedState(items)
    val currentOnMove by rememberUpdatedState(onMove)
    LaunchedEffect(items) {
        if (dragged == null) { order.clear(); order.addAll(items) }
    }
    fun finish() {
        val key = dragged ?: return
        val from = currentItems.indexOfFirst { it.key == key }
        val to = order.indexOfFirst { it.key == key }
        dragged = null
        offset = 0f
        if (from >= 0 && to >= 0 && from != to) currentOnMove(from, to)
    }
    val up = stringResource(R.string.overlay_menu_move_up)
    val down = stringResource(R.string.overlay_menu_move_down)
    Column {
        order.forEachIndexed { index, item ->
            key(item.key) {
                val isDragged = dragged == item.key
                val drag = Modifier.pointerInput(item.key) {
                    detectDragGestures(
                        onDragStart = { dragged = item.key; offset = 0f },
                        onDragEnd = ::finish,
                        onDragCancel = ::finish,
                    ) { change, amount ->
                        change.consume()
                        offset += amount.y
                        val at = order.indexOfFirst { it.key == item.key }
                        if (offset > 0 && at < order.lastIndex) {
                            val next = heights[order[at + 1].key] ?: return@detectDragGestures
                            if (offset > next / 2f) { order.add(at + 1, order.removeAt(at)); offset -= next }
                        } else if (offset < 0 && at > 0) {
                            val previous = heights[order[at - 1].key] ?: return@detectDragGestures
                            if (-offset > previous / 2f) { order.add(at - 1, order.removeAt(at)); offset += previous }
                        }
                    }
                }
                Column(Modifier.onSizeChanged { heights[item.key] = it.height }
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer { translationY = if (isDragged) offset else 0f }
                    .then(if (isDragged) Modifier.shadow(6.dp).background(SettingsSurface) else Modifier)
                    .semantics {
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(up) { currentOnMove(index, index - 1); true })
                            if (index < order.lastIndex) add(CustomAccessibilityAction(down) { currentOnMove(index, index + 1); true })
                        }
                    }) {
                    row(item, index) { description ->
                        Box(drag.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.DragHandle, description, tint = SettingsMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItemRow(
    item: MenuItem,
    primaryPostProcessing: Boolean,
    hasTextModel: Boolean,
    agentAvailable: Boolean,
    handle: @Composable (description: String) -> Unit,
    onRemove: () -> Unit,
    onPlace: (MenuPlacement) -> Unit,
    onEdit: (() -> Unit)?,
) {
    val (icon, title, subtitle) = when (item) {
        is MenuItem.Action -> Triple(painterResource(item.action.iconResource()), actionTitle(item.action, primaryPostProcessing),
            actionCondition(item.action, hasTextModel))
        is MenuItem.Prompt -> when (item.kind) {
            PromptKind.TEXT -> Triple(painterResource(R.drawable.ic_edit_note_24), item.title,
                if (hasTextModel) item.instruction else stringResource(R.string.text_model_needs_key))
            PromptKind.AGENT -> Triple(painterResource(R.drawable.ic_agent_command_24), item.title, when {
                !agentAvailable -> stringResource(R.string.agent_command_needs_server)
                !hasTextModel -> stringResource(R.string.text_model_needs_key)
                else -> item.instruction
            })
        }
    }
    Row(Modifier.fillMaxWidth().then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
        .heightIn(min = 64.dp).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = SettingsText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SettingsMuted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.isAgent) PlacementChoice(item.placement, title, onPlace)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.overlay_menu_remove_item, title), tint = SettingsMuted)
        }
        handle(stringResource(R.string.overlay_menu_reorder, title))
    }
}

/** Where the agent's line shows, chosen from a short list under its name. */
@Composable
private fun PlacementChoice(placement: MenuPlacement, title: String, onPlace: (MenuPlacement) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = placementLabel(placement)
    val description = stringResource(R.string.overlay_menu_placement_description, title, label)
    Box(Modifier.padding(top = 6.dp)) {
        Surface(onClick = { open = true }, shape = RoundedCornerShape(8.dp), color = SettingsInset,
            modifier = Modifier.semantics { contentDescription = description }) {
            Row(Modifier.heightIn(min = 32.dp).padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = SettingsText, maxLines = 1)
                Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(20.dp), tint = SettingsMuted)
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            MenuPlacement.entries.forEach { option ->
                DropdownMenuItem(text = { Text(placementLabel(option)) },
                    trailingIcon = if (option == placement) { { Icon(Icons.Outlined.Check, null) } } else null,
                    onClick = { open = false; if (option != placement) onPlace(option) })
            }
        }
    }
}

@Composable
private fun placementLabel(placement: MenuPlacement): String = stringResource(when (placement) {
    MenuPlacement.FIELD -> R.string.overlay_menu_placement_field
    MenuPlacement.NO_FIELD -> R.string.overlay_menu_placement_no_field
    MenuPlacement.ANYWHERE -> R.string.overlay_menu_placement_anywhere
})

@Composable
private fun AddRow(icon: Painter, title: String, subtitle: String, description: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = SettingsSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp), tint = SettingsMuted)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = SettingsText)
                if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            }
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Outlined.AddCircleOutline, description, Modifier.size(24.dp), tint = SettingsMuted)
        }
    }
}

/** The menu's own label for the action; the alternate dictation is named by what it changes now. */
@Composable
private fun actionTitle(action: MenuAction, primaryPostProcessing: Boolean): String = stringResource(when (action) {
    MenuAction.LAST_DICTATION -> R.string.overlay_last_dictation
    MenuAction.PASTE_LAST -> R.string.overlay_paste_last
    MenuAction.VOICE_EDIT -> R.string.overlay_edit_text
    MenuAction.ADD_TO_DICTIONARY -> R.string.overlay_add_to_dictionary
    MenuAction.ALTERNATE_DICTATION ->
        if (primaryPostProcessing) R.string.overlay_without_postprocessing else R.string.overlay_with_postprocessing
    MenuAction.AGENT_COMMAND -> R.string.button_action_agent_command
})

/** When the action appears, or what it lacks; empty for actions the menu always shows. */
@Composable
private fun actionCondition(action: MenuAction, hasTextModel: Boolean): String = when (action) {
    MenuAction.VOICE_EDIT -> stringResource(if (hasTextModel) R.string.overlay_menu_with_text else R.string.text_model_needs_key)
    MenuAction.ADD_TO_DICTIONARY -> stringResource(R.string.overlay_menu_with_selection)
    MenuAction.AGENT_COMMAND -> stringResource(R.string.overlay_menu_with_agent_tools)
    MenuAction.LAST_DICTATION, MenuAction.PASTE_LAST, MenuAction.ALTERNATE_DICTATION -> ""
}

private fun MenuAction.iconResource(): Int = when (this) {
    MenuAction.LAST_DICTATION -> R.drawable.ic_mic_chatgpt_24
    MenuAction.PASTE_LAST -> R.drawable.ic_content_paste_rounded_24
    MenuAction.VOICE_EDIT -> R.drawable.ic_auto_fix_high_rounded_24
    MenuAction.ADD_TO_DICTIONARY -> R.drawable.ic_menu_book_24
    MenuAction.ALTERNATE_DICTATION -> R.drawable.ic_speech_to_text_rounded_24
    MenuAction.AGENT_COMMAND -> R.drawable.ic_agent_command_24
}
