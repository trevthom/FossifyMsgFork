package org.fossify.messages.adapters

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.messages.activities.SimpleActivity
import org.fossify.messages.databinding.ItemGroupBinding
import org.fossify.messages.models.ContactGroup

class ContactGroupsAdapter(
    private val activity: SimpleActivity,
    groups: List<ContactGroup>,
    private val onClick: (ContactGroup) -> Unit,
    private val onDelete: (ContactGroup) -> Unit,
) : RecyclerView.Adapter<ContactGroupsAdapter.GroupViewHolder>() {
    private var groups = groups.toMutableList()

    @SuppressLint("NotifyDataSetChanged")
    fun updateGroups(newGroups: List<ContactGroup>) {
        groups = newGroups.toMutableList()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GroupViewHolder {
        val binding = ItemGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return GroupViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GroupViewHolder, position: Int) {
        holder.bind(groups[position])
    }

    override fun getItemCount() = groups.size

    inner class GroupViewHolder(
        private val binding: ItemGroupBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(group: ContactGroup) {
            val textColor = activity.getProperTextColor()
            binding.groupItemName.text = group.name
            binding.groupItemMembers.text = group.members.joinToString(", ") { it.name }
            val contactsHelper = SimpleContactsHelper(activity)
            contactsHelper.loadContactImage(
                path = group.photoUri,
                imageView = binding.groupItemImage,
                placeholderName = group.name,
                placeholderImage = contactsHelper.getColoredGroupIcon(group.name)
            )
            binding.groupItemName.setTextColor(textColor)
            binding.groupItemMembers.setTextColor(textColor.adjustAlpha(0.7f))
            binding.groupItemDelete.applyColorFilter(textColor)
            binding.groupItemHolder.setOnClickListener { onClick(group) }
            binding.groupItemDelete.setOnClickListener { onDelete(group) }
        }
    }
}
