# ev-charging-system
전기차 충전기 예약 및 통합 관리 시스템

현재 동작: 로그인 → 오늘 예약·대기 → 방문 확인(미방문 자동 취소·대기자 배정) → 충전 시뮬레이션 → 차량 이동(미이동 경고) → 알림, 관리자 화면

`브라우저 → frontend(nginx, 로그인 확인) → charger / reservation / notification 서비스(Spring Boot) → MySQL`

## 실행
1. Docker Desktop 실행
2. `docker compose up -d --build`

`.env`는 없어도 됩니다. **이미 `.env`를 만들어 쓰고 있다면 지우거나 바꾸지 말고 그대로 두세요.**

## 팀원 전달 사항
> **pull 받은 뒤 꼭 [UPDATE_NOTES.md](UPDATE_NOTES.md)를 보세요.** 날짜별로 "할 일"(특히 `.env`에서 지우거나 바꿀 값)이 정리돼 있어요.
> Claude Code에서는 "UPDATE_NOTES 보고 내 .env 확인해줘"라고 하면 돼요.

- **시연 영상 순서·대본은 [DEMO_SCRIPT.md](DEMO_SCRIPT.md)** (촬영 전 준비, 장면별 할 일과 말할 내용, 5분 시간 배분)
- **AI(Gemma) 기능용 새 서비스 `ai-service`(8004)와 `ollama`가 생겼어요.** pull 후 `docker compose up -d --build`만 하면 돼요
  - 처음 한 번은 Ollama 이미지와 작은 Gemma 모델(gemma3:1b, 약 0.8GB)을 내려받아서 오래 걸려요. 다 받기 전에도 다른 기능은 그대로 돼요
  - 노트북의 gemma3:1b는 **개발 확인용**이라 답이 엉성해요. 시연은 학교 클러스터(stud03)의 **gemma3:12b**로 할 예정이고, 같은 질문으로 답 품질을 확인했어요
  - **관리자 AI 분석**(관리자 화면 맨 위 [AI 분석]): "최근 일주일 문제 얼마나 있어?", "언제 이용자가 많았어?"처럼 물으면 Gemma가 통계를 보고 브리핑해요. 숫자는 서버가 세고 AI는 해석만 해요
  - [시연용 지난 기록] → [지난 2주 기록 만들기]: 시연 회원(시연회원01~20, 로그인 불가)의 지난 2주 예약·충전·미방문·미이동·고장 신고를 만들어요. 실제 회원 기록은 건드리지 않아요
  - **도움말 챗봇**(손님 [도움말] 맨 위 [AI에게 물어보기]): "늦으면 어떻게 돼요?"처럼 물으면 관련 도움말을 찾아 Gemma가 답하고, [관련 도움말]을 누르면 그 항목이 열려요. AI가 꺼져 있으면 관련 도움말 원문으로 대신 답해요. **도움말 글(`frontend/user/faq.html`)을 바꾸면 `ai-service/src/main/resources/customer/faq.txt`도 같이 바꿔 주세요**
  - **고객 AI 도우미는 팀원 담당**이에요: `ai-service`의 `controller/customer`, `service/customer`(설명은 `controller/customer/package-info.java`)와 `frontend/user/`. 주소는 `/api/ai/...`(손님 nginx에 연결돼 있고 로그인하면 `X-User-Id` 헤더가 와요)
- 서비스 하나만 다시 빌드했으면(`docker compose up -d --build ai-service` 등) **`docker compose restart frontend admin-frontend`도 해 주세요.** nginx가 예전 주소를 기억해서 504가 나요 (전체 `docker compose up -d --build`는 자동으로 다시 시작돼요)
- **Kubernetes 배포 파일 `k8s.yaml`이 생겼어요.** 실행 방법은 아래 "Kubernetes로 실행". compose 실행 방법은 그대로예요

