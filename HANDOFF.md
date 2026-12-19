# HANDOFF — 구름 안경 인수인계

규칙은 `CLAUDE.md`. 새 기록은 **최근 기록** 맨 위에 날짜·시간과 함께 추가하고, 오래된 기록은 그대로 아래로 내려 주세요.
자세한 변경 내역은 `GRUM_FORK.md`.

## 지금 상태 (2026-12-18 13:xx)

- 앱: 구름 안경 `com.seacat.grumeyes` 1.0.8 (versionCode 9, main), 예전 "구름 글라스"(`com.seacat.grumglasses`)와는 별도 앱.
- **1.0.8 앱 구조**: 7칸 — 홈 · 녹음메모 · 카메라(영상 자료 확인) · 채팅 · 서버 · 음향 · 앱. CyanBridge 온보딩·플러그인 탭 없음.
  자세한 내용은 `GRUM_FORK.md` 1.0.8 및 최근 기록.
- **1.0.7 인증 수정**: 1.0.6 실기기 로그 `server-error:TOKEN_REJECTED`의 원인은 **게스트 세션이 없는 지역(alt) 호스트**였다.
  `HeyCyanServerAuthClient(globalRegion = true)` 기본값이 `baseUrlFor(true)`로 `hwapi1.qcwxwire.com/glasses/`를 골랐고,
  그 호스트는 토큰 없는 `getGlassesKey`에도 `{"retCode":401,"message":"Not logged in yet or token has expired"}`를 준다
  (2026-12-18 이 워크스페이스에서 실측, `work/heycyan-guest-live/probe4.py`). 주 호스트 `hw.qlifesnap.com/future/`는 같은
  방식으로 200 + 48시간 티켓이 나온다. 이제 게스트 세션은 주 호스트로만 가고, alt는 계정 토큰이 있을 때만 쓴다.
- 설치: 삼성 기기가 직접 설치를 "악성 앱 의심"으로 막음 → 무선 디버깅 ADB로만 설치. `tools/grum-update.sh`가 최신 빌드를 받아 설치.
- 기기: 승룡님 폰 SM-F966N, 안경 **PEJE M08T**(`M08T_E158`, 테무 44,840원, 동반 앱 Prism Pro — HeyCyan/Oudmon 플랫폼, AQC 펌웨어).
  예전 SKY AG-A1은 2026-12-13 반품.
- 첫 화면 (1.0.6 "구름이 눈" 개편): **구름이 눈** 카드(지금 눈으로 보기 · 본 것 기억하기 · 조용한 동행), 연결 카드,
  구름이랑 라이브, 음악(미디어 키), 사진·영상·녹음·가져오기, AI 칩 2개(구름이·제미나이 — "스카이 기본"은 폐지),
  우리 앱 칸(구름앱·대화 기록·사진·서버 설정). 번역 타일·엔진 잡메뉴는 첫 화면에서 뺐고 엔진 설정 뒤에만 있어요.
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
- [ ] 사진·영상 가져오기(Wi-Fi Direct)
- [ ] **구름이 눈 3기능**: "지금 눈으로 보기"가 M08T_E158에서 사진을 찍고 grum-turn으로 답을 듣는지,
  "본 것 기억하기"가 `add_note`로 "구름이 눈" 폴더에 남는지, "조용한 동행"이 라이브를 끄고 호출어만 남기는지
- [ ] 음악(미디어 키)이 폰의 실제 재생 앱을 이어 재생/멈춤하는지
- [ ] 키스토어·비밀번호 폰 밖 백업, 무선 디버깅 끄기

## 연결 메모 (블루투스)

- 엔진은 연결되면 `connectionLabel = "Connected - 기기이름"`을 준다. 화면에서 연결 여부를 문자열 일치로 보지 말 것
  (1.0.0 이전에 이 때문에 연결돼도 끊김으로 보였음). 1.0.1부터 `BleOperateManager.isConnected` + `GlassesLinkState` 기준.
- 자동 재연결: `AutoPairManager` 최대 간격 15초. 저장된 MAC이 없으면 재연결하지 않으니 처음엔 "안경 찾기"로 연결.
- 호출어 "헤이 사이언"은 안경 펌웨어 안에 있어 바꾸지 않음. 앱은 연결 때 `aiVoiceWake(true)`로 켜기만 한다
  (`HeyCyanSettingsController`, 선택 기기 종류가 HEY_CYAN일 때만).
