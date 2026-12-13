# ev-charging-system

전기차 충전기 예약 및 통합 관리 시스템. 두 명이 각자 Claude Code로 개발하는 텀프로젝트다.
이 파일은 두 사람의 Claude가 함께 읽는 공통 기준이다. 실행 방법은 README.md를 본다.

## 작업 방식
- 한국어로 설명한다. 실행·테스트로 확인한 것과 확인하지 못한 것을 구분해서 알린다.
- 작업 시작 전 `git status`를 확인하고 최신 main을 가져온다. 커밋하지 않은 변경을 지우지 않는다.
- 작은 수정은 빌드·동작 확인 후 main에 커밋·push해 팀원에게 바로 반영한다. 큰 기능은 `feature/*` 브랜치와 PR을 쓴다.
- 커밋·push를 자동으로 할지는 각자 자기 사용자의 승인을 따른다.
- force push, 충돌 시 상대 코드 덮어쓰기, DB 초기화(`docker compose down -v`)는 사용자 확인을 받고 한다.
- 상대 담당 서비스나 공통 파일(`database/`, `docker-compose.yml`, `frontend/nginx.*.conf`, 이 파일)을 바꿀 때는 사용자에게 알려 팀원과 공유하게 한다.
- 팀원이 pull 후 `docker compose up -d --build`만으로 실행되게 유지한다. 새 환경변수에는 개발용 기본값을 둔다.
- 작업을 시작할 때 pull하고, 팀원이 추가·변경한 커밋과 이 파일·README의 새 규칙·전달 사항을 읽어 사용자에게 먼저 알리고 작업에 반영한다. 기존 결정과 부딪히면 임의로 고르지 말고 묻는다.
- pull한 뒤 `UPDATE_NOTES.md`에서 새로 받은 커밋에 해당하는 항목의 "할 일"을 확인한다. 사용자의 `.env`가 있으면 `.env.example`과 비교해 없어진 항목·예전 기본값이 남은 줄을 찾아 알려 주고, 사용자가 동의하면 고친다(비밀번호 값은 바꾸지 않고, `.env`는 커밋하지 않는다). 그다음 `docker compose up -d --build`.
- 환경변수·기본값·포트·계정·DB 구조처럼 팀원이 따로 해야 할 일이 생기는 변경을 하면, 같은 커밋에서 `UPDATE_NOTES.md` 맨 위에 날짜·할 일·바뀐 점을 적는다.
- 접속을 막는 설정이나 팀원이 알아야 할 변경이 생기면 사용자에게 꼭 알리고 README "팀원 전달 사항"에도 적는다.
- 커밋 메시지: `feat: 예약 생성 기능 구현` (feat, fix, docs, style, refactor, test, chore)
- 기능이나 결정이 바뀌면 같은 PR에서 아래 "현재 상태"와 "결정"을 고친다.

## 교수님 필수 요구사항
마이크로서비스 2개 이상, DB, UI, UI와 API 연동, MSA 기반 Kubernetes 배포, 실제 작동하는 서비스

