package com.lomeone.meet.common

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty

/**
 * `meet.enabled=true`일 때만 빈을 만든다. 기본은 꺼짐이며, meet DB·시크릿·DDL이 없는 환경에서도 서버가 기동해야 한다.
 * `com.lomeone.meet`의 모든 컴포넌트(설정·컨트롤러·서비스·배치)에 붙인다. 빠지면 `MeetDisabledContextTest`가 실패한다.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@ConditionalOnProperty(prefix = "meet", name = ["enabled"], havingValue = "true")
annotation class ConditionalOnMeetEnabled
