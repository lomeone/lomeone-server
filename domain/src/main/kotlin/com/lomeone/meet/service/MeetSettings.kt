package com.lomeone.meet.service

import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotKey.Companion.SLOT_MINUTES
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

private const val DEFAULT_TITLE = "우리 모임"
private const val MAX_TITLE_LENGTH = 40
private const val MAX_DATES = 31
private const val DEFAULT_TIME_START = "09:00"
private const val DEFAULT_TIME_END = "22:00"
private const val END_OF_DAY = "24:00"
private const val MAX_YEAR = 9000
private val WEEKDAY_DEADLINE_LIMIT = Duration.ofDays(28)
private val MIN_DEADLINE_LEAD = Duration.ofHours(1)
private val LAST_DEADLINE_TIME = LocalTime.of(23, 30)
private val timePattern = Regex("([01]\\d|2[0-3]):(00|30)")
private val datePattern = Regex("\\d{4}-\\d{2}-\\d{2}")
private val modes = mapOf("datetime" to MeetMode.DATETIME, "date_only" to MeetMode.DATE_ONLY, "weekday" to MeetMode.WEEKDAY)
private val sources = setOf("direct", "respondent", "search")

/** 생성 요청의 원본 값. 타입 검사(400)는 끝났고 값 규칙(422)은 [MeetSettings.of]가 본다. */
data class CreateMeetCommand(
    val title: String? = null,
    val mode: String? = null,
    val dates: List<String>? = null,
    val weekdays: List<String>? = null,
    val timeStart: String? = null,
    val timeEnd: String? = null,
    val timezone: String? = null,
    val deadline: String? = null,
    val source: String? = null
)

/** 값 규칙을 통과한 모임 설정. */
data class MeetSettings(
    val title: String,
    val mode: MeetMode,
    val days: List<DayKey>,
    val timeStartMin: Int?,
    val timeEndMin: Int?,
    val zone: ZoneId,
    val deadline: Instant?,
    val source: String?
) {
    companion object {
        fun of(command: CreateMeetCommand, now: Instant): MeetSettings {
            val mode = command.mode?.let { modes[it] ?: invalid("mode", "unknown mode") }
                ?: invalid("mode", "required")
            val zone = zoneOf(command.timezone)
            val title = titleOf(command.title)
            val days = daysOf(mode, command, LocalDate.ofInstant(now, zone))
            val start = minuteOf("timeStart", command.timeStart ?: DEFAULT_TIME_START)
            val end = minuteOf("timeEnd", command.timeEnd ?: DEFAULT_TIME_END)
            val timed = mode != MeetMode.DATE_ONLY
            if (timed && end <= start) invalid("timeEnd", "must be after timeStart")
            if (command.source != null && command.source !in sources) invalid("source", "unknown source")

            return MeetSettings(
                title = title,
                mode = mode,
                days = days,
                timeStartMin = start.takeIf { timed },
                timeEndMin = end.takeIf { timed },
                zone = zone,
                deadline = command.deadline?.let { deadlineOf(it, mode, days, zone, now) },
                source = command.source
            )
        }

        private fun zoneOf(timezone: String?): ZoneId {
            if (timezone == null) invalid("timezone", "required")
            // ZoneId.of는 "+09:00" 같은 오프셋도 받는다. IANA 이름만 허용한다.
            if (timezone !in ZoneId.getAvailableZoneIds()) invalid("timezone", "unknown timezone")
            return ZoneId.of(timezone)
        }

        private fun titleOf(title: String?): String {
            val value = title?.jsTrim().orEmpty().ifEmpty { DEFAULT_TITLE }
            if (value.hasUnpairedSurrogate()) invalid("title", "contains invalid characters")
            if (value.codePointLength() > MAX_TITLE_LENGTH) invalid("title", "at most $MAX_TITLE_LENGTH characters")
            return value
        }

        private fun daysOf(mode: MeetMode, command: CreateMeetCommand, today: LocalDate): List<DayKey> =
            if (mode == MeetMode.WEEKDAY) weekdaysOf(command.weekdays) else datesOf(command.dates, today)

        /** 요청 순서와 상관없이 월→일 순으로 돌려준다. */
        private fun weekdaysOf(codes: List<String>?): List<DayKey> {
            if (codes.isNullOrEmpty()) invalid("weekdays", "required")
            val byCode = DayOfWeek.entries.map(DayKey::OfWeekday).associateBy { it.code }
            val days = codes.map { byCode[it] ?: invalid("weekdays", "unknown weekday") }
            if (days.toSet().size != days.size) invalid("weekdays", "must be unique")
            return days.sortedBy { it.dayOfWeek }
        }

        private fun datesOf(values: List<String>?, today: LocalDate): List<DayKey> {
            if (values.isNullOrEmpty()) invalid("dates", "required")
            if (values.size > MAX_DATES) invalid("dates", "at most $MAX_DATES dates")
            val dates = values.map(::dateOf)
            if (dates.zipWithNext().any { (a, b) -> !a.isBefore(b) }) invalid("dates", "must be ascending and unique")
            if (dates.first().isBefore(today)) invalid("dates", "past dates are not allowed")
            return dates.map(DayKey::OfDate)
        }

        private fun dateOf(value: String): LocalDate {
            if (!datePattern.matches(value)) invalid("dates", "invalid date")
            val date = try {
                LocalDate.parse(value)
            } catch (e: DateTimeParseException) {
                invalid("dates", "invalid date")
            }
            // 만료 시각(+90일)이 DATETIME 범위를 넘지 않게 한다.
            if (date.year > MAX_YEAR) invalid("dates", "date is too far in the future")
            return date
        }

        private fun minuteOf(field: String, value: String): Int {
            if (field == "timeEnd" && value == END_OF_DAY) return 24 * 60
            if (!timePattern.matches(value)) invalid(field, "must be HH:mm on a $SLOT_MINUTES minute boundary")
            return value.substringBefore(':').toInt() * 60 + value.substringAfter(':').toInt()
        }

        /** R-01-8: 지금+1시간 ~ 마지막 후보 날짜 23:30, 요일 모드는 4주 (설계 §1.9). */
        private fun deadlineOf(value: String, mode: MeetMode, days: List<DayKey>, zone: ZoneId, now: Instant): Instant {
            val deadline = try {
                OffsetDateTime.parse(value).toInstant().truncatedTo(ChronoUnit.MILLIS)
            } catch (e: DateTimeParseException) {
                invalid("deadline", "must be an RFC 3339 date-time")
            }
            val latest = if (mode == MeetMode.WEEKDAY) {
                now.plus(WEEKDAY_DEADLINE_LIMIT)
            } else {
                (days.last() as DayKey.OfDate).date.atTime(LAST_DEADLINE_TIME).atZone(zone).toInstant()
            }
            if (deadline.isBefore(now.plus(MIN_DEADLINE_LEAD)) || deadline.isAfter(latest)) {
                invalid("deadline", "out of range")
            }
            return deadline
        }
    }
}

internal fun invalid(field: String, message: String): Nothing = throw MeetException(
    errorCode = MeetErrorCode.VALIDATION_FAILED,
    fieldErrors = listOf(MeetException.FieldError(field, message))
)
