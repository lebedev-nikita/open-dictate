@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opendictate.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opendictate.app.R
import com.opendictate.app.model.McpAuth
import com.opendictate.app.model.McpRegistry
import com.opendictate.app.model.McpRegistryEntry
import com.opendictate.app.model.McpServer
import com.opendictate.app.network.McpError
import com.opendictate.app.network.McpRegistryClient
import com.opendictate.app.service.AgentCommandTileService
import java.util.UUID
import kotlinx.coroutines.delay

/**
 * The MCP servers that receive spoken commands. Each card shows the server, what it still needs and
 * how many of its tools the model may call; the tools themselves are chosen in their own sheet.
 */
@Composable
internal fun McpServersScreen(
    servers: List<McpServer>,
    signedIn: Set<String>,
    busy: Set<String>,
    errors: Map<String, McpError>,
    onBack: () -> Unit,
    onSave: (McpServer, String?, String?) -> Unit,
    onDelete: (String) -> Unit,
    onSignIn: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onToolEnabled: (String, String, Boolean) -> Unit,
    onAllToolsEnabled: (String, Boolean) -> Unit,
    onTryCommand: (String) -> Unit,
    onButtons: () -> Unit,
    modifier: Modifier = Modifier,
    icons: Map<String, Bitmap> = emptyMap(),
    searchRegistry: suspend (String) -> List<McpRegistryEntry>? = McpRegistryClient::search,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var choosingTools by rememberSaveable { mutableStateOf<String?>(null) }

    // The keyboard shrinks the list instead of covering its end, where commands are tried.
    Box(modifier.fillMaxSize().background(SettingsCanvas).statusBarsPadding().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            ScreenHeader(stringResource(R.string.mcp_servers_title), onBack)
            Column(Modifier.padding(horizontal = 20.dp)) {
                Intro(onButtons)
                if (servers.isEmpty()) {
                    NoServers { adding = true }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        servers.forEach { server ->
                            ServerCard(server, icons[server.id], server.id in signedIn, server.id in busy, errors[server.id],
                                onEdit = { editing = server.id }, onSignIn = { onSignIn(server.id) }, onRefresh = { onRefresh(server.id) },
                                onTools = { choosingTools = server.id })
                        }
                        AddServerRow { adding = true }
                    }
                }
                if (servers.any { it.activeTools.isNotEmpty() }) RunCommand(onTryCommand)
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 32.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Lock, null, Modifier.padding(top = 2.dp).size(16.dp), tint = SettingsMuted)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.mcp_servers_privacy), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                }
            }
        }
    }
    val edited = servers.firstOrNull { it.id == editing }
    if (adding || edited != null) {
        val close = { adding = false; editing = null }
        McpServerSheet(edited, searchRegistry,
            hasToken = edited != null && edited.id in signedIn && edited.auth == McpAuth.TOKEN,
            onSave = { server, token, icon -> onSave(server, token, icon); close() },
            onDelete = edited?.let { { onDelete(it.id); close() } }, onDismiss = close)
    }
    servers.firstOrNull { it.id == choosingTools }?.let { server ->
        ToolsSheet(server, busy = server.id in busy, canRefresh = server.id in signedIn, onRefresh = { onRefresh(server.id) },
            onToolEnabled = { tool, enabled -> onToolEnabled(server.id, tool, enabled) },
            onAllToolsEnabled = { onAllToolsEnabled(server.id, it) }, onDismiss = { choosingTools = null })
    }
}

/** What the servers are for, with the way to the buttons that start a command. */
@Composable
private fun Intro(onButtons: () -> Unit) {
    val link = stringResource(R.string.dictation_key_title)
    val text = stringResource(R.string.mcp_servers_intro, link)
    val linkStyle = TextLinkStyles(SpanStyle(color = SettingsText, textDecoration = TextDecoration.Underline))
    val annotated = buildAnnotatedString {
        append(text)
        val start = text.indexOf(link)
        if (start >= 0) addLink(LinkAnnotation.Clickable("buttons", linkStyle) { onButtons() }, start, start + link.length)
    }
    Text(annotated, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
}

/** With no servers yet, adding one is the only thing to do here. */
@Composable
private fun NoServers(onAdd: () -> Unit) {
    SettingsGroup {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(SettingsInset), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Hub, null, tint = SettingsMuted)
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.mcp_servers_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.mcp_servers_empty_hint), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onAdd, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mcp_servers_find))
            }
        }
    }
}

