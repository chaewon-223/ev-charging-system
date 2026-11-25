-- 프로젝트용 가상 데이터 (실제 충전소 정보가 아님)
SET NAMES utf8mb4;
USE charger_db;

INSERT INTO stations (station_id, station_name, station_address) VALUES
    (1, '한국공학대 충전소', '경기도 시흥시 가상로 100'),
    (2, '배곧 충전소', '경기도 시흥시 가상로 200'),
    (3, '정왕 충전소', '경기도 시흥시 가상로 300');

INSERT INTO chargers (charger_id, station_id, charger_name, charger_type, charger_status) VALUES
    (101, 1, 'A-01', 'FAST', 'AVAILABLE'),
    (102, 1, 'A-02', 'SLOW', 'AVAILABLE'),
    (103, 1, 'A-03', 'SLOW', 'MAINTENANCE'),
    (201, 2, 'B-01', 'FAST', 'AVAILABLE'),
    (202, 2, 'B-02', 'SLOW', 'AVAILABLE'),
    (301, 3, 'C-01', 'FAST', 'AVAILABLE');
