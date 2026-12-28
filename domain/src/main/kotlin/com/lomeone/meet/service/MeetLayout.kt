package com.lomeone.meet.service

import com.lomeone.meet.entity.ConfirmedTime
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetDay
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotGrid
import com.lomeone.meet.grid.SlotKey
import com.lomeone.meet.grid.SlotKey.Companion.SLOT_MINUTES
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

const val RETENTION_DAYS = 90L

enum class MeetStatus {
    OPEN,
    CONFIRMED,
    CLOSED
}

private fun dayKeyOf(date: LocalDate?, weekday: Int?): DayKey =
    date?.let(DayKey::OfDate) ?: DayKey.OfWeekday(DayOfWeek.of(checkNotNull(weekday)))

/** 모임의 후보 날짜(요일)와 그 `day_id`. */
class MeetDays(rows: List<MeetDay>) {
    private val ids: Map<DayKey, Int> = rows
        .sortedWith(compareBy({ it.dayDate }, { it.weekday }))
        .associate { dayKeyOf(it.dayDate, it.weekday) to it.dayId }

    /** 날짜 오름차순, 요일 월→일. 전송 인덱스의 기준 순서다. */
    val keys: List<DayKey> = ids.keys.toList()

    fun idOf(day: DayKey): Int = ids.getValue(day)

    private val keysById: Map<Int, DayKey> = ids.entries.associate { (day, id) -> id to day }

    fun keyOf(dayId: Int): DayKey = keysById.getValue(dayId)
}

fun Meet.grid(days: MeetDays): SlotGrid = when (mode) {
    MeetMode.DATE_ONLY -> SlotGrid.dateOnly(days.keys.map { it as DayKey.OfDate })
    else -> SlotGrid.timed(days.keys, checkNotNull(timeStartMin), checkNotNull(timeEndMin))
}

/** 확정한 구간의 칸 인덱스. */
fun Meet.cellsOf(time: ConfirmedTime, grid: SlotGrid): List<Int> {
    val day = dayKeyOf(time.date, time.weekday)
    // 날짜만 모드는 하루가 한 칸이고, 분은 칸과 무관한 약속 시각이다.
    val slots = if (mode == MeetMode.DATE_ONLY) {
        listOf(SlotKey(day, 0))
    } else {
        (checkNotNull(time.startMin) / SLOT_MINUTES until checkNotNull(time.endMin) / SLOT_MINUTES).map { SlotKey(day, it) }
    }
    return grid.cellsOf(slots)
}

/** 마감은 저장 상태가 아니라 읽는 시점에 판정한다. 확정이 마감보다 앞선다. */
fun Meet.statusAt(now: Instant): MeetStatus = when {
    confirmedAt != null -> MeetStatus.CONFIRMED
    deadline?.let { !it.isAfter(now) } == true -> MeetStatus.CLOSED
    else -> MeetStatus.OPEN
}

/** 날짜 모드의 만료: 모임 시간대로 마지막 날짜 다음 날 00:00에서 90일 뒤 (설계 §4.4). */
fun dateExpiry(lastDate: LocalDate, zone: ZoneId): Instant =
    lastDate.plusDays(1 + RETENTION_DAYS).atStartOfDay(zone).toInstant()
