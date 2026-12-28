package com.lomeone.meet

import com.lomeone.meet.config.MeetJpaProperties
import com.lomeone.meet.rest.MeetController
import com.lomeone.meet.rest.MeetResponseController
import com.lomeone.meet.rest.ProblemAdvice
import com.zaxxer.hikari.HikariDataSource
import jakarta.persistence.EntityManagerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.ComponentScan
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.core.env.MapPropertySource
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockServletContext
import org.springframework.orm.jpa.JpaTransactionManager
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.transaction.annotation.EnableTransactionManagement
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.context.support.StandardServletEnvironment
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

internal val usesMySql = System.getenv("MEET_TEST_JDBC_URL") != null

class MutableClock(var now: Instant) : Clock() {
    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this

    fun advance(duration: Duration) {
        now = now.plus(duration)
    }
}

/**
 * 컨트롤러부터 DB까지의 meet 구성. 운영 구성에서 데이터소스(시크릿)와 시계만 바꾼다.
 *
 * 기본은 H2다. `MEET_TEST_JDBC_URL`(+`_USER`·`_PASSWORD`)을 주면 `schema/meet_ddl.sql`을 적용한 MySQL에
 * `validate`로 붙는다. 행을 지우지 않고 새 ID를 쓰므로 버릴 DB에만 쓴다.
 */
@Configuration
@EnableWebMvc
@EnableTransactionManagement
@EnableJpaRepositories(
    basePackages = ["com.lomeone.meet.repository"],
    entityManagerFactoryRef = "meetEntityManagerFactory",
    transactionManagerRef = "meetTransactionManager"
)
@ComponentScan("com.lomeone.meet.service")
@Import(MeetController::class, MeetResponseController::class, ProblemAdvice::class)
class MeetApiTestConfig {
    private val externalUrl = System.getenv("MEET_TEST_JDBC_URL")

    @Bean
    fun meetClock() = MutableClock(Instant.parse("2026-12-27T03:00:00Z"))

    /** H2는 check 제약을 만든 세션이 닫히면 제약 평가에 실패해, 연결을 유지하는 풀을 쓴다. */
    @Bean
    fun meetDataSource(): DataSource = HikariDataSource().apply {
        jdbcUrl = externalUrl ?: "jdbc:h2:mem:${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        username = externalUrl?.let { System.getenv("MEET_TEST_JDBC_USER") } ?: "sa"
        password = externalUrl?.let { System.getenv("MEET_TEST_JDBC_PASSWORD") }.orEmpty()
        externalUrl?.let { addDataSourceProperty("rewriteBatchedStatements", "true") }
    }

    @Bean
    fun meetEntityManagerFactory(meetDataSource: DataSource) = LocalContainerEntityManagerFactoryBean().apply {
        dataSource = meetDataSource
        setPackagesToScan("com.lomeone.meet.entity")
        jpaVendorAdapter = HibernateJpaVendorAdapter()
        setJpaPropertyMap(
            MeetJpaProperties.create() + ("hibernate.hbm2ddl.auto" to if (externalUrl == null) "create" else "validate")
        )
    }

    @Bean
    fun meetTransactionManager(meetEntityManagerFactory: EntityManagerFactory) = JpaTransactionManager(meetEntityManagerFactory)
}

class MeetApi : AutoCloseable {
    private val context = AnnotationConfigWebApplicationContext().apply {
        environment = StandardServletEnvironment().apply {
            propertySources.addFirst(MapPropertySource("test", mapOf("meet.enabled" to "true")))
        }
        servletContext = MockServletContext()
        register(MeetApiTestConfig::class.java)
        refresh()
    }

    val mockMvc: MockMvc = MockMvcBuilders.webAppContextSetup(context).build()
    val clock: MutableClock = context.getBean(MutableClock::class.java)
    val jdbc = JdbcTemplate(context.getBean(DataSource::class.java))

    override fun close() = context.close()
}
