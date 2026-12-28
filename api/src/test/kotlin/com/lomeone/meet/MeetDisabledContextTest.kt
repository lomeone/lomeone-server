package com.lomeone.meet

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.mock.env.MockEnvironment
import org.springframework.stereotype.Component

/**
 * 테스트용 클래스를 제외한 `com.lomeone.meet`의 모든 컴포넌트.
 * 스캐너도 조건을 평가하므로, 켠 환경을 줘야 조건이 붙은 클래스가 목록에 들어온다.
 */
private val meetComponents: List<Class<*>> =
    ClassPathScanningCandidateComponentProvider(false, MockEnvironment().withProperty("meet.enabled", "true"))
        .apply { addIncludeFilter(AnnotationTypeFilter(Component::class.java)) }
        .findCandidateComponents("com.lomeone.meet")
        .map { Class.forName(it.beanClassName) }
        .filterNot { "/test" in it.protectionDomain.codeSource.location.path }

/**
 * SecretRegistry·EntityManagerFactoryBuilder 없이 meet 컴포넌트를 전부 등록한다.
 * 꺼져 있으면 아무 빈도 생기지 않아야 meet 준비가 안 된 환경에서 서버가 기동한다.
 */
class MeetDisabledContextTest : FreeSpec({
    val runner = WebApplicationContextRunner().withUserConfiguration(*meetComponents.toTypedArray())

    "검사 대상에 데이터소스·CORS·오류 어드바이스가 있다" {
        val names = meetComponents.map { it.name }
        names shouldContain "com.lomeone.meet.config.DataSourceConfig"
        names shouldContain "com.lomeone.meet.config.CorsConfig"
        names shouldContain "com.lomeone.meet.rest.ProblemAdvice"
        names shouldContain "com.lomeone.meet.rest.MeetController"
        names shouldContain "com.lomeone.meet.rest.MeetResponseController"
        names shouldContain "com.lomeone.meet.service.CreateMeet"
        names shouldContain "com.lomeone.meet.service.PutMeetResponse"
    }

    listOf(emptyArray(), arrayOf("meet.enabled=false")).forEach { properties ->
        "meet 빈을 만들지 않는다 (${properties.joinToString().ifEmpty { "설정 없음" }})" {
            runner.withPropertyValues(*properties).run { context ->
                context.startupFailure shouldBe null
                meetComponents.filter { context.getBeanNamesForType(it).isNotEmpty() }.shouldBeEmpty()
            }
        }
    }

    "켜면 meet 빈 생성을 시도한다" {
        runner.withPropertyValues("meet.enabled=true").run { context ->
            context.startupFailure.shouldNotBeNull().stackTraceToString() shouldContain "com.lomeone.meet."
        }
    }
})
