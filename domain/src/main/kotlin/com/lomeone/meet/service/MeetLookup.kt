package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.entity.GoneReason
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import com.lomeone.meet.repository.MeetRepository
import com.lomeone.meet.repository.MeetTombstoneRepository
import org.springframework.stereotype.Component
import java.time.Clock

/**
 * 모임을 찾고 404와 410을 가른다. 만료는 배치 삭제를 기다리지 않고 읽는 시점에 판정한다 (설계 §1.6).
 * 호출하는 쪽의 트랜잭션 안에서 쓴다.
 */
@ConditionalOnMeetEnabled
@Component
class MeetLookup(
    private val meetRepository: MeetRepository,
    private val tombstoneRepository: MeetTombstoneRepository,
    private val clock: Clock
) {
    fun find(meetId: String): Meet = require(meetId) { meetRepository.findById(it).orElse(null) }

    /** 쓰기용. 모임 행을 잠근다. */
    fun findForUpdate(meetId: String): Meet = require(meetId, meetRepository::findForUpdate)

    private fun require(meetId: String, load: (String) -> Meet?): Meet {
        // 형식이 다른 ID는 없는 ID와 구분하지 않는다 (설계 §1.10).
        if (!MeetSecrets.isMeetId(meetId)) throw MeetException(MeetErrorCode.NOT_FOUND)
        val meet = load(meetId) ?: throw gone(meetId)
        if (!meet.expiresAt.isAfter(clock.instant())) throw MeetException(MeetErrorCode.EXPIRED)
        return meet
    }

    private fun gone(meetId: String): MeetException {
        val tombstone = tombstoneRepository.findById(meetId).orElse(null)
            ?: return MeetException(MeetErrorCode.NOT_FOUND)
        return MeetException(
            when (tombstone.reason) {
                GoneReason.EXPIRED -> MeetErrorCode.EXPIRED
                GoneReason.DELETED -> MeetErrorCode.DELETED
            }
        )
    }
}
