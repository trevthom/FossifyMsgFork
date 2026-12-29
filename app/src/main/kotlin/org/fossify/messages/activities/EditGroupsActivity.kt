package org.fossify.messages.activities

import android.content.Intent
import android.os.Bundle
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.messages.R
import org.fossify.messages.adapters.ContactGroupsAdapter
import org.fossify.messages.databinding.ActivityEditGroupsBinding
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.updateGroupConversationTitlesAsync
import org.fossify.messages.helpers.GROUP_ID
import org.fossify.messages.helpers.deleteGroupNotificationChannel
import org.fossify.messages.helpers.deleteGroupPhotoFile
import org.fossify.messages.models.ContactGroup

class EditGroupsActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityEditGroupsBinding::inflate)
    private var adapter: ContactGroupsAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.groupsList))
        setupMaterialScrollListener(
            scrollingView = binding.groupsList,
            topAppBar = binding.editGroupsAppbar
        )

        binding.editGroupsToolbar.setOnMenuItemClickListener { menuItem ->
            if (menuItem.itemId == R.id.add_group) {
                openGroupEditor(0L)
                true
            } else {
                false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.editGroupsAppbar, NavigationIcon.Arrow)
        updateGroups()
    }

    private fun updateGroups() {
        val groups = config.contactGroups.sortedBy { it.name.lowercase() }
        val currAdapter = adapter
        if (currAdapter == null) {
            adapter = ContactGroupsAdapter(
                activity = this,
                groups = groups,
                onClick = { openGroupEditor(it.id) },
                onDelete = { confirmDeleteGroup(it) }
            ).also {
                binding.groupsList.adapter = it
            }
        } else {
            currAdapter.updateGroups(groups)
        }

        binding.noGroupsPlaceholder.beVisibleIf(groups.isEmpty())
        binding.noGroupsPlaceholder.setTextColor(getProperTextColor())
    }

    private fun openGroupEditor(groupId: Long) {
        hideKeyboard()
        Intent(this, GroupEditorActivity::class.java).apply {
            putExtra(GROUP_ID, groupId)
            startActivity(this)
        }
    }

    private fun confirmDeleteGroup(group: ContactGroup) {
        ConfirmationDialog(
            activity = this,
            message = getString(R.string.delete_group_confirmation, group.name),
            positive = org.fossify.commons.R.string.yes,
            negative = org.fossify.commons.R.string.no
        ) {
            config.deleteGroup(group.id)
            deleteGroupPhotoFile(group.photoUri)
            deleteGroupNotificationChannel(group.id)
            updateGroups()
            updateGroupConversationTitlesAsync()
        }
    }
}
