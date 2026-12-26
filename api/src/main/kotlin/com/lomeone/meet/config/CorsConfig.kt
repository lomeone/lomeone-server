package com.lomeone.meet.config

import com.lomeone.meet.common.ConditionalOnMeetEnabled
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/** 브라우저가 직접 호출하는 meet 경로의 CORS. 허용 오리진이 비어 있으면 교차 출처 요청을 허용하지 않는다. */
@ConfigurationProperties("meet.cors")
data class MeetCorsProperties(val allowedOrigins: List<String> = emptyList())

@ConditionalOnMeetEnabled
@Configuration
@EnableConfigurationProperties(MeetCorsProperties::class)
class CorsConfig(private val properties: MeetCorsProperties) : WebMvcConfigurer {
    override fun addCorsMappings(registry: CorsRegistry) {
        if (properties.allowedOrigins.isEmpty()) return

        listOf("/v1/meets/**", "/v1/public/**").forEach {
            registry.addMapping(it)
                .allowedOrigins(*properties.allowedOrigins.toTypedArray())
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE")
                .allowedHeaders(HttpHeaders.CONTENT_TYPE, HttpHeaders.IF_NONE_MATCH, "X-Admin-Key", "X-Responder-Token")
                .exposedHeaders(HttpHeaders.ETAG, HttpHeaders.RETRY_AFTER)
                .maxAge(MAX_AGE_SECONDS)
        }
    }

    private companion object {
        const val MAX_AGE_SECONDS = 3600L
    }
}
