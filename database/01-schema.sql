-- ev-charging-system | MySQL 초기화 스크립트
-- MySQL 서버 1대에 서비스별 스키마를 분리한다. (실행할 때마다 db-init 이 적용하므로 여러 번 실행해도 되게 작성한다)

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS charger_db       CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS reservation_db   CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS notification_db  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- ---------------------------------------------------------------
-- charger_db (charger-service 전용)
-- ---------------------------------------------------------------
USE charger_db;

-- 충전소 정보
CREATE TABLE IF NOT EXISTS stations (
    station_id      INT          NOT NULL AUTO_INCREMENT,
    station_name    VARCHAR(100) NOT NULL,
    station_address VARCHAR(255) NOT NULL,
    latitude        DOUBLE       NULL,
    longitude       DOUBLE       NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (station_id)
);

-- 지도 좌표 기능 이전에 만든 DB에는 위도·경도 칸을 추가한다 (이미 있으면 건너뜀)
SET @has_geo := (SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = 'charger_db' AND table_name = 'stations' AND column_name = 'latitude');
SET @sql := IF(@has_geo = 0,
    'ALTER TABLE stations ADD COLUMN latitude DOUBLE NULL AFTER station_address, ADD COLUMN longitude DOUBLE NULL AFTER latitude',
    'SELECT 1');
PREPARE add_geo FROM @sql;
EXECUTE add_geo;
DEALLOCATE PREPARE add_geo;

-- 충전기 정보
-- charger_status: AVAILABLE / RESERVED / CHARGING / COMPLETED / OVERSTAYED / MAINTENANCE
CREATE TABLE IF NOT EXISTS chargers (
    charger_id     INT          NOT NULL AUTO_INCREMENT,
    station_id     INT          NOT NULL,
    charger_name   VARCHAR(100) NOT NULL,
    charger_type   VARCHAR(30)  NOT NULL,
    charger_status VARCHAR(30)  NOT NULL DEFAULT 'AVAILABLE',
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (charger_id),
    CONSTRAINT fk_chargers_station
        FOREIGN KEY (station_id) REFERENCES stations (station_id)
);

-- 충전 이용 기록 (충전 시뮬레이션). 예약 하나에 충전은 한 번.
-- charging_status: CHARGING / COMPLETED / OVERSTAYED / FINISHED
CREATE TABLE IF NOT EXISTS charging_sessions (
    session_id              INT         NOT NULL AUTO_INCREMENT,
    reservation_id          INT         NOT NULL,
    charger_id              INT         NOT NULL,
    user_id                 INT         NOT NULL,
    initial_battery_level   INT         NOT NULL,
    battery_level           INT         NOT NULL,
    charging_status         VARCHAR(30) NOT NULL,
    charging_started_at     DATETIME    NOT NULL,
    charging_completed_at   DATETIME    NULL,
    estimated_completion_at DATETIME    NOT NULL,
    reservation_end_at      DATETIME    NOT NULL,
    vehicle_moved_at        DATETIME    NULL,
    price_per_kwh           INT         NULL,
    move_deadline_at        DATETIME    NULL,
    created_at              DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (session_id),
    UNIQUE KEY uk_sessions_reservation (reservation_id),
    KEY idx_sessions_charger (charger_id, charging_status),
    KEY idx_sessions_user (user_id, session_id),
    CONSTRAINT fk_sessions_charger FOREIGN KEY (charger_id) REFERENCES chargers (charger_id)
);

SET @has := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = 'charger_db' AND table_name = 'charging_sessions' AND column_name = 'price_per_kwh');
SET @sql := IF(@has = 0, 'ALTER TABLE charging_sessions ADD COLUMN price_per_kwh INT NULL AFTER vehicle_moved_at', 'SELECT 1');
PREPARE add_price FROM @sql;
EXECUTE add_price;
DEALLOCATE PREPARE add_price;

SET @has := (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'charger_db' AND table_name = 'charging_sessions' AND column_name = 'move_deadline_at');
SET @sql := IF(@has = 0, 'ALTER TABLE charging_sessions ADD COLUMN move_deadline_at DATETIME NULL AFTER price_per_kwh', 'SELECT 1');
PREPARE add_deadline FROM @sql;
EXECUTE add_deadline;
DEALLOCATE PREPARE add_deadline;

-- 손님 고장 신고. report_status: OPEN / RESOLVED
CREATE TABLE IF NOT EXISTS charger_reports (
    report_id     INT          NOT NULL AUTO_INCREMENT,
    charger_id    INT          NOT NULL,
    user_id       INT          NOT NULL,
    report_type   VARCHAR(30)  NOT NULL,
    message       VARCHAR(300) NULL,
    report_status VARCHAR(30)  NOT NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at   DATETIME     NULL,
    PRIMARY KEY (report_id),
    KEY idx_reports_status (report_status, report_id),
    KEY idx_reports_user (user_id, report_id),
    CONSTRAINT fk_reports_charger FOREIGN KEY (charger_id) REFERENCES chargers (charger_id)
);

