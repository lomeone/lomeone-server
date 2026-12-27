package com.lomeone.meet.service

/*
 * 제목·이름의 공백 처리는 프론트(JavaScript)와 같아야 한다. JVM의 공백 판정은 JS의 `trim()`·`\s`와 다르다
 * (예: U+00A0·U+FEFF는 JS에서 공백이고, U+001C는 공백이 아니다).
 */
private const val JS_SPACE =
    "\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

private val jsSpaces = Regex("[$JS_SPACE]+")
private val jsSpaceEdges = Regex("^[$JS_SPACE]+|[$JS_SPACE]+$")

internal fun String.jsTrim(): String = replace(jsSpaceEdges, "")

internal fun String.collapseJsSpaces(): String = replace(jsSpaces, " ")

internal fun String.codePointLength(): Int = codePointCount(0, length)

/** 짝이 없는 서로게이트는 utf8mb4에 저장할 수 없다. */
internal fun String.hasUnpairedSurrogate(): Boolean = codePoints().anyMatch { it in 0xD800..0xDFFF }
