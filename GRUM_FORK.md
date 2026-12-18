# 구름 글라스 (Grum Glasses) — CyanBridge 포크

스카이 핏 AI 글라스 A1(AG-A1, HeyCyan 기반)을 구름(구름 서버)과 연결하기 위한
CyanBridge(Apache 2.0) 포크입니다. HeyCyan 연결·호출어/버튼 질문·번역·
사진/영상 동기화·음성 메모 등 기존 기능은 그대로 두고, 기본 AI만 구름으로 바꿨습니다.

## 바꾼 것 (2026-12-12, 첫 패스)

- 앱 이름: `구름 글라스` (`app/src/main/res/values/strings.xml`, `values-ko/strings.xml`)
- 패키지명: `com.seacat.grumglasses` (기존 CyanBridge/HeyCyan 앱과 나란히 설치 가능)
  - `android/CyanBridge/app/build.gradle`, `app/src/main/res/xml/file_paths.xml`
- 기본 AI 백엔드 = 구름 서버 (`shared/.../prefs/AssistantPrefs.kt`)
  - 기본 제공자: Local Models (원격 OpenAI 서버로 라우팅되는 경로)
  - 원격 서버 기본 주소: `https://si-character-server.seacat.workers.dev/v1`
  - 모델 이름: `grum`, 원격 서버 기본 켜짐
  - API 키는 앱에 넣지 않았습니다. 설정 화면에서 한 번 입력하면
    암호화 저장소(RemoteOpenAiSecrets)에 보관됩니다. 주소·모델도 설정에서 바꿀 수 있습니다.

## 서버 쪽 (별도 변경 세트)

구름 서버(clover)에 `POST /v1/chat/completions` 창구가 필요합니다.
준비된 변경 세트: `~/workspace/grum-glasses-server/` (glasses.js + README + 테스트).
이 창구는 구름 앱·텔레그램과 같은 대화 기록(tgchat)에 질문과 답을 남기므로,
글라스 대화가 구름 앱 채팅창에 그대로 이어집니다.
Worker Secret `GLASSES_API_KEY` 등록이 필요합니다 (값은 앱 설정에도 같은 값 입력).

## 아직 확인 안 된 것

- AG-A1 실기기 호환성 (CyanBridge에 잡히는지, 버튼/호출어, 사진 질문, 미디어 동기화)
- 호출어는 글라스 펌웨어 동작에 달려 있어 앱만으로 보장할 수 없습니다.
- HeyCyan 앱과 동시 연결 불가 — 테스트할 때 HeyCyan 연결을 끊어야 합니다.

## 빌드 메모 (이 VM)

- JDK 17: `~/workspace/apk-build/jdk`, SDK: `~/workspace/apk-build/tools`
  (platform android-37.1 + build-tools 37.0.0 수동 설치)
- Gradle 9.6.1, `-Djava.net.preferIPv4Stack=true` 필수 (이 VM에서 데몬 소켓 문제)
- 메모리 제한으로 `--max-workers=2`, 힙 2g, Kotlin in-process로 빌드

## 2.6.3-grum.2 (2026-12-13)

- 이어서 대화: 답이 끝난 뒤 다시 듣는 시간을 4초에서 8초로 늘림 (`SpokenFollowUps.LISTEN_MS`).
  호출어 없이 계속 말을 걸 수 있다. 8초 동안 말이 없으면 대기로 돌아간다.
- 호출어 메모: "헤이 사이언"은 안경 펌웨어 안에 있다. 앱의 호출어 바꾸기(Pro 맞춤 펌웨어)는
  CyanBridge 유료 서버 빌드 + 펌웨어 덮어쓰기라 쓰지 않는다. 대신 템플 버튼으로 불러도 같은 흐름으로 구름에게 간다.
- 라이브 영상: HeyCyan 프로필은 `LivePreviewManager`로 실시간 프레임을 받을 수 있다
  (Walking Aid의 HEYCYAN_VIDEO, Gemini Live 비전이 사용). 다음 단계 "구름 라이브"는 이 프레임을 구름 look 모드로 보낸다.

## 2.7.0-grum.3 (2026-12-13) — 구름 라이브

- Gemini Live가 구름이로 돈다: 구름 서버가 열쇠(설정의 구름 서버 API 키)로 확인한 뒤
  `POST /v1/glasses/live/token`에서 구름이 성격·최근 대화·도구가 들어간 Live 토큰을 준다 (`ai/live/GrumLive.kt`).
  구름 서버가 꺼져 있거나 키가 없으면 예전 CyanBridge 릴레이를 쓴다.
