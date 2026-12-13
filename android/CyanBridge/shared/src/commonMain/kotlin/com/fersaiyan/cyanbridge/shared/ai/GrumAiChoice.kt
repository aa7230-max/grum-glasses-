package com.fersaiyan.cyanbridge.shared.ai

/**
 * 구름 안경: the three AIs the home screen offers, one tap each (owner 2026-12-13: "첫화면에서 제미나이, 기본
 * 스카이모델, 구름이 선택할 수 있게").
 *
 * Each choice is a real route the engine already has; nothing here invents a backend:
 * - [GRUM]: the user's 구름 server (`/v1/chat/completions`, model `grum`) for questions, and the Grum Live token
 *   (`/v1/glasses/live/token`, 구름이's persona, tools and history) for Live.
 * - [GEMINI]: plain Gemini — Live goes phone → Gemini directly (the CyanBridge relay token, no 구름이 wrapping);
 *   a button question is handed to the phone's assistant app, which on a Samsung phone is Gemini.
 * - [SKY]: on the phone — the on-device local model answers (the engine's free local path; without a downloaded
 *   model the engine's own free-cloud/first-run handling takes over), Live still runs on Gemini.
 */
enum class GrumAiChoice(
    val wire: String,
    /** The chip's short name (the user's own words: 구름이 / 제미나이 / 스카이 기본). */
    val label: String,
    val emoji: String,
    /** One honest line under the chips: what this choice actually does. */
    val hint: String,
) {
    GRUM(
        wire = "grum",
        label = "구름이",
        emoji = "☁️",
        hint = "구름 서버로 답해요 · 대화·기억·도구",
    ),
    GEMINI(
        wire = "gemini",
        label = "제미나이",
        emoji = "✨",
        hint = "제미나이 라이브 직결 · 버튼 질문은 폰 AI로",
    ),
    SKY(
        wire = "sky",
        label = "스카이 기본",
        emoji = "🕶️",
        hint = "폰 안에서 답해요 (모델 필요) · 라이브는 제미나이",
    );

    /** The big Live button's title for this choice. */
    val liveButtonLabel: String
        get() = when (this) {
            GRUM -> "구름이랑 라이브"
            GEMINI -> "제미나이랑 라이브"
            SKY -> "안경으로 라이브"
        }

    companion object {
        fun fromWire(raw: String?): GrumAiChoice = entries.firstOrNull { it.wire == raw?.trim()?.lowercase() } ?: GRUM
    }
}
