package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.common.MeetTransactional
import com.lomeone.meet.repository.MeetResponseRepository
import org.springframework.stereotype.Service
import java.time.Clock

/** 모임 표현이 바뀌었는지 판단할 값. ETag의 재료다 (설계 §1.7). */
data class MeetVersion(val meetRev: Int, val responseRev: Int, val status: MeetStatus, val viewer: Viewer)

/** [meet]이 null이면 호출자가 이미 같은 버전을 갖고 있다. */
data class GetMeetResult(val version: MeetVersion, val meet: MeetView?)

@ConditionalOnMeetEnabled
@Service
class GetMeet(
    private val lookup: MeetLookup,
    private val responseRepository: MeetResponseRepository,
    private val clock: Clock
) {
    /** 만료·삭제 판정이 [isCurrent]보다 먼저다. 같은 버전이면 응답 테이블을 읽지 않는다. */
    @MeetTransactional(readOnly = true)
    operator fun invoke(meetId: String, adminKey: String?, isCurrent: (MeetVersion) -> Boolean = { false }): GetMeetResult {
        val meet = lookup.find(meetId)
        val now = clock.instant()
        // 총무 키가 틀려도 거절하지 않고 참가자로 본다.
        val viewer = if (adminKey != null && MeetSecrets.matches(adminKey, meet.adminKeyHash)) Viewer.ADMIN else Viewer.PARTICIPANT
        val version = MeetVersion(meet.meetRev, meet.responseRev, meet.statusAt(now), viewer)
        if (isCurrent(version)) return GetMeetResult(version, null)

        return GetMeetResult(version, MeetView.of(meet, responseRepository.findAllByMeetId(meetId), viewer, now))
    }
}
