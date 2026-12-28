package com.lomeone.meet.config

import com.lomeone.eunoia.security.secret.SecretRegistry
import com.lomeone.meet.common.ConditionalOnMeetEnabled
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.hibernate.cfg.AvailableSettings
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.jpa.EntityManagerFactoryBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.orm.jpa.JpaTransactionManager
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean
import org.springframework.orm.jpa.hibernate.SpringBeanContainer
import org.springframework.transaction.PlatformTransactionManager
import javax.sql.DataSource

/**
 * meet 전용 데이터소스. 폴링 읽기가 복제 지연을 받지 않도록 읽기 전용 라우팅 없이 primary만 쓴다
 * (meet-backend-design §1.7).
 */
@ConditionalOnMeetEnabled
@Configuration("meetDataSourceConfig")
@ConfigurationProperties(prefix = "meet.database.datasource")
@EnableJpaRepositories(
    basePackages = ["com.lomeone.meet"],
    entityManagerFactoryRef = "meetEntityManagerFactory",
    transactionManagerRef = "meetTransactionManager"
)
class DataSourceConfig {
    lateinit var primary: DataSourceProperties

    private val logger = KotlinLogging.logger {}

    data class DataSourceProperties(
        val secretId: String,
        val hostname: String,
        val port: Int,
        val databaseName: String,
        val driverClassName: String,
        val connectionTimeout: Long = 30000,
        val maxPoolSize: Int = 10
    )

    @Serializable
    data class DataSourceSecret(
        val username: String,
        val password: String
    )

    @Bean
    fun meetDataSource(secretRegistry: SecretRegistry): DataSource {
        logger.debug { "Meet DataSource Config - Host: ${primary.hostname}, Port: ${primary.port}, SecretId: ${primary.secretId}" }
        val secret = runBlocking { secretRegistry.getSecret(primary.secretId, DataSourceSecret::class) }

        return HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = "jdbc:mysql://${primary.hostname}:${primary.port}/${primary.databaseName}"
                username = secret.username
                password = secret.password
                driverClassName = primary.driverClassName
                connectionTimeout = primary.connectionTimeout
                maximumPoolSize = primary.maxPoolSize
                // 배치 INSERT를 한 문장으로 보낸다. 없으면 드라이버가 행마다 왕복한다.
                addDataSourceProperty("rewriteBatchedStatements", "true")
            }
        )
    }

    @Bean
    fun meetEntityManagerFactory(
        builder: EntityManagerFactoryBuilder,
        @Qualifier("meetDataSource") meetDataSource: DataSource,
        beanFactory: ConfigurableListableBeanFactory
    ): LocalContainerEntityManagerFactoryBean =
        builder
            .dataSource(meetDataSource)
            .packages("com.lomeone.meet")
            .persistenceUnit("meet")
            .properties(MeetJpaProperties.create() + (AvailableSettings.BEAN_CONTAINER to SpringBeanContainer(beanFactory)))
            .build().apply {
                setEntityManagerFactoryInterface(jakarta.persistence.EntityManagerFactory::class.java)
            }

    @Bean
    fun meetTransactionManager(
        @Qualifier("meetEntityManagerFactory") meetEntityManagerFactory: LocalContainerEntityManagerFactoryBean
    ): PlatformTransactionManager =
        JpaTransactionManager(meetEntityManagerFactory.`object`!!)
}
