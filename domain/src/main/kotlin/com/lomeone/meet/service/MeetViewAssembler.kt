package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.repository.MeetDayRepository
import com.lomeone.meet.repository.MeetResponseTimeRepository
import org.springframework.stereotype.Component
import java.time.Instant

/** 모임 표현에 필요한 행을 읽는다. 호출하는 쪽의 트랜잭션 안에서 쓴다. */
@ConditionalOnMeetEnabled
@Component
class MeetViewAssembler(
    private val dayRepository: MeetDayRepository,
    private val timeRepository: MeetResponseTimeRepository
) {
    fun daysOf(meetId: String): MeetDays = MeetDays(dayRepository.findAllByMeetId(meetId))

    fun view(meet: Meet, viewer: Viewer, now: Instant): MeetView =
        MeetView.of(meet, daysOf(meet.id), timeRepository.findUsedDayIds(meet.id), viewer, now)
}
