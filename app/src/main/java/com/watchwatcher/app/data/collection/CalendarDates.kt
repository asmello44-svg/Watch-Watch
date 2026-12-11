package com.watchwatcher.app.data.collection

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/**
 * Calendar dates on a watch: purchase, last service and warranty end.
 *
 * The date picker gives the chosen day as midnight UTC, and that is what gets stored. Read in local
 * time, that instant falls on the day before for anyone west of UTC, so these dates are always read
 * back as a day, never as a moment. The purchase date filled in automatically when a watch is added
 * is the moment it was added, and is read in local time.
 */
object CalendarDates {
    private const val DAY_MS = 86_400_000L

    /** The day [millis] stands for. */
    fun dayOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        if (Math.floorMod(millis, DAY_MS) == 0L) LocalDate.ofEpochDay(Math.floorDiv(millis, DAY_MS))
        else Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** How the date picker and storage hold [day]: midnight UTC. */
    fun millisOf(day: LocalDate): Long = day.toEpochDay() * DAY_MS

    /** The date picker's selection for the day [millis] stands for. */
    fun forPicker(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long = millisOf(dayOf(millis, zone))

    fun format(millis: Long, style: FormatStyle = FormatStyle.MEDIUM, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofLocalizedDate(style).format(dayOf(millis, zone))

    /** Days from [today] to the day [millis] stands for: 0 on the day itself, negative once it has passed. */
    fun daysFrom(today: LocalDate, millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        ChronoUnit.DAYS.between(today, dayOf(millis, zone))
}
