package com.lomeone.meet.entity

import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 하루의 칠한 칸. 비트 n이 자정 기준 n번째 30분 칸이다. */
@Serializable
data class DayMask(val yes: Long = 0, val maybe: Long = 0)

/** 응답 한 건의 가능 시간(절대 키). `availability` 컬럼에 JSON으로 저장한다. */
data class Availability(val yes: Set<SlotKey>, val maybe: Set<SlotKey>) {
    fun encode(): String {
        val yesMasks = masks(yes)
        val maybeMasks = masks(maybe)
        val byDay = (yesMasks.keys + maybeMasks.keys).sorted()
            .associateWith { DayMask(yesMasks[it] ?: 0, maybeMasks[it] ?: 0) }
        return Json.encodeToString(byDay)
    }

    private fun masks(slots: Set<SlotKey>): Map<String, Long> =
        slots.groupBy({ it.day.code }, { 1L shl it.slotOfDay }).mapValues { (_, bits) -> bits.reduce(Long::or) }

    companion object {
        /** 1칸이라도 고른 날(모임 수정에서 뺄 수 없다). 칸까지 풀지 않고 마스크만 본다. */
        fun daysOf(json: String): List<DayKey> = Json.decodeFromString<Map<String, DayMask>>(json)
            .filterValues { it.yes != 0L || it.maybe != 0L }
            .keys.map(DayKey::parse)

        fun decode(json: String): Availability {
            val byDay = Json.decodeFromString<Map<String, DayMask>>(json)
            fun slots(mask: (DayMask) -> Long): Set<SlotKey> = byDay.flatMap { (code, dayMask) ->
                val day = DayKey.parse(code)
                val bits = mask(dayMask)
                (0 until SlotKey.SLOTS_PER_FULL_DAY).filter { bits and (1L shl it) != 0L }.map { SlotKey(day, it) }
            }.toSet()
            return Availability(slots(DayMask::yes), slots(DayMask::maybe))
        }
    }
}
