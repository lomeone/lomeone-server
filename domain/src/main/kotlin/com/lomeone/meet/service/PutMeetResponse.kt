package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.common.MeetTransactional
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.entity.MeetResponse
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import com.lomeone.meet.grid.SlotGrid
import com.lomeone.meet.grid.SlotKey
import com.lomeone.meet.repository.MeetResponseRepository
import com.lomeone.meet.repository.MeetResponseTimeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import java.time.Clock
import java.time.Instant
import java.util.UUID

private const val MAX_RESPONSES = 100

/** 요청의 원본 값. 타입 검사(400)는 끝났다. 숫자는 정수인지까지 여기서 본다. */
data class PutMeetResponseCommand(
    val meetId: String,
    val responderId: String,
    val responderToken: String?,
    val layoutRev: Double?,
    val name: String?,
    val yes: List<Double>?,
    val maybe: List<Double>?
)

data class PutMeetResponseResult(val response: ResponseView, val created: Boolean)

@ConditionalOnMeetEnabled
@Service
class PutMeetResponse(
    private val lookup: MeetLookup,
    private val responseRepository: MeetResponseRepository,
    private val timeRepository: MeetResponseTimeRepository,
    private val assembler: MeetViewAssembler,
    private val clock: Clock
) {
    /**
     * 검사 순서는 계약대로다: 404/410 → 403 → 423 → 409 `layout_changed` → 422 → 409 `name_taken` → 409 `meet_full`.
     * 모임 행 락 안에서 검사하므로 이름 유일성과 100명 상한이 동시 요청에도 지켜진다.
     */
    // 구간 행을 범위로 지운다. MySQL 기본 격리(REPEATABLE READ)는 빈틈까지 잠가 다른 모임의 쓰기와 교착한다.
    // 같은 모임의 쓰기는 모임 행 락이 줄 세우므로 검사는 그대로 안전하다.
    @MeetTransactional(isolation = Isolation.READ_COMMITTED)
    operator fun invoke(command: PutMeetResponseCommand): PutMeetResponseResult {
        val meet = lookup.findForUpdate(command.meetId)
        val now = clock.instant()
        val responses = responseRepository.findAllByMeetId(meet.id)
        val responderId = responderIdOf(command.responderId)
        val existing = responses.find { it.id == responderId }

        val token = command.responderToken
        if (token == null || !MeetSecrets.isKey(token) || existing?.isOwnedBy(token) == false) {
            throw MeetException(MeetErrorCode.FORBIDDEN)
        }
        meet.requireWritable(now)
        requireCurrentLayout(meet, command.layoutRev, now)

        if (responderId == null) invalid("responderId", "must be a UUID")
        val name = ResponderName.of(command.name)
        val days = assembler.daysOf(meet.id)
        val grid = meet.grid(days)
        val availability = availabilityOf(command, meet.mode, grid)
        if (responses.any { it.id != responderId && it.nameKey == name.key }) throw MeetException(MeetErrorCode.NAME_TAKEN)
        if (existing == null && meet.responseCount >= MAX_RESPONSES) throw MeetException(MeetErrorCode.MEET_FULL)

        // 재시도처럼 내용이 같으면 아무것도 바꾸지 않는다.
        if (existing != null && existing.name == name.value && storedAvailability(meet, responderId, days) == availability) {
            return PutMeetResponseResult(ResponseView.of(existing, availability, grid), created = false)
        }
        val saved = if (existing == null) {
            responseRepository.save(MeetResponse(meet.id, responderId, name.value, name.key, MeetSecrets.hash(token), now))
        } else {
            timeRepository.deleteTimes(meet.id, responderId)
            existing.apply { replace(name.value, name.key, now) }
        }
        timeRepository.saveAll(availability.toRows(meet.id, responderId, meet.mode, days))
        meet.recordResponseChange(if (existing == null) 1 else 0, now, meet.extendedExpiry(now))
        return PutMeetResponseResult(ResponseView.of(saved, availability, grid), created = existing == null)
    }

    private fun storedAvailability(meet: Meet, responderId: UUID, days: MeetDays): Availability =
        Availability.of(timeRepository.findTimes(meet.id, responderId), meet.mode, days)

    private fun requireCurrentLayout(meet: Meet, layoutRev: Double?, now: Instant) {
        if (layoutRev == null) invalid("layoutRev", "required")
        if (layoutRev != meet.layoutRev.toDouble()) {
            throw MeetException(
                errorCode = MeetErrorCode.LAYOUT_CHANGED,
                currentMeet = assembler.view(meet, Viewer.PARTICIPANT, now)
            )
        }
    }

    private fun availabilityOf(command: PutMeetResponseCommand, mode: MeetMode, grid: SlotGrid): Availability {
        val yes = slotsOf("availability.yes", command.yes ?: invalid("availability.yes", "required"), grid)
        val maybe = slotsOf("availability.maybe", command.maybe.orEmpty(), grid)
        if (maybe.isNotEmpty() && mode != MeetMode.DATE_ONLY) invalid("availability.maybe", "only for date_only")
        if (maybe.any { it in yes }) invalid("availability.maybe", "must not overlap yes")
        return Availability(yes, maybe)
    }

    private fun slotsOf(field: String, values: List<Double>, grid: SlotGrid): Set<SlotKey> {
        // 정수가 아닌 값은 범위 밖(-1)으로 본다.
        val cells = values.map { if (it % 1.0 == 0.0) it.toInt() else -1 }
        if (grid.findViolation(cells) != null) invalid(field, "must be ascending unique cells within the grid")
        return cells.map(grid::slotOf).toSet()
    }
}
