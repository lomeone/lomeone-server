# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 이 레포의 역할

**이 레포(`lomeone-server`)는 로미원 _백엔드 개발자_ 에이전트 전용이다.** Spring Boot 기반 백엔드 개발만 여기서 한다.

- lomeone-agents 에이전트 팀의 한 역할이다. 기획 `../lomeone-prd/`, 디자인 `../lomeone-design/`, 프론트엔드 `../lomeone/`는 각자 독립 레포이며 이 에이전트가 수정하지 않는다 (읽기 전용 참조).
- 프론트가 필요로 하는 API 요구는 `../lomeone/docs/develop/BACKEND-REQUESTS.md`에 모인다. API 계약은 OpenAPI를 단일 출처로 한다.
- 변경이 필요하면 해당 역할 에이전트(또는 총괄 `lomeone-agents`)에 요청한다.

## Build & Test Commands

```bash
./gradlew build                    # Build all modules
./gradlew test                     # Run all tests (JUnit Platform + Kotest)
./gradlew :domain:test             # Run tests for domain module
./gradlew :api:test                # Run tests for api module
./gradlew :infrastructure:test     # Run tests for infrastructure module
./gradlew koverHtmlReport          # Generate coverage HTML report
./gradlew koverXmlReport           # Generate coverage XML report (for CI)
```

**Environment requirements**: 
- Java 21 (JVM toolchain configured)
- `GITHUB_ACTOR` and `GITHUB_TOKEN` environment variables must be set to pull `eunoia` packages from GitHub Packages Maven registry

## Multi-Module Architecture

4개의 Gradle 서브모듈로 구성된 Kotlin/Spring Boot 서버 (Java 21, Kotlin 2.3.10)

### Module Dependency Graph

```
api (entry point)
├─> domain (business logic)
│   └─> util (shared utilities)
└─> infrastructure (external integrations)
    └─> domain
```

### api (Entry Point)
- **Entry Point**: `LomeoneApiApplication.kt`
- **Package**: `com.lomeone.texhol`
- **Dependencies**: domain, infrastructure
- **Tech Stack**: 
  - Spring Boot Web (REST API)
  - Netflix DGS (GraphQL)
  - SpringDoc OpenAPI (Swagger UI)
  - Spring Boot Actuator (observability)
  - Jib (container image builds)
  - eunoia-spring-web
- **Structure**:
  - `texhol/rest/api/` - REST controllers organized by domain
    - `reservation/` - 예약 API
    - `management/` - 관리 API
  - `texhol/graphql/` - GraphQL resolvers (DGS)
  - `config/` - API layer configuration

### domain (Business Logic)
- **Package**: `com.lomeone.texhol`
- **Dependencies**: util
- **Tech Stack**: 
  - Spring Data JPA
  - QueryDSL (KSP code generation) - type-safe queries
  - Kotlin allOpen plugin (for `@Entity`, `@MappedSuperclass`, `@Embeddable`)
  - eunoia-exception, eunoia-kotlin-util, eunoia-aws, eunoia-security
- **Bounded Contexts** (DDD style):
  - `reservation/` - 예약 관리
    - `entity/` - JPA entities
    - `service/` - use case services
    - `repository/` - repository interfaces
  - `game/` - 게임 세션, 엔트리, 바이인 기록
    - `entity/`, `service/`, `repository/`, `exception/`
  - `store/` - 매장 관리
    - `entity/`, `service/`, `repository/`, `exception/`
  - `player/` - 플레이어
    - `entity/`, `exception/`
  - `common/` - 공통 기반 클래스
    - `entity/AuditEntity` - created/updated timestamp tracking
    - `entity/Email` - value object

**QueryDSL**: Q-classes are auto-generated during build (KSP) and excluded from Kover coverage

### infrastructure (External Integrations)
- **Package**: `com.lomeone`
- **Dependencies**: domain
- **Tech Stack**: 
  - Spring Data JPA (repository implementations)
  - QueryDSL (for complex queries)
  - OpenFeign (HTTP client, web engine excluded)
  - AWS SDK (DynamoDB, STS)
  - AWS Smithy Kotlin (observability)
  - MySQL (production), H2 (test runtime)
  - OpenTelemetry (AWS SDK instrumentation)
- **Structure**:
  - `texhol/reservation/` - repository implementations
  - `user/repository/` - user data access
  - `config/` - infrastructure configuration
    - `datasource/` - database configuration
    - `aws/` - AWS service clients
    - `openfeign/` - Feign client configuration

### util (Shared Utilities)
- **Package**: `com.lomeone`
- **Dependencies**: none
- Shared utility classes (e.g., crypto converters)

## Key Libraries & Versions

Core dependencies (from `libs.versions.toml`):
- **Kotlin**: 2.3.10
- **Spring Boot**: 4.0.3
- **Spring Cloud**: 2025.1.1
- **QueryDSL**: 7.1 (KSP: 2.3.5)
- **Netflix DGS**: 11.1.0 (codegen: 8.3.0)
- **AWS SDK**: 2.41.33
- **OpenTelemetry**: 2.25.0-alpha
- **Kotest**: 6.1.3
- **Kover**: 0.9.4
- **eunoia**: 0.1.0 (internal shared libraries)

## Testing Conventions

- **Framework**: Kotest (not JUnit assertions)
- **Coverage**: Kover (auto-finalizes after every test run)
- **Exclusions**: 
  - Application classes (`*Application*`)
  - QueryDSL Q-classes (`Q*`)
  - Generated code (`com.lomeone.generated.*`)
- **Databases**: MySQL (production), H2 (test)

## Code Generation

- **QueryDSL**: Q-classes generated via KSP during compilation
- **DGS GraphQL**: Code generation from GraphQL schemas (if present)
- **JPA**: allOpen plugin auto-applied to `@Entity`, `@MappedSuperclass`, `@Embeddable`

## Build Configuration

- **Version**: Git commit hash (10 chars) from `git rev-parse --short=10 HEAD`
- **Image Registry**: `396428372646.dkr.ecr.ap-northeast-2.amazonaws.com`
- **Jib**: Container image builds for `api` module
- **Coverage Reports**: 
  - Coveralls: `build/reports/kover/report.xml`
  - SonarCloud: organization `lomeone`, project key `lomeone_lomeone-server`

## Observability

- Spring Boot Actuator endpoints
- OpenTelemetry instrumentation (Spring Boot + AWS SDK)
- Prometheus metrics
- Micrometer tracing

## Skill 추가 (자율)

필요한 skill이 부족하다고 판단되면 **직접 찾아 프로젝트 레벨(`.claude/skills/`)에 추가한다.** 절차·안전 규칙은 `.claude/skills/skill-finder/SKILL.md`를 따른다 (설치 전 SKILL.md·스크립트 읽기 필수, 전역 설치 금지, 다른 역할 레포 금지).
설치하면 아래 "설치한 Skills"에 이름·용도·출처·날짜를 즉시 기록한다.

- 이 역할에 맞는 후보 영역: Spring Boot/Kotlin, JPA·DB 설계, API 설계(OpenAPI), Spring Security, 테스트(Kotest·JUnit), 성능·관측성, 보안 리뷰

### 설치한 Skills

| Skill | 용도 | 출처 | 설치일 |
| --- | --- | --- | --- |
| skill-finder | 필요한 skill 탐색·검증·설치·제작 | ckorhonen/claude-skills 참고, 팀 규칙으로 수정 | 2026-12-12 |
