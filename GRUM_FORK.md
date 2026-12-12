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
