package com.lomeone.meet.grid

/**
 * 격자 한 칸의 절대 키.
 *
 * @property slotOfDay 자정 기준 30분 칸 번호(0..47). 모임의 시작 시각과 무관하다. 날짜만 모드는 0.
 */
data class SlotKey(val day: DayKey, val slotOfDay: Int) {
    init {
        require(slotOfDay in 0 until SLOTS_PER_FULL_DAY) { "slotOfDay out of range: $slotOfDay" }
    }

    companion object {
        const val SLOT_MINUTES = 30
        const val SLOTS_PER_FULL_DAY = 24 * 60 / SLOT_MINUTES
    }
}
