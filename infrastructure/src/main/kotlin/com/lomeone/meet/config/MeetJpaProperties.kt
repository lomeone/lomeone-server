package com.lomeone.meet.config

import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl
import org.springframework.boot.hibernate.SpringImplicitNamingStrategy

/** meet 영속성 유닛의 Hibernate 설정. */
object MeetJpaProperties {
    fun create(): Map<String, Any> = mapOf(
        "hibernate.physical_naming_strategy" to PhysicalNamingStrategySnakeCaseImpl::class.java.name,
        "hibernate.implicit_naming_strategy" to SpringImplicitNamingStrategy::class.java.name,
        "hibernate.hbm2ddl.auto" to "validate",
        // Instant를 JVM 시간대와 무관하게 UTC DATETIME으로 저장한다.
        "hibernate.type.preferred_instant_jdbc_type" to "TIMESTAMP",
        "hibernate.jdbc.time_zone" to "UTC"
    )
}
