# Edu-Collector

무료 웨비나·온라인 강의를 모아 알려 주고, **다시보기**·**발표자료**를 찾아 주는 프로젝트입니다. 두 가지로 쓸 수 있습니다.

| 폴더 | 내용 |
|---|---|
| [`android/`](android) | **안드로이드 앱(서버리스)** — 기기에서 직접 수집하고, 백그라운드로 주기 수집해 새 강의·아침 요약을 알림(텔레그램 봇으로도). 마이페이지(로그인 없음) 정보로 자동 신청, 관심 키워드로 개발 밖 분야도. 서버 `.env` 값은 앱에 한 번 가져와 기기에만 저장. 설명·출시 절차는 [`android/README.md`](android/README.md) |
| [`server/`](server) | Node.js 백엔드 — 수집·자동 신청·텔레그램 알림·발표자료 저장·REST API. 아래 내용은 모두 서버 설명입니다. **2026-12-12 에그호스팅 배포를 내렸습니다**(앱으로 대체) — 아래 공개 주소·봇 명령어는 서버를 다시 띄울 때만 동작합니다 |

- 텔레그램 봇: [@EduCollector_bot](https://t.me/EduCollector_bot)
- API: https://web-hosting.eggsite.app/edu-collector/

## 하는 일

| 기능 | 소스 | 동작 |
|---|---|---|
| 무료 강의 수집 | [Dev-Event](https://github.com/brave-people/Dev-Event), [이벤터스](https://event-us.kr), [온오프믹스](https://onoffmix.com) | 무료·온라인 IT(개발·AI·클라우드·데이터·보안 등) 강의를 매일 00시에 수집. 같은 행사가 여러 곳에 올라와 있으면 하나로 합침 |
| 강의 일시 | 이벤터스·온오프믹스 목록, 행사 페이지(JSON-LD·본문) | Dev-Event 는 대개 신청 마감만 알려 주므로 페이지를 읽어 실제 강의 일시를 채움 |
| 자동 신청 | — | 마감 전인 강의를 이벤터스 비회원 신청·구글폼으로 자동 신청하고, 안 되는 곳은 링크와 이유를 알림 |
| 다시보기 | [Dev-Event-Replay](https://github.com/brave-people/Dev-Event-Replay) | 행사별 유튜브 재생목록과 세션(영상)·발표자 목록 |
| 발표자료 | 세션 영상 설명란, 끝난 행사 페이지 | PDF·PPT·Speaker Deck·Google Slides 를 서버에 내려받기, SlideShare 등은 링크로 |
| 텔레그램 알림 | — | 매일 07시에 오늘·내일 강의, 자동 신청 결과(완료·직접 신청 필요), 새 다시보기·발표자료를 한 번에 |

---

## 사용법

### 1. 처음 한 번: 봇 시작하기

텔레그램에서 [@EduCollector_bot](https://t.me/EduCollector_bot) 을 열고 **`/start`** 를 보냅니다.
텔레그램 봇은 사용자가 먼저 말을 걸기 전에는 메시지를 보낼 수 없으므로, 이 단계를 해야 알림이 옵니다.

### 2. 알림 받기 (자동)

| 시각(KST) | 하는 일 |
|---|---|
| **00:00** | 세 출처에서 강의를 모아 강의 일시를 채운 뒤, **마감 전인 무료 온라인 강의를 모두 자동으로 신청**합니다(아래 '자동 신청'). 한밤에는 알림을 보내지 않습니다. 다시보기·발표자료도 이때 수집합니다. |
| **07:00** | ☀️ **정리 메시지** 한 통: 📌 오늘 강의 · 🗓 내일 강의(✅ 신청됨 / ✋ 직접 신청 필요 표시) · ✅ 자동 신청 완료 · ✋ 직접 신청 필요(링크·이유) · ⚠️ 실패 · 🎥 새 다시보기 · 📎 새 발표자료 |

두 시각은 `.env` 의 `COLLECT_TIMES`·`DIGEST_TIMES` 로 바꿀 수 있습니다(쉼표로 여러 개, 예: `DIGEST_TIMES=07:00,18:00`). 서버가 재시작되어 시각을 놓쳐도 30분 안이면 이어서 실행합니다.

#### 자동 신청

`.env` 의 `PROFILE_NAME`·`PROFILE_EMAIL`·`PROFILE_PHONE` 으로 신청합니다. 사용자가 할 일은 없고, 결과만 07시에 알려 줍니다.

| 신청 경로 | 처리 |
|---|---|
| 이벤터스 자체 신청 | **비회원 신청**으로 자동 신청. 마케팅 수신 동의는 '동의하지 않음'. 소속은 '개인', 부서·직함은 '없음'(`PROFILE_COMPANY`·`PROFILE_DEPARTMENT`·`PROFILE_JOB` 으로 변경) |
| 구글폼(직접·이벤터스 외부 링크·온오프믹스 본문) | 모든 필수 질문에 확실히 답할 수 있을 때만 제출 |
| 온오프믹스, 주최사 사이트, Luma 등 | ✋ 직접 신청 필요 — 링크와 이유를 알림 |

- 답하는 질문: 이름·이메일·연락처·소속, **필수** 개인정보 동의(선택·마케팅 동의는 체크하지 않거나 '동의하지 않음'), 참여 방법(온라인), 알게 된 경로, 사전 질문(필수면 '없습니다.').
- 답하지 않는 질문: 생년월일·성별·경력·직업·자격(내일배움카드 등)·지역 조건 — 사실과 다르게 답할 수 없으므로 그 강의는 직접 신청 필요로 돌립니다.
- 이벤터스 이메일 인증·회원 전용 행사도 직접 신청 필요로 분류합니다.
- 일시적 오류는 다음 수집 때 최대 3번 다시 시도합니다. 끄려면 `AUTO_REGISTER=false`.
- 직접 신청 필요 강의는 처음 한 번, 그리고 마감 이틀 전부터 다시 알립니다. 전체 목록은 `/queue`.

`NOTIFY_INSTANT=true` 로 두면 정리 시각을 기다리지 않고 수집 즉시 새 강의·다시보기·발표자료를 알립니다.

### 3. 명령어로 찾아보기

| 명령어 | 설명 | 예 |
|---|---|---|
| `/queue` | 신청 현황 — 자동 신청 완료·직접 신청 필요(소유자 전용) | |
| `/upcoming` | 접수 중·예정된 무료 온라인 강의 | |
| `/today` | 오늘·내일 강의, 오늘 접수 마감 | |
| `/replay` | 최근 다시보기 행사 | |
| `/replay 키워드` | 다시보기 세션 검색(제목·발표자·행사명) | `/replay 쿠버네티스` |
| `/materials` | 최근 발표자료 | `/materials MCP` |
| `/status` | 수집 현황(건수, 마지막 수집 시각) | |
| `/profile` | 신청용 기본 정보(소유자 전용) | |
| `/start` · `/stop` | 알림 구독 · 해지 | |

### 4. 신청용 기본 정보

강의 신청 폼에 매번 같은 정보를 쓰므로, 서버 `.env` 의 기본 정보를 함께 보여 줍니다.

- 소유자에게 가는 정리 메시지·`/upcoming`·`/today` 끝에 `📝 신청용: 이메일 · 전화` 가 붙습니다. 항목을 탭하면 복사됩니다.
- `/profile` 로 언제든 다시 볼 수 있습니다.
- **소유자(`TELEGRAM_CHAT_IDS`)에게만** 보입니다. 다른 사람이 `/start` 로 구독해도, 공개 API 를 호출해도 나오지 않습니다.
- 정보를 바꾸려면 서버 `.env` 의 `PROFILE_NAME`·`PROFILE_EMAIL`·`PROFILE_PHONE` 을 고치고 앱을 재시작합니다.

### 5. API 로 조회하기

브라우저나 `curl` 로 바로 열 수 있습니다(JSON). 목록은 `limit`(최대 500)·`offset` 으로 나눠 받습니다.

```bash
BASE=https://web-hosting.eggsite.app/edu-collector

curl "$BASE/"                                  # 서비스 정보·통계·마지막 수집 결과
curl "$BASE/api/events"                        # 접수 중·예정된 무료 온라인 강의(lectureStart·registerDue 포함)
curl "$BASE/api/events?source=eventus"         # 이벤터스에서 온 것만(dev-event|eventus|onoffmix)
curl "$BASE/api/events?status=past"            # 지난 강의
curl "$BASE/api/events?scope=all&tag=AI"       # 필터 밖(유료·오프라인 등)까지, AI 분류만
curl "$BASE/api/events/today"                  # 오늘·내일, 오늘 마감
curl "$BASE/api/replays?year=2026"             # 2026년 다시보기 행사
curl "$BASE/api/replays/2026-ifkakao"          # 행사 세션(영상) + 발표자료
curl -G "$BASE/api/sessions" --data-urlencode "q=쿠버네티스"   # 세션 검색
curl "$BASE/api/materials?downloadable=1"      # 내려받을 수 있는 발표자료
curl -OJ "$BASE/materials/<id>"                # 발표자료 파일 받기
```

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/` | 서비스 정보·통계·마지막 수집 결과 |
| GET | `/health` | 상태 |
| GET | `/api/events?status=open\|past\|all&scope=matched\|all&source=&q=&tag=` | 강의(행사) 목록. `lectureStart`·`lectureEnd`(강의 일시), `registerDue`(신청 마감), `sources`. 신청 정보 `reg` 는 관리자 토큰이 있을 때만 |
| GET | `/api/events/today` | 오늘·내일 일정, 오늘 접수 마감 |
| GET | `/api/events/:id` | 행사 상세 |
| GET | `/api/replays?year=&q=&tag=` | 다시보기 행사 목록 |
| GET | `/api/replays/:slug` | 다시보기 행사 + 세션 + 발표자료 |
| GET | `/api/sessions?q=` | 세션 검색 |
| GET | `/api/materials?q=&downloadable=1` | 발표자료 목록 |
| GET | `/materials/:id` | 발표자료 파일(서버에 없으면 원본으로 302) |

### 6. 관리자 API

`Authorization: Bearer <ADMIN_TOKEN>` 헤더가 필요합니다. 토큰은 서버·로컬 `.env` 의 `ADMIN_TOKEN` 입니다.

```bash
AUTH="Authorization: Bearer $ADMIN_TOKEN"
curl -X POST -H "$AUTH" "$BASE/api/collect"         # 00시를 기다리지 않고 지금 수집·자동 신청
curl -X POST -H "$AUTH" "$BASE/api/register?dryRun=1"   # 제출 없이 자동 신청 가능 여부만 확인(dryRun 빼면 실제 신청)
curl -X POST -H "$AUTH" "$BASE/api/telegram/test"   # 텔레그램 연결 테스트 메시지
curl -X POST -H "$AUTH" "$BASE/api/digest"          # 07시 정리 메시지 지금 보내기
curl -H "$AUTH" "$BASE/api/registrations?status=registered"   # 신청 현황(registered|manual|failed|pending|all)
curl -H "$AUTH" "$BASE/api/profile"                 # 신청용 기본 정보 확인
```

### 7. 설정 바꾸기

설정은 모두 환경변수이며 `server/.env` 로 넣습니다. 항목과 설명은 [`server/.env.example`](server/.env.example) 에 있습니다.
자주 바꾸는 것:

| 변수 | 기본값 | 설명 |
|---|---|---|
| `EVENT_REQUIRE_TAGS` | `무료,온라인` | 모두 있어야 알림. 오프라인 무료 강의도 받으려면 `무료` |
| `EVENT_EXCLUDE_TAGS` | `대회,유료` | 하나라도 있으면 제외 |
| `COLLECT_TIMES` | `00:00` | 수집·자동 신청 시각(KST, 쉼표로 여러 개) |
| `AUTO_REGISTER` | `true` | 자동 신청 켜기·끄기 |
| `PROFILE_NAME` · `PROFILE_EMAIL` · `PROFILE_PHONE` | | 신청서에 쓰는 정보 |
| `PROFILE_COMPANY` · `PROFILE_DEPARTMENT` · `PROFILE_JOB` | (비움) | 비우면 소속 '개인', 부서·직함 '없음' |
| `DIGEST_TIMES` | `07:00` | 텔레그램 정리 발송 시각(KST, 쉼표로 여러 개) |
| `COLLECT_INTERVAL_MIN` | `0` | 0 보다 크면 위 시각과 별개로 N분마다 추가 수집 |
| `NOTIFY_INSTANT` | `false` | true 면 수집 즉시 알림(정리 시각을 기다리지 않음) |
| `IT_KEYWORDS` | AI,개발,클라우드,… | IT 강의 판별 키워드(이벤터스 IT 외 분야·온오프믹스) |
| `EVENT_EXCLUDE_TITLE` | 모집\|부트캠프\|자동매매\|… | 제목이 이 정규식에 맞으면 제외(모집 공고·재테크 등) |
| `EVENTUS_ENABLED` · `ONOFFMIX_ENABLED` | `true` | 출처 켜고 끄기 |
| `EVENTUS_CATEGORIES` | `IT/프로그래밍,과학기술` | 키워드 없이도 받는 이벤터스 분야 |
| `ONOFFMIX_KEYWORDS` | 웨비나,온라인,세미나,… | 온오프믹스 제목 검색어 |
| `TELEGRAM_CHAT_IDS` | | 소유자 chat id — 항상 알림을 받고 신청용 정보를 봄 |
| `TELEGRAM_ALLOWED_CHAT_IDS` | | 채우면 이 대화들만 봇 사용 가능(비우면 누구나 `/start` 로 구독) |
| `MATERIALS_MAX_TOTAL_MB` | `1000` | 발표자료 저장 용량 한도. 넘으면 링크만 저장 |

에그호스팅에서는 `edu-collector/.env` 를 고친 뒤 앱을 재시작합니다(에그호스팅 MCP `write_file` → `restart_app`).

---

## 로컬 실행

Node.js 18.18 이상. 외부 패키지가 없어 `npm install` 이 필요 없습니다.

```bash
cd server
cp .env.example .env    # 값 채우기
npm start               # 서버 + 스케줄러 + 텔레그램 봇
npm run collect         # 서버 없이 한 번 수집(점검용)
npm test
```

같은 봇 토큰으로 서버와 로컬을 동시에 띄우면 명령어 폴링이 충돌합니다(텔레그램 409). 로컬에서는 `TELEGRAM_COMMANDS=false` 로 두거나 토큰을 비워 두세요.

## 배포 (에그호스팅)

- 서비스 `web-hosting`, 앱 `edu-collector`, 경로 `/edu-collector` (라우트 프록시가 접두사를 떼고 넘기므로 앱은 루트 기준).
- `deploy_project` 에 `server/` 안의 `package.json` 과 `src/` 전체를 `files` 로 보냅니다. 경로는 `server/` 를 뺀 `package.json`, `src/...` 그대로(일부만 보내면 병합되지 않음). 기본은 무중단(블루그린).
- `.env` 는 `edu-collector/.env`, 데이터는 `edu-collector/data/`(db.json, materials/) — 둘 다 슬롯 바깥이라 재배포해도 유지됩니다.

## 기술 스택과 선택 이유

- **Node.js (ESM, 의존성 0)** — 일은 대부분 HTTP 요청·텍스트 파싱이라 I/O 위주입니다. 배포 대상(1vCPU·2GB, 앱 여러 개 동거)에서 가볍게 돌고, 내장 `fetch`·`node:http`·`node:test` 만 써서 빌드·설치 단계에서 깨질 일이 없습니다.
- **JSON 파일 저장소** — 데이터가 작고(행사 수백·세션 수천) 프로세스가 하나라 DB 서버가 필요 없습니다. 원자적 쓰기(임시 파일→rename)로 깨짐을 막습니다. 규모가 커지면 `src/store.mjs` 만 SQLite 등으로 바꾸면 됩니다.
- **프로세스 내 스케줄러** — cron 이 없는 호스팅에서도 동작합니다. 실행 기록을 저장소에 남겨 재시작해도 같은 시각에 두 번 돌지 않습니다.
- **텔레그램 Bot API 직접 호출** — 발송과 롱폴링만 쓰므로 라이브러리가 필요 없습니다.

## 구조

```
server/
  package.json
  .env.example
  src/
    server.mjs            진입점(설정 → 저장소 → 텔레그램 → 스케줄러 → API), 봇 명령어
    config.mjs            환경변수·.env
    store.mjs             JSON 저장소
    jobs.mjs              수집 → 자동 신청 → 정리 알림, 스케줄러
    events.mjs            출처 공용 강의 레코드(마감·강의 일시, 중복 합치기)
    api.mjs               REST API
    queries.mjs           API·봇 공용 조회
    collectors/
      dev-event.mjs       Dev-Event 다가오는 행사
      eventus.mjs         이벤터스 검색 API
      onoffmix.mjs        온오프믹스 목록·상세
      lecture-time.mjs    행사 페이지에서 강의 일시 읽기
      replay.mjs          다시보기
      materials.mjs       발표자료 탐색·다운로드
    register/
      index.mjs           자동 신청(경로 판별·결과 기록)
      eventus.mjs         이벤터스 비회원 신청
      google-form.mjs     구글폼 제출
      answer.mjs          신청서 질문 자동 답변 규칙
    notify/
      telegram.mjs        봇(발송·명령어)
      messages.mjs        메시지 포맷
  test/                 파서·알림 단위 테스트
android/
  app/src/main/java/com/glorygem/educollector/
    data/               기기 저장소(Repo)·수집(Collector)·규칙(Rules)·설정(Prefs)·계정 암호화(Secrets)
      source/           Dev-Event·이벤터스·온오프믹스·강의 일시·다시보기 파서(서버 collectors 포팅)
      register/         신청: 자동 답변·이벤터스·구글폼(서버 register 포팅)
    work/               WorkManager 주기 수집·아침 요약, 알림
    ui/                 화면(강의·신청·다시보기·마이·설정), 앱 안 웹 화면(로그인·직접 신청)
docs/privacy.md         앱 개인정보처리방침
```
