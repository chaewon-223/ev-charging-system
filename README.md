# ev-charging-system
전기차 충전기 예약 및 통합 관리 시스템

현재 동작: `브라우저 → frontend(nginx) → charger-service(Spring Boot) → MySQL` 충전소·충전기 조회

## 실행
1. Docker Desktop 실행
2. `docker compose up -d --build`

`.env`는 없어도 됩니다. **이미 `.env`를 만들어 쓰고 있다면 지우거나 바꾸지 말고 그대로 두세요.**

## 팀원 전달 사항
- 최신 코드 받기: `git pull --rebase origin main` → `docker compose up -d --build`
- DB는 각자 PC에 따로 있어 예약 데이터는 서로 보이지 않음
- 관리자 화면(8089), API(8001·8002), DB(3307)는 실행한 PC에서만 접속 가능. 각자 자기 PC에서는 모두 접속됨
- 손님 주소(8088)에서는 관리자 화면과 `/api/admin`에 접근할 수 없음 (의도한 것)

| 확인 | 주소 |
|---|---|
| 손님 화면 | http://localhost:8088/ |
| 관리자 화면 (실행한 PC에서만) | http://localhost:8089/ |
| API | http://localhost:8001/api/stations |
| Swagger | http://localhost:8001/swagger-ui.html |
| MySQL (Workbench 등) | localhost:3307 |

- 중지: `docker compose down`
- `git pull` 후에는 `docker compose up -d --build`만 하면 테이블·샘플 데이터도 자동 적용 (기존 데이터 유지)
- DB를 완전히 비우려면 `docker compose down -v` (**데이터가 모두 지워짐**)
- 시연 모드: `.env`의 `RESERVATION_SLOT_MINUTES=2`로 바꾸고 다시 실행
- Java 코드를 바꿨을 때: `docker compose up -d --build charger-service`
- 테스트: `charger-service` 폴더에서 `./mvnw test` (JDK 17 이상)

## 구조
- `charger-service/` 충전소·충전기 (8001)
- `frontend/` 손님·관리자 화면. 서로 다른 이미지·컨테이너로 실행 (nginx)
- `database/` 테이블, 샘플 데이터, DB 계정
- `reservation-service/` 사용자·예약·대기 (8002)
- `notification-service/` 알림 (8003)
- 예정: `k8s/`

## 공통 규칙
- Java 17, Spring Boot 4.0.5, 패키지 `com.evcharging.<서비스>`
- DB 컬럼·JSON 키는 `snake_case`, Java·JavaScript 변수는 `camelCase`
- 응답: `{"success": true, "message": "...", "data": ...}` / 실패 시 `error_code` 추가
- 테이블은 `database/`에서만 변경 (`ddl-auto: validate`), 시간은 UTC 저장
- 서비스마다 자기 스키마·DB 계정만 사용
- 시작 전 `git pull --rebase origin main`, 확인된 수정은 바로 커밋·push. 큰 기능은 `feature/*` 브랜치 사용
