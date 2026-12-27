package com.lomeone.meet.rest

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.service.DeleteMeetResponse
import com.lomeone.meet.service.ListMeetResponses
import com.lomeone.meet.service.PutMeetResponse
import com.lomeone.meet.service.PutMeetResponseCommand
import com.lomeone.meet.service.ResponseListVersion
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

private const val RESPONDER_TOKEN_HEADER = "X-Responder-Token"

private fun etagOf(version: ResponseListVersion): String = "W/\"l${version.layoutRev}-r${version.responseRev}\""

@ConditionalOnMeetEnabled
@RestController
@RequestMapping("/v1/meets/{meetId}/responses")
class MeetResponseController(
    private val listMeetResponses: ListMeetResponses,
    private val putMeetResponse: PutMeetResponse,
    private val deleteMeetResponse: DeleteMeetResponse
) {
    @GetMapping
    fun list(
        @PathVariable meetId: String,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?
    ): ResponseEntity<ResponseListDto> {
        val result = listMeetResponses(meetId) { matchesEtag(ifNoneMatch, etagOf(it)) }
        return conditional(etagOf(result.version), result.list?.let(ResponseListDto::from))
    }

    @PutMapping("/{responderId}")
    fun put(
        @PathVariable meetId: String,
        @PathVariable responderId: String,
        @RequestHeader(RESPONDER_TOKEN_HEADER, required = false) responderToken: String?,
        @RequestBody bytes: ByteArray
    ): ResponseEntity<ResponseDto> {
        val body = JsonBody.parse(bytes)
        val availability = body.obj("availability")
        val result = putMeetResponse(
            PutMeetResponseCommand(
                meetId = meetId,
                responderId = responderId,
                responderToken = responderToken,
                layoutRev = body.number("layoutRev"),
                name = body.string("name"),
                yes = availability?.numbers("yes"),
                maybe = availability?.numbers("maybe")
            )
        )
        return ResponseEntity.status(if (result.created) HttpStatus.CREATED else HttpStatus.OK)
            .body(ResponseDto.from(result.response))
    }

    @DeleteMapping("/{responderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(
        @PathVariable meetId: String,
        @PathVariable responderId: String,
        @RequestHeader(ADMIN_KEY_HEADER, required = false) adminKey: String?,
        @RequestHeader(RESPONDER_TOKEN_HEADER, required = false) responderToken: String?
    ) = deleteMeetResponse(meetId, responderId, adminKey, responderToken)
}