- 같은 안경에 앱 둘(HeyCyan·예전 구름 글라스·구름 안경)이 붙으면 서로 끊는다.

## 최근 기록

### 2026-12-19 11:3x · 피클 · 1.0.27 — 위치 읽기 · 속도(768px 빠른 시야·요청 확장·워밍업·45초 문제 풀이) · 최신 글래스 기법 (브랜치 `feat/grum-eyes-1.0.27`, 베이스 `dev/claude-photo-fix` `a15dfd9`)

- **왜**: 승룡님 요청(2026-12-19 11:33) "구름 안경 어플 확인해서 분석한 뒤 문제점 및 속도개선 및 위치정보 권한줘서
  날씨나 일상 소통 대화 쉽고 빠르게 가능하게 … 사진 찍으면 문제 풀 수 있고 말로 물어보면 답할 수 있을 정도로.
  지금 속도가 많이 느려 … 최신 글래스 소스 찾아서 글래스 사양 올려줘".
- **위치 (`grum/GrumLocation.kt` 신설 · `AndroidManifest.xml`)**: 위치 3개 권한에 붙어 GPS·네트워크 위치를 원천 차단하던
  `android:usesPermissionFlags="neverForLocation"` 제거. `LocationManager.getLastKnownLocation`(GPS/NETWORK/PASSIVE 중 최신·정확한 값,
  순수 안드로이드 API, Play Services 의존 없음)로 좌표를 TTL 3분 캐시, 권한 없으면 null(크래시·지연 없음).
  홈의 구름이 눈 아래 **위치 카드**(권한 없을 때만) → "위치 허용하기" 한 번(XXPermissions, 대략적 위치만 허용돼도 OK; 안경 연결·BLE 서비스는 그대로).
- **속도 (`GrumEye.kt`)**:
  - 해상도 이원화: 일상 시야(`look`) 768px/JPEG 72%(+260KB 넘으면 재압축), 문제 풀이(`solve`)는 1280px/82% 유지.
    라이브 영상 프레임도 같은 축소를 거침. 사진 크기 로그 `photo …B -> …B (768px q72)`.
  - 요청 바디에 `mode`(look|solve|chat|remember), `fast: true`, 위치가 있으면 `loc:{lat,lon}` 추가 → 서버가 무거운 `webChat`(약 16초) 대신
    빠른 무료 길과 실시간 날씨로 바로 갈 수 있게. `mode=solve`는 스트리밍 `readTimeout` 45초(`httpSolve`, 연결 풀 공유).
  - OkHttp `ConnectionPool(4, 5분)` 명시 + `warmup(app)`: 앱 시작·안경 연결 시 `/models` 가벼운 GET 1회(1분 스로틀)로 TLS 핸드셰이크 선행,
    위치 캐시도 미리 채움. 응답/`done`에 `ms`가 오면 `Log.i("GrumEye", "turn ms=…")`.
  - 문제 풀이 답은 `GrumAnswerText(expandedByDefault = true)`로 공식→풀이→정답 전체 표시, 음성은 `GrumEyeScript.forSolveSpeech`(정답 줄)로 핵심만 읽음.
    스트림이 음성 없이 글만 와도 TTS로 읽도록 보완.
