package com.lomeone.meet.grid

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 격자의 하루를 가리키는 절대 키. 날짜 모드는 ISO 날짜(`2026-12-25`), 요일 모드는 요일 코드(`wed`)다.
 * 모임의 날짜 목록이 바뀌어도 같은 날을 가리키므로 저장에 쓴다 (meet-backend-design §1.2).
 */
sealed interface DayKey {
    val code: String

    data class OfDate(val date: LocalDate) : DayKey {
        override val code: String get() = date.toString()
    }

    data class OfWeekday(val dayOfWeek: DayOfWeek) : DayKey {
        override val code: String get() = dayOfWeek.name.take(WEEKDAY_CODE_LENGTH).lowercase()
    }

    companion object {
        private const val WEEKDAY_CODE_LENGTH = 3
        private val weekdays = DayOfWeek.entries.map(::OfWeekday).associateBy { it.code }

        /** [code]의 역변환. 알 수 없는 값이면 예외를 던진다. */
        fun parse(code: String): DayKey = weekdays[code] ?: OfDate(LocalDate.parse(code))
    }
}
