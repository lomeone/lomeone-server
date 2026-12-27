package com.lomeone.meet.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.io.Serializable
import java.time.Instant
import java.util.UUID

data class MeetResponseId(
    val meetId: String = "",
    val id: UUID = UUID(0, 0)
) : Serializable

/** 응답. `id`는 클라이언트가 만들며 모임 안에서만 유일하다. */
@Entity
@Table(
    name = "meet_responses",
    uniqueConstraints = [UniqueConstraint(name = "uk_meet_responses_name", columnNames = ["meet_id", "name_key"])]
)
@IdClass(MeetResponseId::class)
class MeetResponse(
    meetId: String,
    id: UUID,
    name: String,
    nameKey: String,
    availability: String,
    responderTokenHash: ByteArray,
    createdAt: Instant
) {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 10)
    val meetId: String = meetId

    @Id
    val id: UUID = id

    /** 표시 이름. */
    @Column(length = 20, nullable = false)
    var name: String = name
        protected set

    /** 중복 판정용 정규화 이름. 소문자화로 길어질 수 있어 여유를 둔다. */
    @Column(length = 60, nullable = false)
    var nameKey: String = nameKey
        protected set

    /** 절대 키 기준 가능 시간 JSON. */
    @Column(length = 65535, nullable = false)
    var availability: String = availability
        protected set

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 32, nullable = false, updatable = false)
    val responderTokenHash: ByteArray = responderTokenHash

    @Column(secondPrecision = 3, nullable = false, updatable = false)
    val createdAt: Instant = createdAt

    @Column(secondPrecision = 3, nullable = false)
    var updatedAt: Instant = createdAt
        protected set

    fun replace(name: String, nameKey: String, availability: String, now: Instant) {
        this.name = name
        this.nameKey = nameKey
        this.availability = availability
        this.updatedAt = now
    }
}
