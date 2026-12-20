package dev.andikune.iowindowstv

import java.util.Calendar

/**
 * Builds the visible day cells for a Monday-first calendar grid.
 * UI rendering and selection persistence remain owned by MainActivity.
 */
internal object CalendarGridModel {
    data class Cell(
        val day: Int?,
        val date: Calendar?,
        val isToday: Boolean,
        val isSelected: Boolean
    )

    fun cells(month: Calendar, today: Calendar, selectedDateMillis: Long?): List<Cell> {
        val firstDay = (month.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val selectedDate = selectedDateMillis?.let {
            Calendar.getInstance().apply { timeInMillis = it }
        }
        val result = ArrayList<Cell>(42)
        val leadingDays = (firstDay.get(Calendar.DAY_OF_WEEK) + 5) % 7
        repeat(leadingDays) { result += Cell(null, null, false, false) }

        for (day in 1..firstDay.getActualMaximum(Calendar.DAY_OF_MONTH)) {
            val date = (firstDay.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, day)
            }
            val isToday = sameDate(date, today)
            val isSelected = selectedDate != null && sameDate(date, selectedDate)
            result += Cell(day, date, isToday, isSelected)
        }
        return result
    }

    private fun sameDate(first: Calendar, second: Calendar): Boolean =
        first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
            first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
}
