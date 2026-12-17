package com.fersaiyan.cyanbridge.shared.ai

/**
 * 구름 안경: the AIs the home screen offers, one tap each.
 *
 * The old third chip "스카이 기본" (the phone's on-device model under the SKY glasses' name) is gone — the owner
 * retired the SKY AG-A1 in 2026-12-13 and called the label a leftover ("Sky 는 예전거 아니야?", 2026-12-18). A stored
 * `sky` choice reads back as [GRUM], so an older install lands on 구름이 instead of a nameless state.
 *
 * Each choice is a real route the engine already has; nothing here invents a backend:
 * - [GRUM]: the owner's 구름 server (`/v1/chat/completions`, model `grum`, and `/v1/glasses/live/…`) for questions,
 *   the eye, and Live (구름이's persona, tools and history).
 * - [GEMINI]: plain Gemini — Live goes phone → Gemini directly (the CyanBridge relay token, no 구름이 wrapping);
 *   a button question is handed to the phone's assistant app, which on a Samsung phone is Gemini.
 */
enum class GrumAiChoice(
    val wire: String,
    /** The chip's short name (the owner's own words: 구름이 / 제미나이). */
    val label: String,
    val emoji: String,
    /** One honest line under the chips: what this choice actually does. */
    val hint: String,
) {
    GRUM(
        wire = "grum",
        label = "구름이",
        emoji = "☁️",
        hint = "구름 서버로 답해요 · 대화·기억·도구·눈",
    ),
    GEMINI(
        wire = "gemini",
        label = "제미나이",
        emoji = "✨",
        hint = "제미나이 라이브 직결 · 버튼 질문은 폰 AI로",
    );

    /** The big Live button's title for this choice. */
    val liveButtonLabel: String
        get() = when (this) {
            GRUM -> "구름이랑 라이브"
            GEMINI -> "제미나이랑 라이브"
        }

    companion object {
        fun fromWire(raw: String?): GrumAiChoice = entries.firstOrNull { it.wire == raw?.trim()?.lowercase() } ?: GRUM
    }
}
