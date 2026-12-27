package com.lomeone.meet.rest

import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity

/** `If-None-Match`의 약한 비교. 여러 값이 올 수 있다. */
internal fun matchesEtag(ifNoneMatch: String?, etag: String): Boolean =
    ifNoneMatch?.split(',')?.any { it.trim().removePrefix("W/") == etag.removePrefix("W/") } == true

/** [body]가 null이면 304. 캐시는 매번 재검증하게 한다. */
internal fun <T : Any> conditional(etag: String, body: T?, vararg vary: String): ResponseEntity<T> =
    ResponseEntity.status(if (body == null) HttpStatus.NOT_MODIFIED else HttpStatus.OK)
        .eTag(etag)
        .cacheControl(CacheControl.noCache())
        .varyBy(*vary)
        .body(body)
