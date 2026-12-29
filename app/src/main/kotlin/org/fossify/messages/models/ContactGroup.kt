package org.fossify.messages.models

data class ContactGroup(
    val id: Long = 0L,
    val name: String = "",
    val members: List<ContactGroupMember> = emptyList(),
)

data class ContactGroupMember(
    val name: String = "",
    val phoneNumber: String = "",
    val photoUri: String = "",
)
