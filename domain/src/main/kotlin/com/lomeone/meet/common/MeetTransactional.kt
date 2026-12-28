package com.lomeone.meet.common

import org.springframework.core.annotation.AliasFor
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@Transactional("meetTransactionManager")
annotation class MeetTransactional(
    @get:AliasFor(annotation = Transactional::class, attribute = "readOnly")
    val readOnly: Boolean = false,
    @get:AliasFor(annotation = Transactional::class, attribute = "isolation")
    val isolation: Isolation = Isolation.DEFAULT
)
