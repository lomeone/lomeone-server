package com.lomeone.meet.repository

import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetDay
import com.lomeone.meet.entity.MeetDayId
import com.lomeone.meet.entity.MeetResponse
import com.lomeone.meet.entity.MeetResponseId
import com.lomeone.meet.entity.MeetResponseTime
import com.lomeone.meet.entity.MeetResponseTimeId
import com.lomeone.meet.entity.MeetTombstone
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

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
}
