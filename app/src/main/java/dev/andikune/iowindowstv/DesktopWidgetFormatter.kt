package dev.andikune.iowindowstv

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object DesktopWidgetFormatter {
    fun clockText(template: Int, date: Date = Date()): String {
        val locale = Locale("id", "ID")
        val dateLong = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(date)
        val dateShort = SimpleDateFormat("EEE, d MMM yyyy", locale).format(date)
        val time24 = SimpleDateFormat("HH:mm:ss", locale).format(date)
        val timeShort = SimpleDateFormat("HH:mm", locale).format(date)
        return when (template.coerceIn(0, 5)) {
            0 -> timeShort
            1 -> "$dateLong\n$time24"
            2 -> "$dateLong\n$timeShort"
            3 -> "$time24\n$dateLong"
            4 -> "$dateShort · $timeShort"
            else -> SimpleDateFormat("hh:mm:ss a", locale).format(date) + "\n" + dateLong
        }
    }
}