- **최신 오픈소스 글래스 기법**: 오디오 포커스 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`(Intent-Lab/VisionClaw PR #60 — 음악이 멈추지 않고 살짝 줄어듦,
  중첩 재생은 홀드 카운트), A2DP 출력 유지 + 폰 마이크 입력(불필요한 SCO 진입 안 함, 남아 있는 통신 모드만 정리), 안경 요청 최우선
  (FerSaiyan/CyanBridge v2.6.1 — `GrumEye.yieldToEye()`가 `GrumWake` 대기 인식·이전 음성 즉시 양보), `GrumWake` 고정 대기 축소(MentraOS PR #3523 —
  700→200ms, busy 1500→500, 오류 백오프 1200/500→800/250, disconnected 2000→1000, 호출 후 60→30ms).
  안 쓰는 `GrumActions.onAudioPreview` 자리 정리.
- **고친 파일**: `grum/GrumLocation.kt`(새) `grum/GrumEye.kt` `grum/GrumWake.kt` `MainActivity.kt` `AndroidManifest.xml`, shared
  `eye/GrumEyeScript.kt`(+`forSolveSpeech`), `ui/grum/GrumGlassesHome.kt`(위치 카드·해제된 onAudioPreview), `ui/grum/GrumLiveScreen.kt`,
  `GrumEyeScriptTest.kt`(+forSolveSpeech 검사), `build.gradle`(1.0.27 / 28).
- **인증 불변**: `HeyCyanServerAuth*`·`HeyCyanOfflineAuth*` 한 줄도 수정하지 않음. 1.0.10~1.0.26 기능 그대로.
- **검증**: `work/jvmcheck/run127stub.sh` — grum 7파일(GrumLocation 포함)+GrumEyeScript 스텁 컴파일 OK.
  `run127.sh` — GrumEyeScriptTest 16건 중 새 forSolveSpeech 검사 통과, 기존 `theWakeWordFindsHeyGrumAndGrumA` 1건은 베이스 `a15dfd9`에서도
  실패하는 기존 문제(1.0.26 짧은 호출 인식이 "구름이 예뻐"를 호출어로 잡음)라 이번에 손대지 않음. CI `Build Grum Glasses APK`로 최종 확인.
- **알아둘 것**: 서버(clover) 쪽 `mode`·`fast`·`loc` 처리와 `ms` 계측은 다른 작업 몫 → 앱은 필드만 실어 보냄(서버가 모르면 무시).
  브랜치가 `feat/**`라 푸시 자동 빌드 대상이 아니어서 `workflow_dispatch`로 `Build Grum Glasses APK`를 돌림.
- **실기기에서 확인할 것**: ① 홈 위치 카드 → 허용 → "오늘 날씨 어때?" 즉답 ② 일상 시야 속도(768px)와 글씨 가독성
  ③ 문제 풀이 정확도·전체 표시·45초 안에 끊기지 않음 ④ 음악 재생 중 구름이 말할 때 볼륨만 살짝 줄고 말 끝나면 원복
  ⑤ "헤이 구름" 반응 속도와 안경 질문 시 양보 ⑥ `grum-log.sh`에 `turn ms=`, `photo …B -> …B`, `warmup HTTP 200` 찍히는지.

### 2026-12-19 (Claude, 승룡님 폰 실기기 세션) — 구름 안경 1.0.10 → 1.0.26, 브랜치 `dev/claude-photo-fix`

- **한 일**: 사진 수신(32KiB 패딩 썸네일 JPEG 복구) · 답 접기/짧은 답 · 사진·영상 가져오기(`NEARBY_WIFI_DEVICES` 권한 안내) ·
  갤러리 "선택/전체 선택/N개 삭제/모두 삭제" · 음향(이퀄라이저를 음악 앱 세션에 직접 붙임, 상태 줄) ·
  "헤이 구름" 반응 속도·인식(짧은 표기 변형, 온디바이스 인식 시도, 대기 간격 축소) ·
  호출하면 제미나이 라이브(구름이 열쇠·기억·도구)가 먼저 열리고 안 되면 사진 대화 · 구름이가 말한 뒤 음악 자동 재개 ·
  "이거 보여?"는 말하는 도중에 안경 사진 촬영 시작.
- **고친 파일**: `grum/GrumEye.kt` `GrumWake.kt` `GrumAudio.kt` `GrumAudioSessionReceiver.kt`(새) `GrumLiveVideo.kt`(새) `MainActivity.kt` `AndroidManifest.xml`,
  shared `GrumEyeScript.kt` `GrumLiveScreen.kt` `GrumTabs.kt` `GrumGlassesHome.kt` `SyncedMediaGalleryScreen.kt`, `build.gradle`(1.0.26 / 27).
- **알아낸 것(로그)**: 음악이 멈추는 건 구름이가 말할 때 폰 음성 엔진(`com.google.android.tts`)이 오디오 포커스를 가져가고 유튜브 뮤직이
  다시 켜지지 않아서. 사진 답이 느린 건 서버가 첫 말을 내기까지 약 16초(앱이 아니라 clover `webChat` 무거운 길).
  안경 라이브 영상(RTSP)은 이 폰·M08T에서 화면에 안 옴 → 사진 대화로 두고, 영상 켜기 버튼만 실험으로 남김. 자동 시작은 제거(안경 세션을 잡아 "이거 보여?"가 막힘).
- **실기기에서 아직 확인 못 한 것**: "헤이 구름"(띄어쓰기 형태) 인식, 라이브가 호출로 열린 뒤 안경 사진을 보고 답하는지,
  음악 자동 재개, 음악 중 이퀄라이저 상태 줄, 호출 반응 속도, 구름이 눈 사진 속도 개선(말하는 중 촬영).
- **남은 일**: clover 서버에 안경 전용 빠른 길(펫·스스로 배우기·날씨 건너뛰기, 단계별 ms 로그) — 말씀 받으면 PR. 문제 풀이를 서버 3단계 풀이로 보내는 연결.
  `GrumGlassesHome.kt`의 안 쓰는 `onAudioPreview` 자리. 무선 디버깅 끄기, 키스토어 백업. `main` 병합은 실기기 확인과 승룡님 동의 뒤에.


### 2026-12-18 13:xx · 피클 · 1.0.8 — 7칸 구조, 눈 연속대화·문제풀이·스트리밍 빠른 답, 음향/EQ, 헤이 구름, 단답카드 퀴즈
- 승룡님 지시를 그대로 반영: "계속 보면서 대화… 문제도 풀고 분석… 답변은 빨라야", "헤이 구름 부르면 응답",
  "음향 이퀄라이저 각 밴드 손으로 조절", "필요없는 기능 다 제거", 앱 구조 7칸 확정.
- 신규: `grum/GrumAudio.kt`(볼륨·5밴드 Equalizer·Virtualizer·BassBoost·프리셋), `GrumWake.kt`(헤이 구름 호출어),
  `GrumMemo.kt`(보컬·악상 메모), `GrumChat.kt`(실시간 채팅 로그·텍스트 전송), `GrumQuiz.kt`(단답카드 134장 번들·음성 퀴즈),
  `shared/ui/grum/GrumTabs.kt`(6개 탭 UI). 재작성: `GrumEye.kt`(연속 대화·재촬영·history·SSE 스트리밍·문제 풀이·오답 메모·사진 축소),
  `GrumEyeScript.kt`(VISION_RULE·PROBLEM_RULE·followUp·wantsLookAgain·endsTalk·isWakeWord·quizAnswerMatches),
  `GrumGlassesHome.kt`(7탭 셸·홈).
- 제거/숨김: 하단 플러그인(Tasker) 탭(`CyanBridgeBottomBar`), CyanBridge 5단계 온보딩(WELCOME 미진입), 배터리 안내·설치 설문·라이브 팁 자동 표시.
- 인증(`HeyCyanServerAuth*`·`HeyCyanOfflineAuth*`) 무수정.
- 검증: `work/jvmcheck/run108.sh`(13건 통과), `work/jvmcheck/run108stub.sh`(grum/*.kt 6파일 스텁 컴파일 OK). CI 빌드로 최종 확인.
- 실기기에서 확인할 것: 연속 대화(재촬영·역할·'그만'·침묵 종료), 스트리밍 첫소리 지연, 문제 풀이 정확도, 헤이 구름 호출,
  이퀄라이저/Virtualizer/BassBoost가 이 폰에서 열리는지, 단답카드 퀴즈 TTS.


### 2026-12-18 12:2x · 피클 · 1.0.7 — 인증 401 원인 규명(alt 호스트) + 상세 로깅 + 게스트 폴백
- **왜**: 승룡님 실기기 `M08T_E158` 로그가 `server-gate: challenge:16B` → `server-error:TOKEN_REJECTED` →
  `offline unlock result=TRANSPORT_ERROR (server=true)`. `HeyCyanServerGateUnlocker.kt`가 `e.reason`만 찍고 `e.message`를
  버려서 어느 단계(getGlassesKey / sdk/ai/device/ticket)가 401인지 알 수 없었다.
- **원인(실측)**: `work/heycyan-guest-live/probe4.py`로 두 호스트를 앱과 같은 순서로 호출.
  - `https://hw.qlifesnap.com/future/` → `getGlassesKey` **200**(guestJwt·guestId·signatureVersion 2) → `device/ticket` **200**
    (`ticketIssued`/`ticketExpires` 48 h, `ticketSignature` 256 B), `device/auth`도 200.
  - `https://hwapi1.qcwxwire.com/glasses/` → `getGlassesKey` **200 + retCode 401 "Not logged in yet or token has expired"**.
    즉 alt 호스트에는 게스트 경로가 없다. 1.0.5/1.0.6은 `globalRegion = true` 기본값 때문에 **모든** 요청을 alt로 보냈다.
  - CI는 `HEYCYAN_AUTH_TOKEN`을 넣지 않으므로 "빌드 계정 토큰" 문제는 아니었다(그래도 폴백은 넣음).
- **바꾼 것**
  - `HeyCyanServerAuthClient`: 세션을 `Session(creds, baseUrl)`로 들고 다니며 **게스트 세션은 `config.baseUrl`(주 호스트)로만**
    통신, 계정 세션만 `baseUrlFor(globalRegion)`(alt). 폴백으로 호스트가 바뀌어도 서명 요청은 자기를 발급한 호스트로 간다.
  - `provision()` 게스트 폴백: 계정 토큰이 `TOKEN_REJECTED`면 `token` 헤더 없이 **1회** 재시도(`getGlassesKey: retrying once as a guest`).
  - 로깅(`logger` 주입 → `Log.i("HeyCyanOfflineAuth", "server-auth: ...")`): 요청 URL·target·정규화 전/후 MAC·challenge 길이·
    `isGuest`·`keyId`·`guestId` 유무·`requestToken`(길이+앞 6자만)·전송 헤더 목록·HTTP 코드·retCode/서버 메시지/`data` 필드 이름·
    티켓 issued/expires/서명 길이. 토큰 원문은 절대 찍지 않음(getGlassesKey 본문에는 guestJwt가 있어 요약만 남김).
  - `HeyCyanServerGateUnlocker`: `server-error:<REASON> detail=<URL·HTTP 코드·응답 본문>` 별도 줄 + 직전 상태
    `ticket-request:ticket mac=<원본> normalizedMac=<정규화>` · `fetched-ticket: ...` · `present-ticket: ...`.
  - `HeyCyanOfflineAuthCoordinator`: 한 번에 `server-auth-config: base=... alt=... app=... token=(guest|len=N) mac=...`.
- **테스트**: `work/jvmcheck/run107.sh`(JRE 17 + kotlinc 2.1.0, Robolectric 제거) **54건 전부 통과** — 기존 49 + 신규
  `HeyCyanServerAuthGuestFallbackTest` 5건(게스트는 alt 호스트를 안 씀 / 계정 세션은 alt 유지 / 폴백이 정확히 2회·게스트는 주 호스트 /
  예외 메시지에 URL·HTTP 코드·서버 본문 / 티켓 단계 예외가 엔드포인트를 지목). `run107coord.sh`로 코디네이터 안드로이드 스텁 타입체크 통과.
- `versionCode = 8`, `versionName = "1.0.7"`.
- **실기기에서 확인할 것**: 1.0.7을 깔고 `grum-log.sh`로 `server-gate: getGlassesKey: url=https://hw.qlifesnap.com/future/...`,
  `device-auth: ... HTTP 200`, `gate-opened`가 찍히는지. 사진·영상·Wi-Fi 시작이 열리는지.

### 2026-12-18 06:xx · 피클 · 1.0.6 — 구름이 눈 전용 앱 개편 (홈 다이어트 + 눈 3기능 + 음악)
- **왜**: 승룡님 2026-12-18 01:03~01:05 "완전 우리식대로 구름 글래스화 … 사진 영상 녹음 음악재생 … 다른 앱은 우리가
  만들어서 넣는거로만" + 눈 3기능 확정(원터치 시야 질문 · 본 것 기억하기 · 조용한 동행). 1.0.5의 게스트 서버 인증은
  **한 줄도 만지지 않았어요**(`HeyCyanServerAuth*`·`M08T` 인식 그대로).
- **첫 화면 다이어트** (`shared/ui/grum/GrumGlassesHome.kt`):
  - 새 첫 카드 **구름이 눈**: "지금 눈으로 보기"(큰 버튼) · "본 것 기억하기" · 조용한 동행 토글 · 마지막 답/기억 표시.
  - 남은 것: 연결 카드, 구름이랑 라이브, **음악 카드(이전·재생/멈춤·다음 — 폰 미디어 키 전송)**,
    사진·영상·녹음·가져오기, AI 칩 2개, 우리 앱 칸(구름앱·안경 대화 기록·사진·영상·녹음·구름 서버 설정).
  - 뺀 것: 첫 화면의 **번역 타일**(엔진 기능, 엔진 설정 뒤에만), "앱 칸"의 "구름 서버" 슬롯 표기 정리, 타사 잔재 라벨.
  - "스카이 기본" 칩 **폐지**: `GrumAiChoice`에서 SKY 제거, 저장된 `sky`는 `fromWire`가 구름이로 되돌려요
    (GrumAiChoiceTest에 회귀 검사). `GrumAiMode.apply`도 2갈래로 정리.
- **구름이 눈 3기능** (`grum/GrumEye.kt` 신설 + `shared/eye/GrumEyeScript.kt`):
  - **지금 눈으로 보기**: `GlassesAiPhotoCapture`(CLEARER)로 프레임 1장 → `POST /v1/glasses/live/grum-turn`
    (text+imageBase64) → 답을 구름이 무료 목소리(audioBase64)로 재생, 없으면 폰 TTS. 폴백: 같은 열쇠의
    `/v1/chat/completions`(image_url). 실패 사유를 화면·토스트로 그대로 말해요. 답은 `GrumLive.log`로 대화 기록에.
  - **본 것 기억하기**: 같은 프레임을 "한 줄로 정리" 질문으로 → `POST /v1/glasses/live/tool` `add_note`
    (제목 "구름이 눈 · M월 d일 HH:mm", 폴더 "구름이 눈"). 서버가 못 받으면 폰 `files/grum_eye_memory.jsonl`에 남기고
    "(폰에 남김)"이라고 정직하게 표시.
  - **조용한 동행**: 토글 저장(SharedPreferences). 켜면 Live 서비스를 끄고 `aiVoiceWake(true,true)`로 안경 호출어를
    켜 둬요(호출어 자체는 펌웨어 것). 끄면 원래대로.
- **음악** (`grum/GrumMusic.kt`): `AudioManager.dispatchMediaKeyEvent`로 재생/멈춤·이전·다음 — 폰의 실제 재생 앱이 받고
  소리는 연결된 안경으로 나가요. 앱이 플레이어를 대신하지 않아요.
- **호스트 연결**: `MainActivity`가 `GrumEye.state`를 구독해 홈에 반영, `MyApplication`이 `GrumEye.refresh` 호출.
- **테스트**: `GrumEyeScriptTest`(6건, 문장·제목·기억 문구), `GrumAiChoiceTest` 갱신 — **jvmcheck(JRE 17+kotlinc 2.1.0)로
  8건 전부 통과**. `GrumEye.kt`·`GrumMusic.kt`·`GrumGlassesHome.kt`는 스텁 컴파일로 참조 오류 없음 확인(CI가 최종 검증).
- `versionCode = 7`, `versionName = "1.0.6"`.
- **실기기에서 확인할 것**: M08T_E158에서 눈 3기능·음악 키가 실제로 도는지(위 체크리스트). grum-turn 창구는
  `GLASSES_API_KEY`가 필요해 서버 쪽 인증 통과만 코드상 확인돼 있어요.

### 2026-12-18 01:0x · 피클 · 1.0.5 — 게스트 서버 인증 활성화 (M08T_E158 사진·영상·Wi-Fi 잠금 해제)
- **왜**: 테무 안경 **PEJE M08T**(`M08T_E158`)가 `deviceAuthRequired` 펌웨어라 사진·영상·Wi-Fi 시작 명령이 1바이트 거절(`03`)로 막혔다.
  이 펌웨어는 서버가 서명한 RSA 티켓(cmd 0x72)만 받는데, 1.0.4는 `HEYCYAN_AUTH_*`가 빈 빌드여서 서버 경로가 꺼져 있었고
  `ACTIVATION_UNAVAILABLE`로 끝났다. 순정 앱 로그인 없이 게스트 세션으로 티켓을 받게 한다.
- **라이브 실측(2026-12-18 01:0x KST, `hw.qlifesnap.com/future/`)** — 스크립트 `work/heycyan-guest-live/probe*.py`:
  - `POST encryption/getGlassesKey` (token 헤더 없이, `app=PrismPro`) → `retCode 0`, `signatureVersion 2`, `keyId`(UUID),
    `encryptedAESKey`, `iv`, `encryptedApiKey`, `guestId`(`g_…`), `guestJwt`(24h, type `guest`). RSA-OAEP **SHA-256 + MGF1-SHA-1** 로
    32바이트 AES 키가 풀리고(코드 기본값 그대로), AES-GCM으로 43자 서명키가 풀린다.
  - `POST sdk/ai/device/ticket` — `token: <guestJwt>` **와 `X-Guest-Id: <guestId>`** 를 함께 보내야 `200`
    (`X-Guest-Id` 없으면 `401 "Login JWT required for this endpoint"`, 토큰 없으면 `401 "Login JWT required"`).
    응답은 `ticketIssued`(디바이스 에폭, 지금), `ticketExpires`(+48h), `ticketSignature` 256바이트(RSA-2048).
  - `POST sdk/ai/device/auth` — `token: <guestJwt>` 만으로 `200`, `expires`(+5분), `signature` 256바이트.
  - 서명 규격(7줄 정규화 문자열 + HMAC-SHA256 hex, 헤더 `X-Signature-Version/X-Key-Id/X-Nonce/X-Timestamp/X-Signature/token`)은
    코드 그대로 실제 `200`을 받았다 → 수정 불필요. 디바이스 에폭 차이 `946656000`도 서버 값과 일치(issued == 지금).
- **고친 파일**:
  - `HeyCyanServerAuthConfig.kt`: `accountToken`을 선택값으로(`isGuest`), `isProvisioned`는 base URL+app id만 보게,
    `GUEST`(base `https://hw.qlifesnap.com/future/`, alt `https://hwapi1.qcwxwire.com/glasses/`, app `PrismPro`) 추가.
  - `HeyCyanServerAuthBindings.kt`: 빌드 값이 비면 `GUEST` 기본값으로 채움, 게스트면 토큰을 만들지 않고 빈 값(=token 헤더 생략).
  - `HeyCyanServerAuthClient.kt`: 게스트면 getGlassesKey에 `token` 헤더를 **아예 안 붙임**, `parseGlassesKey`가 `guestId`를 들고,
    서명 요청에 `X-Guest-Id` 추가, `TOKEN_REJECTED`면 캐시한 자격증명을 버려 다음에 다시 발급받게.
  - `HeyCyanAppCredentials.kt`: `guestId` 필드.
  - 테스트: `HeyCyanGuestConfigTest`·`HeyCyanServerAuthClientGuestTest` 신설(게스트 흐름 전체를 스크립트 서버로 검증),
    `HeyCyanDeviceTokenTest` 삭제(토큰 자동 발급 없음), `HeyCyanServerAuthClientGetGlassesKeyTest`의 provisioned 조건 수정.
- `build.gradle`: `versionCode = 6`, `versionName = "1.0.5"`. `HEYCYAN_AUTH_*` 주석을 게스트 기본값 설명으로.
- **실기기에서 확인할 것**: M08T_E158에 붙었을 때 `grum-log.sh`에 `HeyCyanOfflineAuth` 로그로
  `type=cache-miss → challenge:16B → fetched-ticket → gate-opened`(또는 `auth-rejected`)가 찍히는지, 그리고 사진·영상·Wi-Fi가 실제로 열리는지.
  서버 쪽은 검증됐지만 **안경 펌웨어가 이 티켓을 받아들이는지는 실기기에서만 확인된다**.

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
