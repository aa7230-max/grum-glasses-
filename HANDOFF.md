# HANDOFF — 구름 안경 인수인계

규칙은 `CLAUDE.md`. 새 기록은 **최근 기록** 맨 위에 날짜·시간과 함께 추가하고, 오래된 기록은 그대로 아래로 내려 주세요.
자세한 변경 내역은 `GRUM_FORK.md`.

## 지금 상태 (2026-12-17 23:5x)

- 앱: 구름 안경 `com.seacat.grumeyes` 1.0.4 (versionCode 5, main), 예전 "구름 글라스"(`com.seacat.grumglasses`)와는 별도 앱.
- 설치: 삼성 기기가 직접 설치를 "악성 앱 의심"으로 막음 → 무선 디버깅 ADB로만 설치. `tools/grum-update.sh`가 최신 빌드를 받아 설치.
- 기기: 승룡님 폰 SM-F966N, 안경 **PEJE M08T**(`M08T_E158`, 테무 44,840원, 동반 앱 Prism Pro — HeyCyan/Oudmon 플랫폼, AQC 펌웨어).
  예전 SKY AG-A1은 2026-12-13 반품.
- 첫 화면: 연결 카드(연결됨/연결 중/찾는 중/끊김, 다시 연결·안경 찾기), AI 칩 3개(구름이·제미나이·스카이 기본),
  구름이랑 라이브, 사진·영상·녹음·번역, 앱 칸.
- 서버: clover `/v1/glasses/live/*` 배포됨(2026-12-13 03:4x). 401 응답으로 살아 있음 확인.

## 진행 중

| 누가 | 브랜치 | 하는 일 | 시작 |
|---|---|---|---|
| (비어 있음) | | | |

## 실기기에서 아직 확인 못 한 것

- [ ] 새 앱 단독으로 AG-A1 연결이 유지되는지 (예전 구름 글라스 삭제, HeyCyan 강제 중지 후)
- [ ] 안경 호출 시 "전용 앱과 연결이 끊겼다" 음성이 사라지는지 — 남으면 `grum-log.sh` 로그로 원인 확인
- [ ] AI 칩 "구름이" + 열쇠 입력 후 버튼 질문·구름 라이브가 구름이로 답하는지
- [ ] 라이브 대화가 구름앱 대화창에 `[안경]`으로 쌓이는지
- [ ] 사진·영상 가져오기(Wi-Fi Direct), 번역
- [ ] 키스토어·비밀번호 폰 밖 백업, 무선 디버깅 끄기

## 연결 메모 (블루투스)

- 엔진은 연결되면 `connectionLabel = "Connected - 기기이름"`을 준다. 화면에서 연결 여부를 문자열 일치로 보지 말 것
  (1.0.0 이전에 이 때문에 연결돼도 끊김으로 보였음). 1.0.1부터 `BleOperateManager.isConnected` + `GlassesLinkState` 기준.
- 자동 재연결: `AutoPairManager` 최대 간격 15초. 저장된 MAC이 없으면 재연결하지 않으니 처음엔 "안경 찾기"로 연결.
- 호출어 "헤이 사이언"은 안경 펌웨어 안에 있어 바꾸지 않음. 앱은 연결 때 `aiVoiceWake(true)`로 켜기만 한다
  (`HeyCyanSettingsController`, 선택 기기 종류가 HEY_CYAN일 때만).
- 같은 안경에 앱 둘(HeyCyan·예전 구름 글라스·구름 안경)이 붙으면 서로 끊는다.

## 최근 기록

### 2026-12-17 23:5x · 피클 · 1.0.4 — M08T 기기 인식 (PEJE 안경)
- **왜**: 승룡님의 새 테무 안경이 블루투스 이름 `M08T_E158`로 잡히는데 구름 안경이 "다른 기기"로만 보고 붙지 못했다
  (2026-12-17 23:3x "기기 이름 M08T_E158 확인" + Prism Pro 스크린샷의 "안녕, 사이언" → HeyCyan 동일 플랫폼).
- `BleDeviceClassifier`: `HEY_CYAN_MODEL_NAME`에 `M08T` 추가(`^(?:M02S?|M08T|A02S)_|^CY \d{2}_`).
  이제 `M08T_E158`이 `DeviceClass.HEY_CYAN`·`isBondedGlassesName`으로 인식되고, 첫 화면 "안경 찾기"(`GrumQuickScan`)가 바로 잡는다.
  AQC 여부는 전처럼 연결 뒤 펌웨어(`AQC…`) 읽기로 켜진다(`DeviceProfileStore.onHeyCyanFirmwareVersion`), 스캔 단계에서 GATT 확인을 건너뛰어도 손실 없음.
