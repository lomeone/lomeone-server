# 로미원 meet(약속) 백엔드 설계안

- 상태: **초안 (사용자 검토 대기)** — 구현 코드 없음. 구조 결정(§3)은 사용자 몫.
- 작성: 백엔드 에이전트, 2026-12-12
- 범위: 로미원 1단계 "약속"(링크형 모임 일정 조율)의 서버. 계약 검토, 구조 옵션 비교, 도메인·저장소·배치 설계, 구현 순서.

## 0. 근거 자료와 확인 수준

| 표기 | 의미 |
| --- | --- |
| (확인) | 파일을 직접 읽어 확인한 사실. 근거 파일 병기 |
| (추정) | 읽은 근거로부터의 추론 또는 내가 계산한 값. 가정 명시 |
| (미확인) | 확인하지 못함. 사용자 또는 다른 역할 확인 필요 |

읽은 자료:

- 이 레포 (`origin/main` 기준 worktree): `CLAUDE.md`, `CONTEXT.md`, `README.md`, `AGENTS.md`, `ENTITY_DIAGRAM.md`, `settings.gradle.kts`, `api/src/main/resources/application.yaml`, `infrastructure/.../moyemap/config/DataSourceConfig.kt`, `domain/.../moyemap/**`, `.github/workflows/`
- 프론트 `lomeone` `origin/main`: `packages/api/openapi.yaml` (v0.1-draft, 440줄), `docs/develop/BACKEND-REQUESTS.md`, `docs/develop/DECISIONS.md` (DEV-5~16)
- 기획 `lomeone-prd` (v1.4, PR #2 머지분): `lomeone-00-service-master-prd.md`(LM-PRD-00) §9.2, §10.3, F-01~F-05, F-20, SC-09~12, D-3, R-01-9 / `lomeone-01-mvp-web-design-prd.md`(LM-PRD-01) §8.8, §10.2
- 디자인 `lomeone-design/QUESTIONS.md` Q-31

이하 `openapi.yaml`은 위 v0.1 초안을 뜻한다. `documentation/`에는 지금까지 `release-notes/*.txt`만 있어 설계 문서의 기존 관례는 없다 (확인). 제품 문서는 루트의 `TEXHOL.md`, `MOYEMAP.md`처럼 제품명 대문자 파일이다. 이 문서는 지시에 따라 `documentation/`에 두고, 구현 단계에서 PRD 성격 내용은 루트 `MEET.md`로 옮길지 사용자가 정하면 된다.

---

## 1. 계약(openapi.yaml) 검토

심각도: **B** = 구현 전 계약 수정 필요(막힘), **R** = 수정 권장, **N** = 명확화/참고.

### 1.1 요약표

| # | 항목 | 심각도 | 한 줄 요지 | 권장 수정 |
| --- | --- | --- | --- | --- |
| C-1 | 슬롯 인덱스가 모임 수정 시 의미가 바뀜 | **B** | `cell = dateIndex*slotsPerDay+slotIndex`는 날짜 추가·시간 넓히기(R-01-9)로 기존 응답의 해석이 깨진다 | 저장은 절대 키, 전송은 인덱스 유지 + `layoutRev` 도입 (§1.2) |
| C-2 | 모임 수정 API가 계약에 없음 | **B** | PRD R-01-9, Q-31이 요구하나 `PATCH /meets/{id}` 없음 | 경로·본문·오류 코드 추가 (§1.9) |
| C-3 | 100명 상한(R-03-10)의 오류 코드 없음 | **B** | 서버 강제 요구인데 `Problem.code`에 없음 | `meet_full`(409) 추가 |
| C-4 | 410/404 구분은 삭제 후 묘비 없이는 불가 | **B** | 만료·삭제 후 행을 지우면 "없는 ID"와 구분 불가 | 묘비(tombstone) 테이블 + 보관 정책 (§1.6, 사용자 결정) |
| C-5 | `Mode` 3종이 "날짜/요일 × 시간/종일" 2×2를 못 표현 | R | 요일+종일 조합 가능 여부 불명 | 기획에 확인 요청 (§1.10) |
| C-6 | 슬롯 배열 검증 규칙 미정의 | R | 범위·정렬·중복·yes/maybe 교집합·모드별 허용 | 서버 검증 규칙 명문화 (§1.2) |
| C-7 | 응답자 토큰 형식 미정의, 약한 토큰 | R | `responderToken` 스키마에 pattern 없음, 클라이언트 생성 | pattern 명시, 길이 하한, 약점 수용 근거 기록 (§1.3) |
| C-8 | 이름 중복 판정 기준 미정의 | R | 대소문자·공백·유니코드 정규화, 개명 허용 여부 | 정규화 규칙 + 개명 정책 (§1.4) |
| C-9 | DELETE 멱등성 불일치 | R | `deleteMeet` 재시도는 410, `deleteResponse`는 204 | 총무 키 일치 시 재삭제도 204 (§1.6) |
| C-10 | 확정 PUT 멱등과 `previous` 갱신 규칙 | R | 같은 값 재PUT이 `previous`를 덮어쓰면 안 됨 | 규칙 명시 (§1.5) |
| C-11 | ETag가 `viewer`·시간 경과 상태를 반영해야 함 | R | 같은 URL이 헤더에 따라 다른 본문, 마감/만료는 쓰기 없이 변함 | ETag 구성·`Vary`·CORS 노출 (§1.7) |
| C-12 | `ResponseList.updatedAt`으로는 삭제를 감지 못함 | R | 삭제하면 max(updatedAt)이 줄거나 그대로 | 리비전 카운터 기반 ETag (§1.7) |
| C-13 | 공개 요약: 설명과 스키마 불일치, 레이트 리밋 충돌 | R | "제목·응답 수·상태·확정 슬롯만"이라면서 날짜·시간대 포함. Next 서버 IP가 한도에 걸림 | 필드 정리, 내부 호출 처리 (§1.8) |
| C-14 | Q-31 `lockedDates` 미반영 | R | 요일 모드용 필드 없음, 계산 규칙 미정 | `lockedDates` + `lockedWeekdays` (§1.9) |
| C-15 | 404/400 응답 누락 | R | 응답 목록·PUT·확정 등에 404 없음, 잘못된 JSON용 400 없음 | 전 경로에 404, 본문 파싱 오류 400 추가 |
| C-16 | 시각 표기와 `AuditEntity` | N | 서버 `AuditEntity`는 `LocalDateTime` (확인) | 모임 엔티티는 UTC `Instant` (§4.2) |
| C-17 | 생성 POST 재시도로 총무 키 유실 | N | 응답을 못 받으면 키 영구 유실, 고아 모임은 만료로 정리 | `Idempotency-Key`는 선택(P2). 사용자 결정 목록에 기재 |

### 1.2 슬롯 전송 포맷 (C-1, C-6) — 가장 중요

**결함 (확인: `openapi.yaml` 헤더 설명, PRD R-01-9)**
`cell = dateIndex * slotsPerDay + slotIndex`에서 `dateIndex`는 `dates[]` 배열 순번, `slotsPerDay`는 `(timeEnd-timeStart)/slotMinutes`다. R-01-9는 응답이 1명 이상이어도 날짜 추가, 시간 범위 넓히기를 허용한다.

- 날짜가 중간에 추가되면(`dates`는 오름차순) 이후 날짜의 `dateIndex`가 밀린다.
- `timeStart`를 앞으로 당기거나 `timeEnd`를 늘리면 `slotsPerDay`가 바뀌어 **모든** 셀의 의미가 바뀐다.
- 요일 모드도 `weekdays[]` 순번이 기준이라 요일 추가 시 같은 문제가 생긴다.
- 클라이언트가 이전 레이아웃으로 계산한 PUT이 수정 직후 도착하면 **오류 없이 엉뚱한 칸에 저장**된다 (조용한 데이터 오염).

**권장 (DEV-14의 인덱스 포맷을 유지하는 최소 변경)**

1. **서버 저장은 절대 키**: `(dayKey, slotOfDay)`. `dayKey`는 ISO 날짜(`2026-12-25`) 또는 요일 코드(`wed`), `slotOfDay = 자정 기준 분 / 30` (0~47). 모임의 `timeStart`와 무관하므로 시간 넓히기에 영향받지 않는다.
2. **전송은 현재 레이아웃 기준 인덱스로 유지**한다. 서버가 읽을 때(`GET responses`)와 쓸 때(`PUT`) 모임의 현재 레이아웃으로 변환한다. 응답 최대 100개 × 셀 수십~수백 개 변환은 비용이 작다 (추정).
3. `Meet`**과 `ResponseList` 양쪽에** 정수 **`layoutRev`** 를 추가한다 (날짜/요일/시간 범위가 바뀔 때만 증가). `PutResponseRequest`와 `Confirmation` PUT에 `layoutRev`를 **필수**로 넣는다. 불일치하면 `409 layout_changed`(새 코드)와 최신 `Meet`을 돌려준다. 클라이언트는 최신 레이아웃으로 인덱스를 재계산해 재시도한다. **계약 규칙: 클라이언트는 `Meet.layoutRev`와 `ResponseList.layoutRev`가 같은 쌍의 데이터만 함께 사용한다.** 다르면 오래된 쪽을 다시 조회한다 (rev가 ETag 안에만 있으면 클라이언트가 비교할 수 없어, 옛 인덱스에 새 rev를 붙여 PUT하는 오염이 생긴다. 그래서 본문 필드로 노출).
4. 대안(더 큰 변경): 전송도 절대 키로 바꾼다 (`{"2026-12-25": {"yes": [18,19]}}` 또는 요일별 48비트 마스크). 레이스가 구조적으로 사라지지만 DEV-14 변경이라 새 DEV가 필요하다. 이 안은 사용자 결정 항목에 올린다.

**검증 규칙 (서버가 강제, 위반 시 422 `validation_failed` + `errors[].field`)**

- 값 범위: `0 <= cell < dayCount * slotsPerDay`. `dayCount`는 `datetime`/`date_only`에서 `dates.length`, `weekday`에서 `weekdays.length`. `date_only`는 `slotsPerDay=1`.
- 정렬·유일: 요청이 이미 오름차순, 중복 없음이어야 한다 (정렬을 서버가 고쳐주지 않는다. 계약이 "정렬된 고유 배열"이므로).
- `yes ∩ maybe = ∅`. `maybe`는 `date_only`에서만 허용 (스키마 설명대로). 다른 모드에 `maybe`가 오면 422.
- 배열 길이 상한은 `dateCount*slotsPerDay` 이하. 요청 본문 크기 상한(예: 64KB)을 둔다.
- 빈 `yes`는 허용 (R-03 "가능한 시간이 없어요").

**페이로드 크기 (추정)**: 최대 31일 × 48칸 = 1,488칸. 전부 칠한 응답 100개를 정수 배열 JSON으로 보내면 칸당 약 5바이트 → 약 740KB가 상한이다. 일반 사용(기본 09:00~22:00 = 26칸, 응답 7명)에서는 수 KB다. 비트맵(base64)이면 상한이 약 20KB다. 폴링마다 ETag/304로 본문을 생략하므로 인덱스 배열 유지는 수용 가능하나, 큰 모임 대비로 `Accept-Encoding: gzip` 활성화를 권장한다. 비트맵 전환은 C-1의 대안과 함께 사용자 결정 항목으로 둔다.

**확정 `Confirmation.cells`의 모호함**: "연속 구간 가능"이 불연속 여러 구간 허용인지 불명이다. PRD R-05는 단일 시간을 확정한다. 권장: `datetime`/`weekday`는 **하루 안의 연속 셀 1구간**만 허용, `date_only`는 날짜 인덱스 1개 + 선택 `startTime/endTime`. `datetime`에 `startTime/endTime`이 오면 422. 허용 조합표를 계약에 넣는다.

### 1.3 응답자 토큰·총무 키 해시 저장 (C-7)

- **총무 키**: 서버가 `SecureRandom`으로 22자 base62(약 131비트, 추정: 22·log2(62))를 생성한다. 엔트로피가 충분하므로 bcrypt 같은 느린 해시가 필요 없다. **SHA-256(binary 32)** 저장 + 상수 시간 비교를 권장한다. 느린 해시는 `GET /meets/{id}`(폴링)마다 `X-Admin-Key`를 검증하는 경로에서 CPU를 낭비한다. 선택: 서버 비밀(pepper, Secrets Manager — 기존 `SecretRegistry` 패턴, 확인)을 섞은 HMAC-SHA-256으로 DB 유출 시 사전 공격 여지를 더 줄인다.
- **응답자 토큰**: 클라이언트 생성(DEV-14). 서버는 엔트로피를 통제할 수 없다. 대응: (a) 보안 스킴에 `pattern: ^[0-9A-Za-z]{22}$`를 명시한다 (현재 `responderToken`에는 pattern이 없고 `AdminKeyOptional`에만 있음, 확인). (b) 약한 토큰 선택의 영향은 **본인 응답 하나**를 타인이 덮어쓸 수 있다는 것에 한정되므로 수용한다고 기록한다. (c) 첫 PUT이 `(meetId, responderId)`에 토큰 해시를 묶는다. 이후 다른 토큰은 403.
- `Response.id`(UUID)는 목록 응답으로 공개된다 (R-04-7). 토큰 없이는 쓸 수 없으므로 문제없다. `responderId`는 모임 범위에서만 유일하면 된다.
- **로그 위생(중요)**: `X-Admin-Key`, `X-Responder-Token`은 어떤 로그·트레이스에도 남기지 않는다. `CLAUDE.md`는 OpenTelemetry 계측을 적고 있으나 `libs.versions.toml`·`build.gradle.kts`·`application.yaml`에서 OTel 의존이나 에이전트 설정은 찾지 못했다 (미확인: 실제 활성 여부, 헤더 캡처 설정). 켜질 가능성에 대비해 구현 시 점검 항목이다. 접근 로그는 쿼리스트링에 비밀을 넣지 않으므로(헤더 전송) 경로의 `meetId`만 남는다.
- 계약에 키 재발급·분실 복구 API는 없다. 유실 시 복구 불가가 의도된 동작인지 기획 확인 후 계약에 명시한다 (PRD에서 복구 요구를 찾지 못함, 추정).

### 1.4 이름 점유와 동시성 (C-8, C-3)

- **정규화 키 `name_key`**: NFC 정규화 → 앞뒤 공백 제거 → 연속 공백 1칸 → 소문자(`lowercase(Locale.ROOT)`). 길이 1~20은 UTF-16 길이가 아니라 **코드 포인트 수**로 센다 (이모지 때문). 제어 문자·제로폭 문자·양방향 제어 문자는 거부한다 (이름이 공개 표시되고 OG에도 쓰일 수 있음, 추정).
- **유일성은 DB가 강제**: `UNIQUE (meet_id, name_key)`. 동시 PUT의 경합은 앱 레벨 선검사로 막을 수 없으므로 M-4는 모임 행 락 안에서 먼저 검사해 `409 name_taken`을 돌려주고 유니크 제약은 안전망으로만 둔다(§5.3) (README §9: 원시 DB 예외가 아니라 도메인 예외, 확인). MySQL 기본 collation의 대소문자·악센트 처리에 의존하지 않기 위해 `name_key`를 **앱이 정규화해 저장**하고 `utf8mb4_bin` 비교를 쓴다.
- **개명 정책**: 계약은 "최초 PUT이 이름을 점유"만 말한다. 같은 `responderId`가 다른 이름으로 PUT하는 경우를 허용하는지 불명 → 권장: 허용하되 새 이름도 같은 규칙(409) 적용. 기획 확인 필요.
- **응답 삭제와 `response_count`**: 삭제는 같은 모임 행 락 안에서 실제로 행이 지워졌을 때만 `response_count`를 1 감소시키고 `response_rev`를 +1 한다 (R-03-10 "지우면 자리가 다시 생긴다"). 대상이 없어 멱등 204로 끝나는 경우, 같은 `responderId`의 재PUT·개명(신규 생성이 아님)은 `response_count`를 바꾸지 않는다 (`response_rev`는 내용이 바뀌면 +1).
- **100명 상한(R-03-10)**: `count → insert`는 경합한다. 권장: 모임 행에 `response_count`를 두고 쓰기 트랜잭션에서 모임 행을 `SELECT ... FOR UPDATE`(또는 `UPDATE meets SET response_count = response_count + 1 WHERE id = ? AND response_count < 100`)로 직렬화한다. 같은 락이 §1.9의 수정/응답 경합과 리비전 증가도 직렬화한다. 한 모임에 쓰기가 최대 수십 건/분 수준이라 핫 로우 문제는 없다 (추정).
- **`PUT` 상태 코드**: 신규 201, 수정 200이다. 응답 유실 후 재시도하면 같은 내용이라도 200이 온다. 클라이언트는 200/201을 모두 성공으로 취급해야 한다고 계약에 적는다 (DEV-9 자동 재시도와 직결).
- 응답 삭제(`DELETE responses/{id}`)는 대상이 없어도 모임이 유효하면 204 (멱등, 계약대로). 인증은 총무 키 또는 해당 응답자 토큰 중 하나.

### 1.5 확정 PUT 멱등성 (C-10)

- 같은 `cells`(및 `startTime/endTime`)로 다시 PUT하면 **변경 없음**으로 200을 돌려주고 `previous`와 `confirmedAt`을 건드리지 않는다. 다른 값이면 `previous = 현재 확정`, 새 값으로 교체, `confirmedAt` 갱신. 이 규칙이 없으면 재시도가 `previous`를 현재 값으로 덮어써 "시간이 바뀌었어요 (이전: …)"가 사라진다.
- 확정 취소(`DELETE confirmation`): 확정 상태가 아닐 때의 동작을 명시한다. 권장: 이미 `open`이면 200 + 현재 모임(멱등). 취소 시 `previous`는 비운다.
- 확정은 현재 응답과 무관하게 허용한다 (총무 재량, 응답 0명이어도 가능한지는 기획 확인 — PRD R-05에 금지 규정을 찾지 못함, 추정).
- `423 meet_confirmed`는 현재 `putResponse`에만 있다 (확인: openapi `deleteResponse`는 204/403/410). 응답 **삭제**(총무의 R-03-9)가 확정 상태에서 허용되는지는 계약이 침묵한다. 권장: 총무 키 삭제는 확정 상태에서도 허용, 응답자 본인 삭제는 423 → `deleteResponse`에 423 추가 (§1.12).
- 423은 WebDAV 코드다. 동작에는 문제없으나 프록시/CDN 통과를 배포 시 확인한다 (미확인). 대안 `409` + `code`도 BACKEND-REQUESTS에서 허용돼 있다 (확인).

### 1.6 410/404와 삭제 (C-4, C-9)

- 계약은 `404 not_found`(존재한 적 없음)와 `410 expired|deleted`를 구분한다. 행을 물리 삭제하면 구분할 근거가 사라진다. **묘비 테이블** `meet_tombstones(meet_id PK, reason, gone_at)`에 ID와 사유만 남긴다. 개인정보가 없고 행당 수십 바이트다 (추정). 카톡 등에 공유된 링크는 만료 후에도 열리므로 `/gone`이 계속 필요하다 (PRD R-02-3 "종료된 모임").
- 묘비 보관 기간은 사용자 결정이다 (영구 vs N개월). 지우면 그 이후 같은 링크는 404가 된다.
- 만료 판정은 **배치 지연과 무관하게 읽기 시점에 한다**: `expires_at <= now`이면 행이 남아 있어도 410 `expired`. 배치는 물리 삭제만 담당한다 (SC-10 "기한 + 1일 이내").
- `deleteMeet` 재시도(204 후 410): 묘비에 `reason=deleted`만 남기면 총무 키 해시가 없어 재삭제를 인증할 수 없다. 선택지 (a) 클라이언트가 410을 삭제 성공으로 해석, (b) 묘비에 키 해시를 같이 보관. 개인정보는 아니나 "키 해시 삭제" 요구와 충돌 소지가 있으므로 **(a)를 권장**하고 계약에 "삭제 재시도의 410 `deleted`는 성공으로 취급"이라고 적는다. 즉 C-9의 해법은 계약 주석이다.
- 응답 데이터는 모임과 함께 즉시 삭제한다 (PRD §9.2 "총무 수동 삭제 즉시").

### 1.7 ETag / 304 / CORS (C-11, C-12)

- `GET /meets/{id}`는 `X-Admin-Key` 유효 여부에 따라 `viewer`가 달라진다. ETag에 `viewer`를 포함하고 `Vary: X-Admin-Key`를 보내지 않으면 참가자용 304가 총무에게 재사용될 수 있다. 권장: **약한 ETag**, 최종식은 아래 "ETag 최종식".
- **ETag 최종식 (여기만 정본)**:
  - `GET /meets/{id}`: `W/"m<meetRev>-r<responseRev>-<status>-<viewer>"` (`status`는 요청 시점 계산값). `lockedDates`가 응답 변화에 따라 바뀌므로 `responseRev` 포함. `meetRev`는 모임 필드 수정·확정·레이아웃 변경마다 +1.
  - `GET /meets/{id}/responses`: `W/"l<layoutRev>-r<responseRev>"`.
  - `GET /public/.../summary`: 본문 해시 기반 `version`과 같은 값.
  - `Vary: X-Admin-Key`를 **보낸다** (같은 URL이 헤더에 따라 `viewer`가 달라지므로. CDN·브라우저 캐시 모두 안전).
- 모임 상태가 **쓰기 없이** 바뀌는 경우: 마감 시각 도래(`open→closed`, P1), 만료. ETag에 요청 시점의 계산된 `status`를 포함하고, **만료/삭제 판정이 304 판정보다 먼저**여야 한다 (410이 304에 가려지면 안 됨).
- 응답 목록 ETag는 `ResponseList.updatedAt`(= max(updated_at))으로는 만들 수 없다 — 삭제 시 값이 줄거나 같다. 모임 행에 **`response_rev`**(응답 쓰기·삭제마다 +1)를 두고 약한 ETag로 만든다 (최종식은 아래). 304 경로는 모임 행 PK 조회 1회로 끝난다 (응답 테이블을 읽지 않음). `updatedAt` 필드는 표시용으로 유지.
- **CORS(DEV-6: 브라우저 직접 호출)**: `ETag`·`Retry-After`는 CORS 안전 목록 응답 헤더가 아니므로 `Access-Control-Expose-Headers`에 넣어야 JS가 읽는다. `X-Admin-Key`·`X-Responder-Token`·`If-None-Match`는 비단순 요청 헤더라 사전 요청(OPTIONS)을 유발한다 — 특히 `GET /meets/{id}`가 `X-Admin-Key`를 실으면 폴링마다 preflight가 생긴다. `Access-Control-Max-Age`를 두되 브라우저별 상한(Safari 짧음)이 있으므로 폴링 트래픽에 preflight가 섞인다고 가정하고 용량을 잡는다 (추정). 프론트는 `If-None-Match`를 직접 달기보다 브라우저 HTTP 캐시의 조건부 요청(`Cache-Control: no-cache` + ETag)에 맡기는 편이 preflight를 줄인다 — 프론트 협의 사항. 허용 오리진은 설정으로 주입한다 (Vercel 프리뷰 도메인 처리 포함, 사용자 결정).
- **읽기 복제본 지연**: 기존 서버는 `@Transactional(readOnly=true)`를 읽기 전용 데이터소스로 라우팅한다 (확인: `MoyemapReplicationRoutingDataSource`). 현재 설정은 primary/read-only가 같은 호스트다 (확인: `application.yaml`). 나중에 실제 복제본이 되면 "쓰기 직후 폴링이 옛 상태를 받아 낙관적 UI가 깜빡이는" 문제가 생긴다. meet의 폴링 읽기는 **primary를 쓰도록** 하거나(복제 지연 허용치 확정 전까지) read-only 라우팅을 쓰지 않는 것을 권장한다.

### 1.8 공개 요약 API (C-13)

- 설명은 "제목·응답 수·상태·확정 슬롯만"인데 `MeetSummary` 스키마에는 `dates`, `weekdays`, `timeStart/End`, `timezone`, `mode`가 있다. 확정 `cells`는 날짜/시간 레이아웃 없이는 해석할 수 없어 포함이 필요하다. 이 정보는 어차피 `GET /meets/{id}`가 인증 없이 주는 것의 부분집합이라 **새로 노출되는 것은 없다** (확인: 해당 GET에 인증 요구 없음). 설명을 스키마에 맞춰 고친다. 응답자 이름·슬롯은 계속 제외.
- `version`은 정의가 "응답 수 + 확정 리비전"이다. 제목 수정(R-01-9)도 OG에 반영되어야 하므로 **제목·상태·응답 수·확정 내용의 해시**로 정의한다. 클라이언트에는 불투명 문자열.
- **레이트 리밋 충돌**: 이 API의 호출자는 Vercel의 Next 서버(DEV-10)다. IP 기준 한도를 걸면 전체 OG 트래픽이 소수 IP에 몰려 429가 난다. 선택지: (a) `/public/**` 경로는 IP가 아니라 `meetId` 기준 한도, (b) Next 서버가 공유 비밀 헤더를 보내 한도에서 제외(계약에 없는 새 헤더, 사용자 결정). 응답에 `Cache-Control: public, max-age=30` 정도의 짧은 캐시를 허용하면 부하와 충돌을 함께 줄인다 (제안값).
- `404`(없음)와 `410`(만료/삭제)을 구분해 주는 것은 계약대로 유지. ID 공간이 크므로(§1.9) 구분이 열거 공격을 돕지 않는다 (추정).

### 1.9 모임 수정 API와 Q-31 (C-2, C-14)

**누락**: PRD R-01-9는 총무의 모임 수정을 요구한다. `openapi.yaml`의 경로 목록(`POST /meets`, `GET·DELETE /meets/{id}`, `PUT·DELETE .../confirmation`, `.../responses`, `.../responses/{id}`, `/public/.../summary`)에 수정이 없다 (확인).

**권장 추가**: `PATCH /meets/{meetId}` (총무 키, 부분 수정, `layoutRev` 불필요 — 서버가 증가시킴).

서버가 강제할 R-01-9 규칙:

| 상태 | 허용 |
| --- | --- |
| 응답 0명 | 전 항목 수정 |
| 응답 1명 이상 | 이름: 항상 / 날짜·요일: 추가만, **응답 없는 날짜만 삭제 가능**(31일 한도) / 시간 범위: 넓히기만 / 마감: 변경·해제 / 모드: 잠김 |
| 확정 상태 | 이름·마감만 |

- 위반은 `422 validation_failed` 또는 새 코드 `edit_not_allowed`(권장)와 `errors[].field`. 정책 위반과 형식 오류를 프론트가 구분해야 하므로 코드 분리를 권장한다.
- `expires_at`은 수정 때마다 재계산한다 (마지막 날짜 추가 시 연장). 요일 모드는 `last_activity_at`을 갱신하는 **모든 쓰기**(응답 PUT/DELETE, 확정, 수정)에서 `expires_at = last_activity_at + 90일`도 같은 트랜잭션에서 갱신한다 (배치는 `expires_at`만 보므로).
- **오류 구분(LM-PRD-01 §8.8 요구)**: `422 edit_not_allowed` 하나에 `reason`(enum) 필드를 추가해 사유를 구분한다: `date_has_responses`(응답 있는 날짜/요일 삭제), `time_range_shrink`, `mode_locked`, `confirmed_locked`(확정 상태에서 이름·마감 외 수정), `date_limit_exceeded`(31일), `deadline_out_of_range`. 프론트가 §10.2 "수정 잠김" 문구를 `reason`으로 고른다. 응답 본문에 최신 `Meet`(최신 `lockedDates`)을 같이 실어 재조회 없이 다시 그리게 한다.
- **화면을 연 사이 새 응답이 들어온 경우**: 별도 토큰 없이 **규칙 기반**으로 거절한다 — 모임 행 락 안에서 현재 상태로 규칙을 재검증하므로 방금 들어온 응답이 있는 날짜를 지우려는 요청은 `date_has_responses`로 거절된다. 다른 항목만 바꾸는 요청까지 일괄 거절할 필요는 없다. 더 엄격하게 하려면 `If-Match`(모임 ETag) 불일치 시 412를 추가할 수 있으나 정상 수정까지 막으므로 권장하지 않는다. LM-PRD-01 §8.8의 "새 응답이 들어온 경우도 서버가 거절"은 위 규칙 기반 거절로 충족된다고 해석했으며, 일괄 거절 의도인지는 기획 확인이 필요하다 (U-13).
- **마감 상태 전이**: `closed`는 저장 상태가 아니라 `deadline < now`이고 미확정일 때 읽기 시점에 계산한다. 마감을 미래로 바꾸거나 `null`로 해제하면 별도 전이 없이 즉시 `open`이 되어 다시 응답을 받는다 (LM-PRD-01 §8.8). 확정 상태는 마감과 무관하게 `confirmed`가 우선. 마감 값 범위는 R-01-8(지금+1시간 ~ 마지막 후보 날짜 23:30, 요일 모드 4주)로 검증한다. ETag에 계산된 `status`가 들어가므로 §1.7과 일관된다.
- 수정과 응답 PUT의 경합(응답이 막 칠한 날짜를 총무가 삭제)은 §1.4의 모임 행 락으로 직렬화한다. 락 안에서 규칙을 다시 검증한다.
- 새로 생긴 칸은 기존 응답자에게 "응답 안 함"(불가)이다. 절대 키 저장(§1.2)이라 별도 마이그레이션이 필요 없다.

**Q-31 `lockedDates` (확인: `lomeone-design/QUESTIONS.md` Q-31)**: 총무에게 날짜별 응답 유무를 알려줘야 한다.

- `Meet`에 `lockedDates: date[]`(날짜/날짜만 모드)와 `lockedWeekdays: Weekday[]`(요일 모드)를 추가한다. Q-31은 날짜만 언급하지만 요일 모드도 "추가만" 규칙이라 같은 필요가 있다 (R-01-9).
- 정의 (LM-PRD-01 §8.8로 확정, 확인: LM-PRD-01 §8.8, `lomeone-prd` `origin/main`): 날짜+시간 모드는 그 날짜에 칠한 칸이 1개 이상인 응답이 있는 날짜, 날짜만 모드는 돼요·애매를 고른 응답자가 1명 이상인 날짜. 0칸 응답만 있는 날짜는 잠그지 않는다.
- **노출 범위 권장 (PRD 제안과 다름, 공지 필요 U-14): 총무 전용으로 제한하지 않고 모든 viewer에게 내려준다.** (LM-PRD-01 §8.8은 "총무 키가 유효할 때만"을 제안했고 openapi는 "총무 전용 필드 없음" 원칙이라 충돌 — 판단 결과.)
  - 보안: 잠금 정보는 공개 응답 목록(R-04-7: 이름·가능 시간 공개)에서 누구나 계산할 수 있는 파생값이라 숨겨 얻는 보호가 없다 (확인: PRD R-04-7, openapi `GET responses` 무인증).
  - 구현: 전용 분기가 없으면 본문이 viewer 외에는 동일해 ETag·캐시·테스트가 단순하다. 키 검증 결과에 따라 필드 유무가 갈리는 코드 경로가 사라진다. 계산 비용은 200 응답일 때만 응답 100행 이하를 훑는 정도다 (304 경로는 영향 없음).
  - 따라서 openapi의 "총무 전용 필드 없음" 원칙을 유지하며, 필드 이름은 `lockedDates`/`lockedWeekdays`를 제안한다 (이름은 협의).
  - 서버 판정이 정본이다. 프론트가 응답 목록으로 직접 계산할 수도 있으나, 수정 API의 서버 검증은 항상 현재 상태 기준으로 다시 한다.
- 계산은 앱에서 응답 100행 이하를 훑는다 (§4.3 저장 방식에서 SQL 없이 가능).
- ETag(§1.7)에 `response_rev`가 영향을 주므로 `lockedDates`가 있는 `GET /meets/{id}`의 ETag는 `response_rev`도 포함해야 한다 (모든 viewer). 응답이 들어올 때마다 모임 ETag도 바뀌지만 응답 목록 ETag도 같이 바뀌므로 추가 비용은 없다.

### 1.10 기타 모호함 (C-5, C-15, C-16, C-17)

- **`Mode`와 종일(C-5)**: `date_only`는 날짜+종일, `weekday`는 `timeStart/End` 사용(스키마의 `timeEnd` 설명이 `mode=datetime|weekday에서만`). 요일 + 종일(날짜만 정하기의 요일 버전)이 가능한지 PRD R-01-2/R-01-4가 직접 말하지 않는다. 가능하다면 `Mode` 승격 방식이 모자란다 → `dayKind(date|weekday)` × `timeKind(slots|allday)` 분리를 기획과 확인한다.
- **404/400 누락(C-15)**: `listResponses`, `putResponse`, `confirmMeet`, `cancelConfirmation`, `deleteResponse`, `deleteMeet`에 404가 없다. 잘못된 JSON·타입 오류용 400도 없다. 모든 `{meetId}` 경로에 404, 본문 파싱 오류에 400 `validation_failed`를 추가한다.
- **`MeetId` 패턴**: `^[0-9A-Za-z]{10}$` 형식 위반(예: 11자)은 404가 아니라 422인지 404인지 불명. 권장: 열거 시도와 구분하지 않고 **404**로 통일(형식 오류도 "없음").
- **과거 날짜**: `dates`에 과거 날짜를 허용하는지 불명. 전부 과거(90일 초과)이면 즉시 만료된다. 권장: 모임 시간대 기준 오늘 이전 날짜는 422.
- **`expiresAt` 정의 불일치**: BACKEND-REQUESTS는 "마지막 날짜/확정일 + 90일"이라 쓰고 PRD F-20은 "마지막 날짜 + 90일, 요일 모드는 마지막 활동일 + 90일"이다 (확인). 확정 날짜는 후보 안이라 같은 값이라고 PRD가 설명한다. **PRD를 따른다**(D-3은 법률 검토 전 잠정값이라 변경 가능하게 상수로 둔다).
- **`source` 필드**: AC-06-2 계측용으로 모임에 저장한다고 가정. SC-09("저장 항목 한정")와 충돌하지 않는지 기획 확인 (개인정보는 아님, 추정).
- **응답 목록 정렬**: 안정 정렬 필요 → `createdAt` 오름차순(동률은 `id`)로 계약에 명시.
- **ID 생성(C-17 관련)**: 10자 base62 = 62^10 ≈ 8.4×10^17 (약 59.5비트, 추정). `SecureRandom`으로 생성하고 PK 충돌 시 재시도. 순차 ID 금지.

### 1.11 레이트 리밋·ID 열거 차단

- 열거는 ID 공간(위)과 요청 한도 두 겹으로 막는다 (SC-11). `404`/`410` 조회가 반복되는 IP에는 별도로 더 낮은 한도를 건다.
- **현재 이 서버에는 레이트 리밋 구성이 없다** (확인: 소스·`libs.versions.toml` 검색에서 Bucket4j·Spring Security·`@Scheduled`·`@RestController` 모두 없음. Redis는 `CONTEXT.md`의 계획 문구에만 등장). 선택지:

| 방식 | 장점 | 단점 |
| --- | --- | --- |
| 엣지(WAF/CDN) 레이트 기반 규칙 | 앱 변경 없음, 인스턴스 수와 무관, 공격 트래픽이 서버에 닿기 전에 차단 | 인프라 구성 필요. 현재 앞단 구성은 (미확인). 모임/키 단위의 세밀한 한도는 어려움 |
| 앱 내 인메모리(Bucket4j 등) | 의존성 1개, 세밀함(모임별·IP별) | 인스턴스별 카운트라 다중 인스턴스에서 한도가 인스턴스 수만큼 느슨해짐 |
| Redis 공유 카운터 | 정확, 확장 가능 | 새 인프라(현재 없음) |

  권장: **엣지 IP 한도 + 앱 내 모임별 쓰기 한도(인메모리)**의 조합. 모임별 쓰기 한도는 100명 상한과 90일 만료가 이미 총량을 묶으므로 거친 값이면 충분하다 (추정).
- 제안 시작값(가정 기반, 부하 가정을 모르므로 튜닝 전제): `POST /meets` IP당 분당 10, 쓰기(PUT/PATCH/DELETE) IP당 분당 30, 읽기 IP당 분당 120(같은 와이파이의 다수 참가자와 5~10초 폴링을 감안), 404/410 반복 IP는 분당 20. 학교·회사 NAT에서 다수 사용자가 한 IP로 보이므로 IP 한도를 너무 낮게 잡으면 정상 사용자가 막힌다.
- `X-Forwarded-For`의 신뢰 범위(앞단 프록시 개수)는 배포 구성 확인 전까지 (미확인). 잘못 신뢰하면 한도 우회가 가능하다.

### 1.12 계약 수정 요청 요약 (프론트·기획에 전달)

프론트(OpenAPI v0.2 요청):
1. `Meet.layoutRev`와 `ResponseList.layoutRev` 추가(같은 쌍만 조합), `PutResponseRequest`·`Confirmation` PUT에 `layoutRev` 필수, `409 layout_changed` 코드 추가 (§1.2).
2. `PATCH /meets/{meetId}` 추가 + `422 edit_not_allowed`에 `reason` enum(`date_has_responses` 등, §1.9) + 오류 본문에 최신 `Meet` 포함. 마감 해제/연장으로 `closed→open` 복귀는 별도 API 없이 PATCH로.
3. `Meet.lockedDates[]`, `Meet.lockedWeekdays[]` 추가 (Q-31, LM-PRD-01 §8.8). **모든 viewer에게 내려줌**(총무 전용 아님, §1.9 근거).
4. `Problem.code`에 `meet_full`(409), `layout_changed`(409), `edit_not_allowed`(422) 추가. 모든 `{meetId}` 경로에 404(`deleteMeet` 포함), 본문 오류 400 추가. `deleteResponse`에 423 `meet_confirmed`(응답자 본인 삭제용) 추가. `Meet.layoutChangedAt`을 추가해 R-01-9 "새 날짜가 추가됐어요" 재방문 판정에 쓰게 한다 (응답자의 마지막 `updatedAt`과 비교).
5. `responderToken` 보안 스킴에 pattern 명시. 슬롯 배열 검증 규칙·확정 셀 허용 조합표·`PUT` 200/201 둘 다 성공 취급·삭제 재시도 410 `deleted` 성공 취급을 설명에 명문화.
6. `MeetSummary` 설명을 스키마에 맞게 수정, `version` 정의 변경. `ResponseList` 정렬 명시.
7. CORS 노출 헤더(`ETag`, `Retry-After`), 폴링 시 브라우저 캐시 의존(직접 `If-None-Match` 지양) 협의.

기획(확인 요청):
1. 요일 + 종일 조합 가능 여부, `Mode` 분리 필요성 (C-5).
2. 같은 응답자의 개명 허용 여부 (§1.4).
3. ~~빈 응답이 날짜를 잠그는지~~ → v1.4에서 확정(잠그지 않음). 새 확인 사항: 화면을 연 사이 응답이 들어온 경우 "규칙 기반 거절"로 충분한지 (§1.9).
4. 응답 0명 모임 확정 허용 여부, 확정 상태에서 총무의 응답 삭제 허용 여부 (§1.5).
5. 과거 날짜 허용, 90일 기산 기준(확정일 문구 정리), `source` 필드 저장의 SC-09 적합성.
6. 총무 키 분실 시 복구 불가가 의도인지 (§1.3). `lockedDates`를 모든 viewer에게 내리는 점 공지 (U-14). 규칙 기반 거절 해석 확인 (U-13).

---

## 2. 기존 서버 구조 (사실 정리)

모두 (확인)이며 근거 파일을 병기한다.

- 멀티 모듈: `settings.gradle.kts`는 `domain`, `infrastructure`, `api` 3개를 include한다. 단, `CLAUDE.md`/`AGENTS.md`/`CONTEXT.md`는 `util` 모듈을 4번째로 적고 있고 `git log`에 `refactor: Remove util module`이 있다. **문서가 현실보다 낡았다.** 이 설계의 구현 PR에서 문서도 정정하길 권한다.
- 제품별 패키지: 도메인 `com.lomeone.texhol.*`, `com.lomeone.moyemap.*`, 공통 `com.lomeone.common.*`. 제품 안은 `entity/ service/ repository/ exception/` + 제품 전용 `*Transactional` 어노테이션 (`MoyemapTransactional`, `TexholTransactional`).
- **제품별 DB 분리**: 제품마다 `DataSourceConfig`(`infrastructure/.../<product>/config/`)가 Primary/ReadOnly 데이터소스, EntityManagerFactory, TransactionManager를 따로 만든다. 설정 키는 `texhol.database.datasource.*`, `moyemap.database.datasource.*`, 자격 증명은 Secrets Manager(`prod/texhol-db-credentials`, `prod/moyemap-db-credentials`). 같은 MySQL 호스트에 DB 이름만 다르다 (`application.yaml`).
- **서비스 패턴**: 유스케이스마다 클래스 1개 + `operator fun invoke` (`GetVenue.kt` 등), `@MoyemapTransactional(readOnly = true)`, kotlin-logging, 도메인 예외는 eunoia `EunioaException` + `ErrorCode(code, ExceptionCategory)`.
- **API 계층**: Netflix DGS GraphQL만 있다 (`api/.../texhol/graphql`, `moyemap/graphql`). `@RestController`는 없다 (소스 검색 결과). `spring-boot-starter-web`, springdoc, actuator, `eunoia-spring-web` 의존은 있다 (`api/build.gradle.kts`). `README.md` §6은 "REST가 더 적합하면 추후 추가 가능"이라고 허용한다. (`CLAUDE.md`가 말하는 `texhol/rest/api/` 디렉터리는 실제 트리에 없다 — 이것도 문서 드리프트.)
- **스키마 관리**: `ddl-auto: validate`(`application.yaml`, `DataSourceConfig`의 `hbm2ddl.auto`). **주의: meet 엔티티가 들어가면 meet DDL이 적용되지 않은 환경에서는 서버 전체(texhol·moyemap 포함)가 기동에 실패한다 (검증은 meet EMF 생성 시 실패. 추정). 환경별 DDL 선적용이 배포 선행 조건이다 (U-3).** 마이그레이션 도구(Flyway·Liquibase)는 레포에 없다. `README.md` §3이 "수동으로 관리하는 DDL"을 언급한다. → **DDL은 사람이 먼저 적용해야 하고, 적용 전에 meet을 켜면 서버가 기동하지 않는다.** M-1에서 `meet.enabled` 기본 false를 넣어, 위 조건은 meet을 켜는 환경에만 적용된다 (§5.1).
- 보안: Spring Security 의존이 없다. JWT·역할 기반 인가는 `CONTEXT.md` 계획 항목이다.
- 배포: Jib으로 `api` 모듈 이미지 1개를 ECR에 푸시, 환경은 `dev/stg/prod` 태그별 워크플로 (`.github/workflows/`). 버전은 git 해시.
- 시간: `AuditEntity`는 `LocalDateTime.now()`를 쓴다 (`domain/.../common/entity/AuditEntity.kt`). 시간대 정보가 없다.
- 상태: texhol/moyemap은 `CONTEXT.md` 기준 개발 진행 중이다. 서버가 인터넷에 공개돼 있는지, 앞단(ALB/CDN/WAF) 구성이 무엇인지는 (미확인).

---

## 3. 구조 옵션 비교와 권장안

### 3.1 옵션

- **A. 기존 `lomeone-server`에 새 제품 패키지 `meet` 추가** (`com.lomeone.meet`, 전용 DB, 전용 DataSourceConfig/TransactionManager, REST 컨트롤러는 `api` 모듈).
- **B. 별도 서버** (새 레포/새 Gradle 프로젝트).

### 3.2 비교

| 관점 | A. 기존 서버에 추가 | B. 별도 서버 |
| --- | --- | --- |
| 기존 방침 부합 | `README` §1·§2·Phase 4가 "신규 제품을 제품별 패키지로 분리해 추가"를 서버의 목표로 명시. 제품별 DB·트랜잭션 분리 패턴이 이미 있어 그대로 복제 가능 | 방침에서 벗어남. 공통 코드(`common`)·eunoia 사용 규약을 따로 유지 |
| 운영 비용 | CI·ECR·dev/stg/prod 워크플로·모니터링 재사용 | 레포·파이프라인·이미지·알림·시크릿을 새로 구성 |
| 장애 격리 | **약함.** 한 JVM·한 이미지. meet의 폴링·공개 트래픽이 texhol 운영 API와 CPU·스레드를 공유. 배포가 서로 묶여 meet 수정이 texhol 재배포를 부름 | 강함. 트래픽 특성이 다른(공개·폴링 중심 vs 매장 운영) 두 서비스가 분리 |
| 노출면 | **주의.** 이 서버에는 인증이 없는 GraphQL 엔드포인트가 있고 (Spring Security 없음) 서버가 공개 인터넷에 있다면 meet을 위한 공개가 texhol·moyemap도 노출한다. 경로 기반 라우팅(`/v1/meets/**`만 공개) 필요 | meet만 노출. 기존 서버의 상태에 영향받지 않음 |
| 개발 속도 | 빠름: 모듈·빌드·eunoia 의존·테스트 설정 재사용. 단 REST/problem+json/ETag/CORS는 이 서버에 처음 들어오는 것이라 어느 쪽이든 새로 만든다 | 느림: 골격·빌드·의존성·배포 부트스트랩이 먼저 |
| 빌드 안정성 | texhol/moyemap 진행 중 코드와 같은 빌드 (깨진 변경에 영향) | 독립 |
| DB | 같은 MySQL 호스트에 `meet` DB를 추가 (기존 패턴). 인스턴스 부하 공유 | 독립 DB 선택 가능 |
| 분리 가능성 | 제품 패키지 경계가 지켜지면 나중에 `api`/`infrastructure`를 떼어내는 비용이 작음 | 되돌려 합치기는 어려움 |
| 확장 트래픽(폴링) | 단일 앱 확장만 가능(제품별 개별 확장 불가) | meet만 별도로 확장 |

### 3.3 권장안: **A. 기존 서버에 `meet` 제품 패키지로 추가** (전제 조건 3개 포함)

이유 (기존 코드 패턴 근거):

1. `README.md` §1·§2·§14 Phase 4가 이 서버를 "여러 제품을 제품별 패키지로 분리해 운영하는 통합 백엔드"로 정의한다. meet은 그 방침이 가장 적용되는 대상이다.
2. 제품별 `DataSourceConfig`·`*Transactional`·전용 DB·전용 Secrets Manager 키라는 격리 장치가 이미 있다 (§2). meet도 `meet` DB와 `prod/meet-db-credentials`를 가지면 **데이터와 커넥션 풀은 제품 간에 섞이지 않는다.**
3. 운영 자산(Jib, 3개 환경 워크플로, 관측성)이 이미 있어, 1인~소규모 팀이 두 번째 서비스 운영을 떠안지 않아도 된다.
4. 별도 서버의 이점(장애 격리·독립 확장)은 지금 규모에서 비용 대비 작고, 패키지 경계를 지키면 나중에 분리하는 길이 열려 있다 (추정).

A를 택할 때 **전제 조건**:

- (P1) 공개 노출 범위를 경로로 제한한다: 외부에는 `/v1/meets/**`, `/v1/public/**`만 라우팅하고 `/graphql`, `/actuator`, Swagger UI는 차단한다. 지금 서버의 공개 여부가 (미확인)이므로 사용자가 확인해야 한다.
- (P2) meet 패키지는 texhol/moyemap 패키지를 import하지 않는다 (`common`만 공유). 분리 가능성을 위한 규칙.
- (P3) **분리 트리거**를 미리 정한다: 예) meet 폴링으로 texhol 지연이 관측되거나, 배포 결합이 반복적으로 문제될 때 B로 이전. 구체 수치는 운영 데이터 없이는 정할 수 없다.

