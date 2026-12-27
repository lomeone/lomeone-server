package com.lomeone.meet.service

import com.lomeone.meet.common.MeetSecrets
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.entity.MeetResponse
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import java.time.Duration
import java.time.Instant
import java.util.UUID

private val uuidPattern = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** `UUID.fromString`은 자릿수가 모자란 값도 받아서 형식을 먼저 본다. */
internal fun responderIdOf(value: String): UUID? = value.takeIf(uuidPattern::matches)?.let(UUID::fromString)

internal fun MeetResponse.isOwnedBy(token: String): Boolean = MeetSecrets.matches(token, responderTokenHash)

internal fun Meet.requireWritable(now: Instant) {
    when (statusAt(now)) {
        MeetStatus.CONFIRMED -> throw MeetException(MeetErrorCode.MEET_CONFIRMED)
        MeetStatus.CLOSED -> throw MeetException(MeetErrorCode.MEET_CLOSED)
        MeetStatus.OPEN -> Unit
    }
}

/** 요일 모드는 마지막 활동에서 90일이다. 날짜 모드의 만료는 활동과 무관하다. */
internal fun Meet.extendedExpiry(now: Instant): Instant? =
    now.plus(Duration.ofDays(RETENTION_DAYS)).takeIf { mode == MeetMode.WEEKDAY }
