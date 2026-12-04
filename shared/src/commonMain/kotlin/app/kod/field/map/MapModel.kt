package app.kod.field.map

import app.kod.field.jobs.Job
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Schedule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

data class LatLng(val latitude: Double, val longitude: Double)

/** One job on the map. */
data class MapPin(
    val jobId: String,
    val title: String,
    val window: String,
    val clientName: String,
    val workerName: String?,
    val status: JobStatus,
    val position: LatLng,
)

/** The box that holds every pin, with a margin so pins aren't at the edge. */
data class MapBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    val center: LatLng get() = LatLng((south + north) / 2, (west + east) / 2)
}

object MapPins {
    /** Buenos Aires, where the map opens when nothing is placed. */
    val DEFAULT_CENTER = LatLng(-34.6037, -58.3816)

    /** The smallest box, in degrees (about 1 km), so a single pin doesn't zoom in to the street. */
    private const val MIN_SPAN = 0.01
    private const val PADDING = 0.2

    /**
     * The jobs that start on [day] as pins, and the ones that can't be placed because their client has
     * no position. Cancelled jobs are left out of both.
     */
    fun forDay(state: JobsState, day: LocalDate, zone: TimeZone): Pair<List<MapPin>, List<Job>> {
        val jobs = state.jobs
            .filter { it.status != JobStatus.Cancelled && it.start.toLocalDateTime(zone).date == day }
            .sortedBy { it.start }
        val pins = mutableListOf<MapPin>()
        val unplaced = mutableListOf<Job>()
        for (job in jobs) {
            val client = state.client(job.clientId)
            val position = client?.position
            if (client == null || position == null) {
                unplaced += job
            } else {
                pins += MapPin(
                    jobId = job.id,
                    title = job.title,
                    window = Schedule.timeWindow(job.start, job.end, zone),
                    clientName = client.name,
                    workerName = state.member(job.assignedTo)?.displayName,
                    status = job.status,
                    position = position,
                )
            }
        }
        return pins to unplaced
    }

    /** A box around all pins with padding, or null when there are none. */
    fun bounds(pins: List<MapPin>): MapBounds? {
        if (pins.isEmpty()) return null
        val south = pins.minOf { it.position.latitude }
        val north = pins.maxOf { it.position.latitude }
        val west = pins.minOf { it.position.longitude }
        val east = pins.maxOf { it.position.longitude }
        val latSpan = maxOf(north - south, MIN_SPAN)
        val lngSpan = maxOf(east - west, MIN_SPAN)
        val latPad = latSpan * PADDING
        val lngPad = lngSpan * PADDING
        val midLat = (south + north) / 2
        val midLng = (west + east) / 2
        return MapBounds(
            south = midLat - latSpan / 2 - latPad,
            west = midLng - lngSpan / 2 - lngPad,
            north = midLat + latSpan / 2 + latPad,
            east = midLng + lngSpan / 2 + lngPad,
        )
    }

    /** Where the camera starts: the box's centre, or Buenos Aires. */
    /** The pin colour for a status, as 0xAARRGGBB, close to the status chips. */
    fun color(status: JobStatus): Long = when (status) {
        JobStatus.Scheduled -> 0xFF85746A
        JobStatus.OnTheWay -> 0xFF636032
        JobStatus.InProgress -> 0xFFB4530F
        JobStatus.Done -> 0xFF2E7D32
        JobStatus.Cancelled -> 0xFFBA1A1A
    }

    fun center(pins: List<MapPin>): LatLng = bounds(pins)?.center ?: DEFAULT_CENTER
}
