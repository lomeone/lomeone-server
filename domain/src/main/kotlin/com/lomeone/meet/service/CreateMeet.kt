package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.common.MeetTransactional
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetDay
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.repository.MeetDayRepository
import com.lomeone.meet.repository.MeetRepository
import com.lomeone.meet.repository.MeetTombstoneRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration

/** [adminKey] 원문은 여기서만 나간다. 저장하는 것은 해시다. */
data class CreateMeetResult(val meet: MeetView, val adminKey: String)

@ConditionalOnMeetEnabled
@Service
class CreateMeet(
    private val meetRepository: MeetRepository,
    private val tombstoneRepository: MeetTombstoneRepository,
    private val dayRepository: MeetDayRepository,
    private val clock: Clock
) {
    @MeetTransactional
    operator fun invoke(command: CreateMeetCommand): CreateMeetResult {
        val now = clock.instant()
        val settings = MeetSettings.of(command, now)
        val adminKey = MeetSecrets.newAdminKey()
        val expiresAt = if (settings.mode == MeetMode.WEEKDAY) {
            now.plus(Duration.ofDays(RETENTION_DAYS))
        } else {
            dateExpiry((settings.days.last() as DayKey.OfDate).date, settings.zone)
        }

        val meet = meetRepository.save(
            Meet(
                id = newId(),
                title = settings.title,
                mode = settings.mode,
                timeStartMin = settings.timeStartMin,
                timeEndMin = settings.timeEndMin,
                timezone = settings.zone.id,
                deadline = settings.deadline,
                adminKeyHash = MeetSecrets.hash(adminKey),
                source = settings.source,
                expiresAt = expiresAt,
                createdAt = now
            )
        )
        val days = dayRepository.saveAll(
            settings.days.mapIndexed { index, day ->
                MeetDay(
                    meetId = meet.id,
                    dayId = index + 1,
                    dayDate = (day as? DayKey.OfDate)?.date,
                    weekday = (day as? DayKey.OfWeekday)?.dayOfWeek?.value
                )
            }
        )
        return CreateMeetResult(MeetView.of(meet, MeetDays(days), emptySet(), Viewer.ADMIN, now), adminKey)
    }

    /** 지운 모임의 ID도 다시 쓰지 않는다. */
    private fun newId(): String = generateSequence(MeetSecrets::newMeetId)
        .first { !meetRepository.existsById(it) && !tombstoneRepository.existsById(it) }
}
