package org.fossify.messages.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.messages.activities.SimpleActivity
import org.fossify.messages.databinding.ItemGroupMemberBinding
import org.fossify.messages.models.GroupMemberRow

class GroupMembersAdapter(
    private val activity: SimpleActivity,
    rows: List<GroupMemberRow>,
    private val isSelected: (String) -> Boolean,
    private val onToggle: (GroupMemberRow, Int) -> Unit,
) : RecyclerView.Adapter<GroupMembersAdapter.MemberViewHolder>() {
    private val rows = rows

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MemberViewHolder {
        val binding =
            ItemGroupMemberBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MemberViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MemberViewHolder, position: Int) {
        holder.bind(rows[position], position)
    }

    override fun getItemCount() = rows.size

    override fun onViewRecycled(holder: MemberViewHolder) {
        super.onViewRecycled(holder)
        if (!activity.isDestroyed && !activity.isFinishing) {
            Glide.with(activity).clear(holder.binding.groupMemberImage)
        }
    }

    inner class MemberViewHolder(
        val binding: ItemGroupMemberBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: GroupMemberRow, position: Int) {
            val textColor = activity.getProperTextColor()
            binding.groupMemberName.text = row.name
            binding.groupMemberNumber.text = row.displayNumber
            binding.groupMemberName.setTextColor(textColor)
            binding.groupMemberNumber.setTextColor(textColor.adjustAlpha(0.7f))
            binding.groupMemberCheckbox.isChecked = isSelected(row.phoneNumber)
            binding.groupMemberCheckbox.setColors(
                textColor = textColor,
                accentColor = activity.getProperPrimaryColor(),
                backgroundColor = activity.getProperBackgroundColor(),
            )
            SimpleContactsHelper(activity).loadContactImage(
                row.photoUri,
                binding.groupMemberImage,
                row.name
            )
            binding.groupMemberHolder.setOnClickListener { onToggle(row, position) }
        }
    }
}
