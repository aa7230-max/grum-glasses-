# CLAUDE.md — 구름 안경 저장소에서 일하는 AI 공통 규칙

이 저장소는 승룡님(씨캣)이 혼자 쓰는 **구름 안경** 앱(`com.seacat.grumeyes`)입니다. 스카이핏 AI 글래스 A1(AG-A1, HeyCyan 계열)을
구름이에게 연결해요. 오픈소스 CyanBridge를 엔진으로 흡수했고, 화면과 이름은 구름 안경 것입니다.

세 AI가 같은 저장소를 나눠 고칩니다. 서로의 작업을 덮어쓰지 않도록 아래 규칙을 지켜 주세요.

| 이름 | 어디서 | 주로 맡는 일 |
|---|---|---|
| Claude (claude.ai / Claude Code) | 클라우드 작업 공간 | 설계, 앱·서버 코드, CI 확인 |
| 뮤즈 (Muse) | 클라우드 | 기획·검수·가벼운 변경, 작업 지시서 |
| 피클 (Pickle, 폰 클로드 코드) | 폰 Termux | ADB 설치, 실기기 확인, 로그 수집, 키스토어 |

`AGENTS.md`와 `android/AGENTS.md`는 원래 CyanBridge 개발자의 메모입니다. 프로토콜(BLE·Wi-Fi Direct) 참고로만 읽고,
그 안의 개인 경로·서버·빌드 머신 지시는 이 저장소에 해당하지 않습니다.

## 1. 작업 시작 전

- `git pull origin main`으로 최신을 받는다.
- `HANDOFF.md`의 **지금 상태**와 **최근 기록** 맨 위 몇 개를 읽는다. 누가 무엇을 하고 있는지 확인한다.
- 큰 작업을 시작하면 `HANDOFF.md`의 **진행 중** 표에 한 줄 적고 먼저 푸시한다(같은 파일을 둘이 고치지 않게).

## 2. 브랜치와 빌드

- `main` = 폰에 깔리는 버전. 푸시하면 **Build Grum Glasses APK**가 돌아 아티팩트 `grum-eyes-apk`를 만든다(약 17분).
- 같은 브랜치에 연달아 푸시하면 앞 빌드는 취소된다. 짧은 수정은 모아서 한 번에 푸시한다.
- 여러 파일을 오래 고치는 작업은 `dev/<이름>-<주제>` 브랜치에서 한다(예: `dev/pickle-bt-log`, `dev/muse-home-ui`).
  `dev/**` 브랜치도 푸시하면 같은 빌드가 돌아서 설치 파일을 먼저 시험할 수 있다. 확인되면 `main`에 합친다.
- 버전: `android/CyanBridge/app/build.gradle`의 `versionCode`를 1씩 올리고 `versionName`을 `1.0.x`로 맞춘다.
  `applicationId`(`com.seacat.grumeyes`)는 바꾸지 않는다. 바꾸면 업데이트가 아니라 또 다른 앱이 된다.

## 3. 지켜야 할 것

- **무료 우선**: 유료 API·구독·과금 코드는 넣지 않는다. CyanBridge Pro/유료 릴레이 기능은 켜지 않는다.
- **비밀값**: 키스토어, 비밀번호, `GLASSES_API_KEY`, `gk_…` 열쇠, Gemini 키는 코드·문서·커밋·로그 어디에도 적지 않는다.
  이름만 적는다. 키스토어는 GitHub Secrets(`KEYSTORE_BASE64` 등)에만 있다.
- **펌웨어**: 안경 펌웨어 덮어쓰기(OTA·맞춤 펌웨어)는 하지 않는다. 앱 쪽에서 해결한다.
- **UI**: 모든 화면과 팝업은 Compose Material 3(앱 테마)로. View 기반 대화상자는 쓰지 않는다.
  사용자에게 보이는 글은 한국어, 구름 안경 말투로.
- **연결 우선**: 블루투스 연결 코드(`AutoPairManager`, `GlassesConnectionService`, `BleDeviceClassifier`, `grum/GrumQuickScan`)는
  고치기 전에 `HANDOFF.md`의 연결 메모를 읽고, 바꾼 이유를 기록에 남긴다.
- 원래 CyanBridge 화면은 지우지 말고 첫 화면 오른쪽 위 **엔진 설정** 뒤에 둔다.

## 4. 구름 서버와 맞물리는 곳

- 서버는 별도 비공개 저장소 `aa7230-max/clover`(Cloudflare Worker `si-character-server`)에 있다. 그 저장소의 `CLAUDE.md`·`HANDOFF.md` 규칙을 따른다.
- 안경이 쓰는 창구: `POST /v1/chat/completions`(모델 `grum`), `POST /v1/glasses/live/token|tool|log`(구름 라이브).
  모두 글래스 열쇠로만 열린다. 열쇠는 구름앱 설정 → "주소·열쇠 보기"에서 확인한다.
- 앱 쪽 연결 코드: `ai/live/GrumLive.kt`, AI 선택 `shared/ai/GrumAiChoice.kt`, `grum/GrumAiMode.kt`.

## 5. 작업 끝나고

- `HANDOFF.md`의 **최근 기록** 맨 위에 날짜·시간, 누가, 바꾼 파일, 핵심 동작, 실기기 확인 필요한 것, 남은 일을 적는다.
- **진행 중** 표에서 내 줄을 지운다.
- 푸시 후 Actions에서 빌드가 성공했는지 확인하고, 실패하면 고친 뒤에 끝낸다.
- 사용자에게 줄 설치 안내: 무선 디버깅을 켜고 `bash ~/grum-update.sh`(스크립트는 `tools/grum-update.sh`).
  문제가 나면 `bash ~/grum-log.sh`로 `~/grum-log.txt`를 받는다.
