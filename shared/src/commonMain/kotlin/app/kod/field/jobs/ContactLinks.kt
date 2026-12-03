package app.kod.field.jobs

import io.ktor.http.encodeURLQueryComponent

/** Links that open the phone's dialer and maps app. Both work on Android and iOS. */
object ContactLinks {
    /** "tel:+541155550001", keeping only the digits and a leading +. Null if there's nothing to dial. */
    fun phone(phone: String?): String? {
        val value = phone?.trim().orEmpty()
        val digits = value.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        return "tel:" + (if (value.startsWith("+")) "+" else "") + digits
    }

    /** A Google Maps search for the address; opens the maps app when one is installed. */
    fun map(address: String?): String? {
        val value = address?.trim().orEmpty()
        if (value.isEmpty()) return null
        return "https://www.google.com/maps/search/?api=1&query=" + value.encodeURLQueryComponent()
    }
}
