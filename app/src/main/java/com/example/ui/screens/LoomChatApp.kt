package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageRole
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.data.model.OnlineModelCatalog
import com.example.ui.components.ChatComposer
import com.example.ui.components.EmptyChatWelcome
import com.example.ui.components.MessageBubbleRow
import com.example.ui.components.SidebarContent
import com.example.ui.components.StreamingBubbleRow
import com.example.ui.state.AppDestination
import com.example.ui.state.ChatViewModel
import com.example.ui.theme.LocalLoomColors
import kotlinx.coroutines.launch
import java.io.File

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun LoomChatApp(viewModel: ChatViewModel) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cacheBytes by viewModel.cacheBytes.collectAsStateWithLifecycle()
    val legacyModelsBytes by viewModel.legacyModelsBytes.collectAsStateWithLifecycle()

    val activeConversations by viewModel.activeConversations.collectAsStateWithLifecycle()
    val archivedConversations by viewModel.archivedConversations.collectAsStateWithLifecycle()
    val searchedConversations by viewModel.searchedConversations.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()

    val savedMessages by viewModel.currentMessages.collectAsStateWithLifecycle()
    val ephemeralMessages by viewModel.ephemeralMessages.collectAsStateWithLifecycle()
    val messages = if (settings.saveHistoryLocally) savedMessages else ephemeralMessages

    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val streamingState by viewModel.streamingState.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val lastContextInfo by viewModel.lastContextInfo.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val conversationCount by viewModel.conversationCount.collectAsStateWithLifecycle()
    val messageCount by viewModel.messageCount.collectAsStateWithLifecycle()
    val isImageMode by viewModel.isImageMode.collectAsStateWithLifecycle()
    val imageAspect by viewModel.imageAspect.collectAsStateWithLifecycle()

    val selectedModel = OnlineModelCatalog.byId(settings.selectedModelId)

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var confirmClearConversation by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(editingMessage?.id) {
        editingMessage?.let { inputText = it.content }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Zero-permission Photo Picker (Play Policy compliant)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.attachImage(it) }
    }

    // Zero-permission Video Picker (extracts 3 light keyframes to save mobile data)
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.attachVideo(it) }
    }

    // Zero-permission system voice dictation launcher
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                inputText = if (inputText.isBlank()) spoken else "${inputText.trimEnd()} $spoken"
            }
        }
    }

    // Zero-permission SAF document picker for text/code files
    val textFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.attachTextFile(it) }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    val sidebarContent: @Composable () -> Unit = {
        SidebarContent(
            activeConversations = activeConversations,
            archivedConversations = archivedConversations,
            searchedConversations = searchedConversations,
            activeConversationId = activeConversationId,
            searchQuery = searchQuery,
            showArchived = showArchived,
            selectedModelName = selectedModel.displayName,
            onSearchChange = viewModel::updateSearchQuery,
            onNewChat = {
                viewModel.startNewChat()
                inputText = ""
                scope.launch { drawerState.close() }
            },
            onSelectConversation = { conv ->
                viewModel.selectConversation(conv)
                scope.launch { drawerState.close() }
            },
            onRenameRequest = { renameTarget = it },
            onTogglePin = viewModel::togglePinConversation,
            onToggleArchive = viewModel::toggleArchiveConversation,
            onDeleteRequest = { deleteTarget = it },
            onToggleShowArchived = viewModel::toggleShowArchived,
            onOpenModels = {
                viewModel.navigateTo(AppDestination.Models)
                scope.launch { drawerState.close() }
            },
            onOpenSettings = {
                viewModel.navigateTo(AppDestination.Settings)
                scope.launch { drawerState.close() }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp

        val mainContent: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    label = "screen_transition"
                ) { dest ->
                    when (dest) {
                        AppDestination.Models -> ModelsScreen(
                            settings = settings,
                            cacheBytes = cacheBytes,
                            legacyModelsBytes = legacyModelsBytes,
                            onBack = { viewModel.navigateTo(AppDestination.Chat) },
                            onSelectModel = viewModel::selectOnlineModel,
                            onClearMediaCache = viewModel::clearMediaCache,
                            onClearLegacyModels = viewModel::clearLegacyOfflineModels
                        )

                        AppDestination.Settings -> SettingsScreen(
                            settings = settings,
                            selectedModelName = selectedModel.displayName,
                            conversationCount = conversationCount,
                            messageCount = messageCount,
                            cacheBytes = cacheBytes,
                            legacyModelsBytes = legacyModelsBytes,
                            onBack = { viewModel.navigateTo(AppDestination.Chat) },
                            onOpenModels = { viewModel.navigateTo(AppDestination.Models) },
                            onSelectTheme = viewModel::setThemeMode,
                            onSelectFontScale = viewModel::setFontScale,
                            onSelectLanguage = viewModel::setLanguage,
                            onToggleEnterToSend = viewModel::setEnterToSend,
                            onToggleSaveHistory = viewModel::setSaveHistoryLocally,
                            onToggleShowStats = viewModel::setShowDeviceStats,
                            onSaveFreeImageKey = viewModel::setFreeImageApiKey,
                            onClearMediaCache = viewModel::clearMediaCache,
                            onClearLegacyModels = viewModel::clearLegacyOfflineModels,
                            onClearChatHistory = viewModel::clearAllChatHistory,
                            onClearAllData = viewModel::clearAllLocalData
                        )

                        AppDestination.Chat -> {
                            val listState = rememberLazyListState()
                            val isNearBottom by remember {
                                derivedStateOf {
                                    val info = listState.layoutInfo
                                    val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    info.totalItemsCount <= 1 || lastVisible >= info.totalItemsCount - 2
                                }
                            }
                            val streamTick = (streamingState?.content?.length ?: 0) / 80
                            LaunchedEffect(messages.size) {
                                val totalItems = messages.size + if (streamingState != null) 1 else 0
                                if (totalItems > 0) {
                                    listState.animateScrollToItem(totalItems - 1)
                                }
                            }
                            LaunchedEffect(streamTick) {
                                if (streamingState != null && isNearBottom) {
                                    val totalItems = messages.size + 1
                                    listState.scrollToItem(totalItems - 1, Int.MAX_VALUE / 2)
                                }
                            }

                            Column(modifier = Modifier.fillMaxSize()) {
                                ChatTopBar(
                                    showMenuButton = !isExpanded,
                                    selectedMode = settings.aiMode,
                                    selectedLanguage = settings.language,
                                    isGenerating = isGenerating,
                                    hasMessages = messages.isNotEmpty(),
                                    onOpenMenu = { scope.launch { drawerState.open() } },
                                    onSelectMode = viewModel::setAiMode,
                                    onSelectLanguage = viewModel::setLanguage,
                                    onOpenModels = { viewModel.navigateTo(AppDestination.Models) },
                                    onClearChat = { confirmClearConversation = true },
                                    onNewChat = {
                                        viewModel.startNewChat()
                                        inputText = ""
                                    }
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    if (messages.isEmpty() && streamingState == null) {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            contentPadding = PaddingValues(vertical = 12.dp)
                                        ) {
                                            item {
                                                EmptyChatWelcome(
                                                    selectedModelName = selectedModel.displayName,
                                                    selectedMode = settings.aiMode,
                                                    onStarterClick = { starter ->
                                                        viewModel.setImageMode(false)
                                                        viewModel.sendMessage(starter)
                                                    },
                                                    onImageStarterClick = { prompt ->
                                                        viewModel.setImageMode(true)
                                                        viewModel.sendMessage(prompt)
                                                    }
                                                )
                                            }
                                        }
                                    } else {
                                        val lastAssistantId = remember(messages) {
                                            messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
                                        }
                                        LazyColumn(
                                            state = listState,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 780.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                                            verticalArrangement = Arrangement.spacedBy(18.dp)
                                        ) {
                                            itemsIndexed(
                                                items = messages,
                                                key = { _, m -> m.id },
                                                contentType = { _, m -> m.role }
                                            ) { _, msg ->
                                                MessageBubbleRow(
                                                    message = msg,
                                                    isLastAssistant = msg.id == lastAssistantId,
                                                    isGenerating = isGenerating,
                                                    isSpeaking = msg.id == speakingMessageId,
                                                    onCopy = {
                                                        scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                                                    },
                                                    onRegenerate = viewModel::regenerateLastResponse,
                                                    onEdit = viewModel::startEditingMessage,
                                                    onToggleSpeak = viewModel::toggleSpeakMessage,
                                                    onSaveImage = viewModel::saveGeneratedImage,
                                                    onShareImage = viewModel::shareGeneratedImage,
                                                    onPreviewImage = { path -> previewImagePath = path }
                                                )
                                            }
                                            streamingState?.let { stream ->
                                                item(key = "streaming-${stream.messageId}") {
                                                    StreamingBubbleRow(streaming = stream)
                                                }
                                            }
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ChatComposer(
                                        value = inputText,
                                        onValueChange = { inputText = it },
                                        onSend = {
                                            val editing = editingMessage
                                            val draft = inputText
                                            if (editing != null) {
                                                viewModel.submitEditedMessage(editing, draft)
                                                inputText = ""
                                            } else {
                                                viewModel.sendMessage(draft)
                                                inputText = ""
                                            }
                                        },
                                        onStop = viewModel::stopGeneration,
                                        onPickTextFile = {
                                            textFilePickerLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                                        },
                                        onPickImage = {
                                            imagePickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        onPickVideo = {
                                            videoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        },
                                        onVoiceInput = {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                if (settings.language.localeTag.isNotBlank()) {
                                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.language.localeTag)
                                                }
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in ${settings.language.label}")
                                            }
                                            try {
                                                voiceLauncher.launch(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Voice input is not available on this device.")
                                                }
                                            }
                                        },
                                        onRemoveAttachment = viewModel::removeAttachment,
                                        onCancelEdit = {
                                            viewModel.cancelEditingMessage()
                                            inputText = ""
                                        },
                                        onToggleImageMode = viewModel::toggleImageMode,
                                        onSelectImageAspect = viewModel::setImageAspect,
                                        isImageMode = isImageMode,
                                        imageAspect = imageAspect,
                                        pendingAttachment = pendingAttachment,
                                        editingMessage = editingMessage,
                                        isGenerating = isGenerating,
                                        enterToSend = settings.enterToSend,
                                        contextInfoText = lastContextInfo,
                                        modifier = Modifier.widthIn(max = 780.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isExpanded) {
            PermanentNavigationDrawer(drawerContent = sidebarContent, content = mainContent)
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = sidebarContent,
                content = mainContent
            )
        }
    }

    renameTarget?.let { target ->
        var titleDraft by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameConversation(target.id, titleDraft)
                    renameTarget = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete chat?") },
            text = { Text("\"${target.title}\" and its local messages will be permanently removed.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteConversation(target.id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (confirmClearConversation) {
        AlertDialog(
            onDismissRequest = { confirmClearConversation = false },
            title = { Text("Clear conversation?") },
            text = { Text("All messages in this chat will be removed from local storage.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearConversation = false
                    viewModel.clearCurrentConversation()
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearConversation = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    previewImagePath?.let { path ->
        Dialog(
            onDismissRequest = { previewImagePath = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                AsyncImage(
                    model = File(path),
                    contentDescription = stringResource(R.string.cd_preview_image),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                IconButton(
                    onClick = { previewImagePath = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .testTag("close_image_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_image_preview),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatTopBar(
    showMenuButton: Boolean,
    selectedMode: AiMode,
    selectedLanguage: AppLanguage,
    isGenerating: Boolean,
    hasMessages: Boolean,
    onOpenMenu: () -> Unit,
    onSelectMode: (AiMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onOpenModels: () -> Unit,
    onClearChat: () -> Unit,
    onNewChat: () -> Unit
) {
    val loom = LocalLoomColors.current
    var modeMenuOpen by remember { mutableStateOf(false) }
    var langMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showMenuButton) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.testTag("open_sidebar_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = stringResource(R.string.cd_open_sidebar)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(12.dp))
        }

        Box(modifier = Modifier.weight(1f)) {
            Surface(
                onClick = { modeMenuOpen = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.testTag("mode_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (isGenerating) MaterialTheme.colorScheme.secondary else loom.statusReady,
                                CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${selectedMode.label} mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Switch AI mode",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = modeMenuOpen,
                onDismissRequest = { modeMenuOpen = false },
                modifier = Modifier.widthIn(min = 270.dp, max = 320.dp)
            ) {
                AiMode.entries.forEach { mode ->
                    val icon = when (mode) {
                        AiMode.FAST -> Icons.Outlined.Speed
                        AiMode.THINK -> Icons.Outlined.Lightbulb
                        AiMode.CREATIVE -> Icons.Outlined.AutoAwesome
                        AiMode.CODING -> Icons.Outlined.Code
                    }
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = "${mode.label} Mode" + if (mode == selectedMode) " · Active" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (mode == selectedMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.shortDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = if (mode == selectedMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            modeMenuOpen = false
                            onSelectMode(mode)
                        }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = stringResource(R.string.mode_disclaimer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                DropdownMenuItem(
                    text = { Text("Choose online model…") },
                    onClick = {
                        modeMenuOpen = false
                        onOpenModels()
                    }
                )
            }
        }

        Box(modifier = Modifier.padding(start = 6.dp)) {
            Surface(
                onClick = { langMenuOpen = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.testTag("language_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = stringResource(R.string.cd_language_picker),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (selectedLanguage == AppLanguage.AUTO) "Auto" else selectedLanguage.id.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
            DropdownMenu(
                expanded = langMenuOpen,
                onDismissRequest = { langMenuOpen = false },
                modifier = Modifier.widthIn(min = 210.dp, max = 270.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val active = lang == selectedLanguage
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = lang.label,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = if (active) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            langMenuOpen = false
                            onSelectLanguage(lang)
                        }
                    )
                }
            }
        }

        if (hasMessages) {
            IconButton(
                onClick = onClearChat,
                modifier = Modifier.testTag("clear_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = stringResource(R.string.clear_conversation),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(
            onClick = onNewChat,
            modifier = Modifier.testTag("topbar_new_chat_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.AddComment,
                contentDescription = stringResource(R.string.cd_new_chat),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
