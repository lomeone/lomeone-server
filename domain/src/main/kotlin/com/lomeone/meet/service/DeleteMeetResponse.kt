package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.common.MeetTransactional
import com.lomeone.meet.entity.MeetResponseId
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import com.lomeone.meet.repository.MeetResponseRepository
import com.lomeone.meet.repository.MeetResponseTimeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import java.time.Clock

@ConditionalOnMeetEnabled
@Service
class DeleteMeetResponse(
    private val lookup: MeetLookup,
    private val responseRepository: MeetResponseRepository,
    private val timeRepository: MeetResponseTimeRepository,
    private val clock: Clock
) {
    /** 총무는 확정·마감 뒤에도 지울 수 있고, 본인 토큰은 423이다. 이미 없으면 아무것도 하지 않는다. */
    // 구간 행을 범위로 지운다. MySQL 기본 격리(REPEATABLE READ)는 빈틈까지 잠가 다른 모임의 쓰기와 교착한다.
    // 같은 모임의 쓰기는 모임 행 락이 줄 세우므로 검사는 그대로 안전하다.
    @MeetTransactional(isolation = Isolation.READ_COMMITTED)
    operator fun invoke(meetId: String, responderId: String, adminKey: String?, responderToken: String?) {
        val meet = lookup.findForUpdate(meetId)
        val now = clock.instant()
        val existing = responderIdOf(responderId)
            ?.let { responseRepository.findById(MeetResponseId(meet.id, it)).orElse(null) }

        if (adminKey == null || !MeetSecrets.matches(adminKey, meet.adminKeyHash)) {
            if (responderToken == null || !MeetSecrets.isKey(responderToken) || existing?.isOwnedBy(responderToken) == false) {
                throw MeetException(MeetErrorCode.FORBIDDEN)
            }
            if (existing != null) meet.requireWritable(now)
        }
        if (existing == null) return

        timeRepository.deleteTimes(meet.id, existing.id)
        responseRepository.delete(existing)
        meet.recordResponseChange(-1, now, meet.extendedExpiry(now))
    }
}