- **예약 시간이 30분 단위**예요 (매시 00·30분 시작). `.env`에 `RESERVATION_SLOT_MINUTES=15`가 남아 있으면 지우세요
- **예약할 때 이용 시간을 고르고**, "지금 배터리 → 목표"를 넣으면 필요한 시간을 추천해요. 충전 중 바로 다음 칸이 비어 있으면 **[30분 연장]**
- 충전 시간은 **실제처럼**: 0→100% 급속 1시간, 완속 9시간 (64kWh 배터리 가정)
- 하루 **3회**, 하루 총 **급속 1시간 · 완속 10시간**. 한 번 예약은 급속 최대 1시간(법 기준), 완속 최대 10시간
- 완속은 **자정을 넘는 예약**도 돼요 (시작은 오늘, 끝은 다음 날 가능)
- 뒤에 예약이 있으면 충전 후 **5분 안에** 차량 이동, 앞 차가 안 빠진 동안 뒷사람은 미방문 처리되지 않음
- **관리자 화면에 로그인이 생겼어요.** http://localhost:8089 → `admin` / `admin1234` (`.env`의 `ADMIN_USERNAME`, `ADMIN_PASSWORD`로 변경)
  - 충전기 점검 시작/끝, 오늘 예약·대기, 관리자 예약 취소, 충전 현황, 회원별 패널티(미방문·차량 미이동)
  - **점검을 시작하면 그 충전기의 남은 예약은 같은 충전소·같은 종류의 빈 충전기로 옮겨지고, 옮길 곳이 없으면 취소돼요** (손님에게 알림). 확인창에 영향받는 예약 수가 나와요
  - 맨 아래 **오늘 통계**: 충전량·요금 합계, 충전소별 예약률, 시간대별 예약 수 (메뉴 [통계])
  - 맨 위 **처리 필요** 상자(확인 중인 고장 신고, 차량 미이동, 방문 확인 전인 시작된 예약)와 **마지막 갱신 시각**(연결이 끊기면 빨간 경고)
- 손님 화면에 **도움말(FAQ)** 메뉴가 생겼고, 상단 메뉴가 스크롤해도 따라와요
- 화면 개선: 시간 선택 창을 오전·오후·저녁/한 시간 한 줄로 정리, 충전소 카드에 급속·완속 빈 곳 칩, 충전 화면 단계 표시, 내 예약을 이용할 예약/지난 예약으로 나눔, 안내 상자 색(성공·오류) 구분, 관리자 요약 두 묶음·건수 배지·충전기 표 접기·"진행 중만 보기"
- 화면 안내 상자는 `showMessage(대상, 글, 'success'|'error')`로 종류를 고를 수 있어요 (성공은 6초 뒤 사라짐)
- **손님 화면에 [충전] 메뉴가 생겼어요.** 방문 확인 → 충전 시작(현재 배터리 입력) → 진행률 → 충전 종료 → 차량 이동 완료
  - 예약 시작 10분 전부터 방문 확인 가능, 시작 후 5분 안에 안 하면 **미방문으로 자동 취소**되고 대기자에게 배정
  - 충전이 끝나고 10분 안에 차량 이동을 안 누르면 **차량 미이동 경고** 기록 + 알림
  - 앞 차가 안 빠지면 다음 사람은 충전을 시작할 수 없음
- 이 기능이 생기면서 **예전에 만든 지난 예약은 미방문으로 바뀌고 알림이 갈 수 있어요.**
- **예약하기 화면에 충전소 지도**가 생겼어요 (오픈스트리트맵, 인터넷 필요. 지도가 안 떠도 목록은 그대로 동작)
- **충전 화면에 경과 시간·충전한 양(kWh, 64kWh 배터리 가정)·진행률**, 홈에 충전 중 진행 막대
- **충전은 예약 시작 시각부터** 가능 (방문 확인은 10분 전부터 가능하지만, 앞 시간 예약자를 보호하려고 충전은 내 시간부터)
- 손님 화면(8088)도 관리자처럼 **이 PC에서만** 열려요. Windows에서 모든 주소로 열면 WSL이 같은 포트를 중복으로 잡아 화면이 자주 안 열렸기 때문이에요.
  휴대폰 등 다른 기기로 시연할 때만 `.env`에 `FRONTEND_BIND=0.0.0.0`을 넣고 `docker compose up -d`
