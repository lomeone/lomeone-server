package com.lomeone.meet.service

import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotGrid
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

const val RETENTION_DAYS = 90L

enum class MeetStatus {
    OPEN,
    CONFIRMED,
    CLOSED
}

/** 후보 날짜 또는 요일. 저장 순서(날짜 오름차순, 요일 월→일)가 전송 인덱스의 기준이다. */
fun Meet.days(): List<DayKey> = Json.decodeFromString<List<String>>(candidateDays).map(DayKey::parse)

fun Meet.grid(): SlotGrid = when (mode) {
    MeetMode.DATE_ONLY -> SlotGrid.dateOnly(days().map { it as DayKey.OfDate })
    else -> SlotGrid.timed(days(), checkNotNull(timeStartMin), checkNotNull(timeEndMin))
}

/** 마감은 저장 상태가 아니라 읽는 시점에 판정한다. 확정이 마감보다 앞선다. */
fun Meet.statusAt(now: Instant): MeetStatus = when {
    confirmation != null -> MeetStatus.CONFIRMED
    deadline?.let { !it.isAfter(now) } == true -> MeetStatus.CLOSED
    else -> MeetStatus.OPEN
}

/** 날짜 모드의 만료: 모임 시간대로 마지막 날짜 다음 날 00:00에서 90일 뒤 (설계 §4.4). */
fun dateExpiry(lastDate: LocalDate, zone: ZoneId): Instant =
    lastDate.plusDays(1 + RETENTION_DAYS).atStartOfDay(zone).toInstant()