/** Another server is added from a row under the list, aligned with the servers' names. */
@Composable
private fun AddServerRow(onAdd: () -> Unit) {
    SettingsGroup {
        Surface(onClick = onAdd, color = SettingsSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, null, tint = SettingsText) }
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.mcp_server_add), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ServerCard(
    server: McpServer,
    icon: Bitmap?,
    signedIn: Boolean,
    busy: Boolean,
    error: McpError?,
    onEdit: () -> Unit,
    onSignIn: () -> Unit,
    onRefresh: () -> Unit,
    onTools: () -> Unit,
) {
    SettingsGroup {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ServerIcon(icon, server.name, SettingsInset)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(server.name, style = MaterialTheme.typography.bodyLarge)
                Text(server.url.trim().removePrefix("https://").removePrefix("HTTPS://"), style = MaterialTheme.typography.bodySmall,
                    color = SettingsMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, stringResource(R.string.mcp_server_edit, server.name), tint = SettingsMuted) }
        }
        ServerStatus(server, signedIn, busy, error, onEdit, onSignIn, onRefresh)
        if (server.tools.isNotEmpty()) {
            SettingsDivider(startInset = 16.dp)
            Surface(onClick = onTools, color = SettingsSurface) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mcp_server_tools_title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.mcp_server_tools_count, server.enabledTools.size, server.tools.size),
                        style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = SettingsMuted)
                }
            }
        }
    }
}

/** A row only while the server needs something: a sign-in, a retry or its first tool list. */
@Composable
private fun ServerStatus(
    server: McpServer,
    signedIn: Boolean,
    busy: Boolean,
    error: McpError?,
    onEdit: () -> Unit,
    onSignIn: () -> Unit,
    onRefresh: () -> Unit,
) {
    val needsSignIn = error == McpError.SignInNeeded || !signedIn
    val failed = !busy && !needsSignIn && (error is McpError.Unreachable || error is McpError.Failed)
    val status = when {
        busy -> R.string.mcp_server_busy
        needsSignIn -> if (server.auth == McpAuth.TOKEN) R.string.mcp_server_needs_token else R.string.mcp_server_needs_sign_in
        error is McpError.Unreachable -> R.string.mcp_server_unreachable
        error is McpError.Failed -> R.string.mcp_server_failed
        server.tools.isEmpty() -> R.string.mcp_server_no_tools
        else -> return
    }
    SettingsDivider(startInset = 16.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
        }
        Text(stringResource(status), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (failed) MaterialTheme.colorScheme.error else SettingsMuted)
        when {
            busy -> Unit
            needsSignIn && server.auth == McpAuth.BROWSER -> FilledTonalButton(onSignIn) { Text(stringResource(R.string.mcp_server_sign_in)) }
            needsSignIn && server.auth == McpAuth.TOKEN -> FilledTonalButton(onEdit) { Text(stringResource(R.string.mcp_server_enter_token)) }
            needsSignIn -> Unit
            failed -> TextButton(onRefresh) { Text(stringResource(R.string.mcp_server_retry)) }
            else -> TextButton(onRefresh) { Text(stringResource(R.string.mcp_server_refresh)) }
        }
    }
}

/** Every tool of one server, with one switch for all of them and a search once the list is long. */
@Composable
private fun ToolsSheet(
    server: McpServer,
    busy: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    onToolEnabled: (String, Boolean) -> Unit,
    onAllToolsEnabled: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable(server.id) { mutableStateOf("") }
    val wanted = query.trim()
    val shown = if (wanted.isEmpty()) server.tools else server.tools.filter {
        it.name.contains(wanted, ignoreCase = true) || it.description.contains(wanted, ignoreCase = true)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SettingsSurface) {
        LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.mcp_server_tools_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        Text("${server.name} · " + stringResource(R.string.mcp_server_tools_count, server.enabledTools.size, server.tools.size),
                            style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
                    }
                    when {
                        busy -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                        canRefresh -> IconButton(onClick = onRefresh) { Icon(Icons.Outlined.Refresh, stringResource(R.string.mcp_server_refresh_tools), tint = SettingsMuted) }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.gestures_close), tint = SettingsMuted) }
                }
            }
            if (server.tools.size > TOOL_SEARCH_FROM) item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp), singleLine = true,
                    shape = FieldShape, placeholder = { Text(stringResource(R.string.mcp_server_find_tool)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else { { IconButton({ query = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.mcp_registry_clear)) } } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search))
            }
            if (wanted.isEmpty()) item {
                val state = when {
                    server.allToolsEnabled -> ToggleableState.On
                    server.enabledTools.isEmpty() -> ToggleableState.Off
                    else -> ToggleableState.Indeterminate
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).triStateToggleable(state, role = Role.Checkbox) { onAllToolsEnabled(!server.allToolsEnabled) }
                    .heightIn(min = 56.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mcp_server_all_tools), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(12.dp))
                    TriStateCheckbox(state, onClick = null)
                }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            }
            if (shown.isEmpty()) item {
                Text(stringResource(R.string.mcp_server_no_tool_found), Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium, color = SettingsMuted)
            }
            items(shown, key = { it.name }) { tool ->
                val enabled = tool.name in server.enabledTools
                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Checkbox) { onToolEnabled(tool.name, it) }
                    .heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tool.name, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                        if (tool.description.isNotBlank()) Text(tool.description, style = MaterialTheme.typography.bodySmall,
                            color = SettingsMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(12.dp))
                    Checkbox(enabled, onCheckedChange = null)
                }
            }
        }
    }
}

