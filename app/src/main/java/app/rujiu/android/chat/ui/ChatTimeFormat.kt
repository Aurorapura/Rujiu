package app.rujiu.android.chat.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Pure-JVM friendly time formatting for the message list and chat dividers. */
fun formatChatListTime(
    ms: Long,
    now: Long = System.currentTimeMillis(),
): String {
    if (ms <= 0L) return ""
    val dayDiff = calendarDayDiff(now, ms)
    return when {
        dayDiff == 0L -> "今天 " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
        dayDiff == 1L -> "昨天"
        sameYear(ms, now) -> SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(ms))
        else -> SimpleDateFormat("yyyy/M/d", Locale.getDefault()).format(Date(ms))
    }
}

fun formatChatMessageTime(
    ms: Long,
    now: Long = System.currentTimeMillis(),
): String {
    if (ms <= 0L) return ""
    val dayDiff = calendarDayDiff(now, ms)
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
    return when {
        dayDiff == 0L -> hm
        dayDiff == 1L -> "昨天 $hm"
        dayDiff in 2L..6L -> weekdayLabel(ms, prefix = "周") + " $hm"
        sameYear(ms, now) -> SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(ms))
        else -> SimpleDateFormat("yyyy/M/d HH:mm", Locale.getDefault()).format(Date(ms))
    }
}

private fun weekdayLabel(
    ms: Long,
    prefix: String,
): String {
    val names = listOf("日", "一", "二", "三", "四", "五", "六")
    val cal = Calendar.getInstance().apply { timeInMillis = ms }
    val idx = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
    return "$prefix${names[idx]}"
}

private fun calendarDayDiff(
    now: Long,
    target: Long,
): Long {
    val startNow = startOfDay(now)
    val startTarget = startOfDay(target)
    val diffMs = startNow - startTarget
    if (diffMs < 0L) return -1L
    return diffMs / (24L * 60L * 60L * 1000L)
}

private fun startOfDay(ms: Long): Long =
    Calendar
        .getInstance()
        .apply {
            timeInMillis = ms
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

private fun sameYear(
    a: Long,
    b: Long,
): Boolean {
    val calA = Calendar.getInstance().apply { timeInMillis = a }
    val calB = Calendar.getInstance().apply { timeInMillis = b }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR)
}