B가 더 낫게 되는 조건: 서버가 이미 공개 인터넷에 있고 GraphQL이 무방비인데 경로 차단이 어려운 경우, 또는 texhol이 실제 매장 운영에 쓰이고 있어 meet 배포 위험을 감수할 수 없는 경우. 이 두 사실은 내가 확인하지 못했으므로 **구조 결정은 사용자 몫**이다.

---

## 4. 도메인·모듈 배치안 (옵션 A 기준)

### 4.1 패키지·파일 배치

기존 규칙(제품 폴더 아래 `entity/service/repository/exception`)을 따른다.

```text
domain/src/main/kotlin/com/lomeone/meet/
  common/MeetTransactional.kt          # @Transactional("meetTransactionManager") 별칭
  entity/   Meet, MeetResponse, MeetTombstone, MeetDay, MeetResponseTime, ConfirmedTime, DayKey 등
  repository/ MeetRepository, MeetResponseRepository, MeetTombstoneRepository
  service/  CreateMeet, GetMeet, UpdateMeet, DeleteMeet, ConfirmMeet, CancelConfirmation,
            PutMeetResponse, DeleteMeetResponse, ListMeetResponses, GetMeetSummary,
            PurgeExpiredMeets
  exception/ MeetErrorCode, 각 도메인 예외 (name_taken, meet_full, meet_confirmed ...)
  grid/     SlotGrid (인덱스 <-> (dayKey, slotOfDay) 변환, 순수 함수)
infrastructure/src/main/kotlin/com/lomeone/meet/config/
  DataSourceConfig.kt, DataSourceProperties.kt   # moyemap 설정 복제 (프리픽스 meet.database.datasource)
api/src/main/kotlin/com/lomeone/meet/rest/
  MeetController, MeetResponseController, PublicMeetController,
  ProblemAdvice (domain 예외 -> problem+json), ExpiryScheduler, 요청/응답 DTO
api/src/main/resources/application.yaml  # meet.database.datasource.* 추가
```

