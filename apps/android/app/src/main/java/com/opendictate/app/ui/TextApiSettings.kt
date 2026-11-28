package com.opendictate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.model.TextApi
import com.opendictate.app.model.TextApiAddress
import com.opendictate.app.model.TextApiProtocol
import com.opendictate.app.model.TextProcessingModel

/** The row's subtitle: the model and server in use, or what the setting is for. */
@Composable
internal fun textApiSummary(api: TextApi): String =
    if (api.usable) "${api.model} · ${api.host}"
    else if (api.baseUrl.isNotBlank()) stringResource(R.string.text_api_off)
    else stringResource(R.string.text_api_subtitle)

/**
 * Sets up the user's own server for the text model. A saved key is never shown again; leaving its
 * field empty keeps it. Models load with the typed address, protocol and key, before saving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextApiSheet(
    api: TextApi,
    hasKey: Boolean,
    models: TextApiModelsState,
    onLoadModels: (TextApi, String) -> Unit,
    onClearModels: () -> Unit,
    onSave: (TextApi, String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by rememberSaveable { mutableStateOf(api.enabled || api.baseUrl.isBlank()) }
    var protocol by rememberSaveable { mutableStateOf(api.protocol) }
    var url by rememberSaveable { mutableStateOf(api.baseUrl) }
    var key by remember { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf(api.model) }
    var modelsOpen by remember { mutableStateOf(false) }
    val parsed = TextApiAddress.parse(url)
    val address = (parsed as? TextApiAddress.Parsed.Valid)?.url
    val addressError = when {
        url.isBlank() -> null
        parsed is TextApiAddress.Parsed.CleartextOutsideLocalNetwork -> R.string.text_api_url_cleartext
        address == null -> R.string.text_api_url_error
        else -> null
    }
    val modelValid = TextProcessingModel.isValid(model.trim())
    val draft = TextApi(enabled, address.orEmpty(), protocol, model.trim())
    fun changed(update: () -> Unit) { update(); onClearModels() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SettingsSurface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.text_api_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel), tint = SettingsMuted) }
            }
            Text(stringResource(R.string.text_api_description), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
            Surface(shape = MaterialTheme.shapes.medium, color = SettingsInset) {
                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { enabled = it }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.text_api_enabled), style = MaterialTheme.typography.bodyLarge, color = SettingsText)
                        Text(stringResource(R.string.text_api_enabled_hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(enabled, onCheckedChange = null)
                }
            }
            Column(Modifier.selectableGroup()) {
                Text(stringResource(R.string.text_api_protocol), style = MaterialTheme.typography.labelLarge, color = SettingsMuted)
                ProtocolChoice(TextApiProtocol.OPENAI, protocol, "OpenAI", "/v1/responses") { changed { protocol = it } }
                ProtocolChoice(TextApiProtocol.ANTHROPIC, protocol, "Anthropic", "/v1/messages") { changed { protocol = it } }
            }
            OutlinedTextField(url, { changed { url = it } }, Modifier.fillMaxWidth(), singleLine = true, isError = addressError != null,
                label = { Text(stringResource(R.string.text_api_url)) },
                placeholder = { Text(if (protocol == TextApiProtocol.ANTHROPIC) "https://api.anthropic.com" else "https://api.openai.com/v1") },
                supportingText = { Text(stringResource(addressError ?: R.string.text_api_url_hint)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
            OutlinedTextField(key, { changed { key = it } }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.text_api_key)) },
                placeholder = { Text(stringResource(if (hasKey) R.string.text_api_key_saved else R.string.text_api_key_optional)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
            ExposedDropdownMenuBox(expanded = modelsOpen && models.models.isNotEmpty(), onExpandedChange = { modelsOpen = it }) {
                OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                    singleLine = true, isError = model.isNotBlank() && !modelValid,
                    label = { Text(stringResource(R.string.text_api_model)) },
                    trailingIcon = if (models.models.isNotEmpty()) { { ExposedDropdownMenuDefaults.TrailingIcon(modelsOpen) } } else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
                ExposedDropdownMenu(expanded = modelsOpen && models.models.isNotEmpty(), onDismissRequest = { modelsOpen = false }) {
                    models.models.forEach { id ->
                        DropdownMenuItem(text = { Text(id) }, onClick = { model = id; modelsOpen = false })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ onLoadModels(draft, key); modelsOpen = true }, enabled = address != null && !models.loading) {
                    Text(stringResource(R.string.text_api_load_models))
                }
                Spacer(Modifier.width(8.dp))
                when {
                    models.loading -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    models.failed -> Text(stringResource(R.string.text_api_models_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    models.models.isNotEmpty() -> Text(stringResource(R.string.text_api_models_count, models.models.size), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (api.baseUrl.isNotBlank() || hasKey) TextButton(onDelete) { Text(stringResource(R.string.text_api_delete), color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button({ onSave(draft, key.trim().takeIf(String::isNotEmpty)) }, enabled = address != null && modelValid) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
private fun ProtocolChoice(value: TextApiProtocol, selected: TextApiProtocol, title: String, path: String, onSelect: (TextApiProtocol) -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(value == selected, role = Role.RadioButton) { onSelect(value) }.heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(value == selected, onClick = null, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(path, style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
    }
}
