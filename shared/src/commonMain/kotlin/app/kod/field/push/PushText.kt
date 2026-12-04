package app.kod.field.push

import app.kod.field.UiText
import app.kod.field.jobs.Schedule
import app.kod.field.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** A notification's text, not yet in a language: see [UiText]. A null [body] means no second line. */
data class PushMessage(val title: UiText, val body: UiText?)

/** The text of a notification, written on the phone so it uses the phone's time zone and language. */
object PushText {
    /** [kind] is "assigned" or "done"; [start] and [end] are ISO timestamps. Null for an unknown kind. */
    fun of(
        kind: String,
        title: String,
        start: String?,
        end: String?,
        worker: String?,
        zone: TimeZone,
        now: Instant = Clock.System.now(),
    ): PushMessage? = when (kind) {
        "assigned" -> PushMessage(UiText(Res.string.push_assigned_title, title), window(start, end, zone, now))
        "done" -> PushMessage(
            UiText(Res.string.push_done_title, title),
            if (worker.isNullOrBlank()) UiText(Res.string.push_done_body) else UiText(Res.string.push_done_body_by, worker),
        )
        else -> null
    }

    private fun window(start: String?, end: String?, zone: TimeZone, now: Instant): UiText? {
        val from = start?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
        val to = end?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val day = Schedule.dayLabel(from.toLocalDateTime(zone).date, now.toLocalDateTime(zone).date)
        val time = if (to == null) Schedule.time(from.toLocalDateTime(zone).time) else Schedule.timeWindow(from, to, zone)
        return UiText(Res.string.push_when, day, time)
    }
}
