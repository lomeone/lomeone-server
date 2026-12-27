package com.lomeone.meet.service

/*
 * 제목·이름의 공백 처리는 프론트(JavaScript)와 같아야 한다. JVM의 공백 판정은 JS의 `trim()`·`\s`와 다르다
 * (예: U+00A0·U+FEFF는 JS에서 공백이고, U+001C는 공백이 아니다).
 */
private const val JS_SPACES =
    "\t\n\u000B\u000C\r \u00A0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A" +
        "\u2028\u2029\u202F\u205F\u3000\uFEFF"

private val jsSpaceRuns = Regex("[$JS_SPACES]+")

/** 정규식 `[공백]+$`는 긴 공백에서 길이의 제곱으로 느려진다. 길이 검사 전의 입력이라 양끝만 훑는다. */
internal fun String.jsTrim(): String = trim { it in JS_SPACES }

internal fun String.collapseJsSpaces(): String = replace(jsSpaceRuns, " ")

internal fun String.codePointLength(): Int = codePointCount(0, length)

/** 짝이 없는 서로게이트는 utf8mb4에 저장할 수 없다. */
internal fun String.hasUnpairedSurrogate(): Boolean = codePoints().anyMatch { it in 0xD800..0xDFFF }
