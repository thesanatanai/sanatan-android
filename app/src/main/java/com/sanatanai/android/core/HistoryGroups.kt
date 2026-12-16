package com.sanatanai.android.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The headings the chat list is grouped under. */
enum class HistoryGroup { Today, Yesterday, Last7Days, Older }

fun historyGroup(
    timestampMs: Long,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): HistoryGroup {
    val day = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(day, today)
    return when {
        days <= 0 -> HistoryGroup.Today
        days == 1L -> HistoryGroup.Yesterday
        days <= 7 -> HistoryGroup.Last7Days
        else -> HistoryGroup.Older
    }
}