- 도구: 기억 찾기·일정·상태 점검·웹 검색은 `POST /v1/glasses/live/tool`로 서버가 실행. 터미널은 안경에서 열지 않음.
- 기록: 한 턴이 끝날 때마다 말한 것·답한 것을 `POST /v1/glasses/live/log`로 보내 구름 앱 대화(tgchat)에 쌓는다.
- "그냥 얘기하자", "라이브 켜줘" 같은 말은 다시 [live]로 가서 구름 라이브가 켜진다 (`SpokenSystemTurnPrimer`).
- 영상: Live 비전 설정(사진 한 장 / 말할 때마다 사진 / 실시간 영상)은 기존 그대로 쓴다. 프레임은 폰→Gemini로 바로 가고 서버에 저장하지 않는다.
- 서버 쪽: clover `server/src/glasslive.js` (+ `test-glasslive.mjs`).

## 3.0.0-grum.4 (2026-12-13) — 구름 안경 (새 앱 화면)

- 앱 이름 "구름 안경", 새 아이콘(안경 쓴 구름, `drawable/ic_grum_foreground.xml`).
- 첫 화면을 새로 만든 `shared/ui/grum/GrumGlassesHome.kt`로 교체: 연결·배터리(끊기면 다시 연결),
  큰 "구름이랑 라이브" 버튼, 사진·영상·녹음·번역, 안경 파일 가져오기, 앱 칸.
- CyanBridge 대시보드는 지우지 않고 오른쪽 위 "엔진 설정"으로만 연다(뒤로 가기로 돌아옴). 연결·라이브·동기화 엔진은 그대로.
- 앱 칸: 구름앱 열기(com.seacat.clover), 안경 앱 모음(플러그인), 대화 기록, 사진·영상, AI·구름 서버 설정.
  새 앱은 `defaultGrumApps()`에 한 줄 추가하면 된다(패키지 이름을 id로 쓰면 그 앱을 연다).
- 색: 기본 강조색을 CyanBridge 청록에서 구름 하늘색(`AccentProfiles.GRUM_ID`)으로. 엔진 화면도 같은 색을 따른다.
- 연결: 자동 재연결 간격 최대 60초 → 15초 (`AutoPairManager`). 홈에 "다시 연결"과 "안경 찾기"(처음 연결·다른 안경).

## 구름 안경 1.0.0 (2026-12-13) — 따로 깔리는 새 앱

- 패키지를 `com.seacat.grumeyes`로 바꿔 예전 "구름 글라스"(com.seacat.grumglasses)의 업데이트가 아니라 별도 새 앱으로 설치된다.
  버전도 1.0.0(versionCode 1)부터 새로 센다. 설정(구름 서버 주소·열쇠)은 새 앱에서 다시 넣어야 한다.
- 두 앱이 동시에 안경에 붙으면 서로 끊으므로 예전 앱은 지운다.
- 연결 표시 버그 수정: 엔진은 "Connected - 기기이름"으로 알리는데 홈이 "Connected"와 똑같은지만 봐서 연결돼도 끊김으로 보였다.
  이제 앞부분만 비교하고 기기 이름도 보여 준다.
- Actions 아티팩트 이름: `grum-eyes-apk`.

## 1.0.1 (2026-12-13) — SKY AG-A1 전용 · 첫 화면에서 AI 셋 중 하나

- **기기 인식**: SKY 핏 AI 글래스 A1(AG-A1)이 "HeyCyan"이 아니라 자기 이름으로 광고해도 HeyCyan 계열로 인식한다
  (`BleDeviceClassifier.isSkyAgA1Name`: `AG-A1`, `AGA1`, `A1_…`, `SKY …`). 폰에 이미 페어링된 HeyCyan 계열도
  기기 목록에 잡는다(`isBondedGlassesName`). 스캔 조기 중단 30 → 200행.
- **첫 화면 연결 카드**: 실제 GATT 연결(`BleOperateManager.isConnected`)과 `GlassesLinkState`를 함께 보며
  `안경 연결됨 / 연결하는 중 / 안경 찾는 중 / 연결 끊김`을 구분한다. "안경 찾기"는 첫 화면에서 바로 SKY AG-A1을
  스캔해 붙이고(페어링된 기기가 있으면 바로 연결), "다시 연결"은 저장된 주소로 바로 붙는다. 실패하면
  이유를 적고 "목록에서 직접 고르기"로 전체 목록을 연다.
