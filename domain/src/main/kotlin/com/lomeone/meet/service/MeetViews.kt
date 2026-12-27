package com.lomeone.meet.service

import com.lomeone.meet.entity.Availability
import com.lomeone.meet.entity.ConfirmationSnapshot
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.entity.MeetResponse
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
    val startTime: String?,
    val endTime: String?,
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
        fun of(meet: Meet, responses: List<MeetResponse>, viewer: Viewer, now: Instant): MeetView {
            val days = meet.days()
            val weekly = meet.mode == MeetMode.WEEKDAY
            val used = responses.flatMap { Availability.decode(it.availability).days }.toSet()
            val locked = days.filter(used::contains).map(DayKey::code)
            val codes = days.map(DayKey::code)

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
                confirmation = confirmationOf(meet),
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

        private fun confirmationOf(meet: Meet): ConfirmationView? {
            val current = meet.confirmation?.let(ConfirmationSnapshot::decode) ?: return null
            val grid: SlotGrid = meet.grid()
            return ConfirmationView(
                cells = grid.cellsOf(current.slots),
                startTime = current.startTime,
                endTime = current.endTime,
                previousCells = meet.confirmationPrevious?.let { grid.cellsOf(ConfirmationSnapshot.decode(it).slots) },
                confirmedAt = checkNotNull(meet.confirmedAt)
            )
        }
    }
}
