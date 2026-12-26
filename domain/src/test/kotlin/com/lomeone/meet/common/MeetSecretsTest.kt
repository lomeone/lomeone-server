package com.lomeone.meet.common

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

class MeetSecretsTest : FreeSpec({
    "생성한 ID와 총무 키는 형식에 맞고 겹치지 않는다" {
        val ids = List(1000) { MeetSecrets.newMeetId() }
        val keys = List(1000) { MeetSecrets.newAdminKey() }

        ids.all(MeetSecrets::isMeetId) shouldBe true
        keys.all(MeetSecrets::isKey) shouldBe true
        ids.toSet() shouldHaveSize 1000
        keys.toSet() shouldHaveSize 1000
    }

    "길이나 문자가 다르면 형식 오류" {
        MeetSecrets.isMeetId("abcdefghi") shouldBe false
        MeetSecrets.isMeetId("abcdefghij1") shouldBe false
        MeetSecrets.isMeetId("abcdefgh-j") shouldBe false
        MeetSecrets.isKey("a".repeat(21)) shouldBe false
        MeetSecrets.isKey("a".repeat(23)) shouldBe false
        MeetSecrets.isKey("a".repeat(21) + "한") shouldBe false
    }

    "해시는 32바이트 SHA-256이고 같은 비밀값만 일치한다" {
        val hash = MeetSecrets.hash("abc")

        hash.toHexString() shouldBe "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        MeetSecrets.matches("abc", hash) shouldBe true
        MeetSecrets.matches("abd", hash) shouldBe false
    }
})
