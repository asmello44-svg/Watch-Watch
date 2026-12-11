package com.watchwatcher.app.data.accuracy

import android.os.Build
import android.os.SystemClock
import com.watchwatcher.app.data.db.AccuracyReadingEntity
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.roundToLong

/** A reference time and where it came from. */
data class ReferenceTime(val millis: Long, val source: String) {
    val fromNetwork: Boolean get() = source == AccuracyReadingEntity.SOURCE_NETWORK
}

/** The most accurate clock the phone offers: network time where Android has it, else the phone's own clock. */
object TrueTime {
    fun now(): ReferenceTime {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { SystemClock.currentNetworkTimeClock().millis() }.getOrNull()?.let {
                return ReferenceTime(it, AccuracyReadingEntity.SOURCE_NETWORK)
            }
        }
        return ReferenceTime(System.currentTimeMillis(), AccuracyReadingEntity.SOURCE_PHONE)
    }
}

enum class Verdict { EXCELLENT, NORMAL, CHECK }

/** How a watch is keeping time over its current run of readings. */
data class AccuracyRate(
    /** Seconds gained (positive) or lost (negative) per day. */
    val secondsPerDay: Double,
    val readings: Int,
    val spanDays: Double,
    val verdict: Verdict,
)

/** What the readings of one watch add up to. */
data class AccuracySummary(
    /** The latest reading's offset in seconds, positive when the watch is ahead. */
    val currentOffsetSeconds: Double?,
    val rate: AccuracyRate?,
    /** Readings in the current run, newest first. */
    val run: List<AccuracyReadingEntity>,
    /** A reading exists but the run is too short to give a rate yet. */
    val needsMoreTime: Boolean,
)

object AccuracyMath {
    /** Readings closer together than this don't give a meaningful rate. */
    const val MIN_SPAN_HOURS = 6.0
    private const val DAY_MS = 86_400_000.0

    /**
     * The watch's offset when its seconds hand reached 12 at [tapMillis], given the hour and minute it showed.
     * Watches show 12-hour time and may be set a little wrong, so the reading closest to the reference time is used.
     */
    fun offsetMs(tapMillis: Long, watchHour: Int, watchMinute: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val reference = ZonedDateTime.ofInstant(Instant.ofEpochMilli(tapMillis), zone)
        val shown = LocalTime.of(watchHour % 24, watchMinute)
        val candidates = (-1L..1L).flatMap { dayShift ->
            listOf(0L, 12L).map { halfDay ->
                reference.toLocalDate().plusDays(dayShift).atTime(shown).plusHours(halfDay).atZone(zone).toInstant().toEpochMilli()
            }
        }
        return candidates.map { it - tapMillis }.minBy { abs(it) }
    }

    /** The current run: the newest reading that starts a run, and everything after it. */
    fun currentRun(readings: List<AccuracyReadingEntity>): List<AccuracyReadingEntity> {
        val newestFirst = readings.sortedWith(compareByDescending<AccuracyReadingEntity> { it.takenAt }.thenByDescending { it.id })
        val start = newestFirst.indexOfFirst { it.startsRun }
        return if (start == -1) newestFirst else newestFirst.subList(0, start + 1)
    }

    fun summarize(readings: List<AccuracyReadingEntity>, movementType: String?): AccuracySummary {
        val run = currentRun(readings)
        val latest = run.firstOrNull()
        val rate = rate(run, movementType)
        return AccuracySummary(
            currentOffsetSeconds = latest?.offsetMs?.div(1000.0),
            rate = rate,
            run = run,
            needsMoreTime = latest != null && rate == null,
        )
    }

    /** Least-squares drift over a run, in seconds per day. Null until the run spans [MIN_SPAN_HOURS]. */
    fun rate(run: List<AccuracyReadingEntity>, movementType: String?): AccuracyRate? {
        if (run.size < 2) return null
        val t0 = run.minOf { it.takenAt }
        val span = (run.maxOf { it.takenAt } - t0) / DAY_MS
        if (span * 24 < MIN_SPAN_HOURS) return null
        val xs = run.map { (it.takenAt - t0) / DAY_MS }
        val ys = run.map { it.offsetMs / 1000.0 }
        val mx = xs.average()
        val my = ys.average()
        val sxx = xs.sumOf { (it - mx) * (it - mx) }
        if (sxx == 0.0) return null
        val sxy = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }
        val slope = sxy / sxx
        return AccuracyRate(round1(slope), run.size, span, verdict(slope, movementType))
    }

    fun isQuartz(movementType: String?): Boolean {
        val t = movementType.orEmpty().lowercase()
        return listOf("quartz", "solar", "eco-drive", "radio", "spring drive", "kinetic", "digital").any { it in t }
    }

    /**
     * Quartz watches should stay within about half a second a day (15 s a month). Mechanical watches within
     * ±6 s a day match chronometer certification; most run within ±15 s, beyond which regulation is worth asking for.
     */
    fun verdict(secondsPerDay: Double, movementType: String?): Verdict {
        val r = abs(secondsPerDay)
        return if (isQuartz(movementType)) {
            when {
                r <= 0.5 -> Verdict.EXCELLENT
                r <= 1.0 -> Verdict.NORMAL
                else -> Verdict.CHECK
            }
        } else {
            when {
                r <= 6.0 -> Verdict.EXCELLENT
                r <= 15.0 -> Verdict.NORMAL
                else -> Verdict.CHECK
            }
        }
    }

    fun verdictText(v: Verdict, movementType: String?): String = when (v) {
        Verdict.EXCELLENT -> if (isQuartz(movementType)) "Excellent for quartz" else "Chronometer-level"
        Verdict.NORMAL -> if (isQuartz(movementType)) "Normal for quartz" else "Normal for a mechanical watch"
        Verdict.CHECK -> if (isQuartz(movementType)) "Running off: the battery may be low" else "Worth having it regulated"
    }

    /** "+3.2 s/day", "−0.4 s/day". */
    fun formatRate(secondsPerDay: Double): String = signed(secondsPerDay) + " s/day"

    /** "+12.4 s", "−1 min 5 s". */
    fun formatOffset(seconds: Double): String {
        val a = abs(seconds)
        // Shown to a tenth of a second, so decide by the rounded value: 59.96 s reads "+1 min", -0.04 s "+0 s".
        val sign = if (seconds < 0 && round1(a) > 0) "−" else "+"
        if (round1(a) < 60) return sign + trim1(a) + " s"
        val total = a.roundToLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return sign + buildList {
            if (h > 0) add("$h h")
            if (m > 0) add("$m min")
            if (s > 0 && h == 0L) add("$s s")
        }.joinToString(" ")
    }

    private fun signed(v: Double): String = (if (v < 0) "−" else "+") + trim1(abs(v))
    private fun trim1(v: Double): String = round1(v).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
    private fun round1(v: Double): Double = (v * 10).roundToLong() / 10.0
}
