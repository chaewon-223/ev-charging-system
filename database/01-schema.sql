-- ev-charging-system | MySQL 초기화 스크립트
-- MySQL 서버 1대에 서비스별 스키마를 분리한다. (최초 실행 시 1회만 자동 실행됨)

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
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (station_id)
);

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

-- reservation_db, notification_db 의 테이블은 해당 서비스 개발 시 추가한다.