- 서비스는 기존 패턴대로 유스케이스당 클래스 + `operator fun invoke`. `SlotGrid`는 DB·Spring 의존이 없는 순수 코드로 두고 Kotest 단위 테스트를 촘촘히 쓴다 (프론트 DEV-8의 "JSON 테스트 벡터 공유"와 같은 방식으로 인덱스 변환 벡터를 공유하면 불일치를 막는다).
- 오류 매핑: `eunoia`의 `ExceptionCategory`가 410/423/429를 지원하는지, `eunoia-spring-web`이 이미 전역 예외 핸들러를 갖는지는 jar를 열 수 없어 (미확인). 구현 첫 단계에서 확인하고, 안 되면 meet 전용 `@RestControllerAdvice`(경로 한정)로 problem+json을 직접 만든다. 계약의 `code`는 `MeetErrorCode`의 문자열과 1:1로 둔다.
- 직렬화: 기존 `VenueTagsConverter`는 JSON을 손으로 파싱한다 (확인). meet에서는 이를 따라 하지 말고 이미 적용된 `kotlinx.serialization`을 쓴다.

### 4.2 엔티티 (개념 모델)

> JSON 컬럼(`candidate_days`·`confirmation*`·`availability`)은 정규 테이블로 바뀌었다. §5.1을 본다.