- **AI 셋 고르기**(`GrumAiChoice`, `AssistantPrefs.GrumAi`): 연결 카드 아래 칩 세 개.
  - ☁️ 구름이 = 구름 서버(`/v1/chat/completions`, model `grum`) + 구름 라이브 토큰.
  - ✨ 제미나이 = 라이브는 Gemini 직결(구름이 페르소나 없음), 안경 버튼 질문은 폰 어시스턴트(=폰의 Gemini).
  - 🕶️ 스카이 기본 = 폰 온디바이스 모델이 답하고(모델이 없으면 엔진의 무료 안내를 그대로), 라이브는 Gemini.
  선택은 `GrumAiMode`가 엔진 설정(assistant mode·provider·원격 서버 on/off)으로 옮겨 저장한다.
- **정리**: 설정에서 Pro 구독 카드·제공자 선택·Tasker를 숨기고(`grumMinimal`), Pro 알림은 끄고, 앱 칸의
  "안경 앱 모음"을 뺐다. 기기 목록은 SKY AG-A1 한 가족만 고르게 하고 Meta 버튼을 없앴다.
- **주소 방어**: 기본 URL에 `/v1/chat/completions`나 `/v1/models`까지 붙여 넣어도 경로가 겹치지 않는다
  (`OpenAiCompatible.serverBaseUrl`).

## 구름 안경 1.0.6 (2026-12-18) — 구름이 눈 전용 앱 (홈 다이어트 · 눈 3기능 · 음악)

- 승룡님 지시(2026-12-18 01:03~05): "완전 우리식대로 구름 글래스화", 남는 기능은 연결·라이브·사진·영상·녹음·음악재생,
  "다른 앱은 우리가 만들어서 넣는거로만", 눈 3기능(원터치 시야 질문 · 본 것 기억하기 · 조용한 동행).
- **1.0.5 게스트 서버 인증은 전혀 만지지 않았다**(`HeyCyanServerAuth*`, `M08T` 인식 그대로).
- 첫 화면 재구성(`GrumGlassesHome.kt`): 맨 위 **구름이 눈** 카드(지금 눈으로 보기 · 본 것 기억하기 · 조용한 동행),
  연결, 구름이랑 라이브, 음악(미디어 키), 사진·영상·녹음·가져오기, AI 칩 2개, "우리 앱" 칸.
  번역 타일은 첫 화면에서 뺐고 엔진 설정 뒤에만 남는다. 타사 잔재 라벨("스카이 기본") 폐지 — 저장된 `sky`는 구름이로 회귀.
- **`grum/GrumEye.kt`** (신설): 프레임 1장(`GlassesAiPhotoCapture`) → `POST /v1/glasses/live/grum-turn`
  (무료 구름이 답 + 무료 목소리 mp3; 실패 시 같은 열쇠의 `/v1/chat/completions`, 그다음은 폰 TTS).
  기억은 `/v1/glasses/live/tool` `add_note`(폴더 "구름이 눈", 제목에 시각) — 서버가 못 받으면 폰
  `files/grum_eye_memory.jsonl`에 남기고 "(폰에 남김)"으로 표시. 조용한 동행은 Live를 끄고 `aiVoiceWake`를 켜 둔다.
- **`grum/GrumMusic.kt`** (신설): `AudioManager.dispatchMediaKeyEvent` 재생/멈춤·이전·다음 — 폰의 실제 재생 앱이 받고
  소리는 연결된 안경으로 나간다. 앱이 플레이어를 대신하지 않는다.
- **`shared/eye/GrumEyeScript.kt`** (신설): 눈이 보내는 문구·기억 제목/본문·들려줄 답 다듬기(순수 Kotlin, 테스트 대상).
- 테스트: `GrumEyeScriptTest`(6) + `GrumAiChoiceTest`(2, sky 회귀 포함) — jvmcheck에서 8건 통과.
- versionCode 7 / versionName 1.0.6.

## 구름 안경 1.0.7 (2026-12-18) — 인증 401 원인 규명(alt 호스트) + 상세 로깅 + 게스트 폴백

- 1.0.6 실기기(`M08T_E158`) 로그는 `server-gate: challenge:16B` → `server-error:TOKEN_REJECTED`만 남겨, 어느 단계가 401인지
  알 수 없었다. `HeyCyanServerGateUnlocker`가 `e.message`를 버린 것이 원인.
- **실측(2026-12-18)**: `hwapi1.qcwxwire.com/glasses/`의 `getGlassesKey`는 토큰 없는 호출에도
  `{"retCode":401,"message":"Not logged in yet or token has expired"}` — 게스트 경로가 없다. 반면
  `hw.qlifesnap.com/future/`는 200 + `ticketSignature`(48시간). 앱은 `globalRegion = true` 기본값으로 `baseUrlFor(true)`를
  써서 **모든** 요청을 alt로 보내고 있었다(1.0.5 라이브 검증은 주 호스트만 확인).
