package com.lomeone.meet.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

/** 모임. 시각은 모두 UTC다. DDL은 `schema/meet_ddl.sql`. */
@Entity
@Table(name = "meets", indexes = [Index(name = "idx_meets_expires_at", columnList = "expires_at")])
class Meet(
    id: String,
    title: String,
    mode: MeetMode,
    candidateDays: String,
    timeStartMin: Int?,
    timeEndMin: Int?,
    timezone: String,
    deadline: Instant?,
    adminKeyHash: ByteArray,
    source: String?,
    expiresAt: Instant,
    createdAt: Instant
) {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 10)
    val id: String = id

    @Column(length = 40, nullable = false)
    var title: String = title
        protected set

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var mode: MeetMode = mode
        protected set

    /** 후보 날짜(ISO) 또는 요일 코드의 JSON 배열. 정렬해 저장한다. */
    @Column(length = 512, nullable = false)
    var candidateDays: String = candidateDays
        protected set

    var timeStartMin: Int? = timeStartMin
        protected set

    var timeEndMin: Int? = timeEndMin
        protected set

    @Column(length = 64, nullable = false)
    var timezone: String = timezone
        protected set

    @Column(secondPrecision = 3)
    var deadline: Instant? = deadline
        protected set

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 32, nullable = false, updatable = false)
    val adminKeyHash: ByteArray = adminKeyHash

    /** 확정 내용(절대 키 기준) JSON. 확정 전에는 null. */
    @Column(length = 2048)
    var confirmation: String? = null
        protected set

    @Column(length = 2048)
    var confirmationPrevious: String? = null
        protected set

    @Column(secondPrecision = 3)
    var confirmedAt: Instant? = null
        protected set

    @Column(nullable = false)
    var layoutRev: Int = 1
        protected set

    @Column(nullable = false)
    var responseRev: Int = 0
        protected set

    @Column(nullable = false)
    var meetRev: Int = 0
        protected set

    @Column(secondPrecision = 3, nullable = false)
    var layoutChangedAt: Instant = createdAt
        protected set

    @Column(nullable = false)
    var responseCount: Int = 0
        protected set

    @Column(secondPrecision = 3, nullable = false)
    var lastActivityAt: Instant = createdAt
        protected set

    @Column(secondPrecision = 3, nullable = false)
    var expiresAt: Instant = expiresAt
        protected set

    @Column(length = 16)
    var source: String? = source
        protected set

    @Column(secondPrecision = 3, nullable = false, updatable = false)
    val createdAt: Instant = createdAt

    @Column(secondPrecision = 3, nullable = false)
    var updatedAt: Instant = createdAt
        protected set

    /**
     * 응답이 생기거나 바뀌거나 지워졌다. 모임 행을 잠근 채로 부른다.
     *
     * @param countDelta 응답 수의 변화 (신규 1, 수정 0, 삭제 -1)
     * @param extendedExpiresAt 활동이 만료를 미루는 모드(요일)만 넘긴다.
     */
    fun recordResponseChange(countDelta: Int, now: Instant, extendedExpiresAt: Instant?) {
        responseCount += countDelta
        responseRev += 1
        lastActivityAt = now
        extendedExpiresAt?.let { expiresAt = it }
    }
}
