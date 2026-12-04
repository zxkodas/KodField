package app.kod.field.jobs

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** One day of jobs in a list. */
data class DaySection(val date: LocalDate, val jobs: List<Job>)

/** How the job lists are grouped, filtered and labelled. Pure functions, so they're unit tested. */
object Schedule {

    /**
     * Groups jobs by the day they start: today and later days first (soonest at the top), then
     * earlier days (most recent first), so the list opens on what matters now.
     */
    fun sections(jobs: List<Job>, today: LocalDate, zone: TimeZone): List<DaySection> {
        val byDay = jobs
            .sortedBy { it.start }
            .groupBy { it.start.toLocalDateTime(zone).date }
        val upcoming = byDay.keys.filter { it >= today }.sorted()
        val past = byDay.keys.filter { it < today }.sortedDescending()
        return (upcoming + past).map { DaySection(it, byDay.getValue(it)) }
    }

    fun countsByStatus(jobs: List<Job>): Map<JobStatus, Int> =
        JobStatus.entries.associateWith { status -> jobs.count { it.status == status } }

    /** "Today", "Tomorrow", "Yesterday", or "Wed 9 Dec" (with the year when it isn't this year). */
    fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
        today.minus(1, DateTimeUnit.DAY) -> "Yesterday"
        else -> buildString {
            append(date.dayOfWeek.shortName()).append(' ').append(date.day).append(' ').append(date.month.shortName())
            if (date.year != today.year) append(' ').append(date.year)
        }
    }

    /** "09:00–11:30". */
    fun timeWindow(start: Instant, end: Instant, zone: TimeZone): String =
        time(start.toLocalDateTime(zone).time) + "–" + time(end.toLocalDateTime(zone).time)

    /** "3 Dec 2026", as printed on quotes and reports. */
    fun longDate(date: LocalDate): String = "${date.day} ${date.month.shortName()} ${date.year}"

    fun time(time: LocalTime): String =
        time.hour.toString().padStart(2, '0') + ":" + time.minute.toString().padStart(2, '0')

    fun at(date: LocalDate, time: LocalTime, zone: TimeZone): Instant = LocalDateTime(date, time).toInstant(zone)

    private fun DayOfWeek.shortName() = when (this) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
    }

    private fun Month.shortName() = name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
}
