package com.lomeone.meet.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.domain.Persistable
import java.io.Serializable
import java.time.LocalDate

data class MeetDayId(
    val meetId: String = "",
    val dayId: Int = 0
) : Serializable

/**
 * 모임의 후보 날짜 또는 요일 하나. 둘 중 하나만 있다.
 * [dayId]는 순번이 아니라 식별자다. 화면 순서는 날짜(요일) 순이며, 날짜를 더해도 기존 행은 그대로다.
 *
 * ID를 직접 넣으므로 [Persistable]로 새 행임을 알려, 저장할 때 조회가 앞서지 않게 한다.
 */
@Entity
@Table(
    name = "meet_days",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_meet_days_date", columnNames = ["meet_id", "day_date"]),
        UniqueConstraint(name = "uk_meet_days_weekday", columnNames = ["meet_id", "weekday"])
    ]
)
@IdClass(MeetDayId::class)
class MeetDay(
    meetId: String,
    dayId: Int,
    dayDate: LocalDate?,
    weekday: Int?
) : Persistable<MeetDayId> {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 10)
    val meetId: String = meetId

    @Id
    @JdbcTypeCode(SqlTypes.SMALLINT)
    val dayId: Int = dayId

    @Column(updatable = false)
    val dayDate: LocalDate? = dayDate

    /** ISO 요일 번호(월=1 .. 일=7). */
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(updatable = false)
    val weekday: Int? = weekday

    @Transient
    private var unsaved = true

    override fun getId() = MeetDayId(meetId, dayId)

    override fun isNew() = unsaved

    @PostLoad
    @PostPersist
    fun markSaved() {
        unsaved = false
    }
}
