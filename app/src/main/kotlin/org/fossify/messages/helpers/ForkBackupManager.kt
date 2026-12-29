package org.fossify.messages.helpers

import android.net.Uri
import android.util.Base64
import kotlinx.serialization.json.Json
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.messages.BuildConfig
import org.fossify.messages.R
import org.fossify.messages.activities.SimpleActivity
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.updateGroupConversationTitles
import org.fossify.messages.models.ContactGroup
import org.fossify.messages.models.ContactGroupMember
import org.fossify.messages.models.FORK_BACKUP_FORMAT
import org.fossify.messages.models.ForkBackup
import org.fossify.messages.models.ForkBackupGroup
import org.fossify.messages.models.ForkBackupMember
import org.fossify.messages.models.groupPhoneKey
import java.io.File

class ForkBackupManager(private val activity: SimpleActivity) {
    private val config = activity.config
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun backupTo(uri: Uri, onDone: () -> Unit) {
        ensureBackgroundThread {
            try {
                val backup = createBackup()
                val text = json.encodeToString(ForkBackup.serializer(), backup)
                val output = activity.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Cannot open the selected file")
                output.buffered().use { it.write(text.toByteArray(Charsets.UTF_8)) }
                activity.toast(R.string.backup_saved)
            } catch (e: Throwable) {
                activity.showErrorToast(e.toString())
            }
            activity.runOnUiThread { onDone() }
        }
    }

    fun readBackup(uri: Uri, callback: (ForkBackup?) -> Unit) {
        ensureBackgroundThread {
            val backup = try {
                val input = activity.contentResolver.openInputStream(uri)
                if (input == null) {
                    activity.toast(org.fossify.commons.R.string.invalid_file_format)
                    null
                } else {
                    val text = input.buffered().use { it.readBytes().toString(Charsets.UTF_8) }
                    val parsed = json.decodeFromString(ForkBackup.serializer(), text)
                    val hasContent = parsed.booleanSettings.isNotEmpty() ||
                        parsed.intSettings.isNotEmpty() ||
                        parsed.longSettings.isNotEmpty() ||
                        parsed.stringSettings.isNotEmpty() ||
                        parsed.groups.isNotEmpty()
                    if (parsed.format != FORK_BACKUP_FORMAT || !hasContent) {
                        activity.toast(org.fossify.commons.R.string.invalid_file_format)
                        null
                    } else {
                        parsed
                    }
                }
            } catch (e: Exception) {
                activity.toast(org.fossify.commons.R.string.invalid_file_format)
                null
            }
            activity.runOnUiThread { callback(backup) }
        }
    }

    fun restoreBackup(backup: ForkBackup, onDone: () -> Unit) {
        ensureBackgroundThread {
            try {
                applySettings(backup)
                restoreGroups(backup)
                activity.updateGroupConversationTitles()
                refreshConversations()
                activity.toast(R.string.backup_restored)
            } catch (e: Throwable) {
                activity.showErrorToast(e.toString())
            }
            activity.runOnUiThread { onDone() }
        }
    }

    private fun createBackup(): ForkBackup {
        val booleanSettings = linkedMapOf(
            "show_character_counter" to config.showCharacterCounter,
            "use_simple_characters" to config.useSimpleCharacters,
            "enable_delivery_reports" to config.enableDeliveryReports,
            "send_long_message_mms" to config.sendLongMessageMMS,
            "send_group_message_mms" to config.sendGroupMessageMMS,
            "keep_conversations_archived" to config.keepConversationsArchived,
            "export_sms" to config.exportSms,
            "export_mms" to config.exportMms,
            "import_sms" to config.importSms,
            "import_mms" to config.importMms,
            "use_24_hour_format" to config.use24HourFormat,
            "is_system_theme_enabled" to config.isSystemThemeEnabled,
        )
        val intSettings = linkedMapOf(
            "font_size" to config.fontSize,
            "lock_screen_visibility" to config.lockScreenVisibilitySetting,
            "text_color" to config.textColor,
            "background_color" to config.backgroundColor,
            "primary_color" to config.primaryColor,
            "accent_color" to config.accentColor,
            "app_icon_color" to config.appIconColor,
            "custom_text_color" to config.customTextColor,
            "custom_background_color" to config.customBackgroundColor,
            "custom_primary_color" to config.customPrimaryColor,
            "custom_accent_color" to config.customAccentColor,
            "custom_app_icon_color" to config.customAppIconColor,
        )
        val longSettings = linkedMapOf(
            "mms_file_size_limit" to config.mmsFileSizeLimit,
        )
        val stringSettings = linkedMapOf(
            "date_format" to config.dateFormat,
        )
        val groups = config.contactGroups.map { group ->
            ForkBackupGroup(
                name = group.name,
                members = group.members.map { member ->
                    ForkBackupMember(member.name, member.phoneNumber, member.photoUri)
                },
                customNotifications = group.customNotifications,
                photo = readPhotoBase64(group.photoUri).orEmpty(),
            )
        }

        return ForkBackup(
            format = FORK_BACKUP_FORMAT,
            appVersion = BuildConfig.VERSION_CODE,
            createdAt = System.currentTimeMillis(),
            booleanSettings = booleanSettings,
            intSettings = intSettings,
            longSettings = longSettings,
            stringSettings = stringSettings,
            groups = groups,
        )
    }

