package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals

class ContactLinksTest {
    @Test
    fun trackingLinkPutsTheTokenInTheFragment() {
        val token = "0123456789abcdef0123456789abcdef"
        assertEquals("https://zxkodas.github.io/KodField/track/#$token", ContactLinks.tracking(token))
    }

    @Test
    fun navigateUsesTheCoordinates() {
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=-34.6,-58.4",
            ContactLinks.navigate(-34.6, -58.4),
        )
    }

    @Test
    fun trackingMessageGreetsTheClientByFirstName() {
        assertEquals(
            UiText(Res.string.tracking_message, UiText(Res.string.tracking_greeting_name, "Laura"), "Clima Sur", "https://x/#t"),
            ContactLinks.trackingMessage("Laura Gomez", "Clima Sur", "https://x/#t"),
        )
        assertEquals(
            UiText(Res.string.tracking_message, UiText(Res.string.tracking_greeting), "Clima Sur", "L"),
            ContactLinks.trackingMessage(null, "Clima Sur", "L"),
        )
    }

    @Test
    fun pushTokenErrorKeyIsMapped() {
        assertEquals(JobError.InvalidPushToken, JobError.fromServerMessage("ERROR: invalid_push_token"))
    }
}
