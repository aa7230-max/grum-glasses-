package com.fersaiyan.cyanbridge.shared.eye

/**
 * 구름이 눈: the words the app sends with a look, and the note that look leaves in 구름이's memory.
 *
 * Pure text only (no Android types), so the phone, the server contract and the tests read the same lines.
 * The server side is clover's `POST /v1/glasses/live/grum-turn` (one camera frame + what the owner said →
 * 구름이's short answer and her own voice) and `POST /v1/glasses/live/tool` with `add_note` for the memory.
 */
object GrumEyeScript {
    /** What is asked when the owner taps the eye button without saying anything. */
    const val DEFAULT_QUESTION: String =
        "안경으로 방금 본 장면이야. 지금 눈앞에 뭐가 보이는지 두 문장 안으로 알려줘. " +
            "읽을 글(안내판·메뉴·회로 표시)이 있으면 그대로 읽어 줘."

    /** The owner's own words win; the look is always described so 구름이 knows the photo is the question. */
    fun question(asked: String?): String {
        val said = asked?.trim().orEmpty()
        return if (said.isEmpty()) DEFAULT_QUESTION else "안경으로 지금 본 장면이야. $said"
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

    /** The short line read out loud through the glasses: whole sentences where possible. */
    fun forSpeech(reply: String, maxChars: Int = 240): String {
        val clean = reply.replace(WHITESPACE, " ").trim()
        if (clean.isEmpty() || clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        val end = cut.indexOfLast { ch -> SENTENCE_ENDS.any { it == ch } }
        return if (end >= maxChars / 3) cut.substring(0, end + 1) else cut.trimEnd() + "…"
    }

    /** "기억해 뒀어요" said back after a look becomes a note, with the first thing she saw. */
    fun savedCue(summary: String, maxChars: Int = 120): String {
        val line = forSpeech(summary, maxChars)
        return if (line.isEmpty()) "방금 본 것, 기억해 뒀어요." else "방금 본 것, 기억해 뒀어요. $line"
    }

    private val WHITESPACE = Regex("\\s+")
    private val SENTENCE_ENDS = charArrayOf('.', '!', '?', '。', '！', '？', '…')
}
