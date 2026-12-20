package org.tunetap.ui.history

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "TODAY", "YESTERDAY", "TUESDAY" within the week, else "12 DEC" (plus the year if it isn't this one). */
fun dayLabel(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val ago = ChronoUnit.DAYS.between(day, today)
    val label = when {
        ago <= 0L -> "Today"
        ago == 1L -> "Yesterday"
        ago < 7L -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        day.year == today.year -> "${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.SHORT, locale)}"
        else -> "${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.SHORT, locale)} ${day.year}"
    }
    return label.uppercase(locale)
}

/** Clock time in the user's locale style, e.g. "00:18" or "12:18 AM". */
fun timeLabel(at: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    Instant.ofEpochMilli(at).atZone(zone).toLocalTime()
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
