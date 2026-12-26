package com.lomeone.meet.grid

import com.lomeone.meet.grid.SlotKey.Companion.SLOT_MINUTES

/**
 * 모임의 현재 레이아웃. 전송용 칸 인덱스(`cell = dateIndex * slotsPerDay + slotIndex`)와
 * 저장용 절대 키([SlotKey])를 서로 바꾼다.
 */
class SlotGrid private constructor(
    private val days: List<DayKey>,
    private val firstSlotOfDay: Int,
    val slotsPerDay: Int
) {
    private val dayIndexes: Map<DayKey, Int> = days.withIndex().associate { (index, day) -> day to index }

    val cellCount: Int = days.size * slotsPerDay

    /** 요청의 칸 배열이 계약(범위 안, 오름차순, 중복 없음)을 어기면 첫 위반을 돌려준다. */
    fun findViolation(cells: List<Int>): CellViolation? {
        var previous = -1
        for (cell in cells) {
            if (cell !in 0 until cellCount) return CellViolation.OUT_OF_RANGE
            if (cell == previous) return CellViolation.DUPLICATED
            if (cell < previous) return CellViolation.NOT_ASCENDING
            previous = cell
        }
        return null
    }

    fun slotOf(cell: Int): SlotKey {
        require(cell in 0 until cellCount) { "cell out of range: $cell" }
        return SlotKey(days[cell / slotsPerDay], firstSlotOfDay + cell % slotsPerDay)
    }

    /** 현재 레이아웃에 없는 키(삭제된 날짜, 시간 범위 밖)는 null. */
    fun cellOf(slot: SlotKey): Int? {
        val dayIndex = dayIndexes[slot.day] ?: return null
        val slotIndex = slot.slotOfDay - firstSlotOfDay
        if (slotIndex !in 0 until slotsPerDay) return null
        return dayIndex * slotsPerDay + slotIndex
    }

    /** 저장한 키를 현재 레이아웃의 오름차순 인덱스로 바꾼다. 레이아웃에 없는 키는 뺀다. */
    fun cellsOf(slots: Collection<SlotKey>): List<Int> = slots.mapNotNull(::cellOf).distinct().sorted()

    companion object {
        /**
         * 날짜+시간 모드와 요일 모드.
         *
         * @param days 전송 인덱스의 기준 순서. 날짜는 오름차순, 요일은 월→일 순(설계 §4.2 정렬 저장. 계약 v0.2에 반영 예정).
         * @param startMinute 자정 기준 분. 30분 단위.
         * @param endMinute 자정 기준 분. 30분 단위이며 1440(24:00)까지.
         */
        fun timed(days: List<DayKey>, startMinute: Int, endMinute: Int): SlotGrid {
            require(startMinute >= 0 && endMinute <= SlotKey.SLOTS_PER_FULL_DAY * SLOT_MINUTES) {
                "time out of range: $startMinute..$endMinute"
            }
            require(startMinute < endMinute) { "end must be after start: $startMinute..$endMinute" }
            require(startMinute % SLOT_MINUTES == 0 && endMinute % SLOT_MINUTES == 0) {
                "time must be a multiple of $SLOT_MINUTES minutes: $startMinute..$endMinute"
            }
            requireValidDays(days)
            return SlotGrid(days.toList(), startMinute / SLOT_MINUTES, (endMinute - startMinute) / SLOT_MINUTES)
        }

        /** 날짜만 모드. 하루가 한 칸이다. */
        fun dateOnly(days: List<DayKey.OfDate>): SlotGrid {
            requireValidDays(days)
            return SlotGrid(days.toList(), 0, 1)
        }

        private fun requireValidDays(days: List<DayKey>) {
            require(days.isNotEmpty()) { "days must not be empty" }
            require(days.distinct().size == days.size) { "days must be unique" }
            val dates = days.filterIsInstance<DayKey.OfDate>().map { it.date }
            require(dates.isEmpty() || dates.size == days.size) { "cannot mix dates and weekdays" }
            require(dates == dates.sorted()) { "dates must be ascending" }
            val weekdays = days.filterIsInstance<DayKey.OfWeekday>().map { it.dayOfWeek }
            require(weekdays == weekdays.sorted()) { "weekdays must be ordered from monday to sunday" }
        }
    }
}

enum class CellViolation {
    OUT_OF_RANGE,
    DUPLICATED,
    NOT_ASCENDING
}
