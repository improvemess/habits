package org.isoron.uhabits.core.models

/** How a time of day is shown and edited. Only the presentation; stored times stay minutes since midnight. */
enum class TimeFormat(val value: Int) {
    /** Follow the system setting. */
    SYSTEM(0),

    /** 24-hour ("military") time, e.g. 14:30. */
    HOUR_24(1),

    /** 12-hour time with AM/PM, e.g. 2:30 PM. */
    HOUR_12(2);

    /** Whether this format is the 24-hour one, given what the system uses. */
    fun is24Hour(systemIs24Hour: Boolean): Boolean = when (this) {
        SYSTEM -> systemIs24Hour
        HOUR_24 -> true
        HOUR_12 -> false
    }

    companion object {
        fun fromValue(value: Int): TimeFormat = entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

/**
 * Formats a time of day, given as minutes since midnight, as "14:30" or "2:30 PM". Values outside
 * one day wrap around (1470 is 00:30).
 */
fun formatTimeOfDay(minutes: Int, is24Hour: Boolean): String {
    val m = ((minutes % 1440) + 1440) % 1440
    val hour = m / 60
    val minute = m % 60
    val mm = minute.toString().padStart(2, '0')
    if (is24Hour) return "${hour.toString().padStart(2, '0')}:$mm"
    val hour12 = if (hour % 12 == 0) 12 else hour % 12
    return "$hour12:$mm ${if (hour < 12) "AM" else "PM"}"
}

/**
 * Maps a time picked on the clock (0..1439) to the value stored for a time-of-day habit. With the day
 * extended past midnight by [delayHours], the hours between midnight and the end of the day still
 * belong to the previous day and are stored as 24:30 and so on (1470 minutes), so that "at the latest
 * 23:00" compares correctly. Without a delay the time stays as picked. Values that are already past
 * 24:00 are kept.
 */
fun timeOfDayForStorage(minutes: Int, delayHours: Int): Int =
    if (delayHours > 0 && minutes in 0 until delayHours * 60) minutes + 24 * 60 else minutes

/** Maps a stored time of day back to the clock (0..1439), e.g. 1470 to 30. */
fun timeOfDayOnClock(minutes: Int): Int = ((minutes % 1440) + 1440) % 1440
