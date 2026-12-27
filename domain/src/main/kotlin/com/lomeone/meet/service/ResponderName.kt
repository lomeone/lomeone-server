package com.lomeone.meet.service

import java.text.Normalizer

private const val MAX_NAME_LENGTH = 20
private const val ZWJ = "\u200D"

// 제어·제로폭·양방향 제어 문자. ZWJ는 조합 이모지에 쓰여 허용한다.
private val forbiddenInName = Regex("[\\p{Cc}\\u200B\\u200C\\u200E\\u200F\\u202A-\\u202E\\u2060\\u2066-\\u2069\\uFEFF]")

/**
 * 응답자 이름. 규칙은 계약 `putResponse`, 처리 순서는 프론트 `packages/core/src/name.ts`와 같아야 한다.
 *
 * @property value 저장·표시하는 이름
 * @property key 중복 판정 키. ZWJ만 다른 이름은 눈에 같아 보여 같은 이름으로 본다.
 */
data class ResponderName(val value: String, val key: String) {
    companion object {
        fun of(raw: String?): ResponderName {
            if (raw == null) invalid("name", "required")
            if (forbiddenInName.containsMatchIn(raw) || raw.hasUnpairedSurrogate()) {
                invalid("name", "contains invalid characters")
            }
            val value = clean(raw)
            // ZWJ를 공백 정리보다 먼저 빼야 ZWJ 옆 공백이 키에 남지 않는다.
            val key = clean(raw.replace(ZWJ, "")).lowercase()
            if (key.isEmpty() || value.codePointLength() > MAX_NAME_LENGTH) {
                invalid("name", "must be 1 to $MAX_NAME_LENGTH characters")
            }
            return ResponderName(value, key)
        }

        private fun clean(name: String): String =
            Normalizer.normalize(name, Normalizer.Form.NFC).jsTrim().collapseJsSpaces()
    }
}
