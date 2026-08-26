package com.replay.domain.usecase

/** "38s", "1m 12s", "4m 51s". Pure so both feature modules read a duration the same way. */
fun formatDuration(millis: Long): String {
    if (millis <= 0) return "—"
    val totalSeconds = (millis / 1000.0).let { Math.round(it) }.toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes == 0) "${seconds}s" else "${minutes}m ${seconds.toString().padStart(2, '0')}s"
}

/** "02:47" — the recording and run timers. */
fun formatClock(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/**
 * "4h ago", "Yesterday", "3d ago". Takes `now` explicitly so it is testable without a clock.
 */
fun formatRelative(thenEpochMs: Long, nowEpochMs: Long): String {
    if (thenEpochMs <= 0) return "never run"
    val delta = (nowEpochMs - thenEpochMs).coerceAtLeast(0)
    val minutes = delta / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 7 -> "${days}d ago"
        else -> "${days / 7}w ago"
    }
}
