package com.opendictate.app.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.getOrElse
import com.opendictate.app.OpenDictateApplication
import com.opendictate.app.R
import com.opendictate.app.data.McpSecrets
import com.opendictate.app.data.McpServerIcons
import com.opendictate.app.data.SecureApiKeyStore
import com.opendictate.app.data.SettingsStore
import com.opendictate.app.data.TranscriptHistoryItem
import com.opendictate.app.data.fuzzySearch
import com.opendictate.app.data.sortDictionaryTerms
import com.opendictate.app.model.AppFilter
import com.opendictate.app.model.AppFilterMode
import com.opendictate.app.model.AppTheme
import com.opendictate.app.model.ButtonAction
import com.opendictate.app.model.ButtonBindings
import com.opendictate.app.model.ButtonGesture
import com.opendictate.app.model.DictationButtonAppearance
import com.opendictate.app.model.DictationLanguage
import com.opendictate.app.model.McpServer
import com.opendictate.app.model.ModelCatalog
import com.opendictate.app.model.OnDeviceModels
import com.opendictate.app.model.OnDeviceStatus
import com.opendictate.app.model.DictationChoice
import com.opendictate.app.model.PhoneButton
import com.opendictate.app.model.TextApi
import com.opendictate.app.ondevice.OnDeviceSpeech
import com.opendictate.app.model.TranscriptionModel
import com.opendictate.app.model.TranscriptionResponseTimeout
import com.opendictate.app.network.McpClient
import com.opendictate.app.network.McpError
import com.opendictate.app.network.McpRegistryClient
import com.opendictate.app.network.McpSignIn
import com.opendictate.app.network.OpenAiTranscriptionClient
import com.opendictate.app.network.TextRoute
import com.opendictate.app.service.AssistantCommands
import com.opendictate.app.service.ExternalDictationComponents
import com.opendictate.app.service.LogButton
import com.opendictate.app.service.OpenDictateAccessibilityService
import com.opendictate.app.service.SystemTriggers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val dictationButtonAppearance: DictationButtonAppearance = DictationButtonAppearance(),
    val hasApiKey: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val microphoneGranted: Boolean = false,
    val model: TranscriptionModel = TranscriptionModel.ACCURATE,
    val liveModelId: String = ModelCatalog.DEFAULT.live.first(),
    val accurateModelId: String = ModelCatalog.DEFAULT.accurate.first(),
    val modelCatalog: ModelCatalog = ModelCatalog.DEFAULT,
    /** The OpenAI model for post-processing and text transformation. */
    val textProcessingModel: String = com.opendictate.app.model.TextProcessingModel.ID,
    val agentModel: com.opendictate.app.model.AgentModel = com.opendictate.app.model.AgentModel.DEFAULT,
    /** The user's own server for the text model; while usable it replaces the OpenAI text routes. */
    val textApi: TextApi = TextApi(),
    val textApiHasKey: Boolean = false,
    val textApiModels: TextApiModelsState = TextApiModelsState(),
    /** Whether the phone recognizes the dictation language itself; null until ML Kit has answered. */
    val onDeviceSpeech: OnDeviceStatus? = null,
    val modelsLoading: Boolean = false,
    val modelsError: Boolean = false,
    val newModelCount: Int = 0,
    /** The actions menu as the user arranged it. */
    val overlayMenu: com.opendictate.app.model.OverlayMenu = com.opendictate.app.model.OverlayMenu(),
    val languages: Set<DictationLanguage> = emptySet(),
    val prompt: String = "",
    val postProcessing: com.opendictate.app.model.PostProcessingSettings = com.opendictate.app.model.PostProcessingSettings(),
    val selectionDictionaryActionEnabled: Boolean = true,
    val floatingButtonVisible: Boolean = true,
    val buttonBindings: ButtonBindings = ButtonBindings(),
    val doublePressWindowMs: Long = com.opendictate.app.model.DoublePressWindow.DEFAULT_MS,
    /** READ_LOGS was granted through adb; until then the log button is not offered at all. */
    val logButtonPermitted: Boolean = false,
    /** The service that receives Android's accessibility shortcut is on. */
    val accessibilityShortcutEnabled: Boolean = false,
    /** OpenDictate is Android's digital assistant, so the assistant gesture starts an agent command. */
    val isAssistant: Boolean = false,
    /** The fingerprint sensor reports swipes, so they can be bound. */
    val fingerprintSwipes: Boolean = false,
    val mcpServers: List<McpServer> = emptyList(),
    /** Servers with a token in storage, or that need none. */
    val mcpSignedIn: Set<String> = emptySet(),
    val mcpBusy: Set<String> = emptySet(),
    val mcpErrors: Map<String, McpError> = emptyMap(),
    /** Icons saved for servers added from the MCP Registry. */
    val mcpIcons: Map<String, Bitmap> = emptyMap(),
    val externalDictationEnabled: Boolean = false,
    val externalDictationApps: List<InstalledApp> = emptyList(),
    val transcriptionResponseTimeoutSeconds: Int? = TranscriptionResponseTimeout.DEFAULT_SECONDS,
    val appFilter: AppFilter = AppFilter(),
    val installedApps: List<InstalledApp> = emptyList(),
    val appsLoading: Boolean = false,
)

