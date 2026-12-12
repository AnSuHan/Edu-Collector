# Edu-Collector 안드로이드 앱 (서버리스)

서버 없이 **기기에서 직접** 무료 온라인 강의를 모으고, **백그라운드로 주기 수집해 알림**을 보내고, **마이페이지 정보로 신청**까지 하는 앱입니다.
Kotlin · Jetpack Compose(Material 3) · WorkManager. 네트워크·JSON 은 외부 라이브러리 없이 `HttpURLConnection` + `org.json`.

## 하는 일

| 기능 | 내용 |
|---|---|
| 수집 | Dev-Event README, 이벤터스 검색 API, 온오프믹스 목록 → 무료·온라인 강의 중 **관심 분야**(개발·IT + 사용자가 넣은 키워드)만 골라 같은 행사를 합침. 강의 일시를 모르면 행사 페이지(JSON-LD·본문)에서 읽음. Dev-Event-Replay 다시보기 목록(세션은 열 때 받음) |
| 신청 | 마이페이지(로그인 없음)의 이름·휴대폰·이메일로 신청. 이벤터스 비회원 신청 → 회원 전용이면 앱 안에서 로그인해 둔 세션으로 재시도, 구글폼 제출. 답할 수 없는 필수 질문·결제·파일 첨부·온오프믹스 회원 신청 등은 '직접 신청 필요'로 분류하고 이유를 남김. '자동 신청'을 켜면 수집할 때마다 신청 |
| 신청 현황 | **미신청 / 직접 신청 필요 / 신청함** 으로 구분. 직접 신청은 앱 안 웹 화면에서 하고 '신청 완료로 표시' |
| 사이트 계정 | 이벤터스·온오프믹스 아이디·비밀번호를 마이페이지에 저장(Android Keystore 로 암호화). 앱 안 웹 화면의 로그인 칸에 자동으로 채워 줌(로그인 버튼은 사용자가 누름) |
| 백그라운드 수집 | WorkManager 주기 작업(3·6·12·24시간, 기본 6시간, 네트워크 연결 시). 재부팅 뒤에도 유지 |
| 텔레그램 | 마이페이지에 봇 토큰(Keystore 암호화)·채팅 ID 를 넣고 켜면, 새 강의·새 다시보기·신청 결과·아침 요약을 **기기에서 직접** 텔레그램 봇으로도 보냄(서버와 같은 형식). '채팅 ID 찾기'·'시험' 버튼 |
| 설정 가져오기 | 서버에서 쓰던 `.env`(KEY=VALUE)를 파일·붙여넣기로 **한 번** 가져와 기기 설정으로 옮김(PROFILE_*, TELEGRAM_BOT_TOKEN·CHAT_IDS, EVENTUS_*, ONOFFMIX_*, INTEREST_KEYWORDS, AUTO_REGISTER). 앱은 `.env` 파일을 계속 읽지 않고, 그 밖의 키(ADMIN_TOKEN 등)는 버림 |
| 알림 | 새 강의(묶음 알림), 새 다시보기, 신청 결과(자동 신청 완료·직접 신청 필요), **아침 요약**(기본 07:00 — 오늘·내일 강의, 오늘 신청 마감, 새 강의). 알림을 누르면 해당 화면 |
| 화면 | 강의(오늘·내일 / 접수 중 / 지난 강의, 검색, NEW 표시), 신청(미신청 / 직접 신청 필요 / 신청함), 다시보기(행사 → 세션 영상), 마이(내 정보·자동 신청·관심 분야·사이트 계정), 설정(수집 주기·출처·알림·요약 시각, 마지막 수집 결과) |
| 저장 | 앱 전용 폴더의 `store.json`(원자적 쓰기). 끝난 지 90일 지난 강의는 지움 |

- 수집·신청 규칙은 서버(`server/src`)와 같습니다 — `data/Rules.kt`(키워드·필터·중복 합치기), `data/source/*`(파서), `data/register/*`(신청: 자동 답변·이벤터스·구글폼). 서버 테스트와 같은 입력으로 `ParsersTest`·`RegisterTest` 가 확인합니다.
- 신청서 자동 답변은 확실한 것(이름·연락처·이메일·소속, 필수 개인정보 동의, 온라인 참여, 사전 질문 '없습니다.')만 채웁니다. 생년월일·경력 같은 필수 질문이 있으면 지어내지 않고 '직접 신청 필요'로 둡니다.
- 첫 수집 때 이미 있던 강의는 알리지 않습니다(알림 폭탄 방지). 그 뒤 새로 찾은 것만 알립니다.
- 서버에만 있는 기능: 발표자료 파일 저장, 텔레그램 봇 명령어(/today 등). 앱은 알림 보내기만 합니다.
- 백그라운드 실행 시각은 Android 의 배터리 최적화(Doze)에 따라 조금 늦어질 수 있습니다.

