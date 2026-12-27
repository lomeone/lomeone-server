package com.lomeone.meet.config

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.DefaultCorsProcessor
import org.springframework.web.servlet.config.annotation.CorsRegistry

private class ExposedCorsRegistry : CorsRegistry() {
    public override fun getCorsConfigurations(): Map<String, CorsConfiguration> = super.getCorsConfigurations()
}

private fun mappings(vararg origins: String) = ExposedCorsRegistry()
    .also { CorsConfig(MeetCorsProperties(origins.toList())).addCorsMappings(it) }
    .corsConfigurations

private fun preflight(configuration: CorsConfiguration, origin: String): MockHttpServletResponse {
    val request = MockHttpServletRequest("OPTIONS", "/v1/meets/abcdefghij").apply {
        addHeader("Origin", origin)
        addHeader("Access-Control-Request-Method", "PATCH")
        addHeader("Access-Control-Request-Headers", "X-Admin-Key, Content-Type")
    }
    return MockHttpServletResponse().also { DefaultCorsProcessor().processRequest(configuration, request, it) }
}

class CorsConfigTest : FreeSpec({
    "허용 오리진이 없으면 매핑을 만들지 않는다" {
        mappings().size shouldBe 0
    }

    "meet 경로에만 적용한다" {
        mappings("https://lomeone.com").keys shouldBe setOf("/v1/meets/**", "/v1/public/**")
    }

    "설정한 오리진의 사전 요청만 통과한다" {
        val configuration = mappings("https://lomeone.com").getValue("/v1/meets/**")

        val allowed = preflight(configuration, "https://lomeone.com")
        allowed.status shouldBe 200
        allowed.getHeader("Access-Control-Allow-Origin") shouldBe "https://lomeone.com"
        allowed.getHeader("Access-Control-Allow-Headers")!! shouldContain "X-Admin-Key"

        preflight(configuration, "https://evil.example").status shouldBe 403
    }

    "ETag와 Retry-After를 스크립트에 노출한다" {
        mappings("https://lomeone.com").getValue("/v1/public/**").exposedHeaders shouldBe listOf("ETag", "Retry-After")
    }
})
