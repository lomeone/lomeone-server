package com.lomeone.meet.exception

import com.lomeone.meet.service.MeetView

/**
 * meet 도메인 예외. API 계층이 problem+json으로 바꾼다.
 * [detail]은 응답 본문에 그대로 나가므로 비밀값을 넣지 않는다.
 *
 * @property currentMeet `layout_changed`·`edit_not_allowed`에 함께 돌려줄 최신 모임 표현.
 */
class MeetException(
    val errorCode: MeetErrorCode,
    val detail: String? = null,
    val fieldErrors: List<FieldError> = emptyList(),
    val reason: EditRejectReason? = null,
    val currentMeet: MeetView? = null,
    /** 같은 코드라도 상태가 다를 때만 넘긴다 (읽을 수 없는 본문 400). */
    val status: Int = errorCode.status
) : RuntimeException(detail ?: errorCode.code) {
    data class FieldError(val field: String, val message: String)
}
