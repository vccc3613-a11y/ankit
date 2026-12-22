package com.example.ui.state

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ContextBudgetManager
import com.example.ai.FirebaseAiManager
import com.example.ai.FreeImageApiManager
import com.example.ai.ImageExportHelper
import com.example.ai.MediaFrameExtractor
import com.example.ai.TextToSpeechManager
import com.example.data.local.AppDatabase
import com.example.data.local.ChatRepository
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.local.SettingsDataStore
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.data.model.AttachmentKind
import com.example.data.model.FontScaleOption
import com.example.data.model.ImageAspectOption
import com.example.data.model.OnlineModelCatalog
import com.example.data.model.PendingAttachment
import com.example.data.model.ThemeMode
import com.example.data.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

private const val TAG = "ChatViewModel"

sealed class AppDestination {
    data object Chat : AppDestination()
    data object Models : AppDestination()
    data object Settings : AppDestination()
}

data class StreamingMessageState(
    val conversationId: String,
    val messageId: String,
    val content: String,
    val statusText: String,
    val includedHistoryCount: Int,
    val droppedHistoryCount: Int,
    val estimatedContextTokens: Int,
    val maxContextTokens: Int,
    val isGeneratingImage: Boolean = false,
    val imageAspectLabel: String = "1:1"
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val repository = ChatRepository(db.chatDao())
    private val settingsStore = SettingsDataStore(application)
    private val aiManager = FirebaseAiManager(application)
    private val freeImageManager = FreeImageApiManager(application)
    private val ttsManager = TextToSpeechManager(application)
    val speakingMessageId: StateFlow<String?> = ttsManager.speakingMessageId

    private val _destination = MutableStateFlow<AppDestination>(AppDestination.Chat)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _streamingState = MutableStateFlow<StreamingMessageState?>(null)
    val streamingState: StateFlow<StreamingMessageState?> = _streamingState.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _editingMessage = MutableStateFlow<MessageEntity?>(null)
    val editingMessage: StateFlow<MessageEntity?> = _editingMessage.asStateFlow()

    private val _lastContextInfo = MutableStateFlow<String?>(null)
    val lastContextInfo: StateFlow<String?> = _lastContextInfo.asStateFlow()

    private val _cacheBytes = MutableStateFlow(0L)
    val cacheBytes: StateFlow<Long> = _cacheBytes.asStateFlow()

    private val _legacyModelsBytes = MutableStateFlow(0L)
    val legacyModelsBytes: StateFlow<Long> = _legacyModelsBytes.asStateFlow()

    private val _isImageMode = MutableStateFlow(false)
    val isImageMode: StateFlow<Boolean> = _isImageMode.asStateFlow()

    private val _imageAspect = MutableStateFlow(ImageAspectOption.SQUARE)
    val imageAspect: StateFlow<ImageAspectOption> = _imageAspect.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val conversationCount: StateFlow<Int> = repository.conversationCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val messageCount: StateFlow<Int> = repository.messageCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val activeConversations: StateFlow<List<ConversationEntity>> = combine(
        repository.activeConversations,
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) list
        else list.filter { it.title.contains(query.trim(), ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedConversations: StateFlow<List<ConversationEntity>> = repository.archivedConversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchedConversations: StateFlow<List<ConversationEntity>> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(emptyList())
            else repository.searchConversations(query.trim())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else repository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val inMemoryEphemeralMessages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val ephemeralMessages: StateFlow<List<MessageEntity>> = inMemoryEphemeralMessages.asStateFlow()

    private var generationJob: Job? = null

    init {
        refreshStorageInfo()
    }

    fun navigateTo(dest: AppDestination) {
        _destination.value = dest
        if (dest == AppDestination.Models || dest == AppDestination.Settings) {
            refreshStorageInfo()
        }
    }

    fun refreshStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val mediaDir = File(app.cacheDir, "media")
            val oldModelsDir = File(app.filesDir, "models")
            _cacheBytes.value = directorySize(mediaDir)
            _legacyModelsBytes.value = directorySize(oldModelsDir)
        }
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearLegacyOfflineModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val oldModelsDir = File(getApplication<Application>().filesDir, "models")
            val freed = directorySize(oldModelsDir)
            runCatching { oldModelsDir.deleteRecursively() }
            refreshStorageInfo()
            if (freed > 0L) {
                _snackbarEvents.tryEmit("Freed old offline model files.")
            } else {
                _snackbarEvents.tryEmit("No old offline model files found.")
            }
        }
    }

    fun clearMediaCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val mediaDir = File(getApplication<Application>().cacheDir, "media")
            runCatching { mediaDir.deleteRecursively() }
            refreshStorageInfo()
            _snackbarEvents.tryEmit("Cleared temporary photo & video cache.")
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleShowArchived(show: Boolean) {
        _showArchived.value = show
    }

    fun startNewChat() {
        stopGeneration()
        stopSpeaking()
        _activeConversationId.value = null
        inMemoryEphemeralMessages.value = emptyList()
        _pendingAttachment.value = null
        _editingMessage.value = null
        _lastContextInfo.value = null
        _destination.value = AppDestination.Chat
    }

    fun selectConversation(conversation: ConversationEntity) {
        stopGeneration()
        stopSpeaking()
        _activeConversationId.value = conversation.id
        _editingMessage.value = null
        _pendingAttachment.value = null
        _lastContextInfo.value = null
        viewModelScope.launch {
            settingsStore.setAiMode(AiMode.fromId(conversation.aiMode))
        }
        _destination.value = AppDestination.Chat
    }

    fun renameConversation(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.renameConversation(id, clean)
        }
    }

    fun togglePinConversation(conversation: ConversationEntity) {
        viewModelScope.launch {
            repository.setPinned(conversation.id, !conversation.isPinned)
        }
    }

    fun toggleArchiveConversation(conversation: ConversationEntity) {
        viewModelScope.launch {
            val next = !conversation.isArchived
            repository.setArchived(conversation.id, next)
            if (next && _activeConversationId.value == conversation.id) {
                _activeConversationId.value = null
            }
            _snackbarEvents.tryEmit(if (next) "Chat archived" else "Chat restored")
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == id) {
                stopGeneration()
                stopSpeaking()
                _activeConversationId.value = null
            }
            repository.deleteConversation(id)
            _snackbarEvents.tryEmit("Chat deleted")
        }
    }

    fun clearCurrentConversation() {
        stopGeneration()
        stopSpeaking()
        val id = _activeConversationId.value
        if (id != null && settings.value.saveHistoryLocally) {
            viewModelScope.launch {
                repository.clearMessages(id)
                _lastContextInfo.value = null
                _snackbarEvents.tryEmit("Conversation cleared")
            }
        } else {
            inMemoryEphemeralMessages.value = emptyList()
            _lastContextInfo.value = null
            _snackbarEvents.tryEmit("Conversation cleared")
        }
    }

    fun setAiMode(mode: AiMode) {
        viewModelScope.launch {
            settingsStore.setAiMode(mode)
            _activeConversationId.value?.let { convId ->
                repository.setAiMode(convId, mode.id)
            }
        }
    }

    fun selectOnlineModel(modelId: String) {
        val spec = OnlineModelCatalog.byId(modelId)
        viewModelScope.launch {
            settingsStore.setSelectedModelId(spec.id)
            _snackbarEvents.tryEmit("Using ${spec.displayName}")
        }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryDisplayInfo(uri)
            val mime = getApplication<Application>().contentResolver.getType(uri) ?: "image/*"
            val prepared = MediaFrameExtractor.prepareImageFile(getApplication(), uri)
            prepared.onSuccess { path ->
                _pendingAttachment.value = PendingAttachment(
                    kind = AttachmentKind.IMAGE,
                    displayName = name,
                    mimeType = mime,
                    uriString = uri.toString(),
                    frameFilePaths = listOf(path),
                    sizeBytes = size
                )
            }.onFailure { err ->
                _snackbarEvents.tryEmit("Could not prepare photo: ${err.message ?: "invalid image"}")
            }
        }
    }

    fun attachVideo(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryDisplayInfo(uri)
            val mime = getApplication<Application>().contentResolver.getType(uri) ?: "video/*"
            _snackbarEvents.tryEmit("Extracting keyframes from video…")
            val result = MediaFrameExtractor.extractVideoKeyframes(getApplication(), uri)
            result.onSuccess { extracted ->
                _pendingAttachment.value = PendingAttachment(
                    kind = AttachmentKind.VIDEO,
                    displayName = name,
                    mimeType = mime,
                    uriString = uri.toString(),
                    frameFilePaths = extracted.framePaths,
                    videoDurationMs = extracted.durationMs,
                    sizeBytes = size
                )
                refreshStorageInfo()
            }.onFailure { err ->
                _snackbarEvents.tryEmit("Could not read video frames: ${err.message ?: "unsupported video"}")
            }
        }
    }

    fun toggleSpeakMessage(message: MessageEntity) {
        val lang = settings.value.language
        ttsManager.toggleSpeak(
            messageId = message.id,
            markdownText = message.content,
            localeTag = lang.localeTag
        )
    }

    fun stopSpeaking() {
        ttsManager.stop()
    }

    fun attachTextFile(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = queryDisplayInfo(uri)
            val mime = getApplication<Application>().contentResolver.getType(uri) ?: "text/plain"
            if (size > 512_000L) {
                _snackbarEvents.tryEmit("File is too large (> 500 KB). Attach a shorter text or code file.")
                return@launch
            }
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText().take(24_000)
                    }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                _snackbarEvents.tryEmit("Could not read text from $name.")
                return@launch
            }
            _pendingAttachment.value = PendingAttachment(
                kind = AttachmentKind.TEXT_FILE,
                displayName = name,
                mimeType = mime,
                uriString = uri.toString(),
                extractedText = text,
                sizeBytes = size
            )
        }
    }

    fun removeAttachment() {
        _pendingAttachment.value = null
    }

    fun toggleImageMode() {
        _isImageMode.value = !_isImageMode.value
    }

    fun setImageMode(enabled: Boolean) {
        _isImageMode.value = enabled
    }

    fun setImageAspect(aspect: ImageAspectOption) {
        _imageAspect.value = aspect
    }

    fun saveGeneratedImage(message: MessageEntity) {
        val path = message.attachmentText ?: return
        viewModelScope.launch {
            ImageExportHelper.saveToGallery(getApplication(), path)
                .onSuccess { msg -> _snackbarEvents.tryEmit(msg) }
                .onFailure { e ->
                    Log.e(TAG, "Failed to save image", e)
                    _snackbarEvents.tryEmit(e.localizedMessage ?: "Could not save photo.")
                }
        }
    }

    fun shareGeneratedImage(message: MessageEntity) {
        val path = message.attachmentText ?: return
        ImageExportHelper.shareImage(getApplication(), path, message.content)
            .onFailure { e ->
                Log.e(TAG, "Failed to share image", e)
                _snackbarEvents.tryEmit(e.localizedMessage ?: "Could not share photo.")
            }
    }

    fun startEditingMessage(message: MessageEntity) {
        if (message.role != MessageRole.USER || _isGenerating.value) return
        _editingMessage.value = message
    }

    fun cancelEditingMessage() {
        _editingMessage.value = null
    }

    fun submitEditedMessage(original: MessageEntity, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty() || _isGenerating.value) return
        _editingMessage.value = null
        val attachment = _pendingAttachment.value
        _pendingAttachment.value = null

        viewModelScope.launch {
            val convId = original.conversationId
            if (settings.value.saveHistoryLocally && _activeConversationId.value == convId) {
                repository.deleteMessagesFrom(convId, original.timestamp)
            } else {
                val idx = inMemoryEphemeralMessages.value.indexOfFirst { it.id == original.id }
                if (idx >= 0) {
                    inMemoryEphemeralMessages.value = inMemoryEphemeralMessages.value.take(idx)
                }
            }
            sendMessageInternal(clean, attachment, existingConvId = convId)
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val attachment = _pendingAttachment.value
        if (text.isEmpty() && attachment == null) return
        if (_isGenerating.value) return

        _pendingAttachment.value = null
        val userPrompt = text.ifEmpty {
            when {
                _isImageMode.value && attachment?.kind == AttachmentKind.IMAGE ->
                    "Enhance and refine this photo."
                attachment?.kind == AttachmentKind.IMAGE ->
                    "Please describe what you see in this photo in detail."
                attachment?.kind == AttachmentKind.VIDEO ->
                    "Please describe what is happening across these sampled frames from the video (${MediaFrameExtractor.formatDuration(attachment.videoDurationMs)})."
                else -> "Please summarize the attached file."
            }
        }
        sendMessageInternal(userPrompt, attachment, existingConvId = _activeConversationId.value)
    }

    fun regenerateLastResponse(assistantMessage: MessageEntity) {
        if (_isGenerating.value) return

        viewModelScope.launch {
            val convId = assistantMessage.conversationId
            val allMsgs = if (settings.value.saveHistoryLocally && _activeConversationId.value == convId) {
                repository.getMessages(convId)
            } else {
                inMemoryEphemeralMessages.value
            }
            val idx = allMsgs.indexOfFirst { it.id == assistantMessage.id }
            if (idx <= 0) return@launch
            val priorUserMsg = allMsgs.subList(0, idx).lastOrNull { it.role == MessageRole.USER }
                ?: return@launch

            if (settings.value.saveHistoryLocally && _activeConversationId.value == convId) {
                repository.deleteMessagesFrom(convId, assistantMessage.timestamp)
            } else {
                inMemoryEphemeralMessages.value = allMsgs.take(idx)
            }

            val historyBeforeUser = allMsgs.takeWhile { it.id != priorUserMsg.id }
            if (assistantMessage.attachmentKind == "generated_image") {
                runImageGeneration(
                    conversationId = convId,
                    promptText = priorUserMsg.content,
                    aspect = ImageAspectOption.fromLabel(assistantMessage.attachmentLabel),
                    inputImageFilePaths = emptyList()
                )
            } else {
                runGeneration(
                    conversationId = convId,
                    historyBeforePrompt = historyBeforeUser,
                    promptForModel = priorUserMsg.content,
                    imageFilePaths = emptyList()
                )
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
    }

    private fun sendMessageInternal(
        userText: String,
        attachment: PendingAttachment?,
        existingConvId: String?
    ) {
        val currentSettings = settings.value
        val mode = currentSettings.aiMode

        viewModelScope.launch {
            val saveLocal = currentSettings.saveHistoryLocally
            val convId: String = if (saveLocal) {
                existingConvId ?: repository.createConversation(
                    title = deriveChatTitle(userText),
                    aiModeId = mode.id
                ).id.also { _activeConversationId.value = it }
            } else {
                existingConvId ?: "ephemeral-${UUID.randomUUID()}".also { _activeConversationId.value = it }
            }

            val existingHistory = if (saveLocal) {
                repository.getMessages(convId)
            } else {
                inMemoryEphemeralMessages.value
            }

            val attachmentLabel = attachment?.let {
                when (it.kind) {
                    AttachmentKind.TEXT_FILE -> it.displayName
                    AttachmentKind.IMAGE -> "Photo: ${it.displayName}"
                    AttachmentKind.VIDEO -> "Video (${MediaFrameExtractor.formatDuration(it.videoDurationMs)}): ${it.displayName}"
                }
            }
            val attachmentKindStr = when (attachment?.kind) {
                AttachmentKind.TEXT_FILE -> "text_file"
                AttachmentKind.IMAGE -> "image"
                AttachmentKind.VIDEO -> "video"
                null -> null
            }

            val userEntity = MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.USER,
                content = userText,
                attachmentLabel = attachmentLabel,
                attachmentKind = attachmentKindStr,
                timestamp = System.currentTimeMillis()
            )

            if (saveLocal) {
                repository.upsertMessage(userEntity)
            } else {
                inMemoryEphemeralMessages.value = inMemoryEphemeralMessages.value + userEntity
            }

            val promptForModel = buildUserPromptWithAttachment(userText, attachment)
            val visualPaths = if (attachment?.kind == AttachmentKind.IMAGE || attachment?.kind == AttachmentKind.VIDEO) {
                attachment.frameFilePaths
            } else {
                emptyList()
            }

            if (_isImageMode.value) {
                val editPaths = if (attachment?.kind == AttachmentKind.IMAGE) {
                    attachment.frameFilePaths
                } else {
                    emptyList()
                }
                runImageGeneration(
                    conversationId = convId,
                    promptText = userText,
                    aspect = _imageAspect.value,
                    inputImageFilePaths = editPaths
                )
            } else {
                runGeneration(
                    conversationId = convId,
                    historyBeforePrompt = existingHistory,
                    promptForModel = promptForModel,
                    imageFilePaths = visualPaths
                )
            }
        }
    }

    private fun runImageGeneration(
        conversationId: String,
        promptText: String,
        aspect: ImageAspectOption,
        inputImageFilePaths: List<String>
    ) {
        val currentSettings = settings.value
        if (!aiManager.isNetworkAvailable()) {
            val offlineMsg = MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "No internet connection detected. Photo creation runs online via Firebase AI Logic — please reconnect and try again.",
                isError = true,
                timestamp = System.currentTimeMillis()
            )
            viewModelScope.launch {
                saveAssistantMessage(offlineMsg, currentSettings.saveHistoryLocally)
            }
            return
        }

        val streamMsgId = UUID.randomUUID().toString()
        _isGenerating.value = true
        _streamingState.value = StreamingMessageState(
            conversationId = conversationId,
            messageId = streamMsgId,
            content = "",
            statusText = if (inputImageFilePaths.isNotEmpty()) {
                "Editing photo with ${OnlineModelCatalog.imageModelDisplayName} (30–60s)…"
            } else {
                "Creating photo with ${OnlineModelCatalog.imageModelDisplayName} (30–60s)…"
            },
            includedHistoryCount = 0,
            droppedHistoryCount = 0,
            estimatedContextTokens = 0,
            maxContextTokens = 0,
            isGeneratingImage = true,
            imageAspectLabel = aspect.label
        )

        generationJob = viewModelScope.launch {
            try {
                val result = freeImageManager.generateImage(
                    promptText = promptText,
                    aspect = aspect,
                    inputImageFilePaths = inputImageFilePaths,
                    customApiKey = currentSettings.freeImageApiKey,
                    onStatusUpdate = { status ->
                        _streamingState.value = _streamingState.value?.copy(statusText = status)
                    }
                )
                val statsText = if (currentSettings.showDeviceStats) {
                    String.format(
                        Locale.US,
                        "%s · %s · %.1fs",
                        result.modelUsed,
                        aspect.label,
                        result.durationMs / 1000.0
                    )
                } else {
                    null
                }
                val assistantMsg = MessageEntity(
                    id = streamMsgId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = promptText,
                    attachmentKind = "generated_image",
                    attachmentLabel = aspect.label,
                    attachmentText = result.filePath,
                    generationStats = statsText,
                    isError = false,
                    timestamp = System.currentTimeMillis()
                )
                saveAssistantMessage(assistantMsg, currentSettings.saveHistoryLocally)
            } catch (_: TimeoutCancellationException) {
                Log.e(TAG, "Free image generation timed out")
                saveAssistantMessage(
                    MessageEntity(
                        id = streamMsgId,
                        conversationId = conversationId,
                        role = MessageRole.ASSISTANT,
                        content = "Free image servers timed out because traffic was very busy. Please try again!",
                        isError = true,
                        timestamp = System.currentTimeMillis()
                    ),
                    currentSettings.saveHistoryLocally
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.e(TAG, "Free image generation failed", e)
                val raw = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Photo generation failed. Please try again."
                saveAssistantMessage(
                    MessageEntity(
                        id = streamMsgId,
                        conversationId = conversationId,
                        role = MessageRole.ASSISTANT,
                        content = raw,
                        isError = true,
                        timestamp = System.currentTimeMillis()
                    ),
                    currentSettings.saveHistoryLocally
                )
            } finally {
                _streamingState.value = null
                _isGenerating.value = false
                generationJob = null
            }
        }
    }

    private suspend fun runGeneration(
        conversationId: String,
        historyBeforePrompt: List<MessageEntity>,
        promptForModel: String,
        imageFilePaths: List<String>
    ) {
        val currentSettings = settings.value
        val mode = currentSettings.aiMode
        val language = currentSettings.language
        val selectedModel = OnlineModelCatalog.byId(currentSettings.selectedModelId)

        if (!aiManager.isNetworkAvailable()) {
            val offlineMsg = MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "No internet connection detected. Loom Chat runs online so it needs zero model downloads — please reconnect and try again.",
                isError = true,
                timestamp = System.currentTimeMillis()
            )
            saveAssistantMessage(offlineMsg, currentSettings.saveHistoryLocally)
            return
        }

        // Keep multi-turn history inside the mode's context budget using token estimation.
        val systemTokens = ContextBudgetManager.estimateTokens(
            ContextBudgetManager.buildSystemInstruction(mode, language)
        )
        val promptTokens = ContextBudgetManager.estimateTokens(promptForModel) + 24
        val remainingBudget = (mode.maxContextTokens - systemTokens - promptTokens - 512).coerceAtLeast(0)
        val includedHistoryRev = mutableListOf<MessageEntity>()
        var usedHistoryTokens = 0
        val validHistory = historyBeforePrompt.filter { !it.isError && it.content.isNotBlank() }
        for (msg in validHistory.asReversed()) {
            val tok = ContextBudgetManager.estimateTokens(msg.content) + 8
            if (usedHistoryTokens + tok > remainingBudget) break
            includedHistoryRev.add(msg)
            usedHistoryTokens += tok
        }
        val includedHistory = includedHistoryRev.asReversed()
        val droppedCount = validHistory.size - includedHistory.size
        val estimatedTotalTokens = systemTokens + usedHistoryTokens + promptTokens

        val streamMsgId = UUID.randomUUID().toString()
        _isGenerating.value = true
        _lastContextInfo.value = "$estimatedTotalTokens / ${mode.maxContextTokens} ctx tokens"
        val initialStatus = if (imageFilePaths.isNotEmpty()) {
            "Analyzing media with ${selectedModel.displayName}…"
        } else {
            "Thinking with ${selectedModel.displayName}…"
        }
        _streamingState.value = StreamingMessageState(
            conversationId = conversationId,
            messageId = streamMsgId,
            content = "",
            statusText = initialStatus,
            includedHistoryCount = includedHistory.size,
            droppedHistoryCount = droppedCount,
            estimatedContextTokens = estimatedTotalTokens,
            maxContextTokens = mode.maxContextTokens
        )

        var latestPartial = ""
        generationJob = viewModelScope.launch {
            try {
                val result = aiManager.generateStreaming(
                    selectedModel = selectedModel,
                    mode = mode,
                    language = language,
                    history = includedHistory,
                    promptText = promptForModel,
                    imageFilePaths = imageFilePaths,
                    onPartialText = { partial, activeModelId ->
                        latestPartial = partial
                        val label = OnlineModelCatalog.byId(activeModelId).displayName
                        _streamingState.value = _streamingState.value?.copy(
                            content = partial,
                            statusText = if (partial.isEmpty()) "Retrying with $label…" else "Streaming · $label"
                        )
                    }
                )

                val statsText = if (currentSettings.showDeviceStats) {
                    val secs = result.durationMs / 1000.0
                    val fallbackTag = if (result.usedFallback) " (fallback)" else ""
                    String.format(Locale.US, "%s%s · %.1fs", result.modelUsed, fallbackTag, secs)
                } else {
                    null
                }

                val assistantMsg = MessageEntity(
                    id = streamMsgId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = result.text,
                    generationStats = statsText,
                    isError = false,
                    timestamp = System.currentTimeMillis()
                )
                saveAssistantMessage(assistantMsg, currentSettings.saveHistoryLocally)
            } catch (_: TimeoutCancellationException) {
                Log.e(TAG, "Online AI request timed out after fallback attempt")
                val errMsg = MessageEntity(
                    id = streamMsgId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = "The request timed out. Please check your connection and try again.",
                    isError = true,
                    timestamp = System.currentTimeMillis()
                )
                saveAssistantMessage(errMsg, currentSettings.saveHistoryLocally)
            } catch (cancel: CancellationException) {
                if (latestPartial.isNotBlank()) {
                    val stoppedMsg = MessageEntity(
                        id = streamMsgId,
                        conversationId = conversationId,
                        role = MessageRole.ASSISTANT,
                        content = latestPartial.trimEnd(),
                        generationStats = "Stopped",
                        isError = false,
                        isStopped = true,
                        timestamp = System.currentTimeMillis()
                    )
                    saveAssistantMessage(stoppedMsg, currentSettings.saveHistoryLocally)
                }
                throw cancel
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI generation failed", e)
                val friendly = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Online AI request failed. Please try again."
                val errMsg = MessageEntity(
                    id = streamMsgId,
                    conversationId = conversationId,
                    role = MessageRole.ASSISTANT,
                    content = friendly,
                    isError = true,
                    timestamp = System.currentTimeMillis()
                )
                saveAssistantMessage(errMsg, currentSettings.saveHistoryLocally)
            } finally {
                _streamingState.value = null
                _isGenerating.value = false
                generationJob = null
            }
        }
    }

    private suspend fun saveAssistantMessage(msg: MessageEntity, saveLocal: Boolean) {
        if (saveLocal) {
            repository.upsertMessage(msg)
        } else {
            inMemoryEphemeralMessages.value = inMemoryEphemeralMessages.value + msg
        }
    }

    private fun buildUserPromptWithAttachment(userText: String, attachment: PendingAttachment?): String {
        if (attachment?.kind != AttachmentKind.TEXT_FILE || attachment.extractedText.isNullOrBlank()) {
            return userText
        }
        return buildString {
            append(userText)
            append("\n\n[Attached file: ")
            append(attachment.displayName)
            append("]\n```\n")
            append(attachment.extractedText)
            append("\n```")
        }
    }

    private fun deriveChatTitle(firstPrompt: String): String {
        val singleLine = firstPrompt.replace('\n', ' ').trim()
        return if (singleLine.length <= 44) singleLine else singleLine.take(43).trimEnd() + "…"
    }

    private fun queryDisplayInfo(uri: Uri): Pair<String, Long> {
        var displayName = "attachment"
        var size = 0L
        runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return displayName to size
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setFontScale(option: FontScaleOption) {
        viewModelScope.launch { settingsStore.setFontScale(option) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            settingsStore.setLanguage(lang)
            _snackbarEvents.tryEmit("Language: ${lang.label}")
        }
    }

    fun setEnterToSend(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setEnterToSend(enabled) }
    }

    fun setSaveHistoryLocally(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSaveHistoryLocally(enabled) }
    }

    fun setShowDeviceStats(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowDeviceStats(enabled) }
    }

    fun setFreeImageApiKey(key: String) {
        viewModelScope.launch {
            settingsStore.setFreeImageApiKey(key)
            val msg = if (key.isBlank()) "Photo boost key cleared (using zero-key mode)" else "Photo boost key saved"
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun clearAllChatHistory() {
        stopGeneration()
        stopSpeaking()
        viewModelScope.launch {
            repository.deleteAllData()
            withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                runCatching { File(app.filesDir, "generated_images").deleteRecursively() }
            }
            inMemoryEphemeralMessages.value = emptyList()
            _activeConversationId.value = null
            _lastContextInfo.value = null
            _snackbarEvents.tryEmit("All chat history cleared")
        }
    }

    fun clearAllLocalData() {
        stopGeneration()
        stopSpeaking()
        viewModelScope.launch {
            repository.deleteAllData()
            settingsStore.clearAllSettings()
            withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                runCatching { File(app.filesDir, "models").deleteRecursively() }
                runCatching { File(app.filesDir, "generated_images").deleteRecursively() }
                runCatching { File(app.cacheDir, "media").deleteRecursively() }
            }
            inMemoryEphemeralMessages.value = emptyList()
            _activeConversationId.value = null
            _lastContextInfo.value = null
            refreshStorageInfo()
            _snackbarEvents.tryEmit("All local data and cache cleared")
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopGeneration()
        ttsManager.shutdown()
    }
}