- `PairingScanCheckTest` 기대값 변경: `M08T_…`는 이제 모델 이름 증거(MODEL_NAME → CONNECT). 힌트만 있는 이름은 `M08_…`로 시험.
- 안내 문구: 스캔 안내·홈 "찾는 중"·연결 칩에서 SKY AG-A1 고정 문구를 "구름 안경 / HeyCyan 계열 안경(SKY AG-A1, M08T 등)"으로.
- `build.gradle`: `versionCode = 5`, `versionName = "1.0.4"`.

### 2026-12-13 16:35 · 피클 · 1.0.3 핫픽스 (존재하지 않는 다른 앱 위에 표시 설정 리디렉트 제거)
- `MainActivity.kt`: 매니페스트에서 `SYSTEM_ALERT_WINDOW`를 뺀 상태인데도 `Settings.canDrawOverlays` 검사 후 `다른 앱 위에 표시` 설정 화면과 `Please enable Overlay permission for background AI` 토스트를 띄우던 코드 제거(목록에 구름 안경이 없어 막히던 현상 해결).
- `build.gradle`: `versionCode = 4`, `versionName = "1.0.3"`.

### 2026-12-13 14:4x · 피클 · 2단계 — 1단계 도구 연결 · 폰 도구 · 안경 브리지 · 구름 서버 화면 (1.0.2)
- **왜**: 승룡님 "1단계 서버 도구를 앱에 연결하고, 앱 뼈대를 깔끔하게 리모델링" (clover PR #293 뒤 2단계). 무료·비밀값 없음 그대로.
- **새 파일**: `ai/live/GrumLocalTools.kt`(폰 도구 4개) · `grum/GrumPhoneCalendar.kt`(CalendarContract 읽기/쓰기) · `grum/GrumGlassBridge.kt`(브리지+provider+client) · `grum/GrumServerDestination.kt` · `shared/ui/grum/GrumServerScreen.kt` · `docs/GLASS_BRIDGE_API.md`.
- **1단계 도구 연결**: `GrumLive.SERVER_TOOLS`에 `calc_math`·`list_notes`·`add_note`·`add_schedule` 추가. `GeminiLiveForegroundService.liveTools()`가 구름이일 때 서버 도구 + 폰 도구 이름을 넣고, `onToolCall`이 `GrumLocalTools`를 IO에서 실행한다(전에는 `Unknown tool`).
- **폰 도구**: ① `open_phone_app` — 런처 앱 전체(매니페스트 `<queries>`에 MAIN/LAUNCHER 추가, QUERY_ALL_PACKAGES 없이) 이름 매칭 + 카카오톡·유튜브·삼성노트 등 별칭표, 전화·설정·카메라는 인텐트. ② `save_samsung_memo` — 클립보드를 먼저 채우고 삼성 노트로 `ACTION_SEND`(패키지 지정), 안 되면 노트를 열어 붙여넣게 함. ③ `add_calendar_event`/`list_calendar_events` — 폰 캘린더.
- **캘린더 권한**: 매니페스트에 `READ_CALENDAR`/`WRITE_CALENDAR`가 아예 없어서 Remind Me 캘린더도 실기기에서 못 썼다 → 추가. 구름 서버 화면에 "캘린더 허용" 버튼. **주의**: 서버 setup은 아직 `add_calendar_event`를 선언하지 않아 말로는 아직 안 불린다. 서버(`clover` `glasslive.js`)에 선언 두 줄을 더하면 바로 동작(폰 쪽은 이미 준비됨).
- **안경 브리지**(`docs/GLASS_BRIDGE_API.md`): `ACTION_STATE`·`ACTION_PHOTO`·`ACTION_QUESTION` 방송 + `content://com.seacat.grumeyes.bridge/state|photo`. `GrumGlassBridgeClient`(같은 파일)가 받는 쪽. `com.seacat.grumeyes.permission.GLASS_BRIDGE`(normal) 선언한 앱만 받는다. 보내는 곳: `MyApplication.onCreate`(연결 상태), `GlassesMediaLibrary.saveJpegToGallery`(사진), `VoiceQuestionFlow.processVoicePrompt`(질문 글). 사진은 캐시에 12MB까지만 복사.
- **화면**: 앱 칸 맨 위·설정 맨 앞에 "구름 서버"(주소·열쇠·모델, 원클릭 연결 테스트=GET /v1/models, 현재 상태, 최신 빌드 확인=GitHub Actions API, 캘린더 권한). 설정에서 구름 안경일 때 기억 보관함·대화 기록·ChatGPT/Claude 가져오기·접근성·지원/FAQ·광고 카드·모양 카드를 숨김(원래 CyanBridge 화면은 엔진 설정 뒤 그대로).
- **3 AI**: `GrumAiMode.apply`를 앱 시작 때도 실행해 저장된 칩과 엔진 라우팅이 어긋나지 않게 함(구름이=원격 ON, 제미나이=PHONE_ASSISTANT+원격 OFF, 스카이=원격 OFF).
- **버전**: versionCode 2→3, versionName 1.0.1→**1.0.2**.
- **빌드**: `dev/pickle-remodel` `Build Grum Glasses APK` 성공(run 49069346083) → main 머지 `f6f8b72`, main 빌드 성공(run 49070952280, 아티팩트 `grum-eyes-apk` 74MB). 첫 시도는 Kotlin 오류 3건(`PackageManager.packageName`, `$days일` 보간, `StateFlow.distinctUntilChanged` deprecation=error)으로 실패해 고침. 워크플로에 "Report APK identity" 단계(빌드 로그에 versionName·캘린더 권한·브리지 provider 확인) 추가.
- **`/v1/glasses/config`는 못 씀**: clover에서 APP_TOKEN으로 잠겨 있고 응답에 열쇠까지 들어 있어 안경 앱(글래스 열쇠)으로는 부를 수 없다. 대신 기본 주소가 이미 채워지고 "연결 테스트"가 `GET /v1/models`로 확인한다.
- **실기기 확인 필요**: ① "카카오톡 열어 줘"·"삼성 메모에 적어 줘" ② 안경으로 회로를 비추고 "풀어 줘" → calc_math 값·단위 ③ "노트 스페이스에 적어 줘" → 구름앱 노트 ④ "내일 3시 치과 등록" → 되읽은 뒤 등록 ⑤ 설정 → 구름 서버에서 연결 테스트 초록 ⑥ 앱 칸 "구름 서버"·업데이트 확인이 최신 빌드를 보는지.

### 2026-12-13 13:00 · Claude · 공동 작업 환경
- `CLAUDE.md`(세 AI 공통 규칙), `HANDOFF.md`(이 파일) 추가.
- 빌드 워크플로가 `dev/**` 브랜치에서도 돌도록(브랜치별로 따로 취소됨).

### 2026-12-13 12:xx · 뮤즈 · 설정 정리 (`f70eb61`)
- 설정에서 구름 서버 열쇠·로컬 모델 입구는 남기고 제공자 선택만 숨김.

### 2026-12-13 11:38 · 뮤즈 · 1.0.1 (`91ec70f`)
- AG-A1 이름 인식(`BleDeviceClassifier.isSkyAgA1Name`), 첫 화면 스캔 연결(`GrumQuickScan`), AI 칩 3개(`GrumAiChoice`, `GrumAiMode`),
  Pro·Tasker 등 숨김. 자세히는 `GRUM_FORK.md`.

### 2026-12-13 11:3x · Claude · 1.0.0 새 앱 + 도구
- 패키지 `com.seacat.grumeyes`로 분리, 연결 표시 버그 수정, 아티팩트 이름 `grum-eyes-apk`.
- `tools/grum-update.sh`(한 줄 업데이트), `tools/grum-log.sh`(로그 수집).

### 2026-12-13 10:xx · Claude · 새 첫 화면
- `shared/ui/grum/GrumGlassesHome.kt`, 이름·아이콘·구름 하늘색 기본 테마, 원래 대시보드는 "엔진 설정" 뒤로.

### 2026-12-13 03:xx · Claude · 구름 라이브
- Gemini Live를 구름 서버 토큰(`/v1/glasses/live/token`)으로 열어 구름이 성격·최근 대화·읽기 도구를 씀(`ai/live/GrumLive.kt`).
- 대화 끝마다 `/v1/glasses/live/log`로 구름 대화 기록에 저장. 서버 쪽은 clover `server/src/glasslive.js`.

### 2026-12-13 새벽 · 뮤즈·피클 · 시작
- CyanBridge 2.6.1 포크, 구름 서버 기본값, 권한 축소, 릴리스 서명(GitHub Secrets), 무선 디버깅 ADB 설치 성공.
