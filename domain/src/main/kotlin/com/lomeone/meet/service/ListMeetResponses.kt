package com.lomeone.meet.service

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.common.MeetTransactional
import com.lomeone.meet.repository.MeetResponseRepository
import org.springframework.stereotype.Service
import java.time.Instant

data class ResponseListVersion(val layoutRev: Int, val responseRev: Int)

data class ResponseListView(val layoutRev: Int, val responses: List<ResponseView>, val updatedAt: Instant)

/** [list]가 null이면 호출자가 이미 같은 버전을 갖고 있다. */
data class ListMeetResponsesResult(val version: ResponseListVersion, val list: ResponseListView?)

@ConditionalOnMeetEnabled
@Service
class ListMeetResponses(
    private val lookup: MeetLookup,
    private val responseRepository: MeetResponseRepository
) {
    @MeetTransactional(readOnly = true)
    operator fun invoke(meetId: String, isCurrent: (ResponseListVersion) -> Boolean = { false }): ListMeetResponsesResult {
        val meet = lookup.find(meetId)
        val version = ResponseListVersion(meet.layoutRev, meet.responseRev)
        if (isCurrent(version)) return ListMeetResponsesResult(version, null)

        val grid = meet.grid()
        val responses = responseRepository.findAllByMeetId(meet.id)
            .sortedWith(compareBy({ it.createdAt }, { it.id.toString() }))
            .map { ResponseView.of(it, grid) }
        val updatedAt = responses.maxOfOrNull { it.updatedAt } ?: meet.createdAt
        return ListMeetResponsesResult(version, ResponseListView(meet.layoutRev, responses, updatedAt))
    }
}
