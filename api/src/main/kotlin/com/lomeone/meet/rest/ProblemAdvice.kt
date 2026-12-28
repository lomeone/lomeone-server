package com.lomeone.meet.rest

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.exception.MeetErrorCode
import com.lomeone.meet.exception.MeetException
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI

/**
 * meet REST 컨트롤러의 오류를 RFC 9457 problem+json + `code`로 바꾼다.
 * 다른 제품에 영향을 주지 않도록 meet 패키지에만 적용하고, 전역 핸들러가 있어도 먼저 처리한다.
 */
@ConditionalOnMeetEnabled
@RestControllerAdvice(basePackages = ["com.lomeone.meet"])
@Order(Ordered.HIGHEST_PRECEDENCE)
class ProblemAdvice {
    @ExceptionHandler(MeetException::class)
    fun handle(exception: MeetException): ResponseEntity<ProblemDetail> {
        val problem = problem(exception.errorCode, exception.status, exception.detail)
        if (exception.fieldErrors.isNotEmpty()) problem.setProperty("errors", exception.fieldErrors)
        exception.reason?.let { problem.setProperty("reason", it.code) }
        exception.currentMeet?.let { problem.setProperty("meet", MeetDto.from(it)) }
        return response(problem)
    }

    /** 잘못된 JSON·타입 불일치. 파서 메시지는 내부 타입을 드러내므로 싣지 않는다. */
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handle(exception: HttpMessageNotReadableException): ResponseEntity<ProblemDetail> =
        response(problem(MeetErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST.value(), "Malformed request body"))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handle(exception: MethodArgumentNotValidException): ResponseEntity<ProblemDetail> {
        val problem = problem(MeetErrorCode.VALIDATION_FAILED, MeetErrorCode.VALIDATION_FAILED.status, null)
        problem.setProperty(
            "errors",
            exception.bindingResult.fieldErrors.map {
                MeetException.FieldError(it.field, it.defaultMessage.orEmpty())
            }
        )
        return response(problem)
    }

    private fun problem(errorCode: MeetErrorCode, status: Int, detail: String?): ProblemDetail =
        ProblemDetail.forStatus(status).apply {
            // 계약에서 type·title이 필수다.
            type = URI.create("about:blank")
            title = HttpStatus.valueOf(status).reasonPhrase
            this.detail = detail
            setProperty("code", errorCode.code)
        }

    private fun response(problem: ProblemDetail): ResponseEntity<ProblemDetail> =
        ResponseEntity.status(problem.status)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(problem)
}
