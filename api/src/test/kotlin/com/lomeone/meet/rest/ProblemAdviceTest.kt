package com.lomeone.meet.rest

import com.lomeone.meet.exception.EditRejectReason
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import com.lomeone.meet.entity.Meet
import com.lomeone.meet.entity.MeetMode
import com.lomeone.meet.service.MeetDays
import com.lomeone.meet.service.MeetView
import com.lomeone.meet.service.Viewer
import java.time.Instant
import io.kotest.core.spec.style.FreeSpec
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

private fun sampleMeet() = Meet(
    "abcdefghij", "t", MeetMode.DATE_ONLY, null, null, "Asia/Seoul", null, ByteArray(32), null,
    Instant.parse("2027-03-31T00:00:00Z"), Instant.parse("2026-12-27T00:00:00Z")
)

@RestController
class FailingController {
    data class Body(val count: Int)

    @GetMapping("/test/errors/{code}")
    fun fail(@PathVariable code: MeetErrorCode): Unit = throw MeetException(code)

    @GetMapping("/test/edit")
    fun failEdit(): Unit = throw MeetException(
        errorCode = MeetErrorCode.EDIT_NOT_ALLOWED,
        fieldErrors = listOf(MeetException.FieldError("dates", "has responses")),
        reason = EditRejectReason.DATE_HAS_RESPONSES,
        currentMeet = MeetView.of(sampleMeet(), MeetDays(emptyList()), emptySet(), Viewer.ADMIN, Instant.parse("2026-12-27T00:00:00Z"))
    )

    @PostMapping("/test/body")
    fun body(@RequestBody body: Body) = body
}

class ProblemAdviceTest : FreeSpec({
    val mockMvc = MockMvcBuilders.standaloneSetup(FailingController()).setControllerAdvice(ProblemAdvice()).build()

    "모든 오류 코드는 problem+json과 계약의 상태 코드로 나간다" {
        MeetErrorCode.entries.forEach { errorCode ->
            mockMvc.get("/test/errors/${errorCode.name}").andExpect {
                status { isEqualTo(errorCode.status) }
                content { contentType(MediaType.APPLICATION_PROBLEM_JSON) }
                jsonPath("$.type") { value("about:blank") }
                jsonPath("$.title") { isNotEmpty() }
                jsonPath("$.status") { value(errorCode.status) }
                jsonPath("$.code") { value(errorCode.code) }
                jsonPath("$.errors") { doesNotExist() }
                jsonPath("$.reason") { doesNotExist() }
                jsonPath("$.meet") { doesNotExist() }
            }
        }
    }

    "수정 거절은 사유·필드·최신 모임을 함께 싣는다" {
        mockMvc.get("/test/edit").andExpect {
            status { isEqualTo(422) }
            jsonPath("$.code") { value("edit_not_allowed") }
            jsonPath("$.reason") { value("date_has_responses") }
            jsonPath("$.errors[0].field") { value("dates") }
            jsonPath("$.errors[0].message") { value("has responses") }
            jsonPath("$.meet.id") { value("abcdefghij") }
        }
    }

    "읽을 수 없는 본문은 400 validation_failed" {
        mockMvc.post("/test/body") {
            contentType = MediaType.APPLICATION_JSON
            content = "{"
        }.andExpect {
            status { isBadRequest() }
            content { contentType(MediaType.APPLICATION_PROBLEM_JSON) }
            jsonPath("$.code") { value("validation_failed") }
        }
    }
})
