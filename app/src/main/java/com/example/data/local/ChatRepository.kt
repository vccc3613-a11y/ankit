package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ChatRepository(private val chatDao: ChatDao) {
    val activeConversations: Flow<List<ConversationEntity>> = chatDao.observeActiveConversations()
    val archivedConversations: Flow<List<ConversationEntity>> = chatDao.observeArchivedConversations()
    val conversationCount: Flow<Int> = chatDao.observeConversationCount()
    val messageCount: Flow<Int> = chatDao.observeMessageCount()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        chatDao.observeMessages(conversationId)

    fun searchConversations(query: String): Flow<List<ConversationEntity>> =
        chatDao.searchConversations(query)

    suspend fun getConversation(id: String): ConversationEntity? = chatDao.getConversation(id)

    suspend fun getMessages(conversationId: String): List<MessageEntity> =
        chatDao.getMessages(conversationId)

    suspend fun createConversation(title: String, aiModeId: String): ConversationEntity {
        val conversation = ConversationEntity(
            title = title.ifBlank { "New chat" }.take(64),
            aiMode = aiModeId
        )
        chatDao.upsertConversation(conversation)
        return conversation
    }

    suspend fun upsertMessage(message: MessageEntity) {
        chatDao.upsertMessage(message)
        chatDao.touchConversation(message.conversationId, message.timestamp)
    }

    suspend fun renameConversation(id: String, newTitle: String) {
        val clean = newTitle.trim().take(80)
        if (clean.isNotEmpty()) {
            chatDao.renameConversation(id, clean)
        }
    }

    suspend fun setPinned(id: String, pinned: Boolean) = chatDao.setPinned(id, pinned)

    suspend fun setArchived(id: String, archived: Boolean) = chatDao.setArchived(id, archived)

    suspend fun setAiMode(id: String, modeId: String) = chatDao.setAiMode(id, modeId)

    suspend fun deleteConversation(id: String) = chatDao.deleteConversation(id)

    suspend fun clearMessages(conversationId: String) = chatDao.clearMessages(conversationId)

    suspend fun deleteMessagesFrom(conversationId: String, fromTimestamp: Long) =
        chatDao.deleteMessagesFrom(conversationId, fromTimestamp)

    suspend fun deleteMessage(messageId: String) = chatDao.deleteMessage(messageId)

    suspend fun deleteAllData() = chatDao.deleteAllConversations()
}