- `HeyCyanServerAuthClient`: 세션을 `Session(creds, baseUrl)`로 보관 — **게스트는 `config.baseUrl`(주 호스트)로만**, 계정 세션만
  `baseUrlFor(globalRegion)`(alt). `provision()`은 계정 토큰이 `TOKEN_REJECTED`면 `token` 헤더 없이 **1회** 게스트로 재시도.
- 진단 로깅(`logger` 주입 → logcat `HeyCyanOfflineAuth`): URL·target·MAC(원본/정규화)·challenge 길이·`isGuest`·`keyId`·
  `guestId` 유무·`requestToken`(길이+앞 6자)·전송 헤더·HTTP 코드·retCode/서버 메시지/`data` 필드 이름·티켓 issued/expires/서명 길이.
  토큰 원문은 로그에 남기지 않음. 실패는 `server-error:<REASON> detail=<URL·코드·본문>` 줄로 그대로 남는다.
- 테스트: `HeyCyanServerAuthGuestFallbackTest` 5건 신설(게스트의 호스트 선택, 계정 세션의 alt 유지, 폴백 2회 시도,
  예외 메시지의 URL/코드/본문, 티켓 단계 엔드포인트 지목) + 기존 게스트 테스트 갱신 — jvmcheck 54건 통과.
- versionCode 8 / versionName 1.0.7. 펌웨어가 티켓을 받아 게이트가 열리는지는 실기기에서 확인해야 한다.

## 구름 안경 1.0.5 (2026-12-18) — 게스트 서버 인증 (M08T_E158 사진·영상·Wi-Fi 잠금 해제)

- 새 펌웨어(`deviceAuthRequired`) 계열은 사진·영상·Wi-Fi 시작 명령을 서버가 서명한 RSA 티켓(cmd 0x72) 없이는
  1바이트 거절로 막는다. 그 티켓을 **순정 앱 계정 로그인 없이** 받도록 게스트 경로를 기본으로 켰다.
- 실측(2026-12-18, `hw.qlifesnap.com/future/`): 토큰 없는 `encryption/getGlassesKey`(app `PrismPro`)가
  `guestJwt`·`guestId`·서명키를 발급 → `sdk/ai/device/ticket`에 `token: guestJwt` + `X-Guest-Id: guestId`로 `200`,
  48시간 티켓(256바이트 RSA 서명) / `sdk/ai/device/auth`는 5분 토큰. 서명 규격·RSA-OAEP(SHA-256 + MGF1-SHA-1)·
  디바이스 에폭 차이는 기존 코드 그대로 맞았다.
- `HeyCyanServerAuthConfig`: `accountToken` 선택(`isGuest`), base URL+app id만 있으면 `isProvisioned`,
  `GUEST` 기본값(base `https://hw.qlifesnap.com/future/`, alt `https://hwapi1.qcwxwire.com/glasses/`, app `PrismPro`).
- `HeyCyanServerAuthBindings`: 빌드 값이 비면 위 기본값, 게스트면 토큰 헤더 생략(기기별 임의 토큰 발급 중단).
- `HeyCyanServerAuthClient`: 게스트면 getGlassesKey에 `token` 헤더 없음, 서명 요청에 `X-Guest-Id`,
  `TOKEN_REJECTED`면 자격증명을 버리고 다음 호출에서 재발급.
- versionCode 6 / versionName 1.0.5. 서버 쪽은 라이브 검증됐고, 안경 펌웨어의 티켓 수락 여부는 실기기에서 확인해야 한다.

## 구름 안경 1.0.4 (2026-12-17) — M08T(PEJE) 기기 인식

- 승룡님의 새 테무 안경이 `M08T_E158`로 광고되는데 분류기가 `M02S`/`A02S`만 알아 \"다른 기기\"로 보였다.
  `BleDeviceClassifier.HEY_CYAN_MODEL_NAME`을 `^(?:M02S?|M08T|A02S)_|^CY \d{2}_`로 넓혀 M08T 계열을 HeyCyan으로 인식한다
  (`isBondedGlassesName`도 함께). AQC 미디어 동기화는 전처럼 연결 뒤 펌웨어(`AQC…`)로 켜진다.
- `PairingScanCheckTest`: `M08T_…`는 모델 이름 증거(CONNECT), 힌트만 있는 `M08_…`는 PROBE로 시험.
- 스캔 안내·홈 상태·연결 칩의 SKY AG-A1 고정 문구를 HeyCyan 계열 전체로.
- versionCode 5 / versionName 1.0.4.
