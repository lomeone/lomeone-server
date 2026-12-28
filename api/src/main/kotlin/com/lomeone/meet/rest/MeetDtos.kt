package com.lomeone.meet.rest

import com.fasterxml.jackson.annotation.JsonInclude
import com.lomeone.meet.grid.SlotKey.Companion.SLOT_MINUTES
import com.lomeone.meet.service.CreateMeetResult
import com.lomeone.meet.service.MeetView
import com.lomeone.meet.service.ResponseListView
import com.lomeone.meet.service.ResponseView

private fun timeOf(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

data class PreviousDto(val cells: List<Int>)

data class ConfirmationDto(
    val cells: List<Int>,
    val startTime: String?,
    val endTime: String?,
    val previous: PreviousDto?,
    val confirmedAt: String
)

/** 계약의 `Meet`. 모드에 없는 필드(`dates`/`weekdays`, 종일의 시간)는 싣지 않는다. */
data class MeetDto(
    val id: String,
    val title: String,
    val mode: String,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val dates: List<String>?,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val weekdays: List<String>?,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val timeStart: String?,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val timeEnd: String?,
    val slotMinutes: Int,
    val timezone: String,
    val deadline: String?,
    val status: String,
    val confirmation: ConfirmationDto?,
    val viewer: String,
    val createdAt: String,
    val updatedAt: String,
    val expiresAt: String,
    val layoutRev: Int,
    val layoutChangedAt: String,
    val lockedDates: List<String>,
    val lockedWeekdays: List<String>
) {
    companion object {
        fun from(view: MeetView) = MeetDto(
            id = view.id,
            title = view.title,
            mode = view.mode.name.lowercase(),
            dates = view.dates,
            weekdays = view.weekdays,
            timeStart = view.timeStartMin?.let(::timeOf),
            timeEnd = view.timeEndMin?.let(::timeOf),
            slotMinutes = SLOT_MINUTES,
            timezone = view.timezone,
            deadline = view.deadline?.toString(),
            status = view.status.name.lowercase(),
            confirmation = view.confirmation?.let {
                ConfirmationDto(it.cells, it.startMin?.let(::timeOf), it.endMin?.let(::timeOf), it.previousCells?.let(::PreviousDto), it.confirmedAt.toString())
            },
            viewer = view.viewer.name.lowercase(),
            createdAt = view.createdAt.toString(),
            updatedAt = view.updatedAt.toString(),
            expiresAt = view.expiresAt.toString(),
            layoutRev = view.layoutRev,
            layoutChangedAt = view.layoutChangedAt.toString(),
            lockedDates = view.lockedDates,
            lockedWeekdays = view.lockedWeekdays
        )
    }
}

data class CreateMeetResponseDto(val meet: MeetDto, val adminKey: String) {
    companion object {
        fun from(result: CreateMeetResult) = CreateMeetResponseDto(MeetDto.from(result.meet), result.adminKey)
    }
}

data class AvailabilityDto(
    val yes: List<Int>,
    @get:JsonInclude(JsonInclude.Include.NON_EMPTY) val maybe: List<Int>
)

data class ResponseDto(
    val id: String,
    val name: String,
    val availability: AvailabilityDto,
    val createdAt: String,
    val updatedAt: String
) {
    companion object {
        fun from(view: ResponseView) = ResponseDto(
            id = view.id.toString(),
            name = view.name,
            availability = AvailabilityDto(view.yes, view.maybe),
            createdAt = view.createdAt.toString(),
            updatedAt = view.updatedAt.toString()
        )
    }
}

data class ResponseListDto(val layoutRev: Int, val responses: List<ResponseDto>, val updatedAt: String) {
    companion object {
        fun from(view: ResponseListView) =
            ResponseListDto(view.layoutRev, view.responses.map(ResponseDto::from), view.updatedAt.toString())
    }
}
