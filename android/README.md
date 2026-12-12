# Edu-Collector 안드로이드 앱 (서버리스)

서버 없이 **기기에서 직접** 무료 온라인 IT 강의를 모으고, **백그라운드로 주기 수집해 알림**을 보내는 앱입니다.
Kotlin · Jetpack Compose(Material 3) · WorkManager. 네트워크·JSON 은 외부 라이브러리 없이 `HttpURLConnection` + `org.json`.

## 하는 일

| 기능 | 내용 |
|---|---|
| 수집 | Dev-Event README, 이벤터스 검색 API, 온오프믹스 목록 → 무료·온라인 IT 강의만 골라 같은 행사를 합침. 강의 일시를 모르면 행사 페이지(JSON-LD·본문)에서 읽음. Dev-Event-Replay 다시보기 목록(세션은 열 때 받음) |
| 백그라운드 수집 | WorkManager 주기 작업(3·6·12·24시간, 기본 6시간, 네트워크 연결 시). 재부팅 뒤에도 유지 |
| 알림 | 새 강의(묶음 알림), 새 다시보기, **아침 요약**(기본 07:00 — 오늘·내일 강의, 오늘 신청 마감, 새 강의). 알림을 누르면 해당 화면 |
| 화면 | 강의(오늘·내일 / 접수 중 / 지난 강의, 검색, NEW 표시), 다시보기(행사 → 세션 영상), 설정(수집 주기·출처·알림·요약 시각, 마지막 수집 결과) |
| 저장 | 앱 전용 폴더의 `store.json`(원자적 쓰기). 끝난 지 90일 지난 강의는 지움 |

- 수집 규칙은 서버(`server/src`)와 같습니다 — `data/Rules.kt`(키워드·필터·중복 합치기), `data/source/*`(파서). 서버 테스트와 같은 입력으로 `ParsersTest` 가 확인합니다.
- 첫 수집 때 이미 있던 강의는 알리지 않습니다(알림 폭탄 방지). 그 뒤 새로 찾은 것만 알립니다.
- 서버에만 있는 기능: 자동 신청(개인정보로 신청서 제출), 발표자료 파일 저장, 텔레그램 봇.
- 백그라운드 실행 시각은 Android 의 배터리 최적화(Doze)에 따라 조금 늦어질 수 있습니다.

## 빌드

JDK 17 이상, Android SDK(compileSdk 36). `local.properties` 에 `sdk.dir` 가 있어야 합니다(Android Studio 로 열면 자동 생성).

```bash
cd android
./gradlew testDebugUnitTest      # 단위 테스트(파서·날짜)
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk (패키지명 .debug — 출시본과 같이 설치됨)
./gradlew bundleRelease          # app/build/outputs/bundle/release/app-release.aab (Play 스토어 업로드용)
```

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
   - 데이터 보안: 수집·공유하는 사용자 데이터 없음, 전송 암호화(HTTPS) 사용.
   - 광고 없음, 대상 연령 등.
5. 개인 개발자 계정은 **비공개 테스트(테스터 12명 이상, 14일)** 를 거쳐야 프로덕션 출시를 신청할 수 있습니다.

### 버전 올릴 때마다

1. `app/build.gradle.kts` 의 `versionCode` 를 1 올리고 `versionName` 을 바꿉니다.
2. `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab` 업로드.
   R8 매핑 파일 `app/build/outputs/mapping/release/mapping.txt` 도 함께 올리면 비정상 종료 기록을 읽을 수 있습니다.
