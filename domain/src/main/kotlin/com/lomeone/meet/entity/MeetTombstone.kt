package com.lomeone.meet.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

enum class GoneReason {
    EXPIRED,
    DELETED
}

/** 지운 모임의 흔적. 404와 410을 구분하는 데만 쓰며 ID·사유·시각 외에는 남기지 않는다. */
@Entity
@Table(name = "meet_tombstones")
class MeetTombstone(
    meetId: String,
    reason: GoneReason,
    goneAt: Instant
) {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 10)
    val meetId: String = meetId

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false, updatable = false)
    val reason: GoneReason = reason

    @Column(secondPrecision = 3, nullable = false, updatable = false)
    val goneAt: Instant = goneAt
}
