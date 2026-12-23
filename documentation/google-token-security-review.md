# 구글 토큰 서버 저장 보안 검토

- 상태: **초안 (사용자 검토 대기)** — 구현 코드 없음. 결정은 사용자 몫(§7).
- 작성: 백엔드 에이전트, 2026-12-23. base `origin/main` 18d08a8
- 배경: 로미원 Phase 2에서 구글 로그인 연동을 검토 중이다. 목적은 (a) 확정 일정을 사용자의 구글 캘린더에 추가, (b) 구글 캘린더 freebusy(바쁜 시간)를 가져와 칠하기 단계에서 미리 채우기. 질문: "서버에 구글 토큰을 저장해도 보안상 문제없는가". 구글 연동만 할지 회원 기능까지 만들지는 기획이 별도로 비교 중이다.
- 전작: `documentation/meet-backend-design.md` (PR #127, 미머지). 거기서 (미확인)이던 항목 일부를 §4에서 정정한다.

표기: **(확인)** 파일·공식 문서를 직접 보고 확인, **(추정)** 근거로부터의 추론, **(미확인)** 확인하지 못함. 법률 판단은 하지 않는다. "법률 검토 필요"는 사용자가 전문가에게 확인할 항목이다.

---

## 1. 결론

1. **현재 서버 상태에서 구글 refresh token을 서버에 저장하는 것은 비권장이다.** 인증·인가 계층이 없고(§4), 토큰을 암호화해 저장·복호화하는 구조(KMS 키, 접근 권한 분리, 로그 위생)가 코드에 없다. 선행 보강 없이 저장하면 DB 한 번의 유출이 사용자의 구글 캘린더 접근권 유출로 이어진다.
2. **선행 보강을 마친 뒤에는 "조건부로 가능"** 하다. 봉투 암호화(KMS) + 로그 위생 + 연동 해제 시 구글 revoke + 최소 scope를 지키면 업계에서 통용되는 수준이다. 단 이것은 일반 원칙에 대한 판단이며, 이 서버의 AWS 계정·IAM·백업 구성은 읽지 못했다 (미확인).
3. **그러나 이번 두 목적에는 서버 저장이 필요 없다.** (a)는 사용자가 있는 자리에서 하는 일이고 (b)도 칠하기 화면을 연 사용자가 있는 때에만 필요하다. 오프라인(사용자 부재 중 백그라운드) 접근이 요구되지 않으므로 refresh token의 이점이 없다. **권장안은 O1: 서버는 구글 토큰을 저장도 중계도 하지 않고, 브라우저가 단기 access token으로 freebusy를 직접 호출한다. (a)는 OAuth 없이 "구글 캘린더에 추가" 링크/ICS로 해결한다.** (§6)
4. 확인하지 못한 것: 이 서버가 인터넷에 공개돼 있는지(U-2), 구글 scope의 민감/제한 분류(§3.4), 앞단 구성, IAM 권한, 백업 보관 기간.

---

## 2. 옵션 비교

### 2.1 옵션 정의

| 옵션 | 서버가 하는 일 | 토큰 위치 |
| --- | --- | --- |
| **O1** | 구글 관련 일 없음. 브라우저가 Google Identity Services(GIS) **토큰 모델**로 단기 access token을 받아 구글 API를 직접 호출 | 브라우저 메모리에만. refresh token 없음 |
| **O2** | 인가 코드 흐름으로 코드를 받아 교환하고 **refresh token을 암호화해 DB에 저장**, 필요할 때 access token 발급·API 호출 | 서버 DB(암호문) + 서버 메모리 |
| **O3** | 브라우저가 받은 access token을 **요청마다 서버로 전달**하면 서버가 구글을 호출하고 결과만 반환. 저장 없음 | 요청 중 서버 메모리, 헤더 |

근거: GIS 토큰 모델은 브라우저 전용 앱을 위한 것이며 서버에 사용자별 refresh token을 보관하지 않아도 된다. 대신 access token이 만료되면 사용자 제스처로 다시 요청해야 하고 refresh token이 발급되지 않는다. 인가 코드 모델은 백엔드가 일회용 코드를 토큰으로 교환하며, 오프라인 접근과 장기 refresh token을 지원한다. 구글은 서버가 있는 앱에는 인가 코드 모델을 권장한다 (출처 §9의 [1][2]). 즉 O1은 구글의 "최고 보안 권장"이 아니라 "서버 저장을 피하는 대신 UX를 양보하는 선택"이다.

### 2.2 UX

| | O1 | O2 | O3 |
| --- | --- | --- | --- |
| freebusy 사전 채우기가 매번 로그인 없이 되는가 | **아니오.** 토큰 수명(보통 약 1시간, (미확인: 현행 값)) 후엔 사용자 제스처 필요. 이미 동의했다면 동의 화면 없이 팝업/계정 선택만 나올 수 있으나 실제 체감은 실측 필요 (미확인) | **예.** 서버가 refresh token으로 조용히 갱신 | O1과 같다 (토큰은 여전히 브라우저에서 옴) |
| 칠하기 진입 시 | "내 캘린더에서 불러오기" 버튼을 누르면 1회 팝업 | 로그인 상태면 자동 | O1과 같음 |
| 새 기기·브라우저 | 다시 요청 | 서버 계정이 있으면 불러옴 (회원 기능 필요) | O1과 같음 |
| 서버·계정 필요 | 불필요 | **회원/세션 필요** (토큰을 누구에게 묶을지) | 불필요하나 매 요청 토큰 전달 |

meet의 사용 패턴은 "링크를 열어 몇 분 안에 응답"이다(PRD 기준 링크형 모임, 회원 없음). 사용자가 화면 앞에 있을 때 버튼 한 번이므로 O1의 UX 손실은 작다 (추정, 사용성 테스트 대상). O2의 이점(조용한 갱신)은 **회원 기능이 이미 있을 때** 비로소 의미가 있다.

### 2.3 위협 모델

| 위협 | O1 | O2 | O3 |
| --- | --- | --- | --- |
| DB 유출 | 영향 없음 | **핵심 위험.** refresh token은 장기·오프라인 자격이다. 암호문+KMS면 DB만으론 복호 불가, DB와 KMS 권한이 함께 뚫리면 전부 노출 | 영향 없음 |
| 로그·APM 유출 | 서버 로그에 토큰 없음. 브라우저→구글 직접이므로 서버 로그에 안 남음 | 복호화 후 구글 호출 시 로깅·예외 메시지·덤프에 토큰이 섞일 위험. 헤더 캡처 설정 점검 필요 | **헤더에 access token이 실려 서버 로그/트레이스/프록시 로그에 남을 위험.** 수명이 짧아 피해는 제한적이나 노출면은 O1보다 큼 |
| 서버 침해(RCE 등) | 토큰 없음 | 메모리·KMS 호출 권한으로 모든 사용자 토큰 복호 가능. 한 번에 대량 | 침해 시점의 요청 토큰만 |
| XSS (브라우저) | **주 위험.** 메모리 토큰은 해당 탭 수명 동안 탈취 가능. 완화: 짧은 수명, 최소 scope(freebusy는 읽기 전용·일정 내용 불포함), CSP, 토큰을 localStorage에 쓰지 않음 | refresh token은 브라우저에 없음 (XSS 피해가 작음) | O1과 같음 |
| SSRF·IDOR | 해당 없음 | 사용자 ID로 토큰을 조회하는 API에서 **IDOR**(남의 토큰 사용) 위험. 인가 계층 필수. 서버가 사용자 입력 URL을 구글에 보내지 않으면 SSRF 면은 작음 | 토큰이 요청에 실려 오므로 IDOR 면은 작음. 대신 서버가 "임의 토큰으로 구글을 호출하는 프록시"가 되어 남용(남의 토큰 시험, 한도 소진) 가능 → 레이트 리밋 |
| CSRF·state·PKCE | GIS가 팝업·콜백을 처리. 개발자는 `state` 사용 권장 (미확인: 토큰 모델에서 필수 여부) | 인가 코드 흐름은 **`state` 검증 필수**, PKCE 사용 권장, redirect URI 정확 일치. 서버 세션과 묶어야 함. 현재 서버엔 세션·인증이 없음 | O1과 같음 |
| 토큰 재사용·장기 유효 | access token 약 1시간 | refresh token은 사용자가 철회하거나 구글이 무효화할 때까지 장기 유효. **탈취 시 오래 지속** | O1과 같음 |
| 내부자 | 접근할 것이 없음 | DB 권한자·KMS 권한자·로그 열람자가 대상. 권한 분리와 접근 감사 필요 | 로그 열람자가 단기 토큰을 볼 수 있음 |

### 2.4 폐기·해지

| | O1 | O2 | O3 |
| --- | --- | --- | --- |
| 사용자 연동 해제 | 브라우저 토큰 폐기(`google.accounts.oauth2.revoke`). 서버 작업 없음 | 서버가 구글 revoke 엔드포인트 호출 + 암호문 삭제 + 해제 API·UI 필요 | O1과 같음 |
| 구글 쪽에서 사용자가 철회 | 영향 없음(토큰이 곧 만료) | 다음 갱신 때 `invalid_grant`. 서버가 실패를 처리하고 저장분을 삭제해야 함 | O1과 같음 |
| refresh token 자연 만료 | 해당 없음 | Testing 상태 앱은 7일, 장기 미사용·한도 초과 등으로 무효화될 수 있다. 공식 문서 `oauth2#expiration`에 규칙이 있으나 **이번 세션에서 본문을 직접 확인하지 못했다** (미확인, 포럼 근거만) | 해당 없음 |
| "90일 자동 삭제" 정책과의 정합 | **충돌 없음.** 서버에 구글 데이터가 없음 | **충돌 소지.** meet의 90일 삭제는 모임 단위이고 토큰은 사용자 단위(모임보다 오래 삶). 토큰 수명·보관·삭제 기준을 별도로 정해야 하고, RDS 백업·스냅샷에 암호문이 남는 기간까지 포함해 정의해야 한다 | 충돌 없음 |

### 2.5 한 줄 평가

- **O1**: 서버 변경 없음, 위험은 브라우저 XSS 한 곳으로 수렴, 저장 개인정보 없음. UX는 토큰 만료마다 버튼 한 번.
- **O2**: UX가 가장 매끄럽지만 장기 자격을 보관하는 책임을 진다. 현재 서버는 이를 받칠 준비가 안 됐고, 이점은 회원 기능과 결합될 때에만 의미가 있다.
- **O3**: O1의 UX 한계를 못 줄이면서 서버가 구글 사용자 데이터 처리 경로에 들어와 위험만 늘린다. 서버 측 가공(여러 사람의 바쁜 시간 합산 등)이 꼭 필요한 새 요구가 생기기 전에는 가치가 없다. **비권장.**

---

## 3. scope·정책·개인정보

### 3.1 목적별 필요한 권한

| 목적 | 필요한 것 | 최소안 |
| --- | --- | --- |
| (a) 확정 일정을 캘린더에 추가 | 사용자가 일정을 자기 캘린더에 넣는 동작 | **OAuth 없이** 해결 가능: "구글 캘린더에 추가" 템플릿 링크(`calendar.google.com/calendar/render?action=TEMPLATE&…`)나 `.ics` 다운로드. 템플릿 링크의 공식 문서 근거는 이번에 확인하지 못했다 (미확인, 널리 쓰이는 형식). 사용자가 구글 화면에서 직접 저장하므로 우리 앱은 캘린더 쓰기 권한이 없다 |
| (b) freebusy 사전 채우기 | 사용자 캘린더의 바쁜 시간대 | `calendar.freebusy`("View your availability in your calendars", 구글 scope 표 기준) |

freebusy는 일정 제목·참석자·장소 없이 **바쁜 구간만** 돌려준다 (Freebusy: query 문서 [4]). 일정 읽기(`calendar.events.readonly`)나 전체(`calendar`)보다 좁다. 구글도 전체 읽기/쓰기 scope보다 `calendar.events`, `calendar.events.freebusy`, `calendar.app.created` 같은 좁은 scope를 권장한다 [3].

(a)를 OAuth로 꼭 해야 한다면: `calendar.events`(모든 캘린더의 일정 조회·수정이라 넓음)보다 `calendar.app.created`(앱이 만든 보조 캘린더에만 접근. 단 사용자는 기본 캘린더가 아닌 별도 캘린더에서 일정을 보게 되어 UX가 나쁨)를 비교해야 한다. `calendar.events.owned` 같은 중간 scope의 존재와 분류는 이번에 확인하지 못했다 (미확인). 필요해지면 구글 scope 표에서 재확인한다.

freebusy scope에는 두 이름이 있다: `calendar.freebusy`와 `calendar.events.freebusy`(구글 문서상 둘 다 Freebusy query가 허용). 후자는 "접근 가능한 구글 캘린더들의 가용성" 설명이다 [3][4]. **조회 대상을 `primary` 한 개로 고정**하고 `calendar.freebusy`를 쓰는 안을 권장한다. 어느 쪽이든 두 scope의 정확한 차이는 구글 문서로 한 번 더 확인한다 (미확인).

### 3.2 구글 정책

- **Google API Services User Data Policy**: 구글 사용자 데이터는 공개한 개인정보처리방침 범위 안에서만 쓰고, **Limited Use** 요건(요청한 기능 제공·개선 외 사용 금지, 광고 금지, 사람의 열람 제한 등)이 원시 데이터뿐 아니라 집계·익명화·파생 데이터에도 적용된다. 전송·저장 중 보호가 요구된다 [5]. **이 요건은 O1에서도 적용된다**(우리 앱이 구글 데이터를 받는 주체이므로). 저장 여부가 아니라 "접근·사용"에 걸린다.
- **앱 검증**: 민감(sensitive) scope는 구글 검토와 동의 화면의 민감 표시가 필요하고, 제한(restricted) scope는 추가로 보안 평가(CASA, 12개월마다 재평가)와 수 주의 검증이 필요하다. 서버를 통해 제한 데이터에 접근하는 앱에 이 평가가 요구된다 [5][6].
- **캘린더 scope의 분류**: 이번 검색에서 구글 공식 표로 `calendar.freebusy`·`calendar.events.freebusy`가 "민감"인지 "제한"인지 **확인하지 못했다** (미확인). 제3자 자료 사이에서도 엇갈린다. 판정 방법: 구글 Cloud Console의 OAuth 동의 화면(Data Access)에서 scope를 추가하면 민감/제한 표시가 나온다. 구현 착수 전에 이 한 번의 확인이 필요하다 (U-24). 일반적으로 캘린더 scope가 Gmail·Drive 같은 제한 분류인지는 확인하지 못했으므로 단정하지 않는다.
- 검증 전(Testing 상태·미검증 앱)에는 테스트 사용자 수 제한과 경고 화면이 있고, Testing 상태에서는 refresh token이 7일에 만료된다는 포럼 보고가 있다 (미확인: 공식 문서 직접 확인 못함). 일반 사용자에게 열려면 검증을 거쳐야 한다 (추정).

### 3.3 개인정보보호법 관점 (법률 검토 필요)

법률 해석은 하지 않는다. 설계상 저장 항목을 비교하면:

| 항목 | O1 | O2 | O3 |
| --- | --- | --- | --- |
| 서버 저장 | 없음 | 구글 계정 식별자(sub), 이메일(선택), 암호화된 refresh token, 부여 scope, 연동 시각 | 없음 (로그 잔존분 제외) |
| 서버로 가는 구글 데이터 | 없음(freebusy는 브라우저 안에서만 쓰고 서버로 안 보냄) | 서버가 freebusy 결과를 받아 처리 | 요청 중 처리 |
| 개인정보 처리 관점 | 우리 서버는 구글 사용자 데이터를 처리하지 않음. 그래도 구글 정책상 앱의 개인정보처리방침에는 접근하는 구글 데이터를 밝혀야 함 | 계정 식별자·토큰은 개인정보 또는 이에 준하는 자격정보로 볼 가능성이 크다 (추정). 수집·이용 동의, 보유·파기, 안전성 확보조치(암호화·접근통제·접속기록)가 걸린다 → 법률 검토 필요 | 서버 처리 위탁/경유에 해당하는지 검토 필요 |

기획 PRD의 "회원 없음·저장 항목 한정(SC-09)·90일 자동 삭제(D-3, 법률 검토 전 잠정값)" 전제가 O2/회원 기능에서는 바뀐다. 어떤 옵션이든 기획·법률이 D-3과 함께 정해야 한다.

---

## 4. 현재 서버 상태 점검 (코드·설정 근거)

기준: `origin/main` 18d08a8의 worktree. 모두 (확인)이며 파일을 병기한다. 이전 문서의 (미확인)을 정정한 곳은 **정정**으로 표시.

| # | 항목 | 확인 내용 | 토큰 저장(O2)에 대한 의미 |
| --- | --- | --- | --- |
| S-1 | Spring Security 없음 | 전체 `*.kts`·`gradle/libs.versions.toml`에 `spring-boot-starter-security` 없음. `build.gradle.kts:95`의 `eunoia.security`만 있음. `infrastructure/.../config/aws/SecurityConfiguration.kt`는 이름과 달리 **AWS Secrets Manager 클라이언트 빈**일 뿐 (인증 설정 아님) | 필터 체인·세션·CSRF·인가가 전혀 없다. 토큰을 사용자에 묶을 수단이 없다 |
| S-2 | GraphQL이 인증 없이 **쓰기(Mutation)** 를 노출 | `api/src/main/resources/schema/**`에 texhol(`createStore`, `createPlayer`, `createReservation`, `cancelReservation`, `updateGameSessionStatus`, `addReBuy` …)·moyemap(`createReview`, `submitVenue`) mutation이 있고, 소스 내 인증·권한 코드 없음. 서버의 공개 여부는 (미확인, U-2) | 공개라면 이미 쓰기가 열려 있다. 같은 프로세스에 토큰을 두면 이 면의 침해가 토큰 침해로 직결 |
| S-3 | GraphQL 도구 노출 설정 | 소스·yaml에 `graphiql`·introspection 관련 설정 없음(검색 결과 0건). 실제 기본 동작은 DGS/Spring GraphQL 버전별 기본값에 따르며 (미확인) | 스키마 노출 여부를 실행해 확인해야 한다 |
| S-4 | actuator·Swagger | `api/build.gradle.kts`에 `starter-actuator`, `springdoc-openapi-starter-webmvc-ui` 있음. `management.*` 설정 없음(검색 0건) → 노출 범위는 Spring Boot 기본값(웹에는 소수 엔드포인트만). Swagger UI(`/swagger-ui`)는 설정 없이 켜짐 (springdoc 기본, 추정) | 노출 경로를 배포 앞단에서 차단하는 것이 meet 설계 P1 전제와 동일 |
| S-5 | OpenTelemetry·Prometheus **정정** | 이전 문서: "미확인". 이번 확인: `libs.versions.toml`·모든 `*.kts`·`application.yaml`에 opentelemetry·micrometer-prometheus 의존/설정 **없음**(검색 0건). `CLAUDE.md`·`CONTEXT.md`의 "OpenTelemetry 계측"은 코드 근거가 없다. jib 설정에 `-javaagent` 없음. 남는 미확인: 배포 환경이 에이전트를 외부에서 붙이는지 | 코드 상으로 헤더 캡처 구성은 없다. 외부 에이전트(Java agent, APM 사이드카)가 붙는지는 인프라 확인 필요 |
| S-6 | 로그 | `application.yaml`: `logging.level.root: INFO`, `spring.jpa.show-sql: true`(프로필 구분 없음, `application-prod.yaml`은 **0바이트**). SQL 문은 stdout에 찍히나 바인드 값은 Hibernate 기본 수준에선 안 찍힘 (추정: 해당 로거를 TRACE로 올리면 찍힘). 요청 로깅 필터는 소스에 없음. `eunoia-spring-web`이 필터를 가지는지는 jar를 로컬에서 찾지 못해 (미확인) | 토큰 컬럼이 SQL 로그에 값으로 찍히지 않도록 TRACE 금지·점검 필요. `@ToString`/예외 메시지에 토큰이 들어가지 않게 해야 함 |
| S-7 | 시크릿 관리 | DB 자격 증명은 AWS Secrets Manager(`prod/texhol-db-credentials`, `prod/moyemap-db-credentials`)에서 `SecretRegistry`로 읽는다 (`texhol/config/DataSourceConfig.kt`, `moyemap/.../DataSourceConfig.kt`). 암호는 로그에 `*`로 가려 찍는다. 좋은 점: 자격 증명이 코드·yaml에 없다. 나쁜 점: **secret-id가 기본 `application.yaml`에 `prod/…`로 고정**, 프로필별 override가 없다(prod yaml 비어 있음) → dev/stg도 prod 시크릿을 가리킬 수 있다 (환경별 주입이 있는지는 배포 설정 밖이라 (미확인)) | 앱 시크릿(OAuth client secret 등)도 같은 방식으로 둘 수 있다. 환경 분리가 선행 과제 |
| S-8 | KMS·암호화 구성 | `libs.versions.toml`에 `aws-sdk-kotlin-kms-jvm` 항목은 있으나 **어느 모듈도 쓰지 않는다**(`*.kts` 참조 없음). 과거에 `EmailCryptoConverter`(AES)가 `util` 모듈에 있었고 `aa1123c`에서 eunoia의 `AESCrypto`로 옮겼다는 커밋이 있으나, 현재 `main`엔 암호화 컨버터가 없다(`AttributeConverter`는 `VenueTagsConverter` 하나, JSON용). eunoia jar 내용은 (미확인) | 봉투 암호화(KMS 데이터 키)를 새로 구현해야 한다. 고정 AES 키를 yaml/Secrets에 두는 방식은 KMS 대비 약하다 |
| S-9 | DB 연결 | JDBC URL이 `jdbc:mysql://host:port/db` 형태로 TLS 옵션 없음 (`DataSourceConfig.kt`의 `createHikariDataSource`). 호스트 `132.226.227.63`이 `application.yaml`에 하드코딩. 이 주소가 공인 주소인지, DB 앞 보안그룹 범위는 (미확인). MySQL Connector/J의 `sslMode` 기본값과 서버 TLS 설정은 (미확인) | 토큰 암호문과 DB 자격 증명이 구간 암호화 없이 오갈 수 있다면 DB 트래픽 도청 위험. `sslMode=VERIFY_IDENTITY` 요구 검토 |
| S-10 | CORS·세션·CSRF | CORS 설정 없음(검색 0건). 세션·쿠키 인증 없음 | 브라우저 직접 호출 API를 열려면 CORS 신규 설계(meet 설계 §1.7). 쿠키 세션을 쓰면 CSRF 방어 필요 |
| S-11 | 레이트 리밋 | 없음 (meet 설계 §1.11) | O3·로그인 엔드포인트의 남용 방지 수단 없음 |
| S-12 | WebSocket 의존 | `api/build.gradle.kts`에 `spring-boot-starter-websocket` 있으나 `@Controller`·WebSocket 설정은 소스에 없음 | 미사용 의존. 공격면 정리 대상 |
| S-13 | 테스트 | 인증·암호화·로그 위생 테스트 없음 (해당 코드 자체가 없음) | 구현 시 새로 작성 |
| S-14 | IAM·백업·감사 | 서버 실행 역할의 Secrets/KMS 권한, RDS 자동 백업 보관 기간, CloudTrail은 레포 밖 (미확인) | 토큰 암호문이 백업에 남는 기간이 "삭제" 문구와 맞아야 함 |

**O1을 택하면 위 목록 중 S-1~S-14 어느 것도 이번 기능의 선행조건이 아니다.** (기존 서버의 약점은 meet 구조 결정(U-1/U-2)의 문제로 남는다.) O2를 택할 때만 S-1, S-6, S-7, S-8, S-9, S-10, S-11, S-14가 선행조건이다.

---

## 5. O2를 택한다면 필요한 구성 (참고)

권장안은 O1이므로 개요만 둔다. 구현 코드는 쓰지 않는다.

1. **회원/세션 계층**: Spring Security, 세션 또는 JWT 정책, 사용자 ID에 토큰을 묶는 규칙, 모든 토큰 사용 경로의 소유자 검증(IDOR 방지).
2. **인가 코드 흐름**: 서버 측 교환, `state`(세션 결합)·PKCE, redirect URI 정확 일치, client secret은 Secrets Manager.
3. **봉투 암호화**: KMS 키 1개(키 정책에서 앱 역할만 `GenerateDataKey`/`Decrypt`), 행마다 데이터 키로 AES-GCM 암호화, 암호문 + 암호화된 데이터 키 + 키 ID 저장. 암호화 컨텍스트(사용자 ID)로 다른 행 복호화 차단. 평문은 메모리에서만, 로그·`toString`·예외·덤프에서 제외.
4. **조회·접근 통제**: 토큰 테이블 전용 DB 권한, 운영자 직접 조회 금지, 접근 감사(CloudTrail KMS 호출).
5. **폐기**: 연동 해제 API → 구글 revoke 호출 → 암호문 삭제(실패 시 재시도 큐). `invalid_grant` 감지 시 삭제. 사용자 삭제·회원 탈퇴 시 연쇄 삭제. 백업 보관 기간 기록.
6. **로그 위생**: 토큰·인가 코드·`Authorization` 헤더를 마스킹하는 필터, 요청/응답 본문 로깅 금지, APM 헤더 캡처 설정 점검.
7. **키 회전**: KMS 자동 회전 + 재암호화 절차.
8. **구글 정책 문서**: 개인정보처리방침에 구글 데이터 사용 명시, Limited Use 준수 진술, (제한 scope라면) CASA.

---

## 6. 권장안과 구현 순서

### 6.1 권장안: **O1 (서버 저장·중계 없음) + (a)는 OAuth 없는 링크/ICS**

이유:

1. 두 목적이 모두 사용자가 화면 앞에 있을 때 일어난다. 서버 refresh token의 유일한 이점(부재 중 접근)이 필요 없다.
2. 서버에 구글 자격이 없으면 DB 유출·로그 유출·내부자 위험이 구조적으로 사라진다. 현재 서버는 인증·암호화·로그 위생이 비어 있어 O2의 선행 투자가 크다.
3. (a)를 OAuth 없이 하면 캘린더 쓰기 권한 자체가 필요 없다. 요청 scope는 `calendar.freebusy` 하나로 줄고, 앱 검증 범위·사용자 동의 부담도 최소가 된다.
4. 기획이 비교 중인 "구글 연동만 vs 회원 기능"과 독립적이다. 나중에 회원 기능이 생기면 그때 O2로 올릴 수 있고, O1은 그 길을 막지 않는다. 반대로 O2를 먼저 만들고 되돌리긴 어렵다 (저장된 토큰·약속한 보유 정책).
5. 비용: 토큰 만료 시 버튼 한 번, 새 기기마다 재요청. 사용성 테스트로 허용 가능한지 확인한다 (추정으로 허용 가능).

O1의 잔여 위험과 대응:

- XSS로 메모리 토큰 탈취 → 엄격한 CSP, 토큰을 저장소(local/session storage·쿠키)에 쓰지 않음, freebusy는 읽기 전용·내용 없음. 이것은 프론트 책임이므로 프론트에 요청한다.
- freebusy 결과를 **서버로 보내지 않는다**. 브라우저에서 칠하기 격자로 변환해 사용자가 확인한 "가능한 시간"만 기존 `PUT responses`로 전송한다 (서버 계약 변경 없음, 서버는 출처(구글 연동 여부)를 알 필요 없음. `source`와 같은 계측이 필요하면 별도 결정).
- 사용자가 동의 화면에서 거절·철회 → 수동 칠하기로 폴백.

### 6.2 Phase 2 단계 제안

| 단계 | 내용 | 담당 | 서버 변경 |
| --- | --- | --- | --- |
| G-0 | 사용자 결정(§7) + 구글 Cloud 프로젝트·OAuth 동의 화면 설정, `calendar.freebusy`의 분류(민감/제한) 확인, 개인정보처리방침 초안 | 사용자·기획 | 없음 |
| G-1 | (a) 확정 후 "구글 캘린더에 추가"(템플릿 링크) + `.ics` 다운로드. 로그인 불필요 | 프론트(+디자인) | 없음. 확정 정보로 링크를 만들 수 있게 `GET /meets/{id}`가 시간대·확정 구간을 이미 제공(meet 설계 기준) |
| G-2 | (b) GIS 토큰 모델로 `calendar.freebusy` 요청 → `freebusy.query`(`primary`) → 칠하기 격자에 미리 채우기(사용자 확인 후 반영), 연동 해제(revoke) 버튼 | 프론트 | 없음 |
| G-3 | 사용성 테스트: 재요청 빈도·팝업 차단·거절 시 폴백, 접근성 | 디자인·QA | 없음 |
| G-4 | 앱 검증 제출(분류에 따라 민감/제한 절차), 방침 문서 공개 | 사용자 | 없음 |
| G-5 (조건부) | 회원 기능이 결정되고 오프라인 접근이 요구될 때만 O2 | 백엔드 | §5 전체, 선행 S-항목 |

백엔드의 역할: 위 단계에서는 계약·서버 변경이 없다. **서버가 해야 할 일은 "구글 토큰을 받지 않도록" 유지하는 것**이다 — 요청·응답·로그에 `Authorization`/구글 토큰이 오지 않는지 meet 구현 시 로그 위생 테스트에 포함한다. 서버에 CORS·CSP 요구가 생기면 meet 설계 §1.7과 함께 처리한다.

### 6.3 구현 시 테스트 요구

O1(서버 변경 없음)에서는 서버 테스트 추가가 없고, 아래는 프론트·QA 요구다.

- 프론트: 토큰 만료·팝업 차단·거절·철회 시나리오, 토큰이 저장소·URL·로그·에러 리포트·네트워크 요청(우리 서버)에 나가지 않는 것을 자동 테스트로 확인(우리 오리진으로 가는 요청 본문·헤더에 구글 토큰·freebusy 원본이 없음).
- 프론트: freebusy → 격자 변환(시간대·종일·자정 경계·30분 단위 반올림) 단위 테스트, 사용자가 확인 전에는 서버로 전송되지 않음.
- QA: 동의 화면 문구와 실제 요청 scope 일치(`calendar.freebusy`만 요청), 연동 해제 후 토큰 무효화(revoke) 확인.

O2를 택하는 경우 서버 테스트 요구(참고):

- 암호화 라운드트립과 **다른 암호화 컨텍스트로 복호화 실패**, 키 ID 회전 후 복호.
- 소유자 아닌 사용자의 토큰 접근 → 403(IDOR 테스트).
- `state` 불일치·재사용 코드·잘못된 redirect URI 거부.
- 연동 해제: 구글 revoke 실패 시 재시도, `invalid_grant` 시 행 삭제.
- 로그 위생: 예외·`toString`·요청 로그에 토큰/코드 문자열이 나타나지 않는 테스트(고정 센티널 값으로 검색), SQL 바인드 로그 비활성 확인.
- 통합 테스트(Testcontainers MySQL, meet 설계 §4.3과 같은 사유): DB 덤프에 평문 토큰 부재 확인.

---

## 7. 사용자 결정이 필요한 항목

번호는 meet 설계(U-1~U-14)와 겹치지 않게 U-20번대로 둔다.

| # | 결정 | 권장 | 비고 |
| --- | --- | --- | --- |
| U-20 | 구글 토큰 처리 방식: O1(저장·중계 없음) / O2(서버 저장) / O3(중계) | **O1** | 이 문서의 결론. 회원 기능 결정(기획 비교 중)과 함께 확정 |
| U-21 | (a)를 OAuth 없는 "캘린더에 추가" 링크/ICS로 할지, 구글 캘린더에 앱이 직접 쓰는 방식(`calendar.events` 등)으로 할지 | 링크/ICS | 직접 쓰기는 scope가 넓고 검증 부담이 커짐 |
| U-22 | 토큰 만료마다 재요청하는 UX(O1)를 허용할지 | 허용, 사용성 테스트로 확인 | 허용 못 하면 회원 기능+O2를 함께 검토 |
| U-23 | O2를 택할 경우: 회원 기능 범위, 토큰 보유 기간·삭제 기준(90일 정책·백업과의 정합), KMS·IAM 구성 담당 | — | 법률 검토 필요 (D-3과 함께) |
| U-24 | 구글 Cloud 프로젝트 소유자와 동의 화면 설정, `calendar.freebusy`가 민감/제한 중 무엇인지 콘솔 확인, 검증 제출 담당 | 사용자가 콘솔에서 확인 | 이 문서는 분류를 확인하지 못했다 |
| U-25 | 개인정보처리방침·구글 Limited Use 진술 작성 주체와 법률 검토 | — | 법률 검토 필요 |
| U-2 (재게) | 현재 서버의 공개 여부·앞단 구성 | meet 설계 §6 참조 | O1에서는 이 항목이 구글 기능을 막지 않는다 |

---

## 8. 기획(planner-p2)에 전달할 요점

- "구글 연동만"은 서버 저장 없이 가능하다. 서버에 토큰을 두는 순간 "회원 기능과 동급의 책임(보유·파기·보안조치)"이 생긴다. 따라서 회원 비교는 **"오프라인 접근/기기 간 연동이 필요한가"** 라는 질문으로 정리할 수 있다.
- 두 목적(캘린더 추가, 바쁜 시간 채우기)은 사용자가 있는 때에만 필요하므로 오프라인 접근 요구가 없다.
- 캘린더 추가는 OAuth 없이 가능하다. 구글 권한은 freebusy 읽기 하나만 요청하는 안을 권장한다.
- 토큰이 서버에 없으면 "90일 자동 삭제"·SC-09("저장 항목 한정") 전제가 그대로 유지된다. 서버에 구글 계정 정보를 저장하면 D-3(법률 검토)이 다시 필요하다.
- UX 비용: 토큰 만료(약 1시간 추정)마다 버튼 한 번. 사용성 테스트 항목으로 올릴 것.

---

## 9. 출처

모두 이번 세션에서 검색으로 얻은 요약을 근거로 하며, 본문 전체를 직접 읽지 못한 항목은 위에서 (미확인)으로 표시했다.

1. Google Identity Services — Choose a user authorization model: https://developers.google.com/identity/oauth2/web/guides/choose-authorization-model
2. Google Identity Services — Use the token model / Use the code model: https://developers.google.com/identity/oauth2/web/guides/use-token-model , https://developers.google.com/identity/oauth2/web/guides/use-code-model
3. Choose Google Calendar API scopes: https://developers.google.com/workspace/calendar/api/auth
4. Freebusy: query: https://developers.google.com/workspace/calendar/api/v3/reference/freebusy/query
5. Google API Services User Data Policy: https://developers.google.com/terms/api-services-user-data-policy
6. Restricted scope verification: https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification
7. OAuth 2.0 Scopes for Google APIs (분류 표, 직접 확인 못함): https://developers.google.com/identity/protocols/oauth2/scopes
8. Using OAuth 2.0 to Access Google APIs (토큰 만료 규칙, 직접 확인 못함): https://developers.google.com/identity/protocols/oauth2

### 확인하지 못한 것 (요약)

- 캘린더 scope(`calendar.freebusy`, `calendar.events.freebusy`, `calendar.events`, `calendar.app.created`)의 민감/제한 분류
- refresh token 만료 규칙의 공식 본문, GIS 토큰 모델에서 `state` 필수 여부, access token 현행 수명
- 구글 캘린더 템플릿 링크의 공식 문서 근거
- 서버 공개 여부, 앞단 구성, IAM, 백업 보관 기간, DB TLS, eunoia jar 내용, GraphQL 도구 노출 실제 동작
- 법률 해석(개인정보보호법)