## 결정
- 백엔드: Java 17, Spring Boot 4.0.5, Maven. 화면: HTML/CSS/JS + nginx
- 서비스 4개: charger(8001), reservation(8002), notification(8003), ai(8004). 통신은 REST
- AI: `ai-service`가 Ollama의 Gemma를 부른다(`OLLAMA_URL`, `OLLAMA_MODEL`). compose는 같이 뜨는 `ollama` + gemma3:1b(개발 확인용), 시연은 stud03 클러스터의 `ollama.default.svc.cluster.local:11434` gemma3:12b 예정. ai-service는 DB가 없고 숫자는 각 서비스의 `/internal/stats/...`로 받아 코드가 정리하며 AI는 해석·추천만 한다(AI가 SQL을 만들지 않음). Ollama 연결이 안 돼도 다른 기능과 근거 데이터는 동작한다.
- AI 분담: 관리자 AI 분석(`ai-service`의 `admin` 패키지, `frontend/admin/ai.js`)은 사용자, 고객 AI 도우미(`customer` 패키지, `frontend/user/`, 주소 `/api/ai/...`)는 팀원. 공통 파일(compose·k8s·nginx·`client/GemmaClient`)을 바꾸면 서로 알린다.
- 고객 AI 도우미(도움말 챗봇): `POST /api/ai/faq`. 도움말 원문은 `ai-service/src/main/resources/customer/faq.txt`(화면 `frontend/user/faq.html`과 내용을 맞추고, Q 줄은 화면 질문과 같은 글자). 숫자는 `{정책이름|단위}` 자리에 각 서비스의 공개 정책 API 값을 넣는다. 질문과 관련된 도움말 항목(최대 3개)만 골라 Gemma에 넘기고, 관련 항목이 없으면 AI를 부르지 않는다. AI가 꺼져 있으면 관련 도움말 원문으로 대신 답한다. 개인 예약 기록은 보지 않는다.
- 시연용 지난 기록: 시연 회원(`sample_` 아이디, 가입 규칙상 만들 수 없음, 로그인 불가)의 지난 기록만 만들고 지운다. 실제 회원 기록은 건드리지 않는다.
- MySQL 1대에 스키마 3개. 서비스마다 전용 DB 계정으로 자기 스키마만 접근하고, 스키마 간 외래키를 두지 않는다.
- 개발은 Docker Compose, 배포는 Docker Desktop Kubernetes(`k8s.yaml`). stud03은 시연 때 학교 Gemma 12b를 쓰려고 검토 중 (배포 방식은 아직 정하지 않음)
- 화면 분리: 손님 8088(`frontend`), 관리자 8089(`admin-frontend`, 127.0.0.1 전용). 손님 화면에 관리자 링크·파일·`/api/admin` 경로를 넣지 않는다. 관리자 API는 `/api/admin/...`으로 만들고 `nginx.admin.conf`에만 연결한다.
- Kubernetes에서도 관리자 화면과 백엔드 서비스는 ClusterIP로 두고 손님 화면만 외부에 공개한다.
- 예약은 오늘 것만 받는다. 날짜 선택 없이 서버가 한국 시간의 오늘로 정하고 손님은 시간만 고른다(특정 날짜로 고정하지 않음). 지난 시간은 예약할 수 없고, DB에는 날짜와 시간을 함께 저장한다.
- 로그인 있음(아이디·비밀번호, 세션 쿠키 `EV_SESSION`). 패널티(미방문·차량 미이동)가 사람 기준으로 쌓여야 하기 때문. 충전은 시뮬레이션, 과태료는 안내만
- 관리자는 손님 회원과 따로 환경변수 계정(`ADMIN_USERNAME`/`ADMIN_PASSWORD`, 세션 쿠키 `EV_ADMIN_SESSION`)으로 로그인한다. 관리자 nginx가 `/api/admin/auth/verify`로 확인하고 `X-Admin` 헤더를 넘긴다. 관리자 API는 이 헤더가 없으면 401.
- 예약 칸은 기본 30분(매시 00·30분 시작). 예약할 때 이용 시간을 30분 단위로 고른다(급속 최대 60분, 완속 최대 600분). 완속은 자정을 넘겨도 된다(시작은 오늘). 충전 중 다음 칸이 비면 한 칸(30분)씩 연장.
- 하루 제한: 3회(종류 합산) + 종류별 총 시간 급속 60분·완속 600분 (`MAX_DAILY_RESERVATIONS`, `MAX_DAILY_FAST_MINUTES`, `MAX_DAILY_SLOW_MINUTES`). 날짜는 예약 시작 기준.
- 충전 시뮬레이션은 실제처럼 0→100% 급속 1시간(`FULL_CHARGE_SECONDS`), 완속 9시간(`SLOW_FULL_CHARGE_SECONDS`). 시연할 때만 `.env`로 줄인다. 취소하면 돌려주고 미방문은 돌려주지 않는다.
- 충전이 끝나면 차량 이동 유예 10분, 바로 뒤에 다음 예약이 있으면 5분(`NEXT_MOVE_GRACE_SECONDS`). 앞 차가 충전기에 있는 동안 다음 예약자의 미방문 시계는 멈춘다.
- 시간 정책은 환경변수(초 단위): `RESERVATION_SLOT_MINUTES`(분), `CHECK_IN_EARLY_SECONDS`, `NO_SHOW_GRACE_SECONDS`, `FULL_CHARGE_SECONDS`(급속 완충), `SLOW_FULL_CHARGE_SECONDS`(완속 완충), `MOVE_GRACE_SECONDS`, `NEXT_MOVE_GRACE_SECONDS`. 시연 모드 값은 README 참고.
- 방문 확인은 예약 시작 전(`CHECK_IN_EARLY_SECONDS`)부터 가능하지만 충전은 예약 시작 시각부터만 가능하다(앞 시간 예약자 보호).
- 손님 nginx 포트는 기본 127.0.0.1에만 연다(`FRONTEND_BIND`). Windows에서 0.0.0.0으로 열면 wslrelay가 같은 포트를 중복으로 잡아 요청이 끊긴다.
- 충전기 점검 시작: charger-service가 상태를 MAINTENANCE로 먼저 바꾼 뒤 reservation-service `/internal/reservations/chargers/{id}/maintenance`를 부른다. 충전을 시작하지 않은 남은 예약(확정·방문 확인)은 같은 충전소·같은 종류의 그 시간이 빈 충전기로 옮기고, 없으면 취소한다(횟수 돌려줌, 대기자 배정 안 함). 둘 다 손님에게 알림. 예약 서비스 연결 실패 시 점검은 유지하고 관리자에게 직접 취소하라고 안내한다.
- 충전 시작은 charger-service가 충전 기록을 만든 뒤 reservation-service `/internal/reservations/{id}/start-charging`을 부르고, 실패하면 충전 기록을 지워 되돌린다(보상 처리). `/internal/...` 경로는 nginx에 연결하지 않는다.
- 로그인 확인은 손님 nginx의 `auth_request`가 reservation-service `/api/auth/verify`로 하고, 서비스에는 `X-User-Id` 헤더만 넘긴다. 사용자별 API는 이 헤더로만 사용자를 정하고 요청 본문·쿼리의 user_id는 받지 않는다.
- 시연용 계정 usera·userb·userc(비밀번호 `DEMO_PASSWORD`, 기본 1234)는 예전 사용자 A·B·C(user_id 1~3)와 같다.

