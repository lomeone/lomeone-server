package com.lomeone.meet.entity

import jakarta.persistence.AttributeConverter
import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.Converter
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Index
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.domain.Persistable
import java.io.Serializable
import java.util.UUID

enum class TimeStatus(val code: String) {
    YES("yes"),
    MAYBE("maybe")
}

@Converter
class TimeStatusConverter : AttributeConverter<TimeStatus, String> {
    override fun convertToDatabaseColumn(attribute: TimeStatus): String = attribute.code

    override fun convertToEntityAttribute(dbData: String): TimeStatus = TimeStatus.entries.first { it.code == dbData }
}

data class MeetResponseTimeId(
    val meetId: String = "",
    val responderId: UUID = UUID(0, 0),
    val dayId: Int = 0,
    val startMin: Int = 0
) : Serializable

/**
 * 응답자가 고른 구간 `[startMin, endMin)` (자정 기준 분). 같은 상태로 이어진 칸은 한 행이다.
 * 날짜만 모드는 0~1440이다. 구간이 겹치지 않는 것은 애플리케이션이 지킨다.
 */
@Entity
@Table(name = "meet_response_times", indexes = [Index(name = "idx_meet_response_times_day", columnList = "meet_id, day_id")])
@IdClass(MeetResponseTimeId::class)
class MeetResponseTime(
    meetId: String,
    responderId: UUID,
    dayId: Int,
    startMin: Int,
    endMin: Int,
    status: TimeStatus
) : Persistable<MeetResponseTimeId> {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 10)
    val meetId: String = meetId

    @Id
    val responderId: UUID = responderId

    @Id
    @JdbcTypeCode(SqlTypes.SMALLINT)
    val dayId: Int = dayId

    @Id
    @JdbcTypeCode(SqlTypes.SMALLINT)
    val startMin: Int = startMin

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(nullable = false, updatable = false)
    val endMin: Int = endMin

    @Convert(converter = TimeStatusConverter::class)
    @Column(length = 5, nullable = false, updatable = false)
    val status: TimeStatus = status

    @Transient
    private var unsaved = true

    override fun getId() = MeetResponseTimeId(meetId, responderId, dayId, startMin)

    override fun isNew() = unsaved

    @PostLoad
    @PostPersist
    fun markSaved() {
        unsaved = false
    }
}
