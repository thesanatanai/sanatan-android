package com.sanatanai.android.core

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryGroupsTest {
    private val today = LocalDate.of(2026, 12, 7)
    private fun group(date: LocalDate) =
        historyGroup(date.atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), today, ZoneOffset.UTC)

    @Test
    fun groupsByCalendarDay() {
        assertEquals(HistoryGroup.Today, group(today))
        assertEquals(HistoryGroup.Yesterday, group(today.minusDays(1)))
        assertEquals(HistoryGroup.Last7Days, group(today.minusDays(2)))
        assertEquals(HistoryGroup.Last7Days, group(today.minusDays(7)))
        assertEquals(HistoryGroup.Older, group(today.minusDays(8)))
        assertEquals(HistoryGroup.Today, group(today.plusDays(1))) // clock skew
    }
}