시각은 모두 UTC `Instant`(DB는 `DATETIME(3)` UTC)로 둔다. `AuditEntity`는 `LocalDateTime`이라 시간대가 모호하므로(확인) meet 엔티티는 상속하지 않거나 UTC 보장을 둔 별도 베이스를 쓴다. 현재 JVM 기본 시간대는 (미확인).

**Meet** (`meets`)

| 컬럼 | 비고 |
| --- | --- |
| `id` CHAR(10) PK | base62, 앱 생성 |
| `title` | 최대 40 코드 포인트 |
| `mode` | `datetime`/`date_only`/`weekday` (C-5 결론에 따라 변경 가능) |
| `candidate_days` | 날짜(ISO) 또는 요일 목록, 정렬. JSON |
| `time_start_min`, `time_end_min` | 자정 기준 분, 30 단위 |
| `timezone` | IANA 검증 |
| `deadline` NULL | P1 |
| `admin_key_hash` BINARY(32) | |
| `confirmation` JSON NULL, `confirmation_previous` JSON NULL, `confirmed_at` | 절대 키 `(dayKey, slotOfDay)` 목록 + 시작/종료 시각 |
| `layout_rev`, `response_rev`, `meet_rev` | §1.2, §1.7 |
| `layout_changed_at` | 날짜/요일/시간 범위 변경 시각 (`Meet.layoutChangedAt`, §1.12) |
| `response_count` | 상한 100 (§1.4) |
| `last_activity_at`, `expires_at` | `expires_at`에 인덱스 |
| `source` NULL | AC-06-2 |
| `created_at`, `updated_at` | UTC |

