package com.lomeone.meet

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private val mapper = JsonMapper.builder().build()
private val token = "a".repeat(22)
private val otherToken = "b".repeat(22)

private data class Created(val id: String, val adminKey: String)

private data class Reply(val status: Int, val body: JsonNode?, val etag: String?)

private fun put(
    name: String = "철수",
    yes: Any? = listOf(0, 1),
    maybe: List<Int>? = null,
    layoutRev: Any? = 1
): String = mapper.writeValueAsString(
    buildMap {
        put("name", name)
        layoutRev?.let { put("layoutRev", it) }
        put("availability", buildMap { yes?.let { put("yes", it) }; maybe?.let { put("maybe", it) } })
    }
)

class MeetResponseApiTest : FreeSpec({
    val api = MeetApi()
    val start = Instant.parse("2026-12-27T03:00:00Z")
    afterSpec { api.close() }
    beforeTest { api.clock.now = start }

    fun reply(result: org.springframework.test.web.servlet.ResultActionsDsl): Reply {
        val response = result.andReturn().response
        val text = response.getContentAsString(Charsets.UTF_8)
        return Reply(response.status, text.takeIf(String::isNotEmpty)?.let(mapper::readTree), response.getHeader("ETag"))
    }

    fun create(mode: String = "datetime", extra: Map<String, Any> = emptyMap()): Created {
        val content = mapOf(
            "mode" to mode, "timezone" to "Asia/Seoul", "dates" to listOf("2026-12-30", "2026-12-31"),
            "weekdays" to listOf("mon", "tue"), "timeStart" to "09:00", "timeEnd" to "11:00"
        ) + extra
        val body = reply(api.mockMvc.post("/v1/meets") {
            contentType = MediaType.APPLICATION_JSON
            this.content = mapper.writeValueAsString(content)
        }).body!!
        return Created(body["meet"]["id"].asString(), body["adminKey"].asString())
    }

    fun submit(meetId: String, responderId: Any, content: String = put(), responderToken: String? = token) =
        reply(api.mockMvc.put("/v1/meets/$meetId/responses/$responderId") {
            contentType = MediaType.APPLICATION_JSON
            responderToken?.let { header("X-Responder-Token", it) }
            this.content = content
        })

    fun remove(meetId: String, responderId: Any, headers: MockHttpServletRequestDsl.() -> Unit) =
        reply(api.mockMvc.delete("/v1/meets/$meetId/responses/$responderId") { headers() })

    fun list(meetId: String, ifNoneMatch: String? = null) = reply(api.mockMvc.get("/v1/meets/$meetId/responses") {
        ifNoneMatch?.let { header("If-None-Match", it) }
    })

    fun meet(meetId: String) = reply(api.mockMvc.get("/v1/meets/$meetId"))

    fun confirm(meetId: String) = api.jdbc.update(
        "update meets set confirmed_at = current_timestamp, confirmed_date = '2026-12-30', " +
            "confirmed_start_min = 540, confirmed_end_min = 570 where id = ?",
        meetId
    )

    /** `day_id:시작-끝:상태` 순서대로 */
    fun rows(meetId: String): List<String> = api.jdbc.query(
        "select day_id, start_min, end_min, status from meet_response_times where meet_id = ? order by day_id, start_min",
        { rs, _ -> "${rs.getInt(1)}:${rs.getInt(2)}-${rs.getInt(3)}:${rs.getString(4)}" },
        meetId
    )

    fun Reply.code() = body!!["code"].asString()

    fun <T> concurrently(count: Int, action: (Int) -> T): List<T> {
        val executor = Executors.newFixedThreadPool(16)
        val gate = CountDownLatch(1)
        try {
            val futures = (0 until count).map { index -> executor.submit<T> { gate.await(); action(index) } }
            gate.countDown()
            return futures.map { it.get() }
        } finally {
            executor.shutdown()
        }
    }

    "제출·수정" - {
        "새 응답은 201, 같은 내용 재시도는 200이고 아무것도 바뀌지 않는다" {
            val (id) = create()
            val responderId = UUID.randomUUID()

            val created = submit(id, responderId)
            val etag = list(id).etag
            api.clock.advance(Duration.ofMinutes(1))
            val retried = submit(id, responderId)

            created.status shouldBe 201
            retried.status shouldBe 200
            retried.body shouldBe created.body
            list(id).etag shouldBe etag
            created.body!!["availability"]["yes"].map { it.asInt() } shouldBe listOf(0, 1)
            created.body["availability"].has("maybe") shouldBe false
        }

        "수정은 전체를 교체하고 createdAt은 유지한다. 개명하면 옛 이름이 풀린다" {
            val (id) = create()
            val responderId = UUID.randomUUID()
            val first = submit(id, responderId).body!!
            api.clock.advance(Duration.ofMinutes(1))

            val updated = submit(id, responderId, put(name = "영희", yes = listOf(7)))

            updated.status shouldBe 200
            updated.body!!["name"].asString() shouldBe "영희"
            updated.body["availability"]["yes"].map { it.asInt() } shouldBe listOf(7)
            updated.body["createdAt"] shouldBe first["createdAt"]
            updated.body["updatedAt"] shouldNotBe first["updatedAt"]
            submit(id, UUID.randomUUID(), put(name = "철수"), otherToken).status shouldBe 201
        }

        "날짜만 모드는 애매를 받고 잠금 날짜에 반영한다" {
            val (id) = create("date_only")

            submit(id, UUID.randomUUID(), put(yes = emptyList<Int>(), maybe = listOf(1))).status shouldBe 201

            meet(id).body!!["lockedDates"].map { it.asString() } shouldBe listOf("2026-12-31")
        }

        "요일 모드는 요일을 잠그고 응답이 만료를 미룬다" {
            val (id) = create("weekday")
            api.clock.advance(Duration.ofDays(10))

            submit(id, UUID.randomUUID(), put(yes = listOf(4)))

            val view = meet(id).body!!
            view["lockedWeekdays"].map { it.asString() } shouldBe listOf("tue")
            view["lockedDates"].size() shouldBe 0
            view["expiresAt"].asString() shouldBe api.clock.now.plus(Duration.ofDays(90)).toString()
        }

        "빈 응답은 받되 날짜를 잠그지 않는다" {
            val (id) = create()
            submit(id, UUID.randomUUID(), put(yes = emptyList<Int>())).status shouldBe 201
            meet(id).body!!["lockedDates"].size() shouldBe 0
        }
    }

    "저장 행" - {
        "이어진 칸은 한 행으로 합치고, 수정은 갈아 끼우고, 삭제는 함께 지운다" {
            // 하루 09:00~11:00 = 4칸
            val meeting = create()
            val responderId = UUID.randomUUID()

            submit(meeting.id, responderId, put(yes = listOf(0, 1, 3, 4, 5)))
            rows(meeting.id) shouldBe listOf("1:540-600:yes", "1:630-660:yes", "2:540-600:yes")

            submit(meeting.id, responderId, put(yes = listOf(1, 2))).body!!["availability"]["yes"]
                .map { it.asInt() } shouldBe listOf(1, 2)
            rows(meeting.id) shouldBe listOf("1:570-630:yes")
            list(meeting.id).body!!["responses"][0]["availability"]["yes"].map { it.asInt() } shouldBe listOf(1, 2)

            remove(meeting.id, responderId) { header("X-Responder-Token", token) }
            rows(meeting.id) shouldBe emptyList()
        }

        "날짜만 모드는 하루 전체 구간이고 상태가 다르면 나뉜다" {
            val (id) = create("date_only")
            submit(id, UUID.randomUUID(), put(yes = listOf(0), maybe = listOf(1)))

            rows(id) shouldBe listOf("1:0-1440:yes", "2:0-1440:maybe")
            val availability = list(id).body!!["responses"][0]["availability"]
            availability["yes"].map { it.asInt() } shouldBe listOf(0)
            availability["maybe"].map { it.asInt() } shouldBe listOf(1)
        }

        "24:00까지의 구간을 저장한다" {
            val (id) = create(extra = mapOf("timeStart" to "23:00", "timeEnd" to "24:00"))
            submit(id, UUID.randomUUID(), put(yes = listOf(0, 1)))
            rows(id) shouldBe listOf("1:1380-1440:yes")
        }

        // REPEATABLE READ에서는 구간 DELETE가 잠근 빈틈에 서로 INSERT하다 교착했다. H2는 이 잠금이 없다.
        "서로 다른 모임의 응답을 동시에 고치고 지워도 교착하지 않는다".config(enabled = usesMySql) {
            val meetings = (0 until 8).map { create() }
            val responderId = UUID.randomUUID()
            meetings.forEach { submit(it.id, responderId, put(yes = emptyList<Int>())) }
            api.jdbc.update("delete from meet_response_times")

            val statuses = concurrently(meetings.size) { index ->
                val id = meetings[index].id
                (0 until 50).flatMap { round ->
                    listOf(
                        submit(id, responderId, put(yes = listOf(round % 8))).status,
                        remove(id, responderId) { header("X-Responder-Token", token) }.status,
                        submit(id, responderId, put(yes = emptyList<Int>())).status
                    )
                }
            }.flatten()

            statuses.filterNot { it == 200 || it == 201 || it == 204 } shouldBe emptyList()
        }

        // 구간이 가장 잘게 쪼개지는 최대 규모: 100명 × 31일 × 하루 24구간 = 74,400행
        "최대 규모에서 저장과 조회가 된다".config(enabled = usesMySql) {
            val dates = (1..31).map { "2027-01-%02d".format(it) }
            val meeting = create(extra = mapOf("dates" to dates, "timeStart" to "00:00", "timeEnd" to "24:00"))
            val cells = (0 until 31 * 48 step 2).toList()
            val ids = (0 until 100).map { UUID.randomUUID() }

            val inserted = measureTime {
                ids.forEachIndexed { i, id -> submit(meeting.id, id, put(name = "p$i", yes = cells)).status shouldBe 201 }
            }
            val replaced = measureTime { submit(meeting.id, ids[0], put(name = "p0", yes = cells.map { it + 1 })).status shouldBe 200 }
            val unchanged = measureTime { submit(meeting.id, ids[1], put(name = "p1", yes = cells)).status shouldBe 200 }
            lateinit var listed: Reply
            val listing = measureTime { listed = list(meeting.id) }
            val reading = measureTime { meet(meeting.id).body!!["lockedDates"].size() shouldBe 31 }
            val polled = measureTime { list(meeting.id, listed.etag).status shouldBe 304 }

            listed.body!!["responses"].sumOf { it["availability"]["yes"].size() } shouldBe 100 * cells.size
            api.jdbc.queryForObject(
                "select count(*) from meet_response_times where meet_id = ?", Int::class.java, meeting.id
            ) shouldBe 100 * cells.size
            println(
                "MAX 100 inserts=$inserted replace=$replaced unchanged=$unchanged list=$listing meet=$reading 304=$polled"
            )
        }
    }

    "검사" - {
        "토큰이 없거나 형식이 다르거나 남의 응답이면 403" {
            val (id) = create()
            val responderId = UUID.randomUUID()
            submit(id, responderId)

            listOf(null, "short", otherToken).forEach {
                val reply = submit(id, responderId, responderToken = it)
                reply.status shouldBe 403
                reply.code() shouldBe "forbidden"
            }
        }

        "값 규칙 위반은 422와 필드 이름" {
            val (id) = create()
            listOf(
                "layoutRev" to put(layoutRev = null),
                "availability.yes" to put(yes = null),
                "availability.yes" to put(yes = listOf(8)),
                "availability.yes" to put(yes = listOf(-1)),
                "availability.yes" to put(yes = listOf(1, 0)),
                "availability.yes" to put(yes = listOf(1, 1)),
                "availability.yes" to put(yes = listOf(0.5)),
                "availability.maybe" to put(maybe = listOf(2)),
                "name" to put(name = " \u00a0 "),
                "name" to put(name = "\u200d"),
                "name" to put(name = "철\u200b수"),
                "name" to put(name = "철\n수"),
                "name" to put(name = "가".repeat(21))
            ).forEach { (field, content) ->
                val reply = submit(id, UUID.randomUUID(), content)
                reply.status shouldBe 422
                reply.body!!["errors"][0]["field"].asString() shouldBe field
            }
            submit(id, "not-a-uuid").body!!["errors"][0]["field"].asString() shouldBe "responderId"
        }

        "긴 공백이 든 이름도 바로 처리한다" {
            val (id) = create()
            val name = "a" + " ".repeat(60_000) + "b"
            val elapsed = measureTime { submit(id, UUID.randomUUID(), put(name = name)).body!!["name"].asString() shouldBe "a b" }
            (elapsed < 2.seconds) shouldBe true
        }

        "yes와 maybe는 겹칠 수 없다" {
            val (id) = create("date_only")
            submit(id, UUID.randomUUID(), put(yes = listOf(0), maybe = listOf(0))).status shouldBe 422
        }

        "타입 오류는 400" {
            val (id) = create()
            listOf(put(layoutRev = "1"), put(yes = "0"), put(yes = listOf("0")), """{"name":"a","availability":[]}""")
                .forEach { submit(id, UUID.randomUUID(), it).status shouldBe 400 }
        }

        "이름은 NFC·공백·ZWJ·대소문자를 무시하고 겹치면 409" {
            val (id) = create()
            submit(id, UUID.randomUUID(), put(name = "Kim  철수"))

            listOf("kim 철수", " KIM\u00a0철수 ", "Kim \u200d 철수", "Kim 철\u200d수", "Kim 철수".let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFD) })
                .forEach {
                    val reply = submit(id, UUID.randomUUID(), put(name = it), otherToken)
                    reply.status shouldBe 409
                    reply.code() shouldBe "name_taken"
                }
        }

        "저장하는 이름은 정리한 값이고 조합 이모지의 ZWJ는 남긴다" {
            val (id) = create()
            val family = "👨\u200d👩"

            submit(id, UUID.randomUUID(), put(name = "  $family \u3000 네  ")).body!!["name"].asString() shouldBe "$family 네"
        }

        "이모지 20자 이름을 저장한다".config(enabled = usesMySql) {
            val (id) = create()
            submit(id, UUID.randomUUID(), put(name = "🎉".repeat(20))).status shouldBe 201
        }

        "layoutRev가 다르면 409와 최신 모임" {
            val (id) = create()

            val reply = submit(id, UUID.randomUUID(), put(layoutRev = 2, yes = listOf(999)))

            reply.status shouldBe 409
            reply.code() shouldBe "layout_changed"
            reply.body!!["meet"]["id"].asString() shouldBe id
            reply.body["meet"]["layoutRev"].asInt() shouldBe 1
            reply.body["meet"]["viewer"].asString() shouldBe "participant"
        }

        "확정·마감은 423이고 403보다 뒤, 409·422보다 앞이다" {
            val (confirmed) = create()
            confirm(confirmed)
            val (closed) = create(extra = mapOf("deadline" to "2026-12-28T00:00:00+09:00"))
            api.clock.now = Instant.parse("2026-12-27T15:00:00Z")

            listOf(confirmed to "meet_confirmed", closed to "meet_closed").forEach { (id, code) ->
                val reply = submit(id, UUID.randomUUID(), put(layoutRev = 9, name = ""))
                reply.status shouldBe 423
                reply.code() shouldBe code
                submit(id, UUID.randomUUID(), responderToken = null).status shouldBe 403
            }
        }

        "없는 모임과 만료는 토큰 검사보다 먼저다" {
            submit("abcdefghij", UUID.randomUUID(), responderToken = null).status shouldBe 404
            val (id) = create()
            api.clock.now = Instant.parse("2027-04-01T00:00:00Z")
            submit(id, UUID.randomUUID(), responderToken = null).status shouldBe 410
            list(id).status shouldBe 410
            remove(id, UUID.randomUUID()) {}.status shouldBe 410
        }
    }

    "목록" - {
        "createdAt 순이고 ETag가 같으면 304, 응답이 바뀌면 200" {
            val (id) = create()
            list(id).body!!["updatedAt"].asString() shouldBe start.toString()
            val ids = listOf("first", "second").map { name ->
                api.clock.advance(Duration.ofSeconds(1))
                UUID.randomUUID().also { submit(id, it, put(name = name)) }
            }

            val listed = list(id)
            listed.body!!["layoutRev"].asInt() shouldBe 1
            listed.body["responses"].map { it["id"].asString() } shouldBe ids.map(UUID::toString)
            listed.body["updatedAt"].asString() shouldBe api.clock.now.toString()
            list(id, listed.etag).status shouldBe 304

            val meetEtag = meet(id).etag
            remove(id, ids[1]) { header("X-Responder-Token", token) }

            list(id, listed.etag).status shouldBe 200
            meet(id).etag shouldNotBe meetEtag
        }

        "토큰과 해시는 나가지 않는다" {
            val (id) = create()
            submit(id, UUID.randomUUID())

            list(id).body!!["responses"][0].propertyNames().toSet() shouldBe
                setOf("id", "name", "availability", "createdAt", "updatedAt")
        }
    }

    "삭제" - {
        "본인 토큰이나 총무 키로 지우고, 이미 없어도 204" {
            val meeting = create()
            val (mine, theirs) = UUID.randomUUID() to UUID.randomUUID()
            submit(meeting.id, mine)
            submit(meeting.id, theirs, put(name = "영희"), otherToken)

            remove(meeting.id, theirs) { header("X-Responder-Token", token) }.status shouldBe 403
            remove(meeting.id, theirs) {}.status shouldBe 403
            remove(meeting.id, theirs) { header("X-Admin-Key", "x".repeat(22)) }.status shouldBe 403
            remove(meeting.id, mine) { header("X-Responder-Token", token) }.status shouldBe 204
            remove(meeting.id, mine) { header("X-Responder-Token", token) }.status shouldBe 204
            remove(meeting.id, theirs) { header("X-Admin-Key", meeting.adminKey) }.status shouldBe 204

            list(meeting.id).body!!["responses"].size() shouldBe 0
        }

        "확정 뒤에는 총무만 지운다" {
            val meeting = create()
            val responderId = UUID.randomUUID()
            submit(meeting.id, responderId)
            confirm(meeting.id)

            remove(meeting.id, responderId) { header("X-Responder-Token", token) }.status shouldBe 423
            remove(meeting.id, responderId) { header("X-Admin-Key", meeting.adminKey) }.status shouldBe 204
        }
    }

    "동시 요청" - {
        "같은 이름은 한 명만 가져간다" {
            val (id) = create()

            val statuses = concurrently(16) { submit(id, UUID.randomUUID()).status }

            statuses.filter { it == 201 } shouldHaveSize 1
            statuses.filter { it == 409 } shouldHaveSize 15
        }

        "100명을 넘지 않고, 지우면 자리가 다시 난다" {
            val meeting = create()
            val ids = (0 until 110).map { UUID.randomUUID() }

            val statuses = concurrently(ids.size) { submit(meeting.id, ids[it], put(name = "p$it")).status }

            statuses.filter { it == 201 } shouldHaveSize 100
            val full = submit(meeting.id, UUID.randomUUID(), put(name = "late"))
            full.code() shouldBe "meet_full"
            val taken = ids[statuses.indexOf(201)]
            submit(meeting.id, taken, put(name = "renamed")).status shouldBe 200
            remove(meeting.id, taken) { header("X-Admin-Key", meeting.adminKey) }
            submit(meeting.id, UUID.randomUUID(), put(name = "late")).status shouldBe 201
        }
    }
})