    private fun readPhotoBase64(photoUri: String): String? {
        if (photoUri.isBlank()) return null
        return try {
            val file = File(photoUri)
            if (!file.exists()) {
                null
            } else {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun applySettings(backup: ForkBackup) {
        backup.booleanSettings.forEach { (key, value) -> applyBooleanSetting(key, value) }
        backup.intSettings.forEach { (key, value) -> applyIntSetting(key, value) }
        backup.longSettings.forEach { (key, value) -> applyLongSetting(key, value) }
        backup.stringSettings.forEach { (key, value) -> applyStringSetting(key, value) }
    }

    private fun applyBooleanSetting(key: String, value: Boolean) {
        when (key) {
            "show_character_counter" -> config.showCharacterCounter = value
            "use_simple_characters" -> config.useSimpleCharacters = value
            "enable_delivery_reports" -> config.enableDeliveryReports = value
            "send_long_message_mms" -> config.sendLongMessageMMS = value
            "send_group_message_mms" -> config.sendGroupMessageMMS = value
            "keep_conversations_archived" -> config.keepConversationsArchived = value
            "export_sms" -> config.exportSms = value
            "export_mms" -> config.exportMms = value
            "import_sms" -> config.importSms = value
            "import_mms" -> config.importMms = value
            "use_24_hour_format" -> config.use24HourFormat = value
            "is_system_theme_enabled" -> config.isSystemThemeEnabled = value
        }
    }

    private fun applyIntSetting(key: String, value: Int) {
        when (key) {
            "font_size" -> config.fontSize = value
            "lock_screen_visibility" -> config.lockScreenVisibilitySetting = value
            "text_color" -> config.textColor = value
            "background_color" -> config.backgroundColor = value
            "primary_color" -> config.primaryColor = value
            "accent_color" -> config.accentColor = value
            "app_icon_color" -> config.appIconColor = value
            "custom_text_color" -> config.customTextColor = value
            "custom_background_color" -> config.customBackgroundColor = value
            "custom_primary_color" -> config.customPrimaryColor = value
            "custom_accent_color" -> config.customAccentColor = value
            "custom_app_icon_color" -> config.customAppIconColor = value
        }
    }

    private fun applyLongSetting(key: String, value: Long) {
        when (key) {
            "mms_file_size_limit" -> config.mmsFileSizeLimit = value
        }
    }

    private fun applyStringSetting(key: String, value: String) {
        when (key) {
            "date_format" -> if (value.isNotBlank()) config.dateFormat = value
        }
    }

    private fun restoreGroups(backup: ForkBackup) {
        config.contactGroups.forEach { group ->
            deleteGroupPhotoFile(group.photoUri)
            activity.deleteGroupNotificationChannel(group.id)
        }

        val restoredGroups = ArrayList<ContactGroup>()
        var nextId = System.currentTimeMillis()
        backup.groups.forEach { backupGroup ->
            val name = backupGroup.name.trim()
            val members = backupGroup.members
                .filter { it.phoneNumber.isNotBlank() }
                .distinctBy { groupPhoneKey(it.phoneNumber) }
                .map { ContactGroupMember(it.name, it.phoneNumber, it.photoUri) }
            if (name.isEmpty() || members.isEmpty()) {
                return@forEach
            }

            val groupId = nextId++
            val photoUri = if (backupGroup.photo.isNotEmpty()) {
                activity.saveGroupPhotoFromBase64(groupId, backupGroup.photo).orEmpty()
            } else {
                ""
            }
            val group = ContactGroup(
                id = groupId,
                name = name,
                members = members,
                customNotifications = backupGroup.customNotifications,
                photoUri = photoUri,
            )
            restoredGroups.add(group)
            if (group.customNotifications) {
                activity.createGroupNotificationChannel(group.id, group.name)
            }
        }
        config.contactGroups = restoredGroups
    }
}
