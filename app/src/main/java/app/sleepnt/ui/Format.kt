package app.sleepnt.ui

import app.sleepnt.model.Alarm
import java.time.DayOfWeek
import java.time.Duration
import java.time.format.TextStyle
import java.util.Locale

fun formatTime(hour: Int, minute: Int, use24h: Boolean): String =
    if (use24h) "%02d:%02d".format(hour, minute)
    else "%d:%02d %s".format(if (hour % 12 == 0) 12 else hour % 12, minute, if (hour < 12) "AM" else "PM")

fun formatEpoch(epochMs: Long, use24h: Boolean): String {
    val t = java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault())
    return formatTime(t.hour, t.minute, use24h)
}

fun daysSummary(alarm: Alarm): String = when {
    alarm.date != null -> alarm.date.toString()
    alarm.days.isEmpty() -> "Once"
    alarm.days.size == 7 -> "Every day"
    alarm.days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "Weekends"
    alarm.days == DayOfWeek.values().filter { it.value <= 5 }.toSet() -> "Weekdays"
    else -> DayOfWeek.values().filter { it in alarm.days }.joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

fun formatDuration(d: Duration): String {
    val mins = d.toMinutes()
    val h = mins / 60
    val m = mins % 60
    return when {
        h >= 24 -> "${h / 24}d ${h % 24}h"
        h > 0 -> "${h}h ${m}m"
        mins > 0 -> "${m}m"
        else -> "less than a minute"
    }
}
