package com.lomeone.meet.repository

import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetDay
import com.lomeone.meet.entity.MeetDayId
import com.lomeone.meet.entity.MeetResponse
import com.lomeone.meet.entity.MeetResponseId
import com.lomeone.meet.entity.MeetResponseTime
import com.lomeone.meet.entity.MeetResponseTimeId
import com.lomeone.meet.entity.MeetTombstone
import com.lomeone.meet.entity.TimeStatus
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface MeetRepository : JpaRepository<Meet, String> {
    /** 모임 행을 잠근다. 같은 모임의 쓰기(응답·확정·수정)를 직렬화한다. 트랜잭션의 첫 조회로 써야 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meet m where m.id = :id")
    fun findForUpdate(@Param("id") id: String): Meet?
}

interface MeetResponseRepository : JpaRepository<MeetResponse, MeetResponseId> {
    fun findAllByMeetId(meetId: String): List<MeetResponse>
}

interface MeetTombstoneRepository : JpaRepository<MeetTombstone, String>

interface MeetDayRepository : JpaRepository<MeetDay, MeetDayId> {
    fun findAllByMeetId(meetId: String): List<MeetDay>
}

/** 조회용 구간 행. 엔티티로 올리지 않아, 지우고 다시 넣을 때 영속성 컨텍스트와 부딪치지 않는다. */
data class ResponseTime(val responderId: UUID, val dayId: Int, val startMin: Int, val endMin: Int, val status: TimeStatus)

private const val SELECT_TIMES =
    "select new com.lomeone.meet.repository.ResponseTime(t.responderId, t.dayId, t.startMin, t.endMin, t.status) " +
        "from MeetResponseTime t where t.meetId = :meetId"

interface MeetResponseTimeRepository : JpaRepository<MeetResponseTime, MeetResponseTimeId> {
    /**
     * 누군가 고른 날의 `day_id`. 구간 행에 `distinct`를 걸면 모임의 행을 모두 훑어서,
     * 날마다 존재 여부만 묻는다 (`idx_meet_response_times_day`, 최대 31번 탐색).
     */
    @Query(
        "select d.dayId from MeetDay d where d.meetId = :meetId and exists " +
            "(select 1 from MeetResponseTime t where t.meetId = d.meetId and t.dayId = d.dayId)"
    )
    fun findUsedDayIds(@Param("meetId") meetId: String): Set<Int>

    /** 모임의 모든 응답 구간을 한 번에 읽는다. */
    @Query(SELECT_TIMES)
    fun findTimes(@Param("meetId") meetId: String): List<ResponseTime>

    @Query("$SELECT_TIMES and t.responderId = :responderId")
    fun findTimes(@Param("meetId") meetId: String, @Param("responderId") responderId: UUID): List<ResponseTime>

    @Modifying(flushAutomatically = true)
    @Query("delete from MeetResponseTime t where t.meetId = :meetId and t.responderId = :responderId")
    fun deleteTimes(@Param("meetId") meetId: String, @Param("responderId") responderId: UUID)
}