/** The Quick Settings tile and a typed command: both start the agent without a phone button. */
@Composable
private fun RunCommand(onRun: (String) -> Unit) {
    Column {
        SectionTitle(stringResource(R.string.mcp_try_title))
        SettingsGroup {
            QuickSettingsTile()
            SettingsDivider(startInset = 16.dp)
            TryCommand(onRun)
        }
    }
}

/** Offers the Quick Settings tile that starts a command; older Android adds it in the panel's editor. */
@Composable
private fun QuickSettingsTile() {
    val context = LocalContext.current
    val canAdd = AgentCommandTileService.canRequestAdd
    // The whole row adds the tile, so its text keeps the full width instead of wrapping around a button.
    Row(Modifier.fillMaxWidth().clickable(enabled = canAdd, role = Role.Button, onClickLabel = stringResource(R.string.quick_tile_add)) {
        if (AgentCommandTileService.canRequestAdd) AgentCommandTileService.requestAdd(context)
    }.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.quick_tile_title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.quick_tile_hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
            if (!canAdd) Text(stringResource(R.string.quick_tile_edit_hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
        if (canAdd) {
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Outlined.Add, null, tint = SettingsMuted)
        }
    }
}

/** Runs a typed command exactly as a spoken one, to try the servers without the button. */
@Composable
internal fun TryCommand(onRun: (String) -> Unit) {
    var command by rememberSaveable { mutableStateOf("") }
    val run = { if (command.isNotBlank()) { onRun(command.trim()); command = "" } }
    // Focusing the field scrolls the whole field into view, so Run stays above the keyboard.
    Column(Modifier.keepFullBoundsInView().padding(16.dp)) {
        TextField(command, { command = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, shape = FieldShape,
            label = { Text(stringResource(R.string.mcp_try_label)) },
            supportingText = { Text(stringResource(R.string.mcp_try_hint)) },
            trailingIcon = {
                FilledIconButton(run, enabled = command.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.mcp_try_run), Modifier.size(20.dp))
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SettingsInset, unfocusedContainerColor = SettingsInset,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedSupportingTextColor = SettingsMuted, unfocusedSupportingTextColor = SettingsMuted,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { run() }))
    }
}

/**
 * Adds or edits a server. A new one is found in the MCP Registry by name, or entered by hand; what
 * most servers never need waits under More settings. A saved token is never shown again; leaving its
 * field empty keeps it.
 */
@Composable
private fun McpServerSheet(
    server: McpServer?,
    searchRegistry: suspend (String) -> List<McpRegistryEntry>?,
    hasToken: Boolean,
    onSave: (McpServer, String?, String?) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(server?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(server?.url.orEmpty()) }
    var auth by rememberSaveable { mutableStateOf(server?.auth ?: McpAuth.BROWSER) }
    var token by remember { mutableStateOf("") }
    var trust by rememberSaveable { mutableStateOf(server?.trustDeviceCertificates ?: false) }
    var hint by rememberSaveable { mutableStateOf(server?.hint.orEmpty()) }
    // The registry entry picked last: its icon is saved with the server while its address stays.
    var pickedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedIcon by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedPublisher by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(server != null && (server.trustDeviceCertificates || server.hint.isNotBlank())) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val dark = SettingsSurface.luminance() < 0.5f
    val picked = server == null && pickedUrl != null
    val formShown = server != null || picked || manual
    val urlInvalid = url.isNotBlank() && !McpServer.isValidUrl(url)
    val complete = name.isNotBlank() && McpServer.isValidUrl(url) && (auth != McpAuth.TOKEN || token.isNotBlank() || hasToken)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SettingsSurface) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (server == null) R.string.mcp_server_add else R.string.mcp_server_sheet_edit),
                    Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel), tint = SettingsMuted) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (server == null && !picked) {
                    RegistrySearch(searchRegistry) { entry ->
                        name = entry.title
                        url = entry.url
                        auth = entry.auth
                        trust = false
                        pickedUrl = entry.url
                        pickedIcon = entry.icon(dark)?.url
                        pickedPublisher = entry.publisher
                        manual = false
                    }
                    Disclosure(stringResource(R.string.mcp_server_manual), manual) { manual = it }
                }
                if (picked) {
                    PickedServer(name, pickedPublisher, pickedIcon) {
                        pickedUrl = null
                        pickedIcon = null
                        name = ""
                        url = ""
                        auth = McpAuth.BROWSER
                    }
                }
                if (server != null || (manual && !picked)) {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, shape = FieldShape,
                        label = { Text(stringResource(R.string.mcp_server_name)) })
                    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, isError = urlInvalid, shape = FieldShape,
                        label = { Text(stringResource(R.string.mcp_server_url)) }, placeholder = { Text("https://…/mcp") },
                        supportingText = if (urlInvalid) { { Text(stringResource(R.string.mcp_server_url_error)) } } else null,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
                    AuthChoices(auth) { auth = it }
                }
                if (formShown && auth == McpAuth.TOKEN) {
                    OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), singleLine = true, shape = FieldShape,
                        label = { Text(stringResource(R.string.mcp_server_token)) },
                        placeholder = if (hasToken) { { Text(stringResource(R.string.mcp_server_token_saved)) } } else null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
                }
                if (formShown) {
                    Column {
                        Disclosure(stringResource(R.string.mcp_server_more), more) { more = it }
                        AnimatedVisibility(more) {
                            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                // A registry entry already says how to sign in; a typed address chooses it above.
                                if (picked) AuthChoices(auth) { auth = it }
                                Surface(shape = FieldShape, color = SettingsInset) {
                                    Row(Modifier.fillMaxWidth().toggleable(trust, role = Role.Switch) { trust = it }.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(stringResource(R.string.mcp_server_trust), style = MaterialTheme.typography.bodyLarge, color = SettingsText)
                                            Text(stringResource(R.string.mcp_server_trust_hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Switch(trust, onCheckedChange = null)
                                    }
                                }
                                OutlinedTextField(hint, { hint = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, shape = FieldShape,
                                    label = { Text(stringResource(R.string.mcp_server_hint)) },
                                    supportingText = { Text(stringResource(R.string.mcp_server_hint_example)) })
                            }
                        }
                    }
                }
                if (onDelete != null) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { confirmDelete = true }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.mcp_server_delete_server), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            // Save stays in sight above the keyboard instead of waiting at the end of the form.
            if (formShown) {
                Button({
                    val saved = (server ?: McpServer(UUID.randomUUID().toString(), "", "")).copy(
                        name = name.trim(), url = url.trim(), auth = auth, trustDeviceCertificates = trust, hint = hint.trim())
                    onSave(saved, token.trim().takeIf { auth == McpAuth.TOKEN && it.isNotEmpty() }, McpRegistry.iconToKeep(pickedUrl, pickedIcon, url))
                }, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp).heightIn(min = 48.dp), enabled = complete) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
    if (confirmDelete && onDelete != null) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.mcp_server_delete_title, server?.name.orEmpty())) },
            text = { Text(stringResource(R.string.mcp_server_delete_text)) },
            confirmButton = { TextButton({ confirmDelete = false; onDelete() }) { Text(stringResource(R.string.mcp_server_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } })
    }
}

