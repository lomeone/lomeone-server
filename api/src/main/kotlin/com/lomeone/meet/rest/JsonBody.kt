package com.lomeone.meet.rest

import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import org.springframework.http.HttpStatus
import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.ObjectNode
import java.io.InputStream

private const val MAX_BODY_BYTES = 64 * 1024

// 전역 Jackson 설정(eunoia 등)과 떼어 둔다. 문법이 엄격하고 중첩 깊이 제한이 있다.
private val mapper = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build()

/**
 * 요청 본문의 타입 검사. JSON이 아니거나 객체가 아니거나 필드 타입이 다르면 400이고,
 * 필수 값 누락·값 규칙 위반(422)은 도메인이 본다 (계약 `BadRequest`). 모르는 필드는 무시한다.
 * 본문 DTO에 바인딩하지 않는 이유는 둘을 가르고 검사 순서를 지키기 위해서다.
 */
class JsonBody private constructor(private val fields: ObjectNode, private val path: String) {
    fun string(name: String): String? = fields.get(name)?.let { stringOf(it, path + name) }

    /** `null`을 값 없음으로 받는 필드. */
    fun nullableString(name: String): String? = fields.get(name)?.takeUnless { it.isNull }?.let { stringOf(it, path + name) }

    fun strings(name: String): List<String>? = array(name)?.map { stringOf(it, path + name) }

    fun number(name: String): Double? = fields.get(name)?.let { numberOf(it, path + name) }

    fun numbers(name: String): List<Double>? = array(name)?.map { numberOf(it, path + name) }

    fun obj(name: String): JsonBody? = fields.get(name)?.let {
        JsonBody(it as? ObjectNode ?: malformed(path + name, "must be an object"), "$path$name.")
    }

    private fun array(name: String): List<JsonNode>? = fields.get(name)?.let { node ->
        (node as? ArrayNode ?: malformed(path + name, "must be an array")).values().toList()
    }

    private fun stringOf(node: JsonNode, field: String): String =
        if (node.isString) node.stringValue() else malformed(field, "must be a string")

    private fun numberOf(node: JsonNode, field: String): Double =
        if (node.isNumber) node.numberValue().toDouble() else malformed(field, "must be a number")

    companion object {
        /** 상한보다 1바이트만 더 읽는다. 다 읽고 재면 큰 본문이 그대로 힙에 올라간다. */
        fun parse(input: InputStream): JsonBody {
            val bytes = input.readNBytes(MAX_BODY_BYTES + 1)
            if (bytes.size > MAX_BODY_BYTES) malformed("", "body is too large")
            val node = try {
                mapper.readTree(bytes)
            } catch (e: JacksonException) {
                malformed("", "malformed JSON")
            }
            return JsonBody(node as? ObjectNode ?: malformed("", "must be a JSON object"), "")
        }

        private fun malformed(field: String, message: String): Nothing = throw MeetException(
            errorCode = MeetErrorCode.VALIDATION_FAILED,
            fieldErrors = listOf(MeetException.FieldError(field, message)),
            status = HttpStatus.BAD_REQUEST.value()
        )
    }
}
