-- ============================================================================
-- Meet Database DDL (MySQL)
-- ============================================================================
-- 환경(dev/stg/prod)마다 서버를 배포하기 전에 적용한다.
-- 서버는 ddl-auto=validate라서 적용 전에는 전체(texhol·moyemap 포함)가 기동하지 않는다.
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
    candidate_days        VARCHAR(512)  NOT NULL,
    time_start_min        INT           NULL,
    time_end_min          INT           NULL,
    timezone              VARCHAR(64)   NOT NULL,
    deadline              DATETIME(3)   NULL,
    admin_key_hash        BINARY(32)    NOT NULL,
    confirmation          VARCHAR(2048) NULL,
    confirmation_previous VARCHAR(2048) NULL,
    confirmed_at          DATETIME(3)   NULL,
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
    KEY idx_meets_expires_at (expires_at)
) ENGINE = InnoDB;

CREATE TABLE meet_responses (
    meet_id              CHAR(10)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    id                   BINARY(16)  NOT NULL,
    name                 VARCHAR(20) NOT NULL,
    name_key             VARCHAR(60) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    availability         TEXT        NOT NULL,
    responder_token_hash BINARY(32)  NOT NULL,
    created_at           DATETIME(3) NOT NULL,
    updated_at           DATETIME(3) NOT NULL,
    PRIMARY KEY (meet_id, id),
    UNIQUE KEY uk_meet_responses_name (meet_id, name_key)
) ENGINE = InnoDB;

CREATE TABLE meet_tombstones (
    meet_id CHAR(10)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason  VARCHAR(16) NOT NULL,
    gone_at DATETIME(3) NOT NULL,
    PRIMARY KEY (meet_id)
) ENGINE = InnoDB;