/** A row that shows or hides the part of the form below it. */
@Composable
private fun Disclosure(title: String, open: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(open, role = Role.Button, onValueChange = onToggle).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = SettingsMuted)
    }
}

/** The registry entry the form will save, with the way back to the search. */
@Composable
private fun PickedServer(title: String, publisher: String, iconUrl: String?, onClear: () -> Unit) {
    Surface(shape = FieldShape, color = SettingsInset) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RegistryIcon(iconUrl, title)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = SettingsText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(publisher, style = MaterialTheme.typography.bodySmall, color = SettingsMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClear) { Icon(Icons.Outlined.Close, stringResource(R.string.mcp_server_other), tint = SettingsMuted) }
        }
    }
}

@Composable
private fun AuthChoices(auth: McpAuth, onSelect: (McpAuth) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text(stringResource(R.string.mcp_server_auth), style = MaterialTheme.typography.labelLarge, color = SettingsMuted)
        Spacer(Modifier.height(4.dp))
        AuthChoice(McpAuth.BROWSER, auth, R.string.mcp_auth_browser, R.string.mcp_auth_browser_hint, onSelect)
        AuthChoice(McpAuth.TOKEN, auth, R.string.mcp_auth_token, R.string.mcp_auth_token_hint, onSelect)
        AuthChoice(McpAuth.NONE, auth, R.string.mcp_auth_none, null, onSelect)
    }
}

