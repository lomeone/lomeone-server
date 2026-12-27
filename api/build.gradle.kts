val imageRegistry: String by project
val serviceName: String by project

plugins {
    alias(libs.plugins.dgs.codegen)
    alias(libs.plugins.jib)
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":infrastructure"))

    // Web
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.websocket)

    // GraphQL
    implementation(libs.bundles.dgs)

    // Swagger
    implementation(libs.springdoc.openapi.starter.webmvc.ui)

    // Observability
    implementation(libs.spring.boot.starter.actuator)

    // Eunoia
    implementation(libs.eunoia.spring.web)

    // meet API 통합 테스트가 JPA 구성을 직접 만든다
    testImplementation(libs.spring.boot.starter.data.jpa)
}

tasks.bootJar { enabled = true }

tasks {
    generateJava {
        schemaPaths = mutableListOf("$projectDir/src/main/resources/schema")
        packageName = "com.lomeone.generated"
        generateClientv2 = true
    }
}

jib {
    from {
        image = "public.ecr.aws/amazoncorretto/amazoncorretto:21-al2023-headless"
        platforms {
            platform {
                architecture = "arm64"
                os = "linux"
            }
        }
    }
    to {
        image = "$imageRegistry/$serviceName"
        tags = setOf(version.toString())
    }
}
