package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
import io.ktor.http.encodeURLQueryComponent

/** Links that open the phone's dialer and maps app. Both work on Android and iOS. */
object ContactLinks {
    const val TRACKING_BASE = "https://zxkodas.github.io/KodField/track/#"
    const val CONFIRMED_PAGE = "https://zxkodas.github.io/KodField/confirmed/"

    fun tracking(token: String): String = TRACKING_BASE + token

    /** Directions to a point in Google Maps. */
    fun navigate(latitude: Double, longitude: Double): String =
        "https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude"

    /** The text shared with the client: a greeting by first name, then the link. */
    fun trackingMessage(clientName: String?, companyName: String, link: String): UiText {
        val first = clientName?.trim()?.substringBefore(" ").orEmpty()
        val greeting = if (first.isEmpty()) UiText(Res.string.tracking_greeting) else UiText(Res.string.tracking_greeting_name, first)
        return UiText(Res.string.tracking_message, greeting, companyName, link)
    }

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
