package com.fersaiyan.cyanbridge.shared.eye

/**
 * 구름이 눈: the words the app sends with a look, and the note that look leaves in 구름이's memory.
 *
 * Pure text only (no Android types), so the phone, the server contract and the tests read the same lines.
 * The server side is clover's `POST /v1/glasses/live/grum-turn` (one camera frame + what the owner said +
 * the recent lines of this conversation → 구름이's short answer and her own voice), its streaming twin
 * `/glasses/live/grum-turn/stream`, and `POST /v1/glasses/live/tool` with `add_note` for the memory.
 *
 * 1.0.8 (owner 2026-12-18): "계속 보면서 대화해야 하고 문제도 풀고 분석하고, 답변은 빨라야 하고" +
 * "헤이 구름이라고 부르면 응답하게" — so this file also owns the vision/problem/quiz wording, the words that
 * ask for a fresh frame or end the talk, and the "헤이 구름" wake-word match.
 */
object GrumEyeScript {
    /** How exact a look must be: read what is written, name what is there, never guess. */
    const val VISION_RULE: String =
        "사진 속 글씨·숫자·물체·상황을 구체적이고 정확하게 보고, 읽을 수 있는 글씨는 그대로 읽어 주고, " +
            "확실하지 않으면 추측하지 말고 짧게 답해 줘."

    /** What is asked when the owner taps the eye button without saying anything. */
    const val DEFAULT_QUESTION: String =
        "안경으로 지금 본 장면이야. $VISION_RULE 무엇이 보이는지 두 문장 안으로 알려 줘."

    /** The owner's own words win; the look is always described so 구름이 knows the photo is the question. */
    fun question(asked: String?): String {
        val said = asked?.trim().orEmpty()
        return if (said.isEmpty()) DEFAULT_QUESTION else "안경으로 지금 본 장면이야. $VISION_RULE $said"
    }

    /** A follow-up in the same conversation: the last frame is still the subject, the earlier lines are in `history`. */
    fun followUp(asked: String): String {
        val said = asked.trim()
        return "아까 본 화면을 이어서 보는 거야. 앞선 대화를 이어받아 짧게 한두 문장으로 답해 줘. $said"
    }

    /** Voice-only turn (no photo): short on purpose, so the first words come back fast. */
    fun chat(asked: String): String = "말로만 하는 대화야. 짧게 한두 문장으로 답해 줘. ${asked.trim()}"

    /** 문제 풀이: read the text/formula/choices exactly, then formula → steps → answer. */
    const val PROBLEM_RULE: String =
        "이건 문제 풀이라서 정확하게 풀어 줘. 사진 속 글씨·숫자·수식·보기(①②③④)를 먼저 정확히 읽고, " +
            "핵심 공식 → 풀이 과정 → 최종 정답 순서로 짧고 분명하게 말해 줘. 글자가 흐려서 확실히 못 읽으면 " +
            "추측하지 말고 '조금 더 가까이'라고 말해 줘."

    const val PROBLEM_QUESTION: String =
        "안경으로 지금 본 문제 사진이야. $PROBLEM_RULE"

    /** The owner's words come first about what to solve; the problem rules are always attached. */
    fun problem(asked: String?): String {
        val said = asked?.trim().orEmpty()
        return if (said.isEmpty()) PROBLEM_QUESTION else "안경으로 지금 본 문제 사진이야. $PROBLEM_RULE $said"
    }

    /** What is asked when the look should become a memory instead of an answer. */
    const val REMEMBER_QUESTION: String =
        "안경으로 방금 본 장면이야. 나중에 다시 찾을 수 있게 무엇을 봤는지 한 줄로 정리해 줘. " +
            "물건·장소·영수증·안내문이면 이름과 핵심만, 군더더기 없이."

    /** Title of the note a look leaves; [stamp] is the phone's own "12월 18일 06:12". */
    fun memoryTitle(stamp: String): String {
        val when_ = stamp.trim().ifEmpty { "방금" }
        return "구름이 눈 · $when_"
    }

    /** Body of that note: what 구름이 said she saw. Never empty, so a note is never saved blank. */
    fun memoryBody(summary: String): String {
        val clean = summary.trim()
        return clean.ifEmpty { "안경으로 본 장면을 남겨 두었어요." }
    }

