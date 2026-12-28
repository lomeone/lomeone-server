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
    @MeetTransactional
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
