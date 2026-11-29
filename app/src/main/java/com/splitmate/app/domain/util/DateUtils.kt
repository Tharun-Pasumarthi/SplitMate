package com.splitmate.app.domain.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateUtils {
    private val displayFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
    private val shortFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault())

    fun todayUtcMillis(): Long {
        return localDateToUtcMillis(LocalDate.now())
    }

    fun yesterdayUtcMillis(): Long {
        return localDateToUtcMillis(LocalDate.now().minusDays(1))
    }

    fun daysAgoUtcMillis(days: Long): Long {
        return localDateToUtcMillis(LocalDate.now().minusDays(days))
    }

    fun startOfCurrentMonthUtcMillis(): Long {
        return localDateToUtcMillis(LocalDate.now().withDayOfMonth(1))
    }

    fun localDateToUtcMillis(date: LocalDate): Long {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun utcMillisToLocalDate(millis: Long): LocalDate {
        return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    }

    fun formatDate(millis: Long): String {
        return utcMillisToLocalDate(millis).format(displayFormatter)
    }

    fun formatShortDate(millis: Long): String {
        return utcMillisToLocalDate(millis).format(shortFormatter)
    }

    fun formatTimestamp(millis: Long): String {
        val localDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        return localDate.format(displayFormatter)
    }

    fun formatDateHeader(millis: Long): String {
        val date = utcMillisToLocalDate(millis)
        val today = LocalDate.now()
        return when (date) {
            today -> "Today · ${date.format(displayFormatter)}"
            today.minusDays(1) -> "Yesterday · ${date.format(displayFormatter)}"
            else -> date.format(displayFormatter)
        }
    }
}