## 빌드

JDK 17 이상, Android SDK(compileSdk 36). `local.properties` 에 `sdk.dir` 가 있어야 합니다(Android Studio 로 열면 자동 생성).

```bash
cd android
./gradlew testDebugUnitTest      # 단위 테스트(파서·날짜)
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk (패키지명 .debug — 출시본과 같이 설치됨)
./gradlew bundleRelease          # app/build/outputs/bundle/release/app-release.aab (Play 스토어 업로드용)
```

### 개인용 빌드(설정을 넣은 APK)

내 기기에만 설치할 APK 에 `.env` 값을 미리 넣을 수 있습니다. 허용된 키만 골라 `assets/bundled.env` 로 들어가고, 앱이 처음 켜질 때 한 번(내용이 바뀌면 다시) 기기 설정으로 옮깁니다. 옵션을 주지 않으면 아무것도 넣지 않습니다.

```bash
./gradlew assembleDebug -PbundleEnv=../server/.env "-PbundleExtra=AUTO_REGISTER=true"
```
- `ALREADY_REGISTERED=<주소> <주소> …` 를 넣으면 그 강의들은 '이미 신청함'으로 표시만 하고 다시 신청하지 않습니다(다른 곳에서 이미 신청한 강의의 중복 신청 방지).
- 이런 APK 에는 개인 정보·봇 토큰이 들어 있으므로 **배포·공유·커밋하지 않습니다.** 출시용 빌드에는 이 옵션을 쓰지 않습니다.

### 백그라운드 작업 직접 확인(디버그 빌드)

```bash
adb shell dumpsys jobscheduler | grep educollector.debug          # 예약된 작업 번호
adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler com.glorygem.educollector.debug <번호>
```
주기 수집 작업은 예약 시각 전에 강제로 돌리면 WorkManager 가 미루므로, 앱의 새로고침(지금 수집) 뒤 홈으로 나가서 확인하는 편이 쉽습니다. 아침 요약은 위 명령으로 바로 돌릴 수 있습니다.

## Play 스토어 출시

### 처음 한 번

1. **업로드 키 만들기** — 잃어버리면 업데이트를 못 올리니(Play 앱 서명을 쓰면 재설정 요청은 가능) 안전한 곳에 백업합니다.
   ```bash
   cd android
   keytool -genkeypair -v -keystore upload-keystore.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   cp keystore.properties.example keystore.properties   # 비밀번호 채우기
   ```
   `keystore.properties`·`*.jks` 는 `.gitignore` 에 들어 있어 커밋되지 않습니다.
2. **Play Console** 에서 앱 만들기(패키지명 `com.glorygem.educollector`, 이후 바꿀 수 없음) → Play 앱 서명 사용.
3. **스토어 등록정보**: 앱 이름·설명, 아이콘 512×512 PNG, 그래픽 이미지 1024×500, 휴대전화 스크린샷 2장 이상.
4. **앱 콘텐츠**
   - 개인정보처리방침 URL: 저장소의 [`docs/privacy.md`](../docs/privacy.md) 를 공개 주소로 올려 그 URL 을 넣습니다(예: GitHub Pages).
   - 데이터 보안: 개발자가 수집하는 데이터는 없음. 단, 이름·휴대폰·이메일을 **사용자 요청에 따라** 신청 사이트로 보내므로 '개인 정보(이름·이메일·전화번호) — 공유: 사용자가 시작한 전송' 으로 신고하는 것이 안전합니다. 전송 암호화(HTTPS) 사용, 데이터 삭제는 앱 안에서 가능.
   - 광고 없음, 대상 연령 등.
5. 개인 개발자 계정은 **비공개 테스트(테스터 12명 이상, 14일)** 를 거쳐야 프로덕션 출시를 신청할 수 있습니다.

### 버전 올릴 때마다

1. `app/build.gradle.kts` 의 `versionCode` 를 1 올리고 `versionName` 을 바꿉니다.
2. `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab` 업로드.
   R8 매핑 파일 `app/build/outputs/mapping/release/mapping.txt` 도 함께 올리면 비정상 종료 기록을 읽을 수 있습니다.
