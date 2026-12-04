package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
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

    /**
     * Where the "now" line goes in a day's jobs (sorted by start, as [sections] returns them): after
     * every job that has started, before the first one that hasn't.
     */
    fun nowIndex(jobs: List<Job>, now: Instant): Int = jobs.count { it.start <= now }

    /**
     * The job a worker should move forward now: the one in progress, else the one they're on the
     * way to, else the soonest scheduled job from today on. Null when nothing is open.
     */
    fun currentJob(jobs: List<Job>, today: LocalDate, zone: TimeZone): Job? {
        val byStart = jobs.sortedBy { it.start }
        return byStart.firstOrNull { it.status == JobStatus.InProgress }
            ?: byStart.firstOrNull { it.status == JobStatus.OnTheWay }
            ?: byStart.firstOrNull { it.status == JobStatus.Scheduled && it.start.toLocalDateTime(zone).date >= today }
    }

    fun countsByStatus(jobs: List<Job>): Map<JobStatus, Int> =
        JobStatus.entries.associateWith { status -> jobs.count { it.status == status } }

    /** "Today", "Tomorrow", "Yesterday", or "Wed 9 Dec" (with the year when it isn't this year). */
    fun dayLabel(date: LocalDate, today: LocalDate): UiText = when (date) {
        today -> UiText(Res.string.day_today)
        today.plus(1, DateTimeUnit.DAY) -> UiText(Res.string.day_tomorrow)
        today.minus(1, DateTimeUnit.DAY) -> UiText(Res.string.day_yesterday)
        else -> if (date.year != today.year) {
            UiText(Res.string.date_short_year, weekday(date.dayOfWeek), date.day, month(date.month), date.year)
        } else {
            UiText(Res.string.date_short, weekday(date.dayOfWeek), date.day, month(date.month))
        }
    }

    /**
     * A list's day header: "Today, Thu 3 Dec" for the three named days (so the date is always
     * visible), otherwise the same as [dayLabel].
     */
    fun dayHeader(date: LocalDate, today: LocalDate): UiText {
        val label = dayLabel(date, today)
        val named = date in today.minus(1, DateTimeUnit.DAY)..today.plus(1, DateTimeUnit.DAY)
        if (!named) return label
        return UiText(Res.string.day_header, label, UiText(Res.string.date_short, weekday(date.dayOfWeek), date.day, month(date.month)))
    }

    /** "09:00–11:30". */
    fun timeWindow(start: Instant, end: Instant, zone: TimeZone): String =
        time(start.toLocalDateTime(zone).time) + "–" + time(end.toLocalDateTime(zone).time)

    /** "3 Dec 2026", as printed on quotes and reports. */
    fun longDate(date: LocalDate): UiText = UiText(Res.string.date_long, date.day, month(date.month), date.year)

    fun time(time: LocalTime): String =
        time.hour.toString().padStart(2, '0') + ":" + time.minute.toString().padStart(2, '0')

    fun at(date: LocalDate, time: LocalTime, zone: TimeZone): Instant = LocalDateTime(date, time).toInstant(zone)

    private fun weekday(day: DayOfWeek) = UiText(
        when (day) {
            DayOfWeek.MONDAY -> Res.string.weekday_mon
            DayOfWeek.TUESDAY -> Res.string.weekday_tue
            DayOfWeek.WEDNESDAY -> Res.string.weekday_wed
            DayOfWeek.THURSDAY -> Res.string.weekday_thu
            DayOfWeek.FRIDAY -> Res.string.weekday_fri
            DayOfWeek.SATURDAY -> Res.string.weekday_sat
            DayOfWeek.SUNDAY -> Res.string.weekday_sun
        },
    )

    private fun month(month: Month) = UiText(
        when (month) {
            Month.JANUARY -> Res.string.month_jan
            Month.FEBRUARY -> Res.string.month_feb
            Month.MARCH -> Res.string.month_mar
            Month.APRIL -> Res.string.month_apr
            Month.MAY -> Res.string.month_may
            Month.JUNE -> Res.string.month_jun
            Month.JULY -> Res.string.month_jul
            Month.AUGUST -> Res.string.month_aug
            Month.SEPTEMBER -> Res.string.month_sep
            Month.OCTOBER -> Res.string.month_oct
            Month.NOVEMBER -> Res.string.month_nov
            Month.DECEMBER -> Res.string.month_dec
        },
    )
}
