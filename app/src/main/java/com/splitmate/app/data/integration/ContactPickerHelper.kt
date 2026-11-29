package com.splitmate.app.data.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract

data class PickedContact(
    val name: String,
    val phoneNumber: String
)

sealed interface ContactPickResult {
    data class Success(val contact: PickedContact) : ContactPickResult
    data object PermissionRequired : ContactPickResult
    data object NoPhoneNumberFound : ContactPickResult
    data object Cancelled : ContactPickResult
}

object ContactPickerHelper {

    fun createPhonePickerIntent(): Intent {
        return Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
    }

    fun readPickedContact(context: Context, dataUri: Uri?): ContactPickResult {
        if (dataUri == null) return ContactPickResult.Cancelled

        return try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(dataUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    val phone = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (phone.isBlank()) {
                        ContactPickResult.NoPhoneNumberFound
                    } else {
                        ContactPickResult.Success(
                            PickedContact(
                                name = name.ifBlank { phone },
                                phoneNumber = phone
                            )
                        )
                    }
                } else {
                    ContactPickResult.NoPhoneNumberFound
                }
            } ?: ContactPickResult.NoPhoneNumberFound
        } catch (_: SecurityException) {
            ContactPickResult.PermissionRequired
        }
    }
}
