-- ============================================================================
-- Meet Database DDL (MySQL)
-- ============================================================================
-- meet을 켤 환경(dev/stg/prod)마다, MEET_ENABLED=true로 켜기 전에 적용한다.
-- meet.enabled의 기본값은 false이며 꺼져 있으면 이 DB 없이도 서버가 기동한다.
-- 켠 환경에서는 ddl-auto=validate라서 테이블이 없거나 다르면 서버 전체(texhol·moyemap 포함)가 기동하지 않는다.
--
-- 외래키는 두지 않는다. 삭제 순서(응답 -> 모임)는 애플리케이션이 지킨다.
-- ID는 대소문자를 구분하는 base62라서 ascii_bin을 쓴다. 기본 collation이면 'Ab'와 'aB'가 같아진다.
--
-- DB 계정과 권한은 환경에 맞게 따로 만든다. 그 계정 정보를 Secrets Manager
-- `prod/meet-db-credentials`에 {"username": "...", "password": "..."} 형식으로 등록한다.
-- ============================================================================

CREATE DATABASE IF NOT EXISTS meet DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE meet;

CREATE TABLE meets (
    id                    CHAR(10)      CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title                 VARCHAR(40)   NOT NULL,
    mode                  VARCHAR(16)   NOT NULL,
    time_start_min        INT           NULL,
    time_end_min          INT           NULL,
    timezone              VARCHAR(64)   NOT NULL,
    deadline              DATETIME(3)   NULL,
    admin_key_hash        BINARY(32)    NOT NULL,
    confirmed_at          DATETIME(3)   NULL,
    -- 확정한 하루 안의 연속 1구간. 분은 자정 기준이다. 날짜만 모드에서 시간을 고르지 않으면 분은 NULL(하루 종일)
    confirmed_date        DATE          NULL,
    confirmed_weekday     TINYINT       NULL,
    confirmed_start_min   SMALLINT      NULL,
    confirmed_end_min     SMALLINT      NULL,
    previous_date         DATE          NULL,
    previous_weekday      TINYINT       NULL,
    previous_start_min    SMALLINT      NULL,
    previous_end_min      SMALLINT      NULL,
    layout_rev            INT           NOT NULL,
    response_rev          INT           NOT NULL,
    meet_rev              INT           NOT NULL,
    layout_changed_at     DATETIME(3)   NOT NULL,
    response_count        INT           NOT NULL,
    last_activity_at      DATETIME(3)   NOT NULL,
    expires_at            DATETIME(3)   NOT NULL,
    source                VARCHAR(16)   NULL,
    created_at            DATETIME(3)   NOT NULL,
    updated_at            DATETIME(3)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_meets_expires_at (expires_at),
    CONSTRAINT ck_meets_confirmed_day CHECK (confirmed_date IS NULL OR confirmed_weekday IS NULL),
    CONSTRAINT ck_meets_previous_day CHECK (previous_date IS NULL OR previous_weekday IS NULL),
    CONSTRAINT ck_meets_weekdays CHECK (confirmed_weekday BETWEEN 1 AND 7 AND previous_weekday BETWEEN 1 AND 7)
) ENGINE = InnoDB;

-- 후보 날짜(날짜·날짜만 모드) 또는 요일(요일 모드, 월=1 .. 일=7). day_id는 순번이 아니라 식별자다.
CREATE TABLE meet_days (
    meet_id  CHAR(10) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    day_id   SMALLINT NOT NULL,
    day_date DATE     NULL,
    weekday  TINYINT  NULL,
    PRIMARY KEY (meet_id, day_id),
    UNIQUE KEY uk_meet_days_date (meet_id, day_date),
    UNIQUE KEY uk_meet_days_weekday (meet_id, weekday),
    CONSTRAINT ck_meet_days_one_of CHECK ((day_date IS NULL) <> (weekday IS NULL)),
    CONSTRAINT ck_meet_days_weekday CHECK (weekday BETWEEN 1 AND 7)
) ENGINE = InnoDB;

CREATE TABLE meet_responses (
    meet_id              CHAR(10)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    id                   BINARY(16)  NOT NULL,
    name                 VARCHAR(20) NOT NULL,
    name_key             VARCHAR(60) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    responder_token_hash BINARY(32)  NOT NULL,
    created_at           DATETIME(3) NOT NULL,
    updated_at           DATETIME(3) NOT NULL,
    PRIMARY KEY (meet_id, id),
    UNIQUE KEY uk_meet_responses_name (meet_id, name_key)
) ENGINE = InnoDB;

-- 응답자가 고른 구간 [start_min, end_min). 같은 상태로 이어진 칸은 한 행이고, 겹침은 애플리케이션이 막는다.
-- 날짜만 모드는 0~1440.
CREATE TABLE meet_response_times (
    meet_id      CHAR(10)   CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    responder_id BINARY(16) NOT NULL,
    day_id       SMALLINT   NOT NULL,
    start_min    SMALLINT   NOT NULL,
    end_min      SMALLINT   NOT NULL,
    status       VARCHAR(5) NOT NULL,
    PRIMARY KEY (meet_id, responder_id, day_id, start_min),
    KEY idx_meet_response_times_day (meet_id, day_id),
    CONSTRAINT ck_meet_response_times_range CHECK (start_min >= 0 AND start_min < end_min AND end_min <= 1440),
    CONSTRAINT ck_meet_response_times_status CHECK (status IN ('yes', 'maybe'))
) ENGINE = InnoDB;

CREATE TABLE meet_tombstones (
    meet_id CHAR(10)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason  VARCHAR(16) NOT NULL,
    gone_at DATETIME(3) NOT NULL,
    PRIMARY KEY (meet_id)
) ENGINE = InnoDB;