data class InstalledApp(val packageName: String, val label: String)

/** Models listed by the server in the own text API sheet, for the address and protocol they were loaded with. */
data class TextApiModelsState(val loading: Boolean = false, val failed: Boolean = false, val models: List<String> = emptyList())

/** Text processing, voice editing and agent commands have a model to use. */
val MainUiState.hasTextModel: Boolean get() = hasApiKey || textApi.usable

/** The model text processing and voice editing use now. */
val MainUiState.activeTextModel: String get() = if (textApi.usable) textApi.model else textProcessingModel

/**
 * Where the text model's requests go now, for the settings to name it. [TextRoute.resolve] decides, as it
 * does for the requests themselves; the route's account and keys are placeholders, never the saved ones.
 */
internal fun MainUiState.textRoute(chatGPTConnected: Boolean): TextRoute? =
    TextRoute.resolve(textApi, ownKey = null, chatGPTAccount = "plan".takeIf { chatGPTConnected }, apiKey = "key".takeIf { hasApiKey })

data class HistoryUiState(
    val entries: List<TranscriptHistoryItem> = emptyList(),
    val query: String = "",
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
) {
    val visibleEntries: List<TranscriptHistoryItem>
        get() = fuzzySearch(entries, query)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SettingsStore(application)
    private val mcpSecrets = McpSecrets(application)
    private val mcpIcons = McpServerIcons(application)
    private val selectionDictionaryComponent = ComponentName(
        application,
        AddToDictionaryActivity::class.java,
    )
    private val apiKeyStore = SecureApiKeyStore(application)
    val replacements = (application as OpenDictateApplication).replacementStore
    val chatGPT = (application as OpenDictateApplication).chatGPT
    private var chatGPTJob: Job? = null
    val driveSync = (application as OpenDictateApplication).driveSync
    private val historyStore = (application as OpenDictateApplication).transcriptHistoryStore
    private val apiClient = OpenAiTranscriptionClient()
    private val mutableState = MutableStateFlow(loadState())
    val state = mutableState.asStateFlow()
    private val mutableHistoryState = MutableStateFlow(HistoryUiState())
    val historyState = mutableHistoryState.asStateFlow()
    private val errorHistoryStore = (application as OpenDictateApplication).errorHistoryStore
    private val mutableErrorHistoryState = MutableStateFlow(ErrorHistoryUiState())
    val errorHistoryState = mutableErrorHistoryState.asStateFlow()

    suspend fun observeErrorHistory() {
        errorHistoryStore.revision.collect {
            try {
                val entries = withContext(Dispatchers.IO) { errorHistoryStore.getAll() }
                mutableErrorHistoryState.value = ErrorHistoryUiState(entries = entries, isLoading = false)
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableErrorHistoryState.update { it.copy(isLoading = false, failed = true) }
            }
        }
    }

    fun clearErrorHistory() {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { errorHistoryStore.clear() } }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutableErrorHistoryState.update { it.copy(failed = true) } }
        }
    }
    private var historyLoadJob: Job? = null
    private var onDeviceJob: Job? = null
    private var modelLoadJob: Job? = null
    private var appsLoadJob: Job? = null

    init {
        refreshModelCatalog()
        refreshOnDevice()
        viewModelScope.launch {
            val icons = withContext(Dispatchers.IO) { mcpIcons.load(settings.mcpServers.map(McpServer::id)) }
            mutableState.update { it.copy(mcpIcons = icons) }
        }
        viewModelScope.launch {
            (application as OpenDictateApplication).driveSync.state.collect {
                mutableState.update { current -> current.copy(model = settings.model, prompt = settings.prompt,
                    postProcessing = settings.postProcessing, textProcessingModel = settings.textProcessingModel,
                    liveModelId = settings.liveModelId, accurateModelId = settings.accurateModelId) }
            }
        }
    }
    fun refreshPermissions() {
        mutableState.update {
            it.copy(
                hasApiKey = apiKeyStore.hasKey(),
                accessibilityEnabled = isAccessibilityEnabled(getApplication()),
                microphoneGranted = hasMicrophonePermission(getApplication()),
                logButtonPermitted = LogButton.isPermitted(getApplication()),
                accessibilityShortcutEnabled = SystemTriggers.isShortcutServiceEnabled(getApplication()),
                isAssistant = SystemTriggers.isAssistant(getApplication()),
            )
        }
    }

    fun saveApiKey(key: String) {
        modelLoadJob?.cancel()
        modelLoadJob = null
        apiKeyStore.save(key)
        settings.clearModelCatalog()
        mutableState.update {
            it.copy(
                modelCatalog = ModelCatalog.DEFAULT,
                liveModelId = settings.liveModelId,
                accurateModelId = settings.accurateModelId,
                newModelCount = 0,
            )
        }
        refreshPermissions()
        refreshModelCatalog(force = true)
    }

    fun connectChatGPT() { connectChatGPTAccount("__last__") }
    fun connectChatGPTAccount(account: String?) {
        if (!apiKeyStore.hasKey() || chatGPT.state.value.busy) return
        chatGPTJob = viewModelScope.launch {
            chatGPT.connect(apiKeyStore::hasKey, account) { url ->
                getApplication<Application>().startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    fun cancelChatGPT() { chatGPT.cancel(); chatGPTJob?.cancel() }
    fun disconnectChatGPT() { chatGPTJob = viewModelScope.launch { chatGPT.disconnect() } }
    override fun onCleared() { cancelChatGPT(); super.onCleared() }

    fun getApiKey(): String = apiKeyStore.get().orEmpty()

    fun clearApiKey() {
        cancelChatGPT()
        apiKeyStore.clear()
        modelLoadJob?.cancel()
        modelLoadJob = null
        settings.clearModelCatalog()
        mutableState.update {
            it.copy(
                modelCatalog = ModelCatalog.DEFAULT,
                liveModelId = settings.liveModelId,
                accurateModelId = settings.accurateModelId,
                modelsLoading = false,
                newModelCount = 0,
            )
        }
        refreshPermissions()
    }

    fun selectModel(model: TranscriptionModel) {
        settings.model = model
        mutableState.update { it.copy(model = model) }
        if (model == TranscriptionModel.ON_DEVICE) prepareOnDevice()
    }

    /** Asks ML Kit whether this phone recognizes speech itself; that depends on the dictation language. */
    fun refreshOnDevice() {
        onDeviceJob?.cancel()
        onDeviceJob = viewModelScope.launch {
            val speech = OnDeviceSpeech.status(speechLocale())
            mutableState.update { it.copy(onDeviceSpeech = speech) }
        }
    }

    /** Emulators lack the recognizer; tests show the states of a phone that has it. */
    @androidx.annotation.VisibleForTesting
    internal fun showOnDeviceSpeech(status: OnDeviceStatus?) {
        onDeviceJob?.cancel()
        mutableState.update { it.copy(onDeviceSpeech = status) }
    }

    /** ML Kit downloads what the phone lacks once the user chooses it. */
    private fun prepareOnDevice() {
        if (mutableState.value.onDeviceSpeech != OnDeviceStatus.DOWNLOADABLE) return
        val locale = speechLocale()
        mutableState.update { it.copy(onDeviceSpeech = OnDeviceStatus.DOWNLOADING) }
        onDeviceJob?.cancel()
        onDeviceJob = viewModelScope.launch {
            val status = OnDeviceSpeech.download(locale)
            mutableState.update { it.copy(onDeviceSpeech = status) }
        }
    }

    private fun speechLocale(): String {
        val locales = android.content.res.Resources.getSystem().configuration.locales
        return OnDeviceModels.speechLocale(settings.languages, List(locales.size()) { locales[it].toLanguageTag() })
    }

    fun setDictationButtonAppearance(appearance: DictationButtonAppearance) {
        settings.dictationButtonAppearance = appearance
        mutableState.update { it.copy(dictationButtonAppearance = appearance) }
    }

    fun selectTheme(theme: AppTheme) {
        settings.theme = theme
        mutableState.update { it.copy(theme = theme) }
    }

    fun selectLiveModel(id: String) {
        if (id !in modelOptions(mutableState.value.modelCatalog.live, ModelCatalog.DEFAULT.live)) return
        settings.liveModelId = id
        mutableState.update { it.copy(liveModelId = id) }
    }

    fun selectAccurateModel(id: String) {
        if (id !in modelOptions(mutableState.value.modelCatalog.accurate, ModelCatalog.DEFAULT.accurate)) return
        settings.accurateModelId = id
        mutableState.update { it.copy(accurateModelId = id) }
    }

    /** The chosen model also sets the mode: streaming, after recording, or on the phone. */
    fun selectDictation(choice: DictationChoice) {
        when (choice.mode) {
            TranscriptionModel.LIVE -> selectLiveModel(choice.modelId)
            TranscriptionModel.ACCURATE -> selectAccurateModel(choice.modelId)
            TranscriptionModel.ON_DEVICE -> Unit
        }
        selectModel(choice.mode)
    }

    private val textApiKeyStore = SecureApiKeyStore(application, SettingsStore.TEXT_API_KEY_NAMESPACE)
    private var textApiModelsJob: Job? = null

    /** Lists the server's models with the typed key, or the saved one while the field is empty. */
    fun loadTextApiModels(api: TextApi, typedKey: String) {
        textApiModelsJob?.cancel()
        textApiModelsJob = viewModelScope.launch {
            mutableState.update { it.copy(textApiModels = TextApiModelsState(loading = true)) }
            val key = typedKey.trim().ifEmpty { withContext(Dispatchers.IO) { textApiKeyStore.get() }.orEmpty() }
            val models = apiClient.listOwnModels(api, key).getOrNull()
            mutableState.update { it.copy(textApiModels = TextApiModelsState(failed = models == null, models = models.orEmpty())) }
        }
    }

    /** Saves the server; an empty [key] keeps the saved one. */
    fun saveTextApi(api: TextApi, key: String?) {
        textApiModelsJob?.cancel()
        if (key != null) textApiKeyStore.save(key)
        settings.textApi = api
        mutableState.update { it.copy(textApi = api, textApiHasKey = textApiKeyStore.hasKey(), textApiModels = TextApiModelsState()) }
    }

    fun deleteTextApi() {
        textApiModelsJob?.cancel()
        textApiKeyStore.clear()
        settings.textApi = TextApi()
        mutableState.update { it.copy(textApi = TextApi(), textApiHasKey = false, textApiModels = TextApiModelsState()) }
    }

    fun clearTextApiModels() {
        textApiModelsJob?.cancel()
        mutableState.update { it.copy(textApiModels = TextApiModelsState()) }
    }

    fun selectAgentModel(model: com.opendictate.app.model.AgentModel) {
        settings.agentModel = model
        mutableState.update { it.copy(agentModel = model) }
    }

    fun savePostProcessing(value: com.opendictate.app.model.PostProcessingSettings) {
        if (!value.isValid) return
        settings.postProcessing = value
        mutableState.update { it.copy(postProcessing = value) }
    }

    fun refreshModelCatalog(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - settings.modelCatalogUpdatedAt < MODEL_REFRESH_MS) return
        if (modelLoadJob?.isActive == true) return
        val key = apiKeyStore.get() ?: return
        modelLoadJob = viewModelScope.launch {
            mutableState.update { it.copy(modelsLoading = true, modelsError = false) }
            try {
                val catalog = apiClient.listModels(key).getOrElse {
                    mutableState.update { it.copy(modelsLoading = false, modelsError = true) }
                    return@launch
                }
                val previous = mutableState.value.modelCatalog
                val hadCatalog = settings.modelCatalogUpdatedAt > 0L
                settings.modelCatalog = catalog
                val added = (catalog.live + catalog.accurate).toSet() -
                    (previous.live + previous.accurate).toSet()
                mutableState.update {
                    it.copy(
                        modelCatalog = catalog,
                        liveModelId = settings.liveModelId,
                        accurateModelId = settings.accurateModelId,
                        modelsLoading = false,
                        newModelCount = if (hadCatalog) added.size else 0,
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.update { it.copy(modelsLoading = false, modelsError = true) }
            }
        }
    }

    fun addMenuAction(action: com.opendictate.app.model.MenuAction) = updateOverlayMenu { it.add(action) }

    fun removeMenuItem(key: String) = updateOverlayMenu { it.remove(key) }

    fun moveMenuItem(from: Int, to: Int) = updateOverlayMenu { it.move(from, to) }

    /** Shows the agent's line [key] in the menu with a field, without one, or in both. */
    fun placeMenuItem(key: String, placement: com.opendictate.app.model.MenuPlacement) = updateOverlayMenu { it.place(key, placement) }

    /** Saves a request in place, or adds it to the end of the menu when [id] is null. */
    fun saveMenuPrompt(id: String?, title: String, instruction: String, kind: com.opendictate.app.model.PromptKind) =
        updateOverlayMenu { it.savePrompt(id, title, instruction, kind) }

    private fun updateOverlayMenu(change: (com.opendictate.app.model.OverlayMenu) -> com.opendictate.app.model.OverlayMenu) {
        val menu = change(mutableState.value.overlayMenu)
        if (menu == mutableState.value.overlayMenu) return
        settings.overlayMenu = menu
        mutableState.update { it.copy(overlayMenu = menu) }
    }

    fun loadInstalledApps() {
        if (appsLoadJob?.isActive == true) return
        appsLoadJob = viewModelScope.launch {
            mutableState.update { it.copy(appsLoading = true, appFilter = settings.appFilter) }
            val apps = withContext(Dispatchers.IO) {
                val packageManager = getApplication<Application>().packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                packageManager.queryIntentActivities(launcherIntent, 0)
                    .map { info ->
                        InstalledApp(info.activityInfo.packageName, info.loadLabel(packageManager).toString())
                    }
                    .filterNot { it.packageName == getApplication<Application>().packageName }
                    .distinctBy(InstalledApp::packageName)
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, InstalledApp::label)
                        .thenBy(InstalledApp::packageName))
            }
            mutableState.update { it.copy(installedApps = apps, appsLoading = false) }
        }
    }

    fun setAppFilterMode(mode: AppFilterMode) {
        val filter = settings.appFilter.copy(mode = mode)
        settings.appFilter = filter
        mutableState.update { it.copy(appFilter = filter) }
    }

    fun setAppSelected(packageName: String, selected: Boolean) {
        val filter = settings.appFilter.withPackageSelected(packageName, selected)
        settings.appFilter = filter
        mutableState.update { it.copy(appFilter = filter) }
    }

    fun toggleLanguage(language: DictationLanguage) {
        val languages = mutableState.value.languages.toMutableSet().apply {
            if (!add(language)) remove(language)
        }
        settings.languages = languages
        mutableState.update { it.copy(languages = languages) }
        refreshOnDevice()
    }

    fun useAutomaticLanguageDetection() {
        settings.languages = emptySet()
        mutableState.update { it.copy(languages = emptySet()) }
        refreshOnDevice()
    }

    fun savePrompt(prompt: String) {
        settings.prompt = prompt
        mutableState.update { it.copy(prompt = settings.prompt) }
    }

    fun sortPrompt() {
        val sorted = sortDictionaryTerms(settings.prompt)
        if (sorted != settings.prompt) savePrompt(sorted)
    }

    fun refreshPrompt() {
        mutableState.update { it.copy(prompt = settings.prompt) }
    }

    fun refreshSelectionDictionaryAction() {
        mutableState.update {
            it.copy(selectionDictionaryActionEnabled = isSelectionDictionaryActionEnabled())
        }
    }

    fun setSelectionDictionaryActionEnabled(enabled: Boolean) {
        getApplication<Application>().packageManager.setComponentEnabledSetting(
            selectionDictionaryComponent,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        refreshSelectionDictionaryAction()
    }

    private fun isSelectionDictionaryActionEnabled(): Boolean =
        when (getApplication<Application>().packageManager.getComponentEnabledSetting(
            selectionDictionaryComponent,
        )) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }

    /** Runs [action] with [gesture] of [button]; ignored when the button lacks it or another action uses it. */
    fun bindButton(action: ButtonAction, button: PhoneButton, gesture: ButtonGesture) {
        val bindings = settings.buttonBindings.bind(action, button, gesture)
        settings.buttonBindings = bindings
        mutableState.update { it.copy(buttonBindings = bindings) }
    }

    fun setDoublePressWindow(windowMs: Long) {
        if (windowMs == settings.doublePressWindowMs) return
        settings.doublePressWindowMs = windowMs
        mutableState.update { it.copy(doublePressWindowMs = windowMs) }
    }

    fun unbindButton(action: ButtonAction) {
        val bindings = settings.buttonBindings.unbind(action)
        settings.buttonBindings = bindings
        mutableState.update { it.copy(buttonBindings = bindings) }
    }

    /** Names a button found in the log; a blank [name] restores the default one. */
    fun renameLogButton(button: PhoneButton.Log, name: String) {
        val bindings = settings.buttonBindings.rename(button, name)
        settings.buttonBindings = bindings
        mutableState.update { it.copy(buttonBindings = bindings) }
    }

    /** Forgets [button] and every action it ran. */
    fun removeButton(button: PhoneButton) {
        val bindings = settings.buttonBindings.remove(button)
        settings.buttonBindings = bindings
        mutableState.update { it.copy(buttonBindings = bindings) }
    }

    /**
     * Saves a server; a pasted [token] replaces the stored one. Its tools are then listed anew. A
     * server found in the MCP Registry brings the address of its [icon], which is kept on the phone.
     */
    fun saveMcpServer(server: McpServer, token: String?, icon: String? = null) {
        val previous = settings.mcpServers.firstOrNull { it.id == server.id }
        if (token != null) mcpSecrets.save(server.id, token)
        // A token belongs to the address and sign-in it was issued for.
        if (previous != null && (previous.url != server.url || previous.auth != server.auth) && token == null) mcpSecrets.clear(server.id)
        val addressChanged = previous != null && previous.url != server.url
        storeMcpServers(settings.mcpServers.filterNot { it.id == server.id } + if (addressChanged) server.copy(tools = emptyList(), enabledTools = emptySet()) else server)
        if (mcpSecrets.hasToken(server)) refreshMcpTools(server.id)
        when {
            icon != null -> saveMcpIcon(server.id, icon)
            // The icon belonged to the service at the former address.
            addressChanged -> forgetMcpIcon(server.id)
        }
    }

    private fun saveMcpIcon(serverId: String, url: String) = viewModelScope.launch {
        val bitmap = McpRegistryClient.icon(url) ?: return@launch
        if (settings.mcpServers.none { it.id == serverId }) return@launch
        if (withContext(Dispatchers.IO) { mcpIcons.save(serverId, bitmap) }) {
            mutableState.update { it.copy(mcpIcons = it.mcpIcons + (serverId to bitmap)) }
        }
    }

    private fun forgetMcpIcon(serverId: String) {
        mcpIcons.delete(serverId)
        mutableState.update { it.copy(mcpIcons = it.mcpIcons - serverId) }
    }

    fun deleteMcpServer(serverId: String) {
        mcpSecrets.clear(serverId)
        forgetMcpIcon(serverId)
        storeMcpServers(settings.mcpServers.filterNot { it.id == serverId })
    }

    fun setMcpToolEnabled(serverId: String, tool: String, enabled: Boolean) {
        storeMcpServers(settings.mcpServers.map { server ->
            if (server.id != serverId) server
            else server.copy(enabledTools = if (enabled) server.enabledTools + tool else server.enabledTools - tool)
        })
    }

    fun setAllMcpToolsEnabled(serverId: String, enabled: Boolean) {
        storeMcpServers(settings.mcpServers.map { if (it.id == serverId) it.withAllToolsEnabled(enabled) else it })
    }

    fun runAssistantCommand(command: String) {
        AssistantCommands.run(getApplication(), command)
    }

    fun signInMcpServer(serverId: String) = mcpOperation(serverId) { server ->
        McpSignIn(getApplication()).signIn(server).map { token ->
            mcpSecrets.save(server.id, token)
            listMcpTools(server)
        }.fold({ it }, { it })
    }

    fun refreshMcpTools(serverId: String) = mcpOperation(serverId, ::listMcpTools)

    private suspend fun listMcpTools(server: McpServer): McpError? =
        McpClient().listTools(server, mcpSecrets.token(server)).fold({ it }, { tools ->
            storeMcpServers(settings.mcpServers.map { if (it.id == server.id) it.withTools(tools) else it })
            null
        })

    private fun mcpOperation(serverId: String, operation: suspend (McpServer) -> McpError?) {
        val server = settings.mcpServers.firstOrNull { it.id == serverId } ?: return
        if (serverId in state.value.mcpBusy) return
        mutableState.update { it.copy(mcpBusy = it.mcpBusy + serverId, mcpErrors = it.mcpErrors - serverId) }
        viewModelScope.launch {
            val error = operation(server)
            mutableState.update {
                it.copy(mcpBusy = it.mcpBusy - serverId, mcpErrors = if (error == null) it.mcpErrors - serverId else it.mcpErrors + (serverId to error),
                    mcpSignedIn = mcpSignedIn(settings.mcpServers))
            }
        }
    }

    private fun storeMcpServers(servers: List<McpServer>) {
        settings.mcpServers = servers
        mutableState.update { it.copy(mcpServers = servers, mcpSignedIn = mcpSignedIn(servers)) }
    }

    private fun mcpSignedIn(servers: List<McpServer>): Set<String> = servers.filter(mcpSecrets::hasToken).map { it.id }.toSet()

    fun setFloatingButtonVisible(visible: Boolean) {
        settings.floatingButtonVisible = visible
        mutableState.update { it.copy(floatingButtonVisible = visible) }
    }

    fun refreshExternalDictation() {
        mutableState.update {
            it.copy(externalDictationEnabled = ExternalDictationComponents.isEnabled(getApplication()),
                externalDictationApps = externalDictationApps())
        }
    }

    fun setExternalDictationEnabled(enabled: Boolean) {
        ExternalDictationComponents.setEnabled(getApplication(), enabled)
        // Turning the feature off forgets every grant, so enabling it again asks each app anew.
        if (!enabled) settings.externalDictationPackages = emptySet()
        refreshExternalDictation()
    }

    fun revokeExternalDictation(packageName: String) {
        settings.externalDictationPackages = settings.externalDictationPackages - packageName
        refreshExternalDictation()
    }

    private fun externalDictationApps(): List<InstalledApp> {
        val packageManager = getApplication<Application>().packageManager
        return settings.externalDictationPackages.map { packageName ->
            val label = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
            InstalledApp(packageName, label)
        }.sortedBy { it.label.lowercase() }
    }

    fun setTranscriptionResponseTimeout(seconds: Int?) {
        settings.transcriptionResponseTimeoutSeconds = seconds
        mutableState.update { it.copy(transcriptionResponseTimeoutSeconds = seconds) }
    }

    fun refreshHistory() {
        historyLoadJob?.cancel()
        historyLoadJob = viewModelScope.launch {
            mutableHistoryState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val entries = withContext(Dispatchers.IO) { historyStore.getAll() }
                mutableHistoryState.update { it.copy(entries = entries, isLoading = false) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableHistoryState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = getApplication<Application>().getString(
                            R.string.history_load_error,
                        ),
                    )
                }
            }
        }
    }

    fun updateHistoryQuery(query: String) {
        mutableHistoryState.update { it.withHistoryQuery(query) }
    }

    fun deleteHistoryItem(id: Long) {
        val beforeDelete = mutableHistoryState.value
        mutableHistoryState.update { state ->
            state.copy(
                entries = state.entries.filterNot { it.id == id },
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                val deleted = withContext(Dispatchers.IO) { historyStore.delete(id) }
                if (!deleted) throw IllegalStateException("History item was not found")
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableHistoryState.value = beforeDelete.copy(
                    errorMessage = getApplication<Application>().getString(
                        R.string.history_delete_error,
                    ),
                )
            }
        }
    }

    private fun loadState() = MainUiState(
        theme = settings.theme,
        dictationButtonAppearance = settings.dictationButtonAppearance,
        hasApiKey = apiKeyStore.hasKey(),
        accessibilityEnabled = isAccessibilityEnabled(getApplication()),
        microphoneGranted = hasMicrophonePermission(getApplication()),
        model = settings.model,
        liveModelId = settings.liveModelId,
        accurateModelId = settings.accurateModelId,
        modelCatalog = settings.modelCatalog,
        overlayMenu = settings.overlayMenu,
        languages = settings.languages,
        prompt = settings.prompt,
        postProcessing = settings.postProcessing,
        textProcessingModel = settings.textProcessingModel,
        agentModel = settings.agentModel,
        textApi = settings.textApi,
        textApiHasKey = SecureApiKeyStore(getApplication(), SettingsStore.TEXT_API_KEY_NAMESPACE).hasKey(),
        selectionDictionaryActionEnabled = isSelectionDictionaryActionEnabled(),
        floatingButtonVisible = settings.floatingButtonVisible,
        buttonBindings = settings.buttonBindings,
        doublePressWindowMs = settings.doublePressWindowMs,
        logButtonPermitted = LogButton.isPermitted(getApplication()),
        accessibilityShortcutEnabled = SystemTriggers.isShortcutServiceEnabled(getApplication()),
        isAssistant = SystemTriggers.isAssistant(getApplication()),
        fingerprintSwipes = SystemTriggers.reportsFingerprintSwipes(getApplication()),
        mcpServers = settings.mcpServers,
        mcpSignedIn = mcpSignedIn(settings.mcpServers),
        externalDictationEnabled = ExternalDictationComponents.isEnabled(getApplication()),
        externalDictationApps = externalDictationApps(),
        transcriptionResponseTimeoutSeconds = settings.transcriptionResponseTimeoutSeconds,
        appFilter = settings.appFilter,
    )

    /** The main service; the shortcut service alone neither detects fields nor inserts text. */
    private fun isAccessibilityEnabled(context: Context): Boolean =
        SystemTriggers.isServiceEnabled(context, OpenDictateAccessibilityService::class.java)

    private fun hasMicrophonePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

}

private const val MAX_HISTORY_QUERY_CHARS = 300
private const val MODEL_REFRESH_MS = 24 * 60 * 60 * 1000L

internal fun modelOptions(discovered: List<String>, defaults: List<String>): List<String> =
    discovered.ifEmpty { defaults }

internal fun HistoryUiState.withHistoryQuery(query: String): HistoryUiState {
    val updatedQuery = query.take(MAX_HISTORY_QUERY_CHARS)
    return copy(
        query = updatedQuery,
        errorMessage = null,
    )
}
