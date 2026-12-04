package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ScheduleTest {
    private val zone = TimeZone.of("America/Argentina/Buenos_Aires") // UTC-3, no daylight saving
    private val today = LocalDate(2026, 12, 3)

    private fun job(id: String, start: String, status: JobStatus = JobStatus.Scheduled) = Job(
        id = id,
        clientId = "c1",
        assignedTo = null,
        title = id,
        description = null,
        start = Instant.parse(start),
        end = Instant.parse(start).plus(kotlin.time.Duration.parse("2h")),
        status = status,
    )

    @Test
    fun sectionsPutTodayFirstThenLaterDaysThenEarlierDays() {
        val jobs = listOf(
            job("tomorrow", "2026-12-04T12:00:00Z"),
            job("today-late", "2026-12-03T20:00:00Z"),
            job("today-early", "2026-12-03T12:00:00Z"),
            job("two-days-ago", "2026-12-01T12:00:00Z"),
            job("yesterday", "2026-12-02T12:00:00Z"),
        )
        val sections = Schedule.sections(jobs, today, zone)
        assertEquals(
            listOf(LocalDate(2026, 12, 3), LocalDate(2026, 12, 4), LocalDate(2026, 12, 2), LocalDate(2026, 12, 1)),
            sections.map { it.date },
        )
        assertEquals(listOf("today-early", "today-late"), sections.first().jobs.map { it.id })
    }

    @Test
    fun daysFollowTheLocalTimeZone() {
        // 01:00 UTC on the 4th is still 22:00 on the 3rd in Buenos Aires.
        val sections = Schedule.sections(listOf(job("late", "2026-12-04T01:00:00Z")), today, zone)
        assertEquals(today, sections.single().date)
    }

    @Test
    fun countsCoverEveryStatus() {
        val counts = Schedule.countsByStatus(
            listOf(job("a", "2026-12-03T12:00:00Z", JobStatus.Done), job("b", "2026-12-03T13:00:00Z", JobStatus.Done)),
        )
        assertEquals(2, counts[JobStatus.Done])
        assertEquals(0, counts[JobStatus.Scheduled])
        assertEquals(JobStatus.entries.size, counts.size)
    }

    @Test
    fun dayLabels() {
        assertEquals(UiText(Res.string.day_today), Schedule.dayLabel(today, today))
        assertEquals(UiText(Res.string.day_tomorrow), Schedule.dayLabel(LocalDate(2026, 12, 4), today))
        assertEquals(UiText(Res.string.day_yesterday), Schedule.dayLabel(LocalDate(2026, 12, 2), today))
        assertEquals(
            UiText(Res.string.date_short, UiText(Res.string.weekday_wed), 9, UiText(Res.string.month_dec)),
            Schedule.dayLabel(LocalDate(2026, 12, 9), today),
        )
        assertEquals(
            UiText(Res.string.date_short_year, UiText(Res.string.weekday_fri), 1, UiText(Res.string.month_jan), 2027),
            Schedule.dayLabel(LocalDate(2027, 1, 1), today),
        )
    }

    @Test
    fun currentJobPrefersInProgressThenOnTheWayThenTheNextScheduled() {
        val past = job("yesterday", "2026-12-02T12:00:00Z")
        val next = job("next", "2026-12-03T15:00:00Z")
        val later = job("later", "2026-12-03T18:00:00Z")
        val onTheWay = job("on-the-way", "2026-12-03T19:00:00Z", JobStatus.OnTheWay)
        val inProgress = job("in-progress", "2026-12-03T20:00:00Z", JobStatus.InProgress)
        val done = job("done", "2026-12-03T11:00:00Z", JobStatus.Done)

        assertEquals(inProgress, Schedule.currentJob(listOf(past, later, next, onTheWay, inProgress, done), today, zone))
        assertEquals(onTheWay, Schedule.currentJob(listOf(past, later, next, onTheWay, done), today, zone))
        assertEquals(next, Schedule.currentJob(listOf(past, later, next, done), today, zone))
        assertEquals(null, Schedule.currentJob(listOf(past, done), today, zone))
    }

    @Test
    fun dayHeadersAddTheDateToNamedDays() {
        assertEquals(
            UiText(
                Res.string.day_header,
                UiText(Res.string.day_today),
                UiText(Res.string.date_short, UiText(Res.string.weekday_thu), 3, UiText(Res.string.month_dec)),
            ),
            Schedule.dayHeader(today, today),
        )
        assertEquals(Schedule.dayLabel(LocalDate(2026, 12, 9), today), Schedule.dayHeader(LocalDate(2026, 12, 9), today))
    }

    @Test
    fun longDates() {
        assertEquals(
            UiText(Res.string.date_long, 3, UiText(Res.string.month_dec), 2026),
            Schedule.longDate(LocalDate(2026, 12, 3)),
        )
    }

    @Test
    fun timeWindowsUseLocal24HourTime() {
        val start = Instant.parse("2026-12-03T12:00:00Z")
        val end = Instant.parse("2026-12-03T14:30:00Z")
        assertEquals("09:00–11:30", Schedule.timeWindow(start, end, zone))
        assertEquals(start, Schedule.at(today, LocalTime(9, 0), zone))
    }

    @Test
    fun nowLineGoesAfterTheJobsThatHaveStarted() {
        val day = listOf(
            job("08:00", "2026-12-03T11:00:00Z"),
            job("10:30", "2026-12-03T13:30:00Z"),
            job("14:00", "2026-12-03T17:00:00Z"),
        )
        assertEquals(0, Schedule.nowIndex(day, Instant.parse("2026-12-03T10:00:00Z")))
        assertEquals(2, Schedule.nowIndex(day, Instant.parse("2026-12-03T14:12:00Z")))
        assertEquals(2, Schedule.nowIndex(day, Instant.parse("2026-12-03T13:30:00Z")))
        assertEquals(3, Schedule.nowIndex(day, Instant.parse("2026-12-03T22:00:00Z")))
    }
}
