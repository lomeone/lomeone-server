package com.lomeone.meet.exception

/**
 * 계약(openapi.yaml `Problem.code`)의 오류 코드와 HTTP 상태.
 *
 * eunoia `ExceptionCategory`가 410·423·429를 표현하는지 확인할 수 없어 meet은 자체 코드를 쓴다.
 */
enum class MeetErrorCode(val code: String, val status: Int) {
    VALIDATION_FAILED("validation_failed", 422),
    FORBIDDEN("forbidden", 403),
    NOT_FOUND("not_found", 404),
    EXPIRED("expired", 410),
    DELETED("deleted", 410),
    NAME_TAKEN("name_taken", 409),
    MEET_FULL("meet_full", 409),
    LAYOUT_CHANGED("layout_changed", 409),
    EDIT_NOT_ALLOWED("edit_not_allowed", 422),
    MEET_CONFIRMED("meet_confirmed", 423),
    MEET_CLOSED("meet_closed", 423),
    RATE_LIMITED("rate_limited", 429)
}

/** `edit_not_allowed`의 사유 (`Problem.reason`). */
enum class EditRejectReason(val code: String) {
    DATE_HAS_RESPONSES("date_has_responses"),
    TIME_RANGE_SHRINK("time_range_shrink"),
    MODE_LOCKED("mode_locked"),
    CONFIRMED_LOCKED("confirmed_locked"),
    DATE_LIMIT_EXCEEDED("date_limit_exceeded"),
    DEADLINE_OUT_OF_RANGE("deadline_out_of_range")
}