**MeetResponse** (`meet_responses`)

| 컬럼 | 비고 |
| --- | --- |
| `meet_id`, `id` (UUID BINARY(16)) | PK `(meet_id, id)` |
| `name`, `name_key` | `UNIQUE (meet_id, name_key)`, `name_key`는 `utf8mb4_bin` |
| `availability` JSON | 절대 키 기준 `{dayKey: {yes: <48비트 마스크>, maybe: <48비트 마스크>}}` |
| `responder_token_hash` BINARY(32) | |
| `created_at`, `updated_at` | |

**MeetTombstone** (`meet_tombstones`): `meet_id` PK, `reason`(`expired`/`deleted`), `gone_at`.

- FK 제약은 두지 않는다 (README §3이 운영 정책상 FK 생략을 허용, 확인). 그 대신 삭제는 항상 앱이 자식→부모 순서로 수행한다 (§4.4).
- 한 모임의 응답을 한 행에 JSON으로 두면 `lockedDates`와 서버 변환이 앱에서 100행 이하를 훑는 것으로 끝난다. 응답 수정은 항상 "전체 교체"(PUT)라 부분 갱신 요구가 없다 (확인: 계약). 칸 단위 행 테이블은 최악 148,800행/모임(추정: 1,488칸×100)이라 과하다.