@Composable
private fun AuthChoice(value: McpAuth, selected: McpAuth, title: Int, hint: Int?, onSelect: (McpAuth) -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(value == selected, role = Role.RadioButton) { onSelect(value) }.heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(value == selected, onClick = null, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
        }
    }
}

/** The last search's results; [entries] is null when the registry could not be read. */
private data class RegistryResults(val entries: List<McpRegistryEntry>?)

/** Finds servers in the MCP Registry as the user types; picking one fills the form. */
@Composable
private fun RegistrySearch(search: suspend (String) -> List<McpRegistryEntry>?, onPick: (McpRegistryEntry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<RegistryResults?>(null) }
    var loading by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val wanted = query.trim()
    LaunchedEffect(wanted) {
        loading = false
        if (wanted.length < MIN_REGISTRY_QUERY) {
            results = null
            return@LaunchedEffect
        }
        delay(REGISTRY_SEARCH_DELAY_MS)
        loading = true
        results = RegistryResults(search(wanted))
        loading = false
    }
    // The last results stay while the next search runs, so the list does not flicker as the user types.
    val shown = results
    val entries = shown?.entries.orEmpty()
    val failed = shown != null && shown.entries == null
    val message = when {
        failed -> R.string.mcp_registry_failed
        shown != null && entries.isEmpty() -> R.string.mcp_registry_nothing
        entries.size > MAX_REGISTRY_RESULTS -> R.string.mcp_registry_more
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = FieldShape,
            label = { Text(stringResource(R.string.mcp_registry_search)) },
            placeholder = { Text("Notion, Todoist…") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = when {
                loading -> { { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) } }
                query.isNotEmpty() -> { { IconButton({ query = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.mcp_registry_clear)) } } }
                else -> null
            },
            supportingText = message?.let { { Text(stringResource(it), color = if (failed) MaterialTheme.colorScheme.error else SettingsMuted) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
        if (entries.isNotEmpty()) {
            Surface(shape = FieldShape, color = SettingsInset) {
                Column {
                    entries.take(MAX_REGISTRY_RESULTS).forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                        RegistryRow(entry) {
                            onPick(entry)
                            query = ""
                            focus.clearFocus()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegistryRow(entry: McpRegistryEntry, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPick).heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RegistryIcon(entry.icon(dark = SettingsSurface.luminance() < 0.5f)?.url, entry.title)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge, color = SettingsText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.publisher, style = MaterialTheme.typography.bodySmall, color = SettingsMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.description.isNotEmpty()) {
                Text(entry.description, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = SettingsMuted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The publisher's icon as it loads from the address the registry lists. */
@Composable
private fun RegistryIcon(url: String?, title: String) {
    val bitmap by produceState(url?.let(McpRegistryClient::cachedIcon), url) {
        if (url != null && value == null) value = McpRegistryClient.icon(url)
    }
    ServerIcon(bitmap, title, SettingsSurface)
}

/** A server's icon, or its name's first letter on [background] when there is none. */
@Composable
private fun ServerIcon(icon: Bitmap?, name: String, background: Color) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(background), contentAlignment = Alignment.Center) {
        if (icon != null) {
            Image(remember(icon) { icon.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = SettingsMuted)
        }
    }
}

private val FieldShape = RoundedCornerShape(12.dp)
private const val MIN_REGISTRY_QUERY = 2
private const val REGISTRY_SEARCH_DELAY_MS = 400L
private const val MAX_REGISTRY_RESULTS = 8

/** Past this many tools, the sheet offers a search. */
private const val TOOL_SEARCH_FROM = 8