    /** Folder such notes are kept in, so the owner finds them together. */
    const val MEMORY_FOLDER: String = "구름이 눈"

    /** Folder for problems got wrong, kept where 구름이's notes are searched. */
    const val WRONG_FOLDER: String = "단답카드 오답"

    /** Folder for quick vocal / melody ideas said or typed on the go. */
    const val MEMO_FOLDER: String = "보컬·악상 메모"

    // ---- continuous conversation: look again, end the talk -------------------------------------------------

    /** "다시 봐줘 / 지금 이건 뭐야": the owner wants the camera to look anew before she answers. */
    private val RELOOK = Regex(
        "(다시\\s*(봐|보여|보|찍)|새로\\s*(봐|보|찍)|지금\\s*이건|이제\\s*뭐|바뀐|바뀌었|다른\\s*(거|것)|" +
            "앞에\\s*뭐|지금\\s*뭐\\s*보|다른\\s*곳|저쪽\\s*봐|여기\\s*봐)",
    )

    fun wantsLookAgain(said: String?): Boolean {
        val t = said?.trim().orEmpty()
        return t.isNotEmpty() && RELOOK.containsMatchIn(t)
    }

    /** "이거 보여? / 이게 뭐야 / 읽어줘 / 이 문제 풀어줘": the owner wants 구름이 to look through the camera now. */
    private val LOOK_NOW = Regex(
        "(보여|봐줘|봐봐|봐볼래|찍어|읽어줘|읽어봐|풀어|풀이|이문제|" +
            "(이거|이게|이건|저거|저게|저건|여기|이글씨|이책).{0,6}(뭐|무슨|알려|설명|어때|맞|읽))",
    )

    fun wantsLook(said: String?): Boolean {
        val t = normalize(said)
        return t.isNotEmpty() && LOOK_NOW.containsMatchIn(t)
    }

    /** Reading small text or solving: worth the slower, sharper photo. */
    private val SOLVE = Regex("(풀어|풀이|문제|정답|읽어|글씨|숫자|수식)")

    fun wantsSolve(said: String?): Boolean {
        val t = normalize(said)
        return t.isNotEmpty() && SOLVE.containsMatchIn(t)
    }

    /** A frame older than this (ms) is replaced by a fresh one before a follow-up is answered. */
    const val FRAME_MAX_AGE_MS: Long = 8_000L

    /** Whether a follow-up should re-shoot: the owner asked to look again, or the last frame is getting old. */
    fun shouldRecapture(said: String?, frameAgeMs: Long): Boolean =
        wantsLookAgain(said) || frameAgeMs >= FRAME_MAX_AGE_MS

    /** "그만 / 종료 / 그만해": the owner ends the continuous talk. */
    private val END_TALK = Regex(
        "^(그만|그만해|그만둬|종료|종료해|끝|끝내|꺼|꺼줘|멈춰|스톱|stop|잘\\s*들었어|이제\\s*됐어|됐어|나중에|나중에\\s*봐|눈\\s*감아)$",
    )

    fun endsTalk(said: String?): Boolean {
        val t = normalize(said)
        return t.isNotEmpty() && END_TALK.matches(t)
    }

    /** After the talk ends or the user stays silent for a while. */
    const val SILENCE_MS: Long = 18_000L

    // ---- "헤이 구름" wake word ---------------------------------------------------------------------------------

    private val WAKE_KEYS = listOf("헤이구름", "헤이그룸", "헤이쿠름", "하이구름", "구름아", "구름야", "안녕구름", "hey구름", "해이구름", "에이구름", "헤이그름", "헤이쿨름", "헤이구르미", "헤이구름이")

    /** True when what was heard carries the owner's call ("헤이 구름", "구름아"). */
    fun isWakeWord(heard: String?): Boolean {
        val t = normalize(heard)
        if (t.isEmpty()) return false
        if (WAKE_KEYS.any { t.contains(it) }) return true
        // A short call the recognizer spelled differently ("헤이 구룸", "해이 쿠름"): short + a 구름-like sound is a call.
        return t.length <= 8 && SHORT_CALL.containsMatchIn(t)
    }

    private val SHORT_CALL = Regex("(구름|그름|구룸|쿠름|쿨름|구르미|구릅|꾸름|꾸룸)")

    /** What 구름이 answers the moment she is called. */
    const val WAKE_CUE: String = "응, 구름아. 말해 줘."