### 4.3 저장소 (기존 DB 스택 기준)

- **MySQL**(운영 9.6.0, 확인: `CONTEXT.md`)에 `meet` DB를 추가하고 `DataSourceConfig`를 moyemap 것에서 복제한다. 테스트는 H2(확인).
- 주의: MySQL 고유 동작(`utf8mb4_bin` 비교, `FOR UPDATE`, JSON 컬럼, 유니크 위반 변환)은 H2에서 동일하게 검증되지 않는다. README §9가 "DB 유니크 제약·JPA 동작에 의존하는 비즈니스 규칙은 통합 테스트"를 요구한다 (확인). 이름 중복·100명 상한·동시성 테스트에는 **Testcontainers(MySQL)** 도입을 권장한다 (새 의존성, 사용자 결정).
- 캐시/Redis는 도입하지 않는다. 폴링 304는 모임 행 PK 조회 1회라 DB로 충분하다 (추정).
- DDL은 수동 적용이므로 구현 PR에 `meet` 스키마 DDL 스크립트를 포함하고, 사용자가 환경별(dev/stg/prod)로 적용한 뒤 그 환경의 meet을 켠다(`MEET_ENABLED=true`).

### 4.4 만료 삭제 배치

- **읽기 시점 만료 판정이 정본**이고(§1.6) 배치는 물리 삭제 담당이다 (SC-10: 기한 + 1일 이내).
- 실행: 앱 내 `@Scheduled`(예: 1시간마다). 현재 서버에는 스케줄링 구성이 없다 (확인) — `@EnableScheduling` 추가 필요.
- 청크 삭제, 각 청크는 한 트랜잭션:
  1. `SELECT id FROM meets WHERE expires_at <= :now ORDER BY expires_at LIMIT 200` (`expires_at` 인덱스)
  2. `DELETE FROM meet_response_times`, `meet_responses`, `meet_days` (각각 `WHERE meet_id IN (:ids)`). 총무의 모임 삭제(M-5)도 같은 테이블을 지운다
  3. `INSERT ... meet_tombstones (reason=expired)` (이미 있으면 무시)
  4. `DELETE FROM meets WHERE id IN (:ids)`
  청크가 비면 종료. 처리 건수·지연(`now - 가장 오래된 expires_at`)을 Micrometer 지표로 남겨 SC-10 모니터링에 쓴다 (확인: actuator·`dgs-micrometer` 의존은 있음. Prometheus registry는 없음 — 노출 방식은 (미확인), 구현 시 확인).
