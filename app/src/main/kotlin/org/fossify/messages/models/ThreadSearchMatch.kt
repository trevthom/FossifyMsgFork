package org.fossify.messages.models

data class ThreadSearchMatch(
    val messageId: Long,
    val isMms: Boolean,
    val body: String,
    val date: Int,
    val senderName: String,
    val photoUri: String,
)
