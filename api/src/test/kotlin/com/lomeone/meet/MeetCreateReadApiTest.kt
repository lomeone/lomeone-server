package com.lomeone.meet

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private val mapper = JsonMapper.builder().build()

private fun ResultActionsDsl.json(): JsonNode = mapper.readTree(andReturn().response.getContentAsString(Charsets.UTF_8))

private fun body(vararg fields: Pair<String, Any?>): String = mapper.writeValueAsString(
    mapOf("mode" to "datetime", "timezone" to "Asia/Seoul", "dates" to listOf("2026-12-30", "2026-12-31")) + fields
)

class MeetCreateReadApiTest : FreeSpec({
    val api = MeetApi()
    val start = Instant.parse("2026-12-27T03:00:00Z")
    afterSpec { api.close() }
    beforeTest { api.clock.now = start }

    fun create(content: String) = api.mockMvc.post("/v1/meets") {
        contentType = MediaType.APPLICATION_JSON
        this.content = content
    }

    fun created(content: String = body()): JsonNode = create(content).andExpect { status { isCreated() } }.json()

    fun read(id: String, adminKey: String? = null, ifNoneMatch: String? = null) = api.mockMvc.get("/v1/meets/$id") {
        adminKey?.let { header("X-Admin-Key", it) }
        ifNoneMatch?.let { header("If-None-Match", it) }
    }

    "생성" - {
        "기본값을 채우고 총무 키를 한 번 준다" {
            val result = created()
            val meet = result["meet"]

            result["adminKey"].asString() shouldMatch Regex("[0-9A-Za-z]{22}")
            meet["id"].asString() shouldMatch Regex("[0-9A-Za-z]{10}")
            meet["title"].asString() shouldBe "우리 모임"
            meet["mode"].asString() shouldBe "datetime"
            meet["timeStart"].asString() shouldBe "09:00"
            meet["timeEnd"].asString() shouldBe "22:00"
            meet["slotMinutes"].asInt() shouldBe 30
            meet["status"].asString() shouldBe "open"
            meet["viewer"].asString() shouldBe "admin"
            meet["layoutRev"].asInt() shouldBe 1
            meet["layoutChangedAt"].asString() shouldBe meet["createdAt"].asString()
            // 서울 2027-01-01 00:00 + 90일
            meet["expiresAt"].asString() shouldBe "2027-03-31T15:00:00Z"
            meet["deadline"].isNull shouldBe true
            meet["confirmation"].isNull shouldBe true
            meet.has("weekdays") shouldBe false
            meet["lockedDates"].size() shouldBe 0
            meet["lockedWeekdays"].size() shouldBe 0
        }

        "총무 키는 해시만 저장한다" {
            val result = created()
            val stored = api.jdbc.queryForObject(
                "select admin_key_hash from meets where id = ?", ByteArray::class.java, result["meet"]["id"].asString()
            )!!
            stored.size shouldBe 32
            String(stored) shouldNotBe result["adminKey"].asString()
        }

        "요일 모드는 월→일 순이고 날짜가 없으며 마지막 활동에서 90일이다" {
            val meet = created(body("mode" to "weekday", "weekdays" to listOf("sun", "mon"), "timeEnd" to "24:00"))["meet"]

            meet["weekdays"].map { it.asString() } shouldBe listOf("mon", "sun")
            meet.has("dates") shouldBe false
            meet["timeEnd"].asString() shouldBe "24:00"
            meet["expiresAt"].asString() shouldBe start.plus(Duration.ofDays(90)).toString()
        }

        "날짜만 모드는 시간이 없다" {
            val meet = created(body("mode" to "date_only", "timeStart" to "20:00", "timeEnd" to "10:00"))["meet"]
            meet.has("timeStart") shouldBe false
            meet.has("timeEnd") shouldBe false
        }

        "제목은 JS 공백 기준으로 다듬고 코드 포인트로 센다" {
            created(body("title" to "\u00a0\ufeff 송년회\u3000"))["meet"]["title"].asString() shouldBe "송년회"
            created(body("title" to " \u00a0 "))["meet"]["title"].asString() shouldBe "우리 모임"
            created(body("title" to "가".repeat(40)))["meet"]["title"].asString() shouldBe "가".repeat(40)
            create(body("title" to "🎉".repeat(41))).andExpect { status { isEqualTo(422) } }
        }

        // H2는 VARCHAR 길이를 UTF-16 단위로 세서, 코드 포인트로 세는 MySQL에서만 확인한다.
        "이모지 40자 제목을 저장한다".config(enabled = usesMySql) {
            created(body("title" to "🎉".repeat(40)))["meet"]["title"].asString() shouldBe "🎉".repeat(40)
        }

        "읽을 수 없는 본문과 타입 오류는 400" {
            listOf(
                "{", "[]", "\"text\"", "{mode:datetime}", body("title" to 1), body("dates" to "2026-12-30"),
                body("dates" to listOf(1)), body("mode" to null), body("title" to "a".repeat(70_000))
            ).forEach { content ->
                create(content).andExpect {
                    status { isBadRequest() }
                    content { contentType(MediaType.APPLICATION_PROBLEM_JSON) }
                    jsonPath("$.code") { value("validation_failed") }
                }
            }
        }

        "문법이 틀린 JSON과 깊은 중첩은 400" {
            listOf(
                "", """{"mode":datetime}""", body() + "x", body() + "{}", """{"layoutRev":1d}""",
                """{"dates":""" + "[".repeat(5_000) + "]".repeat(5_000) + "}"
            ).forEach { content -> create(content).andExpect { status { isBadRequest() } } }
        }

        "긴 공백이 든 제목도 바로 거절한다" {
            val title = "a" + " ".repeat(60_000) + "b"
            val elapsed = measureTime { create(body("title" to title)).andExpect { status { isEqualTo(422) } } }
            (elapsed < 2.seconds) shouldBe true
        }

        "마감은 밀리초까지만 남긴다" {
            val result = created(body("deadline" to "2026-12-28T00:00:00.123456789Z"))
            result["meet"]["deadline"].asString() shouldBe "2026-12-28T00:00:00.123Z"
            read(result["meet"]["id"].asString()).andExpect { jsonPath("$.deadline") { value("2026-12-28T00:00:00.123Z") } }
        }

        "값 규칙 위반은 422와 필드 이름" {
            listOf(
                "mode" to body("mode" to "yearly"),
                "timezone" to body("timezone" to "+09:00"),
                "dates" to body("dates" to emptyList<String>()),
                "dates" to body("dates" to listOf("2026-12-31", "2026-12-30")),
                "dates" to body("dates" to listOf("2026-12-30", "2026-12-30")),
                "dates" to body("dates" to listOf("2026-12-26")),
                "dates" to body("dates" to listOf("2027-02-30")),
                "dates" to body("dates" to listOf("+10000-01-01")),
                "dates" to body("dates" to (1..32).map { "2027-03-%02d".format(it) }),
                "weekdays" to body("mode" to "weekday"),
                "weekdays" to body("mode" to "weekday", "weekdays" to listOf("mon", "mon")),
                "timeStart" to body("timeStart" to "09:15"),
                "timeStart" to body("timeStart" to "24:00"),
                "timeEnd" to body("timeStart" to "10:00", "timeEnd" to "10:00"),
                "source" to body("source" to "ad"),
                "deadline" to body("deadline" to "2026-12-27T03:30:00Z"),
                "deadline" to body("deadline" to "2026-12-31T23:31:00+09:00"),
                "deadline" to body("deadline" to "tomorrow")
            ).forEach { (field, content) ->
                create(content).andExpect {
                    status { isEqualTo(422) }
                    jsonPath("$.code") { value("validation_failed") }
                    jsonPath("$.errors[0].field") { value(field) }
                }
            }
        }

        "오늘은 모임 시간대 기준이다" {
            // UTC 12-27 03:00은 LA로 12-26이다.
            created(body("timezone" to "America/Los_Angeles", "dates" to listOf("2026-12-26")))
        }
    }

    "조회" - {
        "총무 키가 맞으면 admin, 없거나 틀리면 participant이고 총무 키는 다시 나오지 않는다" {
            val result = created()
            val id = result["meet"]["id"].asString()
            val adminKey = result["adminKey"].asString()

            read(id, adminKey).andExpect {
                jsonPath("$.viewer") { value("admin") }
                jsonPath("$.adminKey") { doesNotExist() }
                header { string("Cache-Control", "no-cache") }
                header { stringValues("Vary", "X-Admin-Key") }
            }
            read(id).andExpect { jsonPath("$.viewer") { value("participant") } }
            read(id, "x".repeat(22)).andExpect {
                status { isOk() }
                jsonPath("$.viewer") { value("participant") }
            }
        }

        "같은 ETag면 304, viewer가 다르면 200" {
            val result = created()
            val id = result["meet"]["id"].asString()
            val etag = read(id).andReturn().response.getHeader("ETag")!!

            etag shouldMatch Regex("W/\"m\\d+-r\\d+-open-participant\"")
            read(id, ifNoneMatch = etag).andExpect {
                status { isNotModified() }
                content { string("") }
                header { string("ETag", etag) }
            }
            read(id, ifNoneMatch = "W/\"other\", $etag").andExpect { status { isNotModified() } }
            read(id, result["adminKey"].asString(), etag).andExpect { status { isOk() } }
        }

        "마감이 지나면 closed이고 ETag가 달라진다" {
            val id = created(body("deadline" to "2026-12-28T00:00:00+09:00"))["meet"]["id"].asString()
            val etag = read(id).andReturn().response.getHeader("ETag")!!

            api.clock.now = Instant.parse("2026-12-27T15:00:00Z")

            read(id, ifNoneMatch = etag).andExpect {
                status { isOk() }
                jsonPath("$.status") { value("closed") }
                jsonPath("$.deadline") { value("2026-12-27T15:00:00Z") }
            }
        }

        "없는 ID와 형식이 다른 ID는 404" {
            listOf("abcdefghij", "short", "abcdefghijk", "abc-efghij").forEach {
                read(it).andExpect {
                    status { isNotFound() }
                    jsonPath("$.code") { value("not_found") }
                }
            }
        }

        "만료는 행이 남아 있어도 410이고 304보다 먼저다" {
            val id = created()["meet"]["id"].asString()
            val etag = read(id).andReturn().response.getHeader("ETag")!!

            api.clock.now = Instant.parse("2027-03-31T15:00:00Z")

            read(id, ifNoneMatch = etag).andExpect {
                status { isGone() }
                jsonPath("$.code") { value("expired") }
            }
        }

        "지운 모임은 묘비의 사유로 410" {
            listOf("EXPIRED" to "expired", "DELETED" to "deleted").forEach { (reason, code) ->
                val id = created()["meet"]["id"].asString()
                api.jdbc.update("delete from meets where id = ?", id)
                api.jdbc.update("insert into meet_tombstones (meet_id, reason, gone_at) values (?, ?, current_timestamp)", id, reason)

                read(id).andExpect {
                    status { isGone() }
                    jsonPath("$.code") { value(code) }
                }
            }
        }

        "확정은 현재 레이아웃의 인덱스로 보여 준다" {
            val id = created(body("timeStart" to "09:00", "timeEnd" to "11:00"))["meet"]["id"].asString()
            api.jdbc.update(
                """update meets set confirmed_at = current_timestamp,
                   confirmed_date = '2026-12-31', confirmed_start_min = 540, confirmed_end_min = 600,
                   previous_date = '2026-12-30', previous_start_min = 630, previous_end_min = 660 where id = ?""", id
            )

            read(id).andExpect {
                jsonPath("$.status") { value("confirmed") }
                jsonPath("$.confirmation.cells[0]") { value(4) }
                jsonPath("$.confirmation.cells[1]") { value(5) }
                jsonPath("$.confirmation.cells.length()") { value(2) }
                jsonPath("$.confirmation.previous.cells[0]") { value(3) }
                jsonPath("$.confirmation.startTime") { value(null) }
            }
        }

        "날짜만 확정은 시간 미선택을 null로, 고른 시간은 그대로 준다" {
            val id = created(body("mode" to "date_only"))["meet"]["id"].asString()
            api.jdbc.update("update meets set confirmed_at = current_timestamp, confirmed_date = '2026-12-31' where id = ?", id)
            read(id).andExpect {
                jsonPath("$.confirmation.cells[0]") { value(1) }
                jsonPath("$.confirmation.startTime") { value(null) }
                jsonPath("$.confirmation.endTime") { value(null) }
                jsonPath("$.confirmation.previous") { value(null) }
            }

            api.jdbc.update("update meets set confirmed_start_min = 1145 where id = ?", id)
            read(id).andExpect {
                jsonPath("$.confirmation.startTime") { value("19:05") }
                jsonPath("$.confirmation.endTime") { value(null) }
            }
        }

        "날짜와 요일은 정규 행으로 저장하고 날짜는 시간대에 밀리지 않는다" {
            val dated = created()["meet"]["id"].asString()
            val weekly = created(body("mode" to "weekday", "weekdays" to listOf("sun", "mon")))["meet"]["id"].asString()

            api.jdbc.queryForList(
                "select cast(day_date as char(10)) from meet_days where meet_id = ? order by day_id", String::class.java, dated
            ) shouldBe listOf("2026-12-30", "2026-12-31")
            api.jdbc.queryForList(
                "select weekday from meet_days where meet_id = ? order by day_id", Int::class.java, weekly
            ) shouldBe listOf(1, 7)
            read(dated).andExpect { jsonPath("$.dates[0]") { value("2026-12-30") } }
        }
    }
})