- **다중 인스턴스 안전성**: 삭제가 멱등이라 동시에 돌아도 데이터가 틀어지지는 않는다. 다만 같은 행을 두고 대기·데드락이 생길 수 있으므로 (a) 선택 쿼리에 `FOR UPDATE SKIP LOCKED`(MySQL 8+) 사용, 또는 (b) ShedLock 같은 분산 락 도입, 또는 (c) 외부 스케줄러(EventBridge → 단발 태스크)로 단일 실행. 시작은 (a)를 권장(의존성 추가 없음). 선택은 사용자 결정에 올린다.
- 시계는 `Clock` 빈을 주입해 테스트한다. 만료 시각: 날짜 모드는 마지막 날짜의 모임 시간대 기준 다음 날 00:00 + 90일을 UTC로 변환(제안, 기획 확인 포함), 요일 모드는 `last_activity_at` + 90일. `last_activity_at`은 응답 쓰기·확정·수정 시 갱신.
- 개인정보 관점의 남는 사본(RDS 자동 백업, 바이너리 로그, 접근 로그의 IP)은 "자동 삭제" 문구와 맞아야 한다. 보관 기간 설정은 (미확인)이며 D-3 법률 검토 대상이다 → 사용자 결정에 올린다.

---

## 5. 구현 단위 (순서 제안)

크기는 상대값(S/M/L)이다. 앞 단계가 뒤 단계의 전제다. 각 단위는 별도 PR을 권장한다.

| 단위 | 내용 | 크기 | 선행 |
| --- | --- | --- | --- |
| M-0 | 사용자 결정(§6) + 계약 v0.2 확정(§1.12). 구조 결정이 B면 이 문서의 §4~5 일부(배치)만 이전 | — | — |
| M-1 | 골격: `meet` 패키지, `DataSourceConfig`(meet DB), `MeetTransactional`, `MeetErrorCode`, problem+json 어드바이스(+eunoia 예외 매핑 확인), CORS 설정, DDL 스크립트, `application.yaml` 키, 공개 경로 제한 확인 | M | M-0 |
| M-2 | `SlotGrid`(순수 함수 + 테스트 벡터), ID·키 생성·해시 유틸 | S | M-0 |
| M-3 | 모임 생성·조회: `POST /meets`, `GET /meets/{id}`(ETag·viewer·만료 410·묘비) | M | M-1, M-2 |
| M-4 | 응답 쓰기: `PUT`·`DELETE responses`, 이름 유일성, 100명 상한(락), `layoutRev` 검증, `GET responses`(ETag/304) | L | M-3 |
| M-5 | 확정: `PUT/DELETE confirmation`(멱등·`previous`), `DELETE /meets/{id}`(묘비) | M | M-4 |
| M-6 | 공개 요약 `GET /public/meets/{id}/summary` | S | M-5 |
| M-7 | 모임 수정 `PATCH /meets/{id}` + `lockedDates`/`lockedWeekdays` + 규칙 검증(R-01-9) | M | M-4, M-5 |
| M-8 | 만료 삭제 배치 + 지표 | M | M-3 |
| M-9 | 레이트 리밋(엣지/앱), 로그 위생 점검(비밀 헤더), CORS 점검, 부하 테스트(폴링 시나리오) | M | M-4 |
| M-10 | 계약 테스트(openapi.yaml 대비, 예: Postman CLI 또는 스키마 검증)와 프론트 MSW 목과의 일치 확인, 문서 정정(`CLAUDE.md`/`CONTEXT.md`의 util·rest 드리프트) | S | M-7 |

경합·멱등 시나리오(동시 이름 PUT, 동시 마지막 자리, 수정 vs PUT, 확정 재시도, 삭제 재시도, 만료 직전 쓰기)는 M-4~M-8에서 통합 테스트로 고정한다.

