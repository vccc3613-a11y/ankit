package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val aiMode: String = "fast",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: String, // "user" or "assistant"
    val content: String,
    val attachmentLabel: String? = null,
    val attachmentKind: String? = null, // "text_file" or "image"
    val attachmentText: String? = null,
    val isError: Boolean = false,
    val isStopped: Boolean = false,
    val generationStats: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

object MessageRole {
    const val USER = "user"
    const val ASSISTANT = "assistant"
}
