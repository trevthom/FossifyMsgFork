package org.fossify.messages.activities

import android.os.Bundle
import android.widget.Toast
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
import org.fossify.commons.extensions.value
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.PERMISSION_READ_CONTACTS
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.commons.models.SimpleContact
import org.fossify.messages.R
import org.fossify.messages.adapters.GroupMembersAdapter
import org.fossify.messages.databinding.ActivityGroupEditorBinding
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.updateGroupConversationTitlesAsync
import org.fossify.messages.helpers.GROUP_ID
import org.fossify.messages.helpers.GROUP_MEMBERS
import org.fossify.messages.helpers.GROUP_NAME
import org.fossify.messages.models.ContactGroup
import org.fossify.messages.models.ContactGroupMember
import org.fossify.messages.models.GroupMemberRow
import org.fossify.messages.models.groupPhoneKey

class GroupEditorActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityGroupEditorBinding::inflate)
    private val selectedMembers = LinkedHashMap<String, ContactGroupMember>()
    private var editingGroupId = 0L
    private var membersAdapter: GroupMembersAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.groupMembersList))

        editingGroupId = intent.getLongExtra(GROUP_ID, 0L)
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

        binding.groupMembersPlaceholder2.setOnClickListener {
            checkContactsPermission()
        }

        updateMembersCount()
        checkContactsPermission()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.groupEditorAppbar, NavigationIcon.Arrow)
        binding.membersLabel.setTextColor(getProperPrimaryColor())
        binding.membersCount.setTextColor(getProperTextColor())
        binding.groupMembersPlaceholder.setTextColor(getProperTextColor())
        binding.groupMembersPlaceholder2.setTextColor(getProperPrimaryColor())
        binding.groupMembersPlaceholder2.underlineText()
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

        val members = selectedMembers.values.toList()
        if (members.isEmpty()) {
            toast(R.string.group_select_at_least_one_contact, length = Toast.LENGTH_LONG)
            return
        }

        val group = ContactGroup(
            id = if (editingGroupId != 0L) editingGroupId else System.currentTimeMillis(),
            name = name,
            members = members
        )
        config.addOrUpdateGroup(group)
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
            config.deleteGroup(editingGroupId)
            finishAndUpdateConversationTitles()
        }
    }
}