---

### 5.1 M-1 구현에서 달라진 점

- **`meet.enabled` (설계에 없던 항목)**: 기본 `false`. 꺼져 있으면 meet 데이터소스·EntityManagerFactory·트랜잭션 매니저·CORS·오류 어드바이스를 만들지 않아 `prod/meet-db-credentials`를 조회하지 않고, meet DB·DDL 없이 서버가 기동한다. `com.lomeone.meet`에 추가하는 모든 컴포넌트(M-3 이후 컨트롤러·서비스·배치)에 `@ConditionalOnMeetEnabled`를 붙인다. 빠지면 `MeetDisabledContextTest`가 실패한다. 켜는 조건: 해당 환경에 DB·계정·시크릿·DDL을 준비한 뒤 `MEET_ENABLED=true`.
- **오류 매핑**: eunoia `ExceptionCategory`가 410·423·429를 표현하는지 확인할 수 없어, meet은 `MeetException` + `MeetErrorCode`와 전용 problem+json 어드바이스를 쓴다 (§4.1).
- **데이터소스**: 읽기 전용 라우팅 없이 primary 하나만 둔다 (§1.7 권장안).
- **JSON 저장을 정규 테이블로 (사용자 결정, §4.2 대체)**: §4.2의 `candidate_days`·`confirmation`·`confirmation_previous`·`availability`를 두지 않는다. 후보 날짜·요일은 `meet_days`, 응답 시간은 `meet_response_times`(구간 `[start_min, end_min)`), 확정은 `meets`의 `confirmed_*`·`previous_*` 컬럼이다. 정의는 `schema/meet_ddl.sql`. `day_id`는 순번이 아니라 식별자다. API 계약(칸 인덱스)은 그대로다.
- **ID 컬럼 collation**: `ascii_bin`. 기본 collation은 base62 ID의 대소문자를 구분하지 않는다.
- **DDL**: `schema/meet_ddl.sql`. DB 선택(기존 MySQL)은 사용자의 명시적 확정 전 가정이다.

### 5.2 M-3 구현 (생성·조회)

- **계약 v0.2 기준.** 검사 순서·값 규칙은 계약을 따르고, 계약이 말하지 않는 부분은 프론트 목(`lomeone/packages/mocks`)에 맞췄다.
- **본문 검사**: DTO 바인딩 대신 JSON 트리를 직접 검사한다. JSON·타입 오류는 400, 값 규칙 위반은 422. 본문 상한 64KB(상한+1바이트만 읽고 넘으면 400, 계약에 413이 없다). 파서는 전역 설정과 분리한 Jackson `JsonMapper`다. 경로·헤더는 문자열로 받아 형식 오류도 problem+json으로 나간다.
- **목과 다른 점**: 마감 상한은 마지막 후보 날짜의 **23:30**(모임 시간대, §1.9)이다. 목은 그 날짜 안이면 받는다. 날짜 모드 만료는 모임 시간대 기준(§4.4)이고 목은 UTC 기준이다. 9000년 이후 날짜는 422 (`DATETIME` 범위).
- **시간대**: IANA 이름만 받는다 (`+09:00` 같은 오프셋은 422).
- **테스트**: 컨트롤러부터 DB까지 H2로 돌린다. H2는 VARCHAR를 UTF-16 단위로 세므로 이모지 길이 경계는 MySQL에서만 확인한다 (`MEET_TEST_JDBC_URL`).

### 5.3 M-4 구현 (응답)

- **검사 순서**는 계약 `putResponse` 그대로다. 이름 처리 순서(금지 문자 → NFC → JS 공백 trim·압축, 비교 키는 ZWJ를 먼저 제거)와 요일 월→일 순도 계약을 따른다. 짝 없는 서로게이트는 저장할 수 없어 422다.
- **직렬화**: 응답 쓰기·삭제는 모임 행을 `SELECT ... FOR UPDATE`로 잠근 뒤 이름 중복·100명 상한을 검사한다. `uk_meet_responses_name`은 안전망이다.
- **응답 시간 저장**: `meet_response_times`에 구간 행으로 둔다(§5.1). 수정은 그 응답의 행을 지우고 배치 INSERT, 응답 삭제 때 함께 지운다. 목록은 응답 조회 1번 + 모임 전체 구간 조회 1번이다.
- **격리 수준**: 응답 PUT·DELETE는 READ COMMITTED다. REPEATABLE READ에서는 구간 범위 DELETE의 갭 락 때문에 서로 다른 모임의 쓰기가 교착한다(MySQL에서 재현). 조회는 여러 쿼리가 같은 시점을 보도록 기본값을 둔다. 범위 DELETE를 하는 M-5(모임 삭제)·M-7(날짜 삭제)·M-8(만료 배치)도 같은 점을 지킨다.
- **M-5 주의**: `status`와 `confirmation`은 각각 `confirmedAt`·확정 컬럼으로 판단한다. 둘은 한 메서드에서 함께 바꾼다.
- **최대 규모 측정** (로컬 MySQL 9.7, 100명×31일×하루 24구간 = 74,400행, 약 34MB): PUT 1건(744행) 평균 약 26ms, 목록 약 0.3~0.35초, 모임 조회 약 7ms, 304 약 3ms. 일반적인 크기는 이보다 훨씬 작다.
- 내용이 같은 재PUT은 `updatedAt`·ETag를 바꾸지 않는다.

---

## 6. 사용자 결정이 필요한 항목

| # | 결정 | 권장 | 비고 |
| --- | --- | --- | --- |
| U-1 | **구조: 기존 서버에 추가(A) vs 별도 서버(B)** | A (§3.3의 전제 포함) | 최종 결정은 사용자 |
| U-2 | 현재 서버의 공개 여부, 앞단(ALB/CDN/WAF) 구성, 외부에 열 경로 제한(`/graphql`, `/actuator`, Swagger 차단) | 경로 제한 | 내가 확인 못 함 (미확인) |
| U-3 | `meet` DB 신설(같은 MySQL 호스트), Secrets Manager 키 `prod/meet-db-credentials`, 환경별(dev/stg/prod) DDL 적용 담당 | 신설 | 수동 DDL 정책 때문에 사용자 작업이 필요 |
| U-4 | 슬롯 전송 포맷: 인덱스 + `layoutRev`(최소 변경) vs 절대 키/비트맵(큰 변경, 새 DEV 필요) | 인덱스 + `layoutRev` | DEV-14 변경 여부 |
| U-5 | 묘비 보관 기간(영구 vs N개월), 백업·로그 보관 기간과 "90일 자동 삭제" 문구의 정합 | 묘비 장기 보관 | D-3 법률 검토와 연결 |
| U-6 | 레이트 리밋 방식(엣지 / 앱 인메모리 / Redis), 공개 요약 API의 Next 서버 처리(경로별 한도 vs 공유 비밀 헤더) | 엣지 + 앱 인메모리 | 시작값은 §1.11 제안값이며 가정 기반 |
| U-7 | CORS 허용 오리진(프로덕션·Vercel 프리뷰), API 기본 경로/도메인(`/v1`, 서버 URL — 계약의 `api.example.invalid` 교체) | 설정 주입 | |
| U-8 | 만료 배치 실행 주체: 앱 `@Scheduled` + `SKIP LOCKED` / 분산 락(ShedLock) / 외부 스케줄러 | 앱 `@Scheduled` + `SKIP LOCKED` | |
| U-9 | 새 의존성 허용: Testcontainers(MySQL), (선택) Bucket4j, ShedLock | Testcontainers만 | |
| U-10 | 기획·프론트 확인 요청(§1.12)에 대한 답: 요일+종일, 개명 허용, 0명 확정, 과거 날짜, 90일 기산 기준, 확정 상태 총무의 응답 삭제 허용, `source`와 SC-09 적합성, 총무 키 분실 시 복구 불가가 의도인지 | — | 사용자가 기획에 전달하거나 직접 답 |
| U-11 | `POST /meets` 멱등 키(`Idempotency-Key`) 도입 여부 | P2로 미룸 | 총무 키 유실 방지 |
| U-12 | 이 문서의 위치와 이후 PRD 성격 문서의 위치(`documentation/` vs 루트 `MEET.md`) | `documentation/` 유지 | 기존 관례 없음 |
| U-13 | 수정 API 거절 방식: 규칙 기반(권장) vs `If-Match` 일괄 거절. LM-PRD-01 §8.8 "새 응답이 들어온 경우도 거절"의 의도 확인 | 규칙 기반 | 기획 확인 |
| U-14 | `lockedDates`/`lockedWeekdays`를 모든 viewer에게 내림(PRD 제안은 총무 키 유효 시만) — 기획·프론트에 공지 | 모든 viewer | §1.9 근거 |
