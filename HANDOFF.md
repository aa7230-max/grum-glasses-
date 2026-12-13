# HANDOFF — 구름 안경 인수인계

규칙은 `CLAUDE.md`. 새 기록은 **최근 기록** 맨 위에 날짜·시간과 함께 추가하고, 오래된 기록은 그대로 아래로 내려 주세요.
자세한 변경 내역은 `GRUM_FORK.md`.

## 지금 상태 (2026-12-13 13:00)

- 앱: 구름 안경 `com.seacat.grumeyes` 1.0.1 (main `f70eb61`), 예전 "구름 글라스"(`com.seacat.grumglasses`)와는 별도 앱.
- 설치: 삼성 기기가 직접 설치를 "악성 앱 의심"으로 막음 → 무선 디버깅 ADB로만 설치. `tools/grum-update.sh`가 최신 빌드를 받아 설치.
- 기기: 승룡님 폰 SM-F966N, 안경 SKY AI Glasses A1(AG-A1).
- 첫 화면: 연결 카드(연결됨/연결 중/찾는 중/끊김, 다시 연결·안경 찾기), AI 칩 3개(구름이·제미나이·스카이 기본),
  구름이랑 라이브, 사진·영상·녹음·번역, 앱 칸.
- 서버: clover `/v1/glasses/live/*` 배포됨(2026-12-13 03:4x). 401 응답으로 살아 있음 확인.

## 진행 중

| 누가 | 브랜치 | 하는 일 | 시작 |
|---|---|---|---|
| 뮤즈 | dev/muse-live-skeleton | 구름이 자체 라이브 뼈대 설계서 (docs/live-skeleton-design.md), 구현은 피클 Phase 1부터 | 2026-12-13 |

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

### 2026-12-13 13:2x · 뮤즈 · 자체 라이브 뼈대 설계서
- 승룡님 결정: 외부 라이브 API 의존 대신 뼈대를 흡수해 구름이 자체 구조로 간다 (오래 걸려도).
- `docs/live-skeleton-design.md` 추가: 폰 미디어 층(VAD·프레임 게이트·OCR·끼어들기) + 서버 제어 층
  (세션·맥락 압축·라우터) + 교체 가능한 ASR/VLM/TTS 부품, WebSocket 세션 프로토콜, Phase 1~4 로드맵과 실기기 합격 시험.
- 기존 Gemini Live 경로(`GrumLive.kt`)는 자체 뼈대가 대체할 때까지 비교·폴백용으로 유지.
- 실기기 확인 필요한 것: Phase 1 구현 후 버튼 질문 지연·성공률, 안경 마이크 한국어 ASR, 에코.
- 남은 일: 피클이 Phase 1(턴 방식 스트리밍 답변)부터 구현. 안경 교체 검토 중이나 설계는 기종 무관.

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