## 코드 규칙
- `charger-service`의 패키지 구조(controller, service, repository, domain, dto, exception)를 따른다.
- JSON 키와 DB는 snake_case, Java·JavaScript 변수는 camelCase
- 성공: `{"success": true, "message": "...", "data": ...}`
- 실패: `{"success": false, "error_code": "...", "message": "...", "data": null}`
- 테이블은 `database/`의 SQL로만 변경한다 (`ddl-auto: validate`). 실행할 때마다 db-init이 적용하므로 여러 번 실행해도 안전하게 쓴다.
- 시간은 UTC로 저장하고 API는 시간대가 있는 ISO 8601을 쓴다. 하루 예약 횟수는 한국 날짜 기준이다.
- 예약 단위, 유예 시간 등 정책 수치는 코드에 쓰지 말고 환경변수로 둔다.
- 저장소에는 개발용 기본 비밀번호만 둔다. 실제 비밀번호는 `.env`(로컬)와 Secret(Kubernetes)에만 두고 커밋하지 않는다.

## 상태값
- charger_status: AVAILABLE, RESERVED, CHARGING, COMPLETED, OVERSTAYED, MAINTENANCE
- reservation_status: CONFIRMED, CHECKED_IN, IN_PROGRESS, COMPLETED, CANCELLED, NO_SHOW
- waiting_status: WAITING, ASSIGNED, CANCELLED, EXPIRED
- charging_status: CHARGING, COMPLETED, OVERSTAYED, FINISHED

## 현재 상태
- 완료: 로그인·회원가입, 손님 메뉴별 페이지(홈·예약하기·충전·내 예약·알림·도움말), 도움말(FAQ: 정책 숫자는 `/api/reservations/policy`·`/api/chargers/policy`에서 받아 표시), 오늘 예약·취소, 대기·자동 배정, 방문 확인·미방문 자동 취소, 충전 시뮬레이션(경과 시간·충전량·진행률 표시)·차량 이동·미이동 경고(패널티), 예약하기 화면 충전소 지도(Leaflet+OpenStreetMap, `stations.latitude/longitude`), 알림, 관리자 로그인·관리 화면(처리 필요 상자, 오늘 통계(충전량·요금·충전소별 예약률·시간대별 예약 수, 화면에서 계산), 마지막 갱신 시각·연결 상태, 점검 시 남은 예약 옮기기·취소, 충전기 점검, 오늘 예약·대기, 관리자 취소, 충전 현황, 회원별 패널티)
- 완료(AI): 관리자 AI 분석(질문형 통계 브리핑, 기간 읽기, 근거 데이터 표시, 시연용 지난 기록 만들기·지우기)
- 완료(AI): 고객 AI 도우미 1단계 = 도움말 화면의 도움말 챗봇(질문 → 관련 도움말 → Gemma 답, 관련 도움말 바로 열기)
- 진행 중: stud03 배포용 설정(Gemma 12b 사용)
- 남은 것(여유 있으면): 관리자 충전소 관리
- Kubernetes: `k8s.yaml`(네임스페이스 `ev-charging`, 이미지 `chaewon223/ev-*`, `database/Dockerfile`=db-init 이미지). 손님 화면만 LoadBalancer 80, 관리자·백엔드·DB는 ClusterIP(관리자는 port-forward). 서비스 이름·포트는 compose와 같게 둔다(nginx 설정 공유). 빌드·push·apply는 사용자가 직접 한다.

## 아직 정하지 않은 것 (임의로 확정하지 말고 사용자에게 묻기)
- 미방문 유예(제안 5분), 차량 이동 유예(제안 10분)
- 자동 배정된 사람의 방문 유예 시간과 최소 잔여 시간
- 관리자 기능 범위 (충전소·정책·미이동 관리를 빼자는 메모가 있음)
- 역할 분담 초안: A는 charger + 사용자 화면, B는 reservation + notification + 관리자 화면

## 설계 제안 (구현 전 팀원과 확인)
- 예약 API는 `/api/reservations/...` 아래에 모은다. `/api/chargers`, `/api/users`를 여러 서비스가 나눠 쓰면 nginx 경로가 꼬인다.
- 중복 예약은 DB 제약으로 막는다: 슬롯의 `(charger_id, start_time)`과 `(user_id, start_time)`을 각각 유일하게 한다.
- 알림 실패로 예약을 되돌리지 않는다. 재요청은 같은 `event_id`로 중복을 막는다. (구현됨: 알림은 DB 처리 후 `Notifier`가 비동기로 보내고, 생성 API `/internal/notifications`는 손님 nginx에 연결하지 않는다.)
- 서비스 간 호출에는 timeout을 둔다. 스케줄러가 있는 서비스는 replica 1개로 시작한다.
