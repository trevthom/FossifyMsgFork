package org.fossify.messages.models

import kotlinx.serialization.Serializable

const val FORK_BACKUP_FORMAT = 1

@Serializable
data class ForkBackup(
    val format: Int = 0,
    val appVersion: Int = 0,
    val createdAt: Long = 0L,
    val booleanSettings: Map<String, Boolean> = emptyMap(),
    val intSettings: Map<String, Int> = emptyMap(),
    val longSettings: Map<String, Long> = emptyMap(),
    val stringSettings: Map<String, String> = emptyMap(),
    val groups: List<ForkBackupGroup> = emptyList(),
)

@Serializable
data class ForkBackupGroup(
    val name: String = "",
    val members: List<ForkBackupMember> = emptyList(),
    val customNotifications: Boolean = false,
    val photo: String = "",
)

@Serializable
data class ForkBackupMember(
    val name: String = "",
    val phoneNumber: String = "",
    val photoUri: String = "",
)
