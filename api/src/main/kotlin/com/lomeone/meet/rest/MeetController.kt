package com.lomeone.meet.rest

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.lomeone.meet.service.CreateMeet
import com.lomeone.meet.service.CreateMeetCommand
import com.lomeone.meet.service.GetMeet
import com.lomeone.meet.service.MeetVersion
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

internal const val ADMIN_KEY_HEADER = "X-Admin-Key"

private fun etagOf(version: MeetVersion): String =
    "W/\"m${version.meetRev}-r${version.responseRev}-${version.status.name.lowercase()}-${version.viewer.name.lowercase()}\""

@ConditionalOnMeetEnabled
@RestController
@RequestMapping("/v1/meets")
class MeetController(
    private val createMeet: CreateMeet,
    private val getMeet: GetMeet
) {
    @PostMapping
    fun create(@RequestBody bytes: ByteArray): ResponseEntity<CreateMeetResponseDto> {
        val body = JsonBody.parse(bytes)
        val result = createMeet(
            CreateMeetCommand(
                title = body.string("title"),
                mode = body.string("mode"),
                dates = body.strings("dates"),
                weekdays = body.strings("weekdays"),
                timeStart = body.string("timeStart"),
                timeEnd = body.string("timeEnd"),
                timezone = body.string("timezone"),
                deadline = body.nullableString("deadline"),
                source = body.string("source")
            )
        )
        return ResponseEntity.status(HttpStatus.CREATED).body(CreateMeetResponseDto.from(result))
    }

    @GetMapping("/{meetId}")
    fun get(
        @PathVariable meetId: String,
        @RequestHeader(ADMIN_KEY_HEADER, required = false) adminKey: String?,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?
    ): ResponseEntity<MeetDto> {
        val result = getMeet(meetId, adminKey) { matchesEtag(ifNoneMatch, etagOf(it)) }
        // viewer가 총무 키에 따라 달라진다.
        return conditional(etagOf(result.version), result.meet?.let(MeetDto::from), ADMIN_KEY_HEADER)
    }
}
