package com.lomeone.meet.entity

import com.lomeone.meet.grid.DayKey
import com.lomeone.meet.grid.SlotKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `confirmation`·`confirmationPrevious` 컬럼의 JSON. 칸은 `날짜|요일:칸 번호` 절대 키다. */
@Serializable
data class ConfirmationSnapshot(
    val keys: List<String>,
    val startTime: String? = null,
    val endTime: String? = null
) {
    val slots: List<SlotKey>
        get() = keys.map { SlotKey(DayKey.parse(it.substringBeforeLast(':')), it.substringAfterLast(':').toInt()) }

    fun encode(): String = Json.encodeToString(this)

    companion object {
        fun of(slots: List<SlotKey>, startTime: String? = null, endTime: String? = null) =
            ConfirmationSnapshot(slots.map { "${it.day.code}:${it.slotOfDay}" }, startTime, endTime)

        fun decode(json: String): ConfirmationSnapshot = Json.decodeFromString(json)
    }
}
