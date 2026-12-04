package app.kod.field.push

import app.kod.field.UiText
import app.kod.field.resources.*
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class PushTextTest {
    private val ba = TimeZone.of("America/Argentina/Buenos_Aires") // UTC-3
    private val now = Instant.parse("2026-12-03T15:00:00Z") // 12:00 on 3 Dec in Buenos Aires

    private fun assigned(start: String, end: String?, zone: TimeZone = ba) =
        PushText.of("assigned", "Fix AC", start, end, null, zone, now)

    private fun whenText(day: UiText, time: String) = UiText(Res.string.push_when, day, time)

    private val today = UiText(Res.string.day_today)
    private val tomorrow = UiText(Res.string.day_tomorrow)

    @Test
    fun assignedToday() {
        val m = assigned("2026-12-03T12:00:00Z", "2026-12-03T14:00:00Z")!!
        assertEquals(UiText(Res.string.push_assigned_title, "Fix AC"), m.title)
        assertEquals(whenText(today, "09:00–11:00"), m.body)
    }

    @Test
    fun assignedTomorrowAndLater() {
        assertEquals(whenText(tomorrow, "09:00–11:00"), assigned("2026-12-04T12:00:00Z", "2026-12-04T14:00:00Z")!!.body)
        val monday = UiText(Res.string.date_short, UiText(Res.string.weekday_mon), 7, UiText(Res.string.month_dec))
        assertEquals(whenText(monday, "09:00–11:00"), assigned("2026-12-07T12:00:00Z", "2026-12-07T14:00:00Z")!!.body)
    }

    @Test
    fun usesThePhonesTimeZone() {
        // 02:00 UTC on 4 Dec is still the evening of 3 Dec in Buenos Aires.
        assertEquals(whenText(today, "23:00–23:30"), assigned("2026-12-04T02:00:00Z", "2026-12-04T02:30:00Z")!!.body)
        assertEquals(whenText(tomorrow, "02:00–02:30"), assigned("2026-12-04T02:00:00Z", "2026-12-04T02:30:00Z", TimeZone.UTC)!!.body)
    }

    @Test
    fun missingEndShowsOnlyTheStart() {
        assertEquals(whenText(today, "09:00"), assigned("2026-12-03T12:00:00Z", null)!!.body)
    }

    @Test
    fun missingStartHasNoSecondLine() {
        assertNull(PushText.of("assigned", "Fix AC", null, null, null, ba, now)!!.body)
    }

    @Test
    fun doneNamesTheWorker() {
        val m = PushText.of("done", "Fix AC", null, null, "Walter", ba, now)!!
        assertEquals(UiText(Res.string.push_done_title, "Fix AC"), m.title)
        assertEquals(UiText(Res.string.push_done_body_by, "Walter"), m.body)
        assertEquals(UiText(Res.string.push_done_body), PushText.of("done", "Fix AC", null, null, " ", ba, now)!!.body)
    }

    @Test
    fun unknownKindIsIgnored() {
        assertNull(PushText.of("other", "x", null, null, null, ba, now))
    }
}