    // ---- "멈춰 / 그만 / 정지 / 끝 / 스톱" — the owner stops the quiz or the talk by voice -------------

    /** Words that end a spoken quiz or talk at once ("멈춰", "그만", "정지", "끝", "스톱" …). */
    private val STOP_PHRASE = Regex("(멈춰|멈춤|그만|정지|중지|중단|스톱|종료|꺼줘|꺼라|stop)")

    /** True when what was heard asks to stop the quiz right now. */
    fun isStopCommand(heard: String?): Boolean {
        val t = normalize(heard)
        if (t.isEmpty()) return false
        if (STOP_PHRASE.containsMatchIn(t)) return true
        return t == "끝" || t == "끝내" || t == "끝내줘" || t == "꺼" || t == "그만둬"
    }

    // ---- single answer cards (단답카드) voice guide ---------------------------------------------------------

    /** Read out before a short-answer question in the voice quiz. */
    fun quizRead(question: String): String = "문제. ${question.trim()}"

    /** Whether a spoken answer is close enough to the card's answer text. */
    fun quizAnswerMatches(spoken: String?, answer: String): Boolean {
        val s = normalize(spoken)
        if (s.isEmpty()) return false
        val keys = answer.lowercase().split(TOKEN_SPLIT).map { normalize(it) }.filter { it.length >= 2 }.distinct()
        if (keys.isEmpty()) return false
        val hits = keys.count { s.contains(it) }
        return hits >= maxOf(1, (keys.size + 1) / 2)
    }

    /** Spoken verdict after a quiz answer. */
    fun quizVerdict(correct: Boolean, answer: String): String =
        if (correct) "맞았어요." else "아니에요. 정답은 ${forSpeech(answer, 80)}"

    // ---- speech and notes ----------------------------------------------------------------------------------

    /** The short line read out loud through the glasses: whole sentences where possible. */
    fun forSpeech(reply: String, maxChars: Int = 240): String {
        val clean = reply.replace(WHITESPACE, " ").trim()
        if (clean.isEmpty() || clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        val end = cut.indexOfLast { ch -> SENTENCE_ENDS.any { it == ch } }
        return if (end >= maxChars / 3) cut.substring(0, end + 1) else cut.trimEnd() + "…"
    }

    /** The line that carries the answer of a solved problem ("정답: 3번", "답 …", "∴ …"). */
    private val ANSWER_LINE = Regex("(정답|답\\s*[:：]|∴|결론)")

    /**
     * 1.0.27 — what is read aloud for a problem answer: the final answer line (정답 …), so the glasses speak
     * the point while the whole 공식 → 풀이 → 정답 stays readable on screen. Falls back to the last line,
     * then to [forSpeech] of the whole reply.
     */
    fun forSolveSpeech(reply: String, maxChars: Int = 240): String {
        val lines = reply.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val pick = lines.lastOrNull { ANSWER_LINE.containsMatchIn(it) } ?: lines.lastOrNull().orEmpty()
        val clean = pick.replace(WHITESPACE, " ").trim()
        return if (clean.isEmpty()) forSpeech(reply, maxChars) else forSpeech(clean, maxChars)
    }

    /** "기억해 뒀어요" said back after a look becomes a note, with the first thing she saw. */
    fun savedCue(summary: String, maxChars: Int = 120): String {
        val line = forSpeech(summary, maxChars)
        return if (line.isEmpty()) "방금 본 것, 기억해 뒀어요." else "방금 본 것, 기억해 뒀어요. $line"
    }

    /** Title of a quick vocal / melody memo. */
    fun memoTitle(kind: String, stamp: String): String {
        val k = kind.trim().ifEmpty { "메모" }
        return "$k · ${stamp.trim().ifEmpty { "방금" }}"
    }

    /** Compares words without case, spacing or punctuation. */
    fun normalize(text: String?): String =
        text.orEmpty().lowercase().replace(WHITESPACE, "").replace(Regex("[,.!?~\\-·'\"“”’…]"), "")

    private val WHITESPACE = Regex("\\s+")
    private val TOKEN_SPLIT = Regex("[/,:·\\s()]+|\\. ")
    private val SENTENCE_ENDS = charArrayOf('.', '!', '?', '。', '！', '？', '…')
}