- **로그인이 생겼어요.** 손님 화면은 로그인해야 쓸 수 있고, 회원가입도 화면에서 할 수 있어요.
  - 시연용 계정: `usera` · `userb` · `userc` / 비밀번호 `1234` (예전 사용자 A·B·C와 같은 사람이라 기존 예약이 그대로 보임)
  - 두 사람을 동시에 보려면 일반 창과 시크릿 창에서 각각 로그인
- 손님 화면은 메뉴별 페이지로 나뉨: 홈(`/user/`), 예약하기(`stations.html`), 내 예약(`my.html`), 알림(`notifications.html`), 로그인(`login.html`)
- 로그인 확인은 nginx가 하고 서비스에는 `X-User-Id` 헤더로 사용자 번호를 넘김. **API를 만들 때 사용자 번호를 요청 값(user_id)으로 받지 말 것**
- 빌드 중 Maven 저장소 연결 오류(`Connect timed out`)가 나면 인터넷이 잠깐 끊긴 것이니 같은 명령을 다시 실행
- 최신 코드 받기: `git pull --rebase origin main` → `docker compose up -d --build`
- DB는 각자 PC에 따로 있어 예약 데이터는 서로 보이지 않음
- 관리자 화면(8089), API(8001·8002), DB(3307)는 실행한 PC에서만 접속 가능. 각자 자기 PC에서는 모두 접속됨
- 손님 주소(8088)에서는 관리자 화면과 `/api/admin`에 접근할 수 없음 (의도한 것)

| 확인 | 주소 |
|---|---|
| 손님 화면 (로그인, 이 PC에서만) | http://localhost:8088/ |
| 관리자 화면 (실행한 PC에서만) | http://localhost:8089/ |
| API | http://localhost:8001/api/stations |
| AI 서비스 상태 | http://localhost:8004/api/ai/status |
| Swagger | http://localhost:8001/swagger-ui.html |
| MySQL (Workbench 등) | localhost:3307 |

- 중지: `docker compose down`
- `git pull` 후에는 `docker compose up -d --build`만 하면 테이블·샘플 데이터도 자동 적용 (기존 데이터 유지)
- DB를 완전히 비우려면 `docker compose down -v` (**데이터가 모두 지워짐**)
- **시연 모드** (몇 분 안에 전체 흐름 보기): `.env`에 아래를 넣고 `docker compose up -d`
  ```
  RESERVATION_SLOT_MINUTES=3
  CHECK_IN_EARLY_SECONDS=180
  NO_SHOW_GRACE_SECONDS=45
  FULL_CHARGE_SECONDS=60
  SLOW_FULL_CHARGE_SECONDS=180
  MOVE_GRACE_SECONDS=30
  NEXT_MOVE_GRACE_SECONDS=20
  ```
  원래대로 돌리려면 그 줄을 지우고 다시 `docker compose up -d`
- Java 코드를 바꿨을 때: `docker compose up -d --build charger-service` 다음 `docker compose restart frontend admin-frontend`
- 테스트: `charger-service` 폴더에서 `./mvnw test` (JDK 17 이상)

## Kubernetes로 실행 (Docker Desktop)
`k8s.yaml` 하나에 전부 들어 있어요. 모두 `ev-charging` 네임스페이스에 만들어져서 다른 실습(`default`의 mysql 등)과 겹치지 않아요.

