package org.fossify.messages.models

import org.fossify.commons.extensions.trimToComparableNumber

fun groupPhoneKey(number: String): String {
    val trimmed = number.trim()
    return if (trimmed.isEmpty()) "" else trimmed.trimToComparableNumber()
}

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

fun List<ContactGroup>.findGroupForNumbers(numbers: Collection<String>): ContactGroup? {
    val keys = numbers.map { groupPhoneKey(it) }.filter { it.isNotEmpty() }.toSet()
    if (keys.size < 2) {
        return null
    }
    return firstOrNull { group ->
        group.members
            .map { groupPhoneKey(it.phoneNumber) }
            .filter { it.isNotEmpty() }
            .toSet() == keys
    }
}
