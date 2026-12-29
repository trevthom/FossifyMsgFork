package org.fossify.messages.activities

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.bumptech.glide.Glide
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.underlineText
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.value
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.PERMISSION_READ_CONTACTS
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.SimpleContact
import org.fossify.messages.R
import org.fossify.messages.adapters.GroupMembersAdapter
import org.fossify.messages.databinding.ActivityGroupEditorBinding
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.updateGroupConversationTitlesAsync
import org.fossify.messages.helpers.GROUP_ID
import org.fossify.messages.helpers.GROUP_MEMBERS
import org.fossify.messages.helpers.GROUP_NAME
import org.fossify.messages.helpers.createGroupNotificationChannel
import org.fossify.messages.helpers.deleteGroupNotificationChannel
import org.fossify.messages.helpers.deleteGroupPhotoFile
import org.fossify.messages.helpers.groupNotificationChannelId
import org.fossify.messages.helpers.saveGroupPhoto
import org.fossify.messages.models.ContactGroup
import org.fossify.messages.models.ContactGroupMember
import org.fossify.messages.models.GroupMemberRow
import org.fossify.messages.models.groupPhoneKey
import org.fossify.messages.models.hasSameMembers

class GroupEditorActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityGroupEditorBinding::inflate)
    private val selectedMembers = LinkedHashMap<String, ContactGroupMember>()
    private var editingGroupId = 0L
    private var groupId = 0L
    private var currentPhotoUri = ""
    private var savedPhotoUri = ""
    private var savedCustomNotifications = false
    private var groupSaved = false
    private var membersAdapter: GroupMembersAdapter? = null
    private val contactsHelper by lazy { SimpleContactsHelper(this) }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            setGroupPhoto(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.groupMembersList))

        editingGroupId = intent.getLongExtra(GROUP_ID, 0L)
        groupId = if (editingGroupId != 0L) editingGroupId else System.currentTimeMillis()
        val existingGroup = if (editingGroupId != 0L) {
            config.contactGroups.firstOrNull { it.id == editingGroupId }
        } else {
            null
        }
        if (editingGroupId != 0L && existingGroup == null) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
            finish()
            return
        }

        title = getString(if (editingGroupId != 0L) R.string.edit_group else R.string.new_group)
        binding.groupEditorToolbar.title = title
        if (existingGroup != null) {
            binding.groupNameInput.setText(existingGroup.name)
            binding.groupCustomNotifications.isChecked = existingGroup.customNotifications
            savedCustomNotifications = existingGroup.customNotifications
            currentPhotoUri = existingGroup.photoUri
            savedPhotoUri = existingGroup.photoUri
            existingGroup.members.forEach { member ->
                val key = groupPhoneKey(member.phoneNumber)
                if (key.isNotEmpty()) {
                    selectedMembers[key] = member
                }
            }
        } else {
            prefillFromIntent()
        }

        binding.groupEditorToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.save_group -> {
                    saveGroup()
                    true
                }
                R.id.delete_group -> {
                    askDeleteGroup()
                    true
                }
                else -> false
            }
        }
        binding.groupEditorToolbar.menu.findItem(R.id.delete_group).isVisible =
            editingGroupId != 0L

        binding.groupPhoto.setOnClickListener {
            pickPhoto.launch("image/*")
        }
        binding.groupRemovePhoto.setOnClickListener {
            currentPhotoUri = ""
            refreshGroupPhoto()
        }
        binding.groupCustomNotificationsHolder.setOnClickListener {
            binding.groupCustomNotifications.toggle()
            updateCustomNotificationsState()
        }
        binding.groupCustomizeNotifications.setOnClickListener {
            openGroupNotificationSettings()
        }
        updateCustomNotificationsState()

        binding.groupMembersPlaceholder2.setOnClickListener {
            checkContactsPermission()
        }

        updateMembersCount()
        checkContactsPermission()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.groupEditorAppbar, NavigationIcon.Arrow)
        updateTextColors(binding.groupEditorHolder)
        binding.membersLabel.setTextColor(getProperPrimaryColor())
        binding.membersCount.setTextColor(getProperTextColor())
        binding.groupMembersPlaceholder.setTextColor(getProperTextColor())
        binding.groupMembersPlaceholder2.setTextColor(getProperPrimaryColor())
        binding.groupMembersPlaceholder2.underlineText()
        binding.groupCustomizeNotifications.setTextColor(getProperPrimaryColor())
        binding.groupRemovePhoto.setTextColor(getProperPrimaryColor())
        refreshGroupPhoto()
    }

    override fun finish() {
        if (!groupSaved) {
            if (editingGroupId == 0L) {
                deleteGroupPhotoFile(currentPhotoUri)
                deleteGroupNotificationChannel(groupId)
            } else {
                if (currentPhotoUri != savedPhotoUri) {
                    deleteGroupPhotoFile(currentPhotoUri)
                }
                if (!savedCustomNotifications && binding.groupCustomNotifications.isChecked) {
                    deleteGroupNotificationChannel(groupId)
                }
            }
        }
        super.finish()
    }

    private fun currentGroupName(): String {
        return binding.groupNameInput.value.trim().ifEmpty { getString(R.string.group_name) }
    }

    private fun prefillFromIntent() {
        val groupName = intent.getStringExtra(GROUP_NAME).orEmpty()
        if (groupName.isNotEmpty()) {
            binding.groupNameInput.setText(groupName)
            binding.groupNameInput.setSelection(groupName.length)
        }

        val membersJson = intent.getStringExtra(GROUP_MEMBERS) ?: return
        val members = try {
            val type = object : TypeToken<List<ContactGroupMember>>() {}.type
            Gson().fromJson<List<ContactGroupMember>>(membersJson, type)
        } catch (e: Exception) {
            null
        }
        members.orEmpty().forEach { member ->
            val key = groupPhoneKey(member.phoneNumber)
            if (key.isNotEmpty()) {
                selectedMembers[key] = member
            }
        }
    }

    private fun refreshGroupPhoto() {
        val placeholderName = currentGroupName()
        val placeholder = contactsHelper.getColoredGroupIcon(placeholderName)
        if (currentPhotoUri.isNotEmpty()) {
            contactsHelper.loadContactImage(
                path = currentPhotoUri,
                imageView = binding.groupPhoto,
                placeholderName = placeholderName,
                placeholderImage = placeholder
            )
        } else {
            Glide.with(this).clear(binding.groupPhoto)
            binding.groupPhoto.setImageDrawable(placeholder)
        }
        binding.groupRemovePhoto.beVisibleIf(currentPhotoUri.isNotEmpty())
    }

    private fun setGroupPhoto(uri: Uri) {
        ensureBackgroundThread {
            val newPath = saveGroupPhoto(groupId, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    if (newPath != null) {
                        deleteGroupPhotoFile(newPath)
                    }
                    return@runOnUiThread
                }
                if (newPath == null) {
                    toast(R.string.group_photo_error, length = Toast.LENGTH_LONG)
                    return@runOnUiThread
                }
                val oldPath = currentPhotoUri
                if (oldPath.isNotEmpty() && oldPath != newPath && oldPath != savedPhotoUri) {
                    deleteGroupPhotoFile(oldPath)
                }
                currentPhotoUri = newPath
                refreshGroupPhoto()
            }
        }
    }

    private fun updateCustomNotificationsState() {
        binding.groupCustomizeNotifications.beVisibleIf(binding.groupCustomNotifications.isChecked)
    }

    private fun openGroupNotificationSettings() {
        if (binding.groupCustomNotifications.isChecked) {
            createGroupNotificationChannel(groupId, currentGroupName())
        }
        try {
            startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, groupNotificationChannelId(groupId))
            })
        } catch (e: Exception) {
            toast(org.fossify.commons.R.string.unknown_error_occurred)
        }
    }

    private fun checkContactsPermission() {
        handlePermission(PERMISSION_READ_CONTACTS) { granted ->
            if (granted) {
                loadContacts()
            } else {
                showContactsPlaceholder(
                    org.fossify.commons.R.string.no_access_to_contacts,
                    showPermissionButton = true
                )
            }
        }
    }

    private fun loadContacts() {
        SimpleContactsHelper(this).getAvailableContacts(false) { contacts ->
            runOnUiThread {
                if (isDestroyed || isFinishing) {
                    return@runOnUiThread
                }
                buildContactRows(contacts)
            }
        }
    }

    private fun buildContactRows(contacts: ArrayList<SimpleContact>) {
        val rows = ArrayList<GroupMemberRow>()
        contacts.forEach { contact ->
            contact.phoneNumbers.forEach { phoneNumber ->
                val number = phoneNumber.normalizedNumber
                if (number.isNotEmpty() && rows.none { it.phoneNumber == number }) {
                    rows.add(
                        GroupMemberRow(
                            name = contact.name,
                            phoneNumber = number,
                            displayNumber = phoneNumber.value.ifBlank { number },
                            photoUri = contact.photoUri
                        )
                    )
                }
            }
        }

        // keep saved members that are no longer in the contacts list visible, so they can be removed
        val orphanRows = selectedMembers.values
            .filter { member ->
                val key = groupPhoneKey(member.phoneNumber)
                rows.none { groupPhoneKey(it.phoneNumber) == key }
            }
            .map { member ->
                GroupMemberRow(
                    name = member.name,
                    phoneNumber = member.phoneNumber,
                    displayNumber = member.phoneNumber,
                    photoUri = member.photoUri
                )
            }
        if (orphanRows.isNotEmpty()) {
            rows.addAll(0, orphanRows)
        }

        if (rows.isEmpty()) {
            showContactsPlaceholder(
                org.fossify.commons.R.string.no_contacts_found,
                showPermissionButton = false
            )
            return
        }

        binding.groupMembersPlaceholderHolder.beGone()
        binding.groupMembersList.beVisible()
        if (membersAdapter == null) {
            membersAdapter = GroupMembersAdapter(
                activity = this,
                rows = rows,
                isSelected = { selectedMembers.containsKey(groupPhoneKey(it)) },
                onToggle = { row, position -> toggleMember(row, position) }
            ).also {
                binding.groupMembersList.adapter = it
            }
        }
    }

    private fun showContactsPlaceholder(textId: Int, showPermissionButton: Boolean) {
        binding.groupMembersList.beGone()
        binding.groupMembersPlaceholderHolder.beVisible()
        binding.groupMembersPlaceholder.text = getString(textId)
        binding.groupMembersPlaceholder2.beVisibleIf(showPermissionButton)
    }

    private fun toggleMember(row: GroupMemberRow, position: Int) {
        val key = groupPhoneKey(row.phoneNumber)
        if (selectedMembers.containsKey(key)) {
            selectedMembers.remove(key)
        } else {
            selectedMembers[key] = ContactGroupMember(
                name = row.name,
                phoneNumber = row.phoneNumber,
                photoUri = row.photoUri
            )
        }
        membersAdapter?.notifyItemChanged(position)
        updateMembersCount()
    }

    private fun updateMembersCount() {
        binding.membersCount.text = getString(R.string.selected_members_count, selectedMembers.size)
    }

    private fun saveGroup() {
        val name = binding.groupNameInput.value.trim()
        if (name.isEmpty()) {
            toast(R.string.group_name_required, length = Toast.LENGTH_LONG)
            return
        }

        if (selectedMembers.isEmpty()) {
            toast(R.string.group_select_at_least_one_contact, length = Toast.LENGTH_LONG)
            return
        }

        val duplicate = config.contactGroups.firstOrNull { group ->
            group.id != groupId && group.hasSameMembers(selectedMembers.keys)
        }
        if (duplicate != null) {
            ConfirmationDialog(
                activity = this,
                message = getString(R.string.duplicate_group_merge_confirmation, duplicate.name),
                positive = R.string.merge,
                negative = org.fossify.commons.R.string.cancel
            ) {
                removeDuplicateGroup(duplicate)
                performSave(name)
            }
        } else {
            performSave(name)
        }
    }

    private fun removeDuplicateGroup(duplicate: ContactGroup) {
        config.deleteGroup(duplicate.id)
        deleteGroupPhotoFile(duplicate.photoUri)
        deleteGroupNotificationChannel(duplicate.id)
    }

    private fun performSave(name: String) {
        val members = selectedMembers.values.toList()
        val notificationsEnabled = binding.groupCustomNotifications.isChecked
        val group = ContactGroup(
            id = groupId,
            name = name,
            members = members,
            customNotifications = notificationsEnabled,
            photoUri = currentPhotoUri
        )
        config.addOrUpdateGroup(group)
        if (savedPhotoUri.isNotEmpty() && savedPhotoUri != currentPhotoUri) {
            deleteGroupPhotoFile(savedPhotoUri)
        }
        savedPhotoUri = currentPhotoUri
        if (notificationsEnabled) {
            createGroupNotificationChannel(groupId, name)
        } else {
            deleteGroupNotificationChannel(groupId)
        }
        groupSaved = true
        hideKeyboard()
        finishAndUpdateConversationTitles()
    }

    private fun finishAndUpdateConversationTitles() {
        finish()
        updateGroupConversationTitlesAsync()
    }

    private fun askDeleteGroup() {
        if (editingGroupId == 0L) {
            return
        }

        val groupName = binding.groupNameInput.value.trim().ifEmpty {
            config.contactGroups.firstOrNull { it.id == editingGroupId }?.name.orEmpty()
        }
        ConfirmationDialog(
            activity = this,
            message = getString(R.string.delete_group_confirmation, groupName),
            positive = org.fossify.commons.R.string.yes,
            negative = org.fossify.commons.R.string.no
        ) {
            config.deleteGroup(groupId)
            deleteGroupPhotoFile(savedPhotoUri)
            if (currentPhotoUri != savedPhotoUri) {
                deleteGroupPhotoFile(currentPhotoUri)
            }
            deleteGroupNotificationChannel(groupId)
            groupSaved = true
            finishAndUpdateConversationTitles()
        }
    }
}
