package com.inferno.gallery.data

import java.time.LocalDate
import java.time.ZoneId

/** Only fixed SQL and computed epoch seconds enter this expression. */
object ChinesePhotoQuery {
    fun condition(query: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val month = today.withDayOfMonth(1)
        val week = today.minusDays(today.dayOfWeek.value-1L)
        val year = today.withDayOfYear(1)
        val periods = mapOf("今天" to (today to today.plusDays(1)), "昨天" to (today.minusDays(1) to today),
            "上周" to (week.minusWeeks(1) to week), "本周" to (week to week.plusWeeks(1)),
            "上个月" to (month.minusMonths(1) to month), "上月" to (month.minusMonths(1) to month),
            "本月" to (month to month.plusMonths(1)), "这个月" to (month to month.plusMonths(1)),
            "今年" to (year to year.plusYears(1)), "去年" to (year.minusYears(1) to year),
            "最近三天" to (today.minusDays(2) to today.plusDays(1)), "最近七天" to (today.minusDays(6) to today.plusDays(1)))
        val q = query.lowercase().replace(" ","")
        val prefix = periods.keys.firstOrNull { q.startsWith(it) }.orEmpty()
        val type = when (q.removePrefix(prefix).removePrefix("的")) {
            "" -> if (prefix.isEmpty()) return null else "1"
            "照片","图片" -> "cm.isVideo=0"
            "视频","录像" -> "cm.isVideo=1"
            "手机","手机拍摄","手机照片" -> PhotoSource.phoneCondition
            "尼康","尼康z30","z30","z30照片","nikonz30" -> PhotoSource.nikonCondition
            "截图","屏幕截图","截屏" -> "(cm.bucketName LIKE '%screenshot%' OR cm.name LIKE 'screenshot%' OR cm.name LIKE '截图%' OR cm.name LIKE '截屏%')"
            else -> return null
        }
        val (start,end) = periods[prefix] ?: return type
        val lo = start.atStartOfDay(zone).toEpochSecond()
        val hi = end.atStartOfDay(zone).toEpochSecond()
        val stamp = "(CASE WHEN cm.dateAdded>100000000000 THEN cm.dateAdded/1000 ELSE cm.dateAdded END)"
        return "($type AND $stamp>=$lo AND $stamp<$hi)"
    }
}
