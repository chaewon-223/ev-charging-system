-- 프로젝트용 가상 데이터 (실제 충전소 정보가 아님)
-- 여러 번 실행해도 되며, 기존 충전기의 현재 상태(charger_status)는 바꾸지 않는다.
SET NAMES utf8mb4;
USE charger_db;

-- 좌표는 이름에 맞춘 실제 근처 위치(지도 표시용), 주소는 가상
INSERT INTO stations (station_id, station_name, station_address, latitude, longitude) VALUES
    (1, '한국공학대 충전소', '경기도 시흥시 가상로 100', 37.340100, 126.733600),
    (2, '배곧 충전소', '경기도 시흥시 가상로 200', 37.370700, 126.729500),
    (3, '정왕 충전소', '경기도 시흥시 가상로 300', 37.351900, 126.742800)
AS new ON DUPLICATE KEY UPDATE
    station_name = new.station_name,
    station_address = new.station_address,
    latitude = new.latitude,
    longitude = new.longitude;

-- 충전소마다 급속 2개(01~02), 완속 6개(03~08)
INSERT INTO chargers (charger_id, station_id, charger_name, charger_type, charger_status) VALUES
    (101, 1, 'A-01', 'FAST', 'AVAILABLE'),
    (102, 1, 'A-02', 'FAST', 'AVAILABLE'),
    (103, 1, 'A-03', 'SLOW', 'MAINTENANCE'),
    (104, 1, 'A-04', 'SLOW', 'AVAILABLE'),
    (105, 1, 'A-05', 'SLOW', 'AVAILABLE'),
    (106, 1, 'A-06', 'SLOW', 'AVAILABLE'),
    (107, 1, 'A-07', 'SLOW', 'AVAILABLE'),
    (108, 1, 'A-08', 'SLOW', 'AVAILABLE'),
    (201, 2, 'B-01', 'FAST', 'AVAILABLE'),
    (202, 2, 'B-02', 'FAST', 'AVAILABLE'),
    (203, 2, 'B-03', 'SLOW', 'AVAILABLE'),
    (204, 2, 'B-04', 'SLOW', 'AVAILABLE'),
    (205, 2, 'B-05', 'SLOW', 'AVAILABLE'),
    (206, 2, 'B-06', 'SLOW', 'AVAILABLE'),
    (207, 2, 'B-07', 'SLOW', 'AVAILABLE'),
    (208, 2, 'B-08', 'SLOW', 'AVAILABLE'),
    (301, 3, 'C-01', 'FAST', 'AVAILABLE'),
    (302, 3, 'C-02', 'FAST', 'AVAILABLE'),
    (303, 3, 'C-03', 'SLOW', 'AVAILABLE'),
    (304, 3, 'C-04', 'SLOW', 'AVAILABLE'),
    (305, 3, 'C-05', 'SLOW', 'AVAILABLE'),
    (306, 3, 'C-06', 'SLOW', 'AVAILABLE'),
    (307, 3, 'C-07', 'SLOW', 'AVAILABLE'),
    (308, 3, 'C-08', 'SLOW', 'AVAILABLE')
AS new ON DUPLICATE KEY UPDATE
    station_id = new.station_id,
    charger_name = new.charger_name,
    charger_type = new.charger_type;

USE reservation_db;

-- 시연용 계정. 비밀번호는 reservation-service가 처음 실행될 때 DEMO_PASSWORD(기본 1234)로 넣는다.
INSERT INTO users (user_id, user_name, username) VALUES
    (1, '사용자 A', 'usera'),
    (2, '사용자 B', 'userb'),
    (3, '사용자 C', 'userc')
AS new ON DUPLICATE KEY UPDATE
    user_name = new.user_name,
    username = COALESCE(users.username, new.username);