-- 차량 미이동 경고 (패널티 기록). 충전 한 번에 경고는 하나.
CREATE TABLE IF NOT EXISTS vehicle_warnings (
    warning_id INT          NOT NULL AUTO_INCREMENT,
    session_id INT          NOT NULL,
    user_id    INT          NOT NULL,
    charger_id INT          NOT NULL,
    message    VARCHAR(255) NOT NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (warning_id),
    UNIQUE KEY uk_warnings_session (session_id),
    KEY idx_warnings_user (user_id),
    CONSTRAINT fk_warnings_session FOREIGN KEY (session_id) REFERENCES charging_sessions (session_id),
    CONSTRAINT fk_warnings_charger FOREIGN KEY (charger_id) REFERENCES chargers (charger_id)
);

-- ---------------------------------------------------------------
-- reservation_db (reservation-service 전용, 시간은 모두 UTC)
-- ---------------------------------------------------------------
USE reservation_db;

CREATE TABLE IF NOT EXISTS users (
    user_id       INT          NOT NULL AUTO_INCREMENT,
    user_name     VARCHAR(100) NOT NULL,
    username      VARCHAR(30)  NULL,
    password_hash VARCHAR(100) NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_users_username (username)
);

-- 로그인 기능 이전에 만든 DB에는 아이디·비밀번호 칸을 추가한다 (이미 있으면 건너뜀)
SET @has_login := (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = 'reservation_db' AND table_name = 'users' AND column_name = 'username');
SET @sql := IF(@has_login = 0,
    'ALTER TABLE users ADD COLUMN username VARCHAR(30) NULL AFTER user_name, ADD COLUMN password_hash VARCHAR(100) NULL AFTER username, ADD UNIQUE KEY uk_users_username (username)',
    'SELECT 1');
PREPARE add_login FROM @sql;
EXECUTE add_login;
DEALLOCATE PREPARE add_login;

-- 로그인 세션. 쿠키에 든 토큰은 저장하지 않고 SHA-256 값만 저장한다.
CREATE TABLE IF NOT EXISTS user_sessions (
    token_hash CHAR(64) NOT NULL,
    user_id    INT      NOT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (token_hash),
    KEY idx_sessions_expires (expires_at),
    CONSTRAINT fk_sessions_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);

-- reservation_status: CONFIRMED / CHECKED_IN / IN_PROGRESS / COMPLETED / CANCELLED / NO_SHOW
CREATE TABLE IF NOT EXISTS reservations (
    reservation_id     INT         NOT NULL AUTO_INCREMENT,
    user_id            INT         NOT NULL,
    charger_id         INT         NOT NULL,
    charger_type       VARCHAR(30) NULL,
    start_time         DATETIME    NOT NULL,
    end_time           DATETIME    NOT NULL,
    reservation_status VARCHAR(30) NOT NULL,
    checked_in_at      DATETIME    NULL,
    cancelled_at       DATETIME    NULL,
    no_show_base_at    DATETIME    NULL,
    created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (reservation_id),
    KEY idx_reservations_user (user_id, start_time),
    KEY idx_reservations_charger (charger_id, start_time),
    CONSTRAINT fk_reservations_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);

-- 활성 예약이 차지한 칸(기본 15분)마다 한 줄. 동시에 요청해도 DB가 중복을 막는다.
-- 예약 하나가 여러 칸을 차지할 수 있다 (예: 45분 = 3줄).
CREATE TABLE IF NOT EXISTS reservation_slots (
    charger_id     INT      NOT NULL,
    start_time     DATETIME NOT NULL,
    reservation_id INT      NOT NULL,
    user_id        INT      NOT NULL,
    PRIMARY KEY (charger_id, start_time),
    KEY idx_slots_reservation (reservation_id),
    UNIQUE KEY uk_slots_user_time (user_id, start_time),
    CONSTRAINT fk_slots_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (reservation_id),
    CONSTRAINT fk_slots_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);

-- 관리자 로그인 세션 (관리자 계정은 환경변수 ADMIN_USERNAME / ADMIN_PASSWORD)
CREATE TABLE IF NOT EXISTS admin_sessions (
    token_hash CHAR(64)    NOT NULL,
    admin_name VARCHAR(30) NOT NULL,
    expires_at DATETIME    NOT NULL,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (token_hash)
);

SET @has := (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'reservation_db' AND table_name = 'reservations' AND column_name = 'no_show_base_at');
SET @sql := IF(@has = 0, 'ALTER TABLE reservations ADD COLUMN no_show_base_at DATETIME NULL AFTER cancelled_at', 'SELECT 1');
PREPARE add_noshow_base FROM @sql;
EXECUTE add_noshow_base;
DEALLOCATE PREPARE add_noshow_base;
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = 'reservation_db' AND table_name = 'reservation_slots' AND index_name = 'idx_slots_reservation');
SET @sql := IF(@has = 0, 'ALTER TABLE reservation_slots ADD KEY idx_slots_reservation (reservation_id), DROP INDEX uk_slots_reservation', 'SELECT 1');
PREPARE multi_slots FROM @sql;
EXECUTE multi_slots;
DEALLOCATE PREPARE multi_slots;

