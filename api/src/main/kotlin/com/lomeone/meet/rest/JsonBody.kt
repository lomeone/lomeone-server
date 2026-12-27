package com.lomeone.meet.rest

import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.springframework.http.HttpStatus

private const val MAX_BODY_BYTES = 64 * 1024

/**
 * 요청 본문의 타입 검사. JSON이 아니거나 객체가 아니거나 필드 타입이 다르면 400이고,
 * 필수 값 누락·값 규칙 위반(422)은 도메인이 본다 (계약 `BadRequest`). 모르는 필드는 무시한다.
 * 본문 DTO에 바인딩하지 않는 이유는 둘을 가르고 검사 순서를 지키기 위해서다.
 */
class JsonBody private constructor(private val fields: JsonObject, private val path: String) {
    fun string(name: String): String? = fields[name]?.let { stringOf(it, path + name) }

    /** `null`을 값 없음으로 받는 필드. */
    fun nullableString(name: String): String? = fields[name]?.takeUnless { it is JsonNull }?.let { stringOf(it, path + name) }

    fun strings(name: String): List<String>? = array(name)?.map { stringOf(it, path + name) }

    fun number(name: String): Double? = fields[name]?.let { numberOf(it, path + name) }

    fun numbers(name: String): List<Double>? = array(name)?.map { numberOf(it, path + name) }

    fun obj(name: String): JsonBody? = fields[name]?.let {
        JsonBody(it as? JsonObject ?: malformed(path + name, "must be an object"), "$path$name.")
    }

    private fun array(name: String): JsonArray? = fields[name]?.let { it as? JsonArray ?: malformed(path + name, "must be an array") }

    private fun stringOf(element: JsonElement, field: String): String {
        val primitive = element as? JsonPrimitive
        return primitive?.takeIf { it.isString }?.content ?: malformed(field, "must be a string")
    }

    private fun numberOf(element: JsonElement, field: String): Double {
        val primitive = element as? JsonPrimitive
        return primitive?.takeUnless { it.isString }?.content?.toDoubleOrNull() ?: malformed(field, "must be a number")
    }

    companion object {
        fun parse(bytes: ByteArray): JsonBody {
            if (bytes.size > MAX_BODY_BYTES) malformed("", "body is too large")
            val element = try {
                Json.parseToJsonElement(bytes.decodeToString())
            } catch (e: SerializationException) {
                malformed("", "malformed JSON")
            }
            return JsonBody(element as? JsonObject ?: malformed("", "must be a JSON object"), "")
        }

        private fun malformed(field: String, message: String): Nothing = throw MeetException(
            errorCode = MeetErrorCode.VALIDATION_FAILED,
            fieldErrors = listOf(MeetException.FieldError(field, message)),
            status = HttpStatus.BAD_REQUEST.value()
        )
    }
}
