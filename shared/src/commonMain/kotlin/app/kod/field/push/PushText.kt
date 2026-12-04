package app.kod.field.push

import app.kod.field.jobs.Schedule
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

data class PushMessage(val title: String, val body: String)

/** The text of a notification, written on the phone so it uses the phone's time zone. */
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
        "assigned" -> PushMessage("New job: $title", window(start, end, zone, now))
        "done" -> PushMessage("Job done: $title", if (worker.isNullOrBlank()) "Finished" else "Finished by $worker")
        else -> null
    }

    private fun window(start: String?, end: String?, zone: TimeZone, now: Instant): String {
        val from = start?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return ""
        val to = end?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val day = Schedule.dayLabel(from.toLocalDateTime(zone).date, now.toLocalDateTime(zone).date)
        val time = if (to == null) Schedule.time(from.toLocalDateTime(zone).time) else Schedule.timeWindow(from, to, zone)
        return "$day, $time"
    }
}
