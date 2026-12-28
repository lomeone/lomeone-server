package com.lomeone.meet.service

import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotGrid
import java.time.Instant
import java.util.UUID

enum class Viewer {
    PARTICIPANT,
    ADMIN
}

data class ConfirmationView(
    val cells: List<Int>,
    val startMin: Int?,
    val endMin: Int?,
    val previousCells: List<Int>?,
    val confirmedAt: Instant
)

data class ResponseView(
    val id: UUID,
    val name: String,
    val yes: List<Int>,
    val maybe: List<Int>,
    val createdAt: Instant,
    val updatedAt: Instant
) {
    companion object {
        fun of(response: MeetResponse, grid: SlotGrid): ResponseView {
            val availability = Availability.decode(response.availability)
            return ResponseView(
                id = response.id,
                name = response.name,
                yes = grid.cellsOf(availability.yes),
                maybe = grid.cellsOf(availability.maybe),
                createdAt = response.createdAt,
                updatedAt = response.updatedAt
            )
        }
    }
}

/** 계약의 `Meet`. 칸 인덱스는 현재 레이아웃 기준이다. */
data class MeetView(
    val id: String,
    val title: String,
    val mode: MeetMode,
    val dates: List<String>?,
    val weekdays: List<String>?,
    val timeStartMin: Int?,
    val timeEndMin: Int?,
    val timezone: String,
    val deadline: Instant?,
    val status: MeetStatus,
    val confirmation: ConfirmationView?,
    val viewer: Viewer,
    val createdAt: Instant,
    val updatedAt: Instant,
    val expiresAt: Instant,
    val layoutRev: Int,
    val layoutChangedAt: Instant,
    val lockedDates: List<String>,
    val lockedWeekdays: List<String>
) {
    companion object {
        fun of(meet: Meet, days: MeetDays, usedDayIds: Set<Int>, viewer: Viewer, now: Instant): MeetView {
            val weekly = meet.mode == MeetMode.WEEKDAY
            val locked = days.keys.filter { days.idOf(it) in usedDayIds }.map(DayKey::code)
            val codes = days.keys.map(DayKey::code)

            return MeetView(
                id = meet.id,
                title = meet.title,
                mode = meet.mode,
                dates = codes.takeUnless { weekly },
                weekdays = codes.takeIf { weekly },
                timeStartMin = meet.timeStartMin,
                timeEndMin = meet.timeEndMin,
                timezone = meet.timezone,
                deadline = meet.deadline,
                status = meet.statusAt(now),
                confirmation = confirmationOf(meet, days),
                viewer = viewer,
                createdAt = meet.createdAt,
                updatedAt = meet.updatedAt,
                expiresAt = meet.expiresAt,
                layoutRev = meet.layoutRev,
                layoutChangedAt = meet.layoutChangedAt,
                lockedDates = if (weekly) emptyList() else locked,
                lockedWeekdays = if (weekly) locked else emptyList()
            )
        }

        private fun confirmationOf(meet: Meet, days: MeetDays): ConfirmationView? {
            val current = meet.confirmation ?: return null
            val grid: SlotGrid = meet.grid(days)
            // 시각은 날짜만 모드의 값이다. 다른 모드에서는 구간이 칸 인덱스로 나간다.
            val timed = meet.mode != MeetMode.DATE_ONLY
            return ConfirmationView(
                cells = meet.cellsOf(current, grid),
                startMin = current.startMin.takeUnless { timed },
                endMin = current.endMin.takeUnless { timed },
                previousCells = meet.confirmationPrevious?.let { meet.cellsOf(it, grid) },
                confirmedAt = checkNotNull(meet.confirmedAt)
            )
        }
    }
}
