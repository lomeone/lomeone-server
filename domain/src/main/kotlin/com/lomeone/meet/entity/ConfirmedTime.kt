package com.lomeone.meet.entity

import jakarta.persistence.Embeddable
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate

/**
 * 확정한 하루 안의 연속 1구간. 날짜 모드는 [date], 요일 모드는 [weekday]만 있다.
 *
 * @property weekday ISO 요일 번호(월=1 .. 일=7)
 * @property startMin 자정 기준 분. 날짜만 모드에서 시간을 고르지 않았으면(하루 종일) null이다.
 * @property endMin 날짜만 모드는 시작만 있고 끝이 없을 수 있다.
 */
@Embeddable
data class ConfirmedTime(
    val date: LocalDate?,
    @field:JdbcTypeCode(SqlTypes.TINYINT)
    val weekday: Int?,
    @field:JdbcTypeCode(SqlTypes.SMALLINT)
    val startMin: Int?,
    @field:JdbcTypeCode(SqlTypes.SMALLINT)
    val endMin: Int?
)
