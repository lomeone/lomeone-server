package com.lomeone.meet.common

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.Duration

@ConditionalOnMeetEnabled
@Configuration
class MeetClockConfig {
    /** DB가 `DATETIME(3)`이라 밀리초 아래를 버린 시계를 쓴다. 저장한 값과 응답 값이 같아진다. */
    @Bean
    fun meetClock(): Clock = Clock.tick(Clock.systemUTC(), Duration.ofMillis(1))
}
