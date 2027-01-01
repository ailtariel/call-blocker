package dev.callguard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog.Calls
import android.telephony.PhoneNumberUtils

fun Profile.callerNumbers(raw: String) = Numbers.candidates(raw, this, PhoneNumberUtils::formatNumberToE164)

fun Context.canReadCalls() = checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

private val incomingTypes = mapOf(
    Calls.INCOMING_TYPE to "已接听",
    Calls.MISSED_TYPE to "未接听",
    Calls.BLOCKED_TYPE to "已拦截",
    Calls.REJECTED_TYPE to "已拒接",
    Calls.ANSWERED_EXTERNALLY_TYPE to "其他设备已接听"
)

fun Context.incomingCalls(): List<Event> {
    val projection = arrayOf(Calls.DATE, Calls.TYPE, Calls.NUMBER, Calls.NUMBER_PRESENTATION)
    val selection = "${Calls.TYPE} IN (${incomingTypes.keys.joinToString()})"
    return checkNotNull(contentResolver.query(Calls.CONTENT_URI, projection, selection, null,
        "${Calls.DATE} DESC, ${Calls._ID} DESC")).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val type = incomingTypes[cursor.getInt(1)] ?: continue
                val raw = if (cursor.getInt(3) == Calls.PRESENTATION_ALLOWED)
                    cursor.getString(2)?.takeIf { it.isNotBlank() } else null
                add(Event(cursor.getLong(0), type, raw))
            }
        }
    }
}