-- 예약에 충전기 종류(급속/완속)를 저장한다 (종류별 하루 이용 시간 계산). 예전 예약은 충전기 정보로 채운다.
SET @has := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = 'reservation_db' AND table_name = 'reservations' AND column_name = 'charger_type');
SET @sql := IF(@has = 0, 'ALTER TABLE reservations ADD COLUMN charger_type VARCHAR(30) NULL AFTER charger_id', 'SELECT 1');
PREPARE add_rtype FROM @sql;
EXECUTE add_rtype;
DEALLOCATE PREPARE add_rtype;
UPDATE reservations r JOIN charger_db.chargers c ON c.charger_id = r.charger_id
SET r.charger_type = c.charger_type
WHERE r.charger_type IS NULL;

-- 즐겨찾는 충전소
CREATE TABLE IF NOT EXISTS user_favorites (
    user_id    INT      NOT NULL,
    station_id INT      NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, station_id),
    CONSTRAINT fk_favorites_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);

-- 대기는 '충전소 + 충전기 종류(급속/완속) + 시간' 단위. 그중 아무 충전기나 비면 1순위에게 배정한다.
-- charger_id 는 신청할 때 고른 충전기, 배정되면 실제로 배정된 충전기로 바뀐다.
-- waiting_status: WAITING / ASSIGNED / CANCELLED / EXPIRED
CREATE TABLE IF NOT EXISTS waiting_list (
    waiting_id              INT         NOT NULL AUTO_INCREMENT,
    user_id                 INT         NOT NULL,
    charger_id              INT         NOT NULL,
    station_id              INT         NULL,
    charger_type            VARCHAR(30) NULL,
    start_time              DATETIME    NOT NULL,
    end_time                DATETIME    NOT NULL,
    waiting_status          VARCHAR(30) NOT NULL,
    assigned_reservation_id INT         NULL,
    requested_at            DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assigned_at             DATETIME    NULL,
    updated_at              DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    -- 대기 중일 때만 1: 같은 시간에 중복 대기를 DB가 막고, 취소 후에는 다시 신청할 수 있다.
    is_active               TINYINT GENERATED ALWAYS AS (IF(waiting_status = 'WAITING', 1, NULL)) VIRTUAL,
    PRIMARY KEY (waiting_id),
    UNIQUE KEY uk_waiting_group (user_id, station_id, charger_type, start_time, is_active),
    KEY idx_waiting_group (station_id, charger_type, start_time, waiting_status, waiting_id),
    CONSTRAINT fk_waiting_user FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT fk_waiting_reservation FOREIGN KEY (assigned_reservation_id) REFERENCES reservations (reservation_id)
);

SET @has := (SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = 'reservation_db' AND table_name = 'waiting_list' AND column_name = 'station_id');
SET @sql := IF(@has = 0, 'ALTER TABLE waiting_list ADD COLUMN station_id INT NULL AFTER charger_id, ADD COLUMN charger_type VARCHAR(30) NULL AFTER station_id', 'SELECT 1');
PREPARE add_group FROM @sql;
EXECUTE add_group;
DEALLOCATE PREPARE add_group;

UPDATE waiting_list w JOIN charger_db.chargers c ON c.charger_id = w.charger_id
SET w.station_id = c.station_id, w.charger_type = c.charger_type
WHERE w.station_id IS NULL;

SET @has := (SELECT COUNT(*) FROM information_schema.statistics
             WHERE table_schema = 'reservation_db' AND table_name = 'waiting_list' AND index_name = 'uk_waiting_group');
SET @sql := IF(@has = 0, 'ALTER TABLE waiting_list
    ADD UNIQUE KEY uk_waiting_group (user_id, station_id, charger_type, start_time, is_active),
    ADD KEY idx_waiting_group (station_id, charger_type, start_time, waiting_status, waiting_id),
    DROP INDEX uk_waiting_active, DROP INDEX idx_waiting_slot', 'SELECT 1');
PREPARE swap_keys FROM @sql;
EXECUTE swap_keys;
DEALLOCATE PREPARE swap_keys;

-- ---------------------------------------------------------------
-- notification_db (notification-service 전용, 시간은 모두 UTC)
-- ---------------------------------------------------------------
USE notification_db;

CREATE TABLE IF NOT EXISTS notifications (
    notification_id   INT          NOT NULL AUTO_INCREMENT,
    event_id          VARCHAR(100) NOT NULL,
    user_id           INT          NOT NULL,
    reservation_id    INT          NULL,
    session_id        INT          NULL,
    notification_type VARCHAR(50)  NOT NULL,
    title             VARCHAR(100) NOT NULL,
    message           VARCHAR(500) NOT NULL,
    is_read           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at           DATETIME     NULL,
    PRIMARY KEY (notification_id),
    -- 같은 이벤트를 여러 번 보내도 알림은 하나만 생긴다.
    UNIQUE KEY uk_notifications_event (event_id),
    KEY idx_notifications_user (user_id, notification_id)
);
