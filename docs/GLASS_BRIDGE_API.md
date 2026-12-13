# 구름 안경 브리지 — 안경 카메라·음성을 다른 앱에 붙이는 창구

구름 안경(`com.seacat.grumeyes`)이 이미 안경(SKY AI Glasses A1, AG-A1)과 붙어 있는 동안, 새로 만드는 앱이 그
연결·사진·음성 질문을 그대로 받아 쓰기 위한 창구예요. 블루투스 연결 코드를 다시 쓰거나 안경에 두 번째로 붙을
필요가 없어요(같은 안경에 앱 둘이 붙으면 서로 끊어요).

코드는 한 파일이에요: `android/CyanBridge/app/src/main/java/com/fersaiyan/cyanbridge/grum/GrumGlassBridge.kt`
(`GrumGlassBridge` = 보내는 쪽, `GrumGlassBridgeProvider` = 창구, `GrumGlassBridgeClient` = 받는 쪽).
새 앱에는 이 파일을 그대로 복사하거나, 세 가지 계약만 직접 구현하면 돼요.

## 1. 무엇을 주나

| 무엇 | 언제 | 어떻게 |
|---|---|---|
| 연결 상태 | 연결/끊김, 앱 시작 | `ACTION_STATE` 방송 + `content://…/state` 의 `json` |
| 안경 사진 | 안경이 사진을 보낼 때(가져오기·촬영 저장) | `ACTION_PHOTO` 방송 + `content://…/photo` (JPEG) |
| 음성 질문 | 안경 버튼·호출어로 물었을 때, 알아들은 글 | `ACTION_QUESTION` 방송 (`text`) |

상태 JSON:

```json
{"connected": true, "device_name": "SKY AI Glasses A1", "battery": 78, "at": 1765601234567,
 "photo_name": "IMG_20261213_1312.jpg", "photo_taken_at": 1765601200000, "photo_available": true}
```

없는 값은 넣지 않아요(추측하지 않음). 사진이 없으면 `photo_available: false`.

## 2. 받는 앱이 할 일

앱 매니페스트에 한 줄:

```xml
<uses-permission android:name="com.seacat.grumeyes.permission.GLASS_BRIDGE" />
```

그게 전부예요. 이 권한은 `normal` 등급이라 따로 허락 창이 뜨지 않고, **선언한 앱만** 방송과 창구를 읽어요
(구름 안경은 `sendBroadcast(intent, GLASS_BRIDGE)`와 `readPermission`으로 그렇게 막아 둡니다).

Kotlin:

```kotlin
val bridge = GrumGlassBridgeClient.subscribe(
    context,
    onState = { json -> val connected = json.optBoolean("connected") },
    onPhoto = { uri -> context.contentResolver.openInputStream(uri)?.use { /* BitmapFactory.decodeStream(it) */ } },
    onQuestion = { text, _ -> /* 말로 물은 것 */ },
)
// onDestroy: bridge.close()

// 지금 상태와 마지막 사진을 그때그때:
val state = GrumGlassBridgeClient.state(context)
val jpeg = GrumGlassBridgeClient.lastPhoto(context)
```

방송 액션과 extra 이름(문자열 그대로):

| 액션 | extra |
|---|---|
| `com.seacat.grumeyes.bridge.STATE` | `json` (상태 JSON 전체), `at` |
| `com.seacat.grumeyes.bridge.PHOTO` | `photo_uri`, `photo_name`, `photo_taken_at`, `at` |
| `com.seacat.grumeyes.bridge.QUESTION` | `text`, `source`(있을 때), `at` |

Android 13+ 에서 `registerReceiver` 할 때는 `ContextCompat.registerReceiver(..., RECEIVER_EXPORTED)` 로 등록해요
(받는 쪽이 브리지 권한을 선언했으므로 보낸 쪽이 그 앱에만 보냅니다).

## 3. 안경 앱 안에서 보내는 곳

| 보내는 곳 | 파일 |
|---|---|
| 연결 상태 | `GrumGlassBridge.start(context)` — `MyApplication.onCreate`에서 한 번, `GlassesLinkState`를 따라감 |
| 사진 | `GlassesMediaLibrary.saveJpegToGallery` — 안경 사진이 갤러리에 저장되는 그 자리 |
| 음성 질문 | `VoiceQuestionFlow.processVoicePrompt` — 알아들은 질문 글이 처음 생기는 자리 |

## 4. 지키는 것

- 사진은 이 앱의 캐시(`cacheDir/grum_bridge/last_photo.jpg`)에 12MB까지만 복사해요. 원본은 갤러리에 그대로 있어요.
- 서버로 아무것도 보내지 않아요. 창구는 폰 안에서만 열려요.
- 열쇠·비밀값은 이 창구에 없어요(상태·사진·질문 글뿐).
- 안경에 동시에 붙지 않아요. 이 앱이 연결을 쥐고 있고, 새 앱은 그 결과만 받아요.
  새 앱이 직접 안경을 잡아야 하면 `heycyan-core`(이 저장소 서브모듈)를 쓰고, 구름 안경의 연결을 먼저 끊어야 해요.

## 5. 화면에서 보기

구름 안경 → 앱 칸 → **구름 서버** → 지금 상태, 라이브 도구 목록, 폰 권한(캘린더) 확인.
