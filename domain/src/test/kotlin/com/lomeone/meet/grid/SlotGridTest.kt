package com.lomeone.meet.grid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DayOfWeek
import java.time.LocalDate

private fun day(code: String) = DayKey.parse(code)

private fun minutes(hhmm: String) = hhmm.split(":").let { (h, m) -> h.toInt() * 60 + m.toInt() }

private fun gridOf(vector: JsonObject): SlotGrid {
    val days = vector.getValue("days").jsonArray.map { day(it.jsonPrimitive.content) }
    val start = vector.getValue("timeStart").jsonPrimitive.contentOrNull
    val end = vector.getValue("timeEnd").jsonPrimitive.contentOrNull
    return if (start == null || end == null) {
        SlotGrid.dateOnly(days.map { it as DayKey.OfDate })
    } else {
        SlotGrid.timed(days, minutes(start), minutes(end))
    }
}

class SlotGridTest : FreeSpec({
    "공유 테스트 벡터" - {
        val text = SlotGridTest::class.java.getResource("/meet/slot-grid-vectors.json")!!.readText()
        Json.parseToJsonElement(text).jsonObject.getValue("grids").jsonArray.map { it.jsonObject }.forEach { vector ->
            vector.getValue("name").jsonPrimitive.content {
                val grid = gridOf(vector)
                grid.slotsPerDay shouldBe vector.getValue("slotsPerDay").jsonPrimitive.int

                vector.getValue("cells").jsonArray.map { it.jsonObject }.forEach {
                    val cell = it.getValue("cell").jsonPrimitive.int
                    val slot = SlotKey(
                        day(it.getValue("day").jsonPrimitive.content),
                        it.getValue("slotOfDay").jsonPrimitive.int
                    )
                    grid.slotOf(cell) shouldBe slot
                    grid.cellOf(slot) shouldBe cell
                }
            }
        }
    }

    "레이아웃이 바뀌어도 저장한 키는 같은 칸을 가리킨다" - {
        val before = SlotGrid.timed(listOf(day("2026-12-25"), day("2026-12-27")), 600, 720)
        val stored = listOf(0, 5).map(before::slotOf)

        "날짜가 중간에 추가되면 뒤 날짜의 인덱스만 밀린다" {
            val after = SlotGrid.timed(listOf(day("2026-12-25"), day("2026-12-26"), day("2026-12-27")), 600, 720)

            after.cellsOf(stored) shouldBe listOf(0, 9)
        }

        "시간 범위를 넓히면 같은 시각의 인덱스로 옮겨 간다" {
            val after = SlotGrid.timed(listOf(day("2026-12-25"), day("2026-12-27")), 540, 780)

            after.cellsOf(stored) shouldBe listOf(2, 11)
        }

        "레이아웃에서 빠진 날짜와 시각은 버린다" {
            val after = SlotGrid.timed(listOf(day("2026-12-27")), 630, 720)

            after.cellsOf(stored) shouldBe listOf(0)
            after.cellOf(stored.first()) shouldBe null
        }
    }

    "칸 배열 검증" - {
        val grid = SlotGrid.timed(listOf(day("2026-12-25")), 540, 660)

        "빈 배열과 오름차순 고유 배열은 통과한다" {
            grid.findViolation(emptyList()) shouldBe null
            grid.findViolation(listOf(0, 1, 3)) shouldBe null
        }

        "범위를 벗어나면 거절한다" {
            grid.findViolation(listOf(-1)) shouldBe CellViolation.OUT_OF_RANGE
            grid.findViolation(listOf(4)) shouldBe CellViolation.OUT_OF_RANGE
        }

        "중복과 역순을 구분해 거절한다" {
            grid.findViolation(listOf(1, 1)) shouldBe CellViolation.DUPLICATED
            grid.findViolation(listOf(2, 1)) shouldBe CellViolation.NOT_ASCENDING
        }

        "범위 밖 인덱스는 변환하지 않는다" {
            shouldThrow<IllegalArgumentException> { grid.slotOf(4) }
            shouldThrow<IllegalArgumentException> { grid.slotOf(-1) }
        }
    }

    "잘못된 레이아웃은 만들 수 없다" - {
        val days = listOf(day("2026-12-25"))

        "시간 범위" {
            listOf(600 to 600, 600 to 570, 600 to 615, 585 to 660, -30 to 60, 0 to 1470).forEach { (start, end) ->
                shouldThrow<IllegalArgumentException> { SlotGrid.timed(days, start, end) }
            }
        }

        "날짜 목록" {
            listOf(
                emptyList(),
                listOf(day("2026-12-25"), day("2026-12-25")),
                listOf(day("2026-12-26"), day("2026-12-25")),
                listOf(day("2026-12-25"), day("mon")),
                listOf(day("wed"), day("mon"))
            ).forEach {
                shouldThrow<IllegalArgumentException> { SlotGrid.timed(it, 600, 660) }
            }
        }
    }

    "DayKey" - {
        "코드와 키를 서로 바꾼다" {
            day("2026-12-25") shouldBe DayKey.OfDate(LocalDate.of(2026, 12, 25))
            DayOfWeek.entries.map { DayKey.OfWeekday(it).code } shouldBe
                listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
            day("sun") shouldBe DayKey.OfWeekday(DayOfWeek.SUNDAY)
        }

        "알 수 없는 코드는 거절한다" {
            shouldThrow<java.time.format.DateTimeParseException> { day("funday") }
        }
    }

    "slotOfDay는 하루 안이어야 한다" {
        shouldThrow<IllegalArgumentException> { SlotKey(day("mon"), 48) }
        shouldThrow<IllegalArgumentException> { SlotKey(day("mon"), -1) }
    }
})