```powershell
# 0) compose로 띄운 게 있으면 멈추기 (메모리 부족·8089 포트 충돌 방지, 데이터는 유지)
docker compose stop
# 1) 쿠버네티스 대상을 Docker Desktop으로 (stud03 아님)
kubectl config use-context docker-desktop
# 2) 이미지 빌드
docker build -t chaewon223/ev-db-init ./database
docker build -t chaewon223/ev-charger-service ./charger-service
docker build -t chaewon223/ev-reservation-service ./reservation-service
docker build -t chaewon223/ev-notification-service ./notification-service
docker build -t chaewon223/ev-ai-service ./ai-service
docker build --target user -t chaewon223/ev-frontend ./frontend
docker build --target admin -t chaewon223/ev-admin-frontend ./frontend
# 3) Docker Hub에 올리기 (docker login 필요)
docker push chaewon223/ev-db-init
docker push chaewon223/ev-charger-service
docker push chaewon223/ev-reservation-service
docker push chaewon223/ev-notification-service
docker push chaewon223/ev-ai-service
docker push chaewon223/ev-frontend
docker push chaewon223/ev-admin-frontend
# 4) 배포하고 모두 Running(1/1)이 될 때까지 보기 (스프링이 뜨는 데 1~2분)
kubectl apply -f k8s.yaml
kubectl get pods -n ev-charging -w
```

| 화면 | 주소 |
|---|---|
| 손님 화면 | **http://127.0.0.1/** (LoadBalancer 80번) |
| 관리자 화면 | `kubectl port-forward -n ev-charging svc/admin-frontend 8089:80` 실행해 둔 채로 http://localhost:8089/ |

- **`http://localhost`가 가끔 안 열리고 `127.0.0.1`은 되는 이유**: Windows의 WSL(`wslrelay`)이 `[::1]:80`을 중복으로 잡아서 일부 요청이 끊겨요(8088 때와 같은 문제). 브라우저 주소는 `127.0.0.1`을 쓰세요.
- 이미지는 `imagePullPolicy: IfNotPresent`라 내 PC에서 빌드만 해도 실행돼요. push는 다른 PC·클러스터에서 받기 위한 것. 팀원은 `chaewon223` 계정에 push할 수 없으니 이미지 이름을 자기 계정으로 바꿔야 해요.
- 코드를 바꾼 뒤: 해당 이미지를 다시 빌드하고 `kubectl rollout restart deploy/charger-service -n ev-charging`
- 상태·로그: `kubectl get pods -n ev-charging`, `kubectl logs -n ev-charging deploy/reservation-service`
- 지우기(DB 데이터 포함): `kubectl delete namespace ev-charging`
- 비밀번호는 `k8s.yaml`의 Secret `ev-secrets`(개발용 기본값), 시간·횟수 정책은 ConfigMap `ev-policy`. 시연 모드는 ConfigMap 값을 바꾸고 apply 후 `rollout restart`
- 메모리가 부족하면(Docker Desktop 기본 약 8GB) 다른 실습의 Pod를 줄이세요. 부족하면 API 서버가 응답하지 않아요(`TLS handshake timeout`).

## 구조
- `charger-service/` 충전소·충전기, 충전 시뮬레이션·차량 이동·미이동 경고, 충전기 점검 (8001)
- `frontend/` 손님·관리자 화면. 서로 다른 이미지·컨테이너로 실행 (nginx)
- `database/` 테이블, 샘플 데이터, DB 계정
- `reservation-service/` 회원·로그인, 관리자 로그인, 예약·대기·방문 확인·미방문 (8002)
- `notification-service/` 알림 (8003)
- `ai-service/` Gemma(Ollama) AI: 관리자 AI 분석(`admin` 패키지), 고객 AI 도우미(`customer` 패키지, 팀원) (8004). DB 없음, 다른 서비스의 `/internal/stats/...`로 통계를 받음
- `k8s.yaml` Kubernetes 배포 (네임스페이스 `ev-charging`), `database/Dockerfile`은 K8s용 DB 준비 이미지

## 공통 규칙
- Java 17, Spring Boot 4.0.5, 패키지 `com.evcharging.<서비스>`
- DB 컬럼·JSON 키는 `snake_case`, Java·JavaScript 변수는 `camelCase`
- 응답: `{"success": true, "message": "...", "data": ...}` / 실패 시 `error_code` 추가
- 테이블은 `database/`에서만 변경 (`ddl-auto: validate`), 시간은 UTC 저장
- 서비스마다 자기 스키마·DB 계정만 사용
- 시작 전 `git pull --rebase origin main`, 확인된 수정은 바로 커밋·push. 큰 기능은 `feature/*` 브랜치 사용
