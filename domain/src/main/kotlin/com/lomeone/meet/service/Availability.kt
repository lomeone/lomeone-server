package com.lomeone.meet.service

import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.entity.MeetResponseTime
import com.lomeone.meet.entity.TimeStatus
import com.lomeone.meet.grid.SlotKey
import com.lomeone.meet.grid.SlotKey.Companion.SLOT_MINUTES
import com.lomeone.meet.repository.ResponseTime
import java.util.UUID

private const val DAY_MINUTES = SlotKey.SLOTS_PER_FULL_DAY * SLOT_MINUTES

/** 응답 한 건의 가능 시간(칸의 절대 키). DB에는 같은 상태로 이어진 칸을 묶은 구간 행으로 저장한다. */
data class Availability(val yes: Set<SlotKey>, val maybe: Set<SlotKey>) {
    fun toRows(meetId: String, responderId: UUID, mode: MeetMode, days: MeetDays): List<MeetResponseTime> {
        val slots = yes.map { it to TimeStatus.YES } + maybe.map { it to TimeStatus.MAYBE }
        return slots.groupBy { (slot, _) -> slot.day }.flatMap { (day, ofDay) ->
            val dayId = days.idOf(day)
            runsOf(ofDay.sortedBy { (slot, _) -> slot.slotOfDay }).map { run ->
                // 날짜만 모드의 칸은 하루 전체다.
                val whole = mode == MeetMode.DATE_ONLY
                MeetResponseTime(
                    meetId = meetId,
                    responderId = responderId,
                    dayId = dayId,
                    startMin = if (whole) 0 else run.first().first.slotOfDay * SLOT_MINUTES,
                    endMin = if (whole) DAY_MINUTES else (run.last().first.slotOfDay + 1) * SLOT_MINUTES,
                    status = run.first().second
                )
            }
        }
    }

    /** 칸 번호가 이어지고 상태가 같은 것끼리 묶는다. 입력은 칸 순서다. */
    private fun runsOf(sorted: List<Pair<SlotKey, TimeStatus>>): List<List<Pair<SlotKey, TimeStatus>>> {
        val runs = mutableListOf<MutableList<Pair<SlotKey, TimeStatus>>>()
        for (item in sorted) {
            val last = runs.lastOrNull()?.last()
            if (last != null && last.second == item.second && last.first.slotOfDay + 1 == item.first.slotOfDay) {
                runs.last().add(item)
            } else {
                runs.add(mutableListOf(item))
            }
        }
        return runs
    }

    companion object {
        fun of(rows: List<ResponseTime>, mode: MeetMode, days: MeetDays): Availability {
            val yes = mutableSetOf<SlotKey>()
            val maybe = mutableSetOf<SlotKey>()
            for (row in rows) {
                val day = days.keyOf(row.dayId)
                val target = if (row.status == TimeStatus.YES) yes else maybe
                if (mode == MeetMode.DATE_ONLY) {
                    target.add(SlotKey(day, 0))
                } else {
                    (row.startMin / SLOT_MINUTES until row.endMin / SLOT_MINUTES).forEach { target.add(SlotKey(day, it)) }
                }
            }
            return Availability(yes, maybe)
        }
    }
}
