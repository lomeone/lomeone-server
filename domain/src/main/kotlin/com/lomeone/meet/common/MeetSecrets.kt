package com.lomeone.meet.common

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 모임 ID·총무 키 생성과 비밀값 해시 (meet-backend-design §1.3, §1.10).
 *
 * 총무 키는 약 131비트라 느린 해시 없이 SHA-256으로 저장한다. 원문은 저장하거나 로그에 남기지 않는다.
 */
object MeetSecrets {
    const val MEET_ID_LENGTH = 10
    const val KEY_LENGTH = 22

    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val meetIdPattern = Regex("[0-9A-Za-z]{$MEET_ID_LENGTH}")
    private val keyPattern = Regex("[0-9A-Za-z]{$KEY_LENGTH}")
    private val random = SecureRandom()

    fun newMeetId(): String = randomBase62(MEET_ID_LENGTH)

    fun newAdminKey(): String = randomBase62(KEY_LENGTH)

    fun isMeetId(value: String): Boolean = meetIdPattern.matches(value)

    /** 총무 키와 응답자 토큰은 같은 형식(22자 base62)이다. */
    fun isKey(value: String): Boolean = keyPattern.matches(value)

    fun hash(secret: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray())

    /** 상수 시간 비교. */
    fun matches(secret: String, hash: ByteArray): Boolean = MessageDigest.isEqual(hash(secret), hash)

    private fun randomBase62(length: Int): String =
        buildString(length) { repeat(length) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
}
