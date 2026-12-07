package com.kitsumed.shizucallrecorder.core

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

object ContactResolver {

    /** Returns the contact display name when known, otherwise the raw number. */
    fun resolve(context: Context, number: String?): String {
        if (number.isNullOrBlank()) return "Unknown"

        val normalized = number.filter { it.isDigit() }
        if (normalized.length < 4) return number

        return try {
            val lookup = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(normalized)
            )
            val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
            context.contentResolver.query(lookup, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (index >= 0) {
                        val name = cursor.getString(index)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
            number
        } catch (t: Throwable) {
            number
        }
    }

    /** Keeps filenames clean across all filesystems. */
    fun safeName(value: String): String =
        value.replace(Regex("[^A-Za-z0-9 ._@-]"), "_")
            .trim()
            .ifEmpty { "Unknown" }
            .take(60)
}
