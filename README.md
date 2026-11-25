# ev-charging-system
전기차 충전기 예약 및 통합 관리 시스템

현재 동작: `브라우저 → frontend(nginx) → charger-service(Spring Boot) → MySQL` 충전소·충전기 조회

## 실행
1. Docker Desktop 실행
2. 비밀번호 파일 생성: `cp .env.example .env` 후 값 변경
3. `docker compose up -d --build`

| 확인 | 주소 |
|---|---|
| 손님 화면 | http://localhost:8088/ |
| 관리자 화면 (실행한 PC에서만) | http://localhost:8089/ |
| API | http://localhost:8001/api/stations |
| Swagger | http://localhost:8001/swagger-ui.html |
| MySQL (Workbench 등) | localhost:3307 |

- 중지: `docker compose down`
- `database/` 파일이나 DB 비밀번호를 바꿨을 때: `docker compose down -v` 후 재실행 (**DB 데이터가 모두 지워짐**)
- 샘플 데이터(`02-seed.sql`)만 바뀌었을 때는 DB를 지우지 않고 적용:
  `docker compose exec mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /docker-entrypoint-initdb.d/02-seed.sql'`
- Java 코드를 바꿨을 때: `docker compose up -d --build charger-service`
- 테스트: `charger-service` 폴더에서 `./mvnw test` (JDK 17 이상)

## 구조
- `charger-service/` 충전소·충전기 (8001)
- `frontend/` 손님·관리자 화면. 서로 다른 이미지·컨테이너로 실행 (nginx)
- `database/` 테이블, 샘플 데이터, DB 계정
- 예정: `reservation-service/` (8002), `notification-service/` (8003), `k8s/`

## 공통 규칙
- Java 17, Spring Boot 4.0.5, 패키지 `com.evcharging.<서비스>`
- DB 컬럼·JSON 키는 `snake_case`, Java·JavaScript 변수는 `camelCase`
- 응답: `{"success": true, "message": "...", "data": ...}` / 실패 시 `error_code` 추가
- 테이블은 `database/`에서만 변경 (`ddl-auto: validate`), 시간은 UTC 저장
- 서비스마다 자기 스키마·DB 계정만 사용
- 시작 전 `git pull --rebase origin main`, 확인된 수정은 바로 커밋·push. 큰 기능은 `feature/*` 브랜치 사용
