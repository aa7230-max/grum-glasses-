package com.fersaiyan.cyanbridge.shared.eye

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 구름이 눈: the words sent with a look and the note it leaves. */
class GrumEyeScriptTest {
    @Test
    fun aLookWithoutWordsSendsTheDefaultQuestion() {
        assertEquals(GrumEyeScript.DEFAULT_QUESTION, GrumEyeScript.question(null))
        assertEquals(GrumEyeScript.DEFAULT_QUESTION, GrumEyeScript.question(""))
        assertEquals(GrumEyeScript.DEFAULT_QUESTION, GrumEyeScript.question("   "))
    }

    @Test
    fun theOwnersWordsComeWithTheScene() {
        val sent = GrumEyeScript.question("  이 저항값 몇 옴이야?  ")
        assertTrue(sent.startsWith("안경으로 지금 본 장면이야."), sent)
        assertTrue(sent.endsWith("이 저항값 몇 옴이야?"), sent)
    }

    @Test
    fun aNoteIsTitledByWhenItWasSeen() {
        assertEquals("구름이 눈 · 12월 18일 06:12", GrumEyeScript.memoryTitle(" 12월 18일 06:12 "))
        assertEquals("구름이 눈 · 방금", GrumEyeScript.memoryTitle(""))
    }

    @Test
    fun aNoteIsNeverSavedBlank() {
        assertEquals("전기 회로의 220옴 저항", GrumEyeScript.memoryBody("  전기 회로의 220옴 저항  "))
        assertTrue(GrumEyeScript.memoryBody("   ").isNotBlank())
    }

    @Test
    fun speechKeepsWholeSentencesAndShortensTheRest() {
        val short = "저기 보이는 건 220옴 저항이에요."
        assertEquals(short, GrumEyeScript.forSpeech(short))

        val long = "안내판에 수원역이라고 쓰여 있어요. 다음 열차는 7시 20분이에요. " + "그 뒤에도 계속 이어지는 설명입니다. ".repeat(12)
        val spoken = GrumEyeScript.forSpeech(long, maxChars = 120)
        assertTrue(spoken.length <= 121, "spoken=${spoken.length}")
        assertTrue(spoken.endsWith(".") || spoken.endsWith("…"), spoken)
        assertTrue(spoken.startsWith("안내판에 수원역이라고"), spoken)
    }

    @Test
    fun theSavedCueSaysWhatWasKept() {
        val cue = GrumEyeScript.savedCue("영수증: 수원역 편의점 4,500원")
        assertTrue(cue.startsWith("방금 본 것, 기억해 뒀어요."), cue)
        assertTrue(cue.contains("수원역"), cue)
        assertEquals("방금 본 것, 기억해 뒀어요.", GrumEyeScript.savedCue(""))
    }

    @Test
    fun theVisionRuleAsksForExactReadingAndNeverGuessing() {
        assertTrue(GrumEyeScript.DEFAULT_QUESTION.contains("글씨"), GrumEyeScript.DEFAULT_QUESTION)
        assertTrue(GrumEyeScript.DEFAULT_QUESTION.contains("정확"), GrumEyeScript.DEFAULT_QUESTION)
        assertTrue(GrumEyeScript.question("이거 뭐야?").contains("정확"), GrumEyeScript.question("이거 뭐야?"))
    }

    @Test
    fun theProblemModeAsksForFormulaStepsAndAnswer() {
        val p = GrumEyeScript.problem(null)
        assertTrue(p.contains("공식") && p.contains("풀이") && p.contains("정답"), p)
        assertTrue(p.contains("①②③④"), p)
        val asked = GrumEyeScript.problem(" 3번 풀어줘 ")
        assertTrue(asked.endsWith("3번 풀어줘"), asked)
    }

    @Test
    fun lookingAgainIsHeardFromTheOwnersWords() {
        assertTrue(GrumEyeScript.wantsLookAgain("다시 봐줘"))
        assertTrue(GrumEyeScript.wantsLookAgain("지금 이건 뭐야"))
        assertTrue(GrumEyeScript.wantsLookAgain("새로 찍어서 봐"))
        assertTrue(!GrumEyeScript.wantsLookAgain("이거 뭐야"))
        assertTrue(GrumEyeScript.shouldRecapture("이거 뭐야", GrumEyeScript.FRAME_MAX_AGE_MS))
        assertTrue(!GrumEyeScript.shouldRecapture("이거 뭐야", 1_000L))
    }

    @Test
    fun theTalkEndsOnTheOwnersWords() {
        assertTrue(GrumEyeScript.endsTalk("그만"))
        assertTrue(GrumEyeScript.endsTalk("그만해."))
        assertTrue(GrumEyeScript.endsTalk("종료"))
        assertTrue(!GrumEyeScript.endsTalk("시험 끝났어?"))
        assertTrue(!GrumEyeScript.endsTalk("이거 뭐야"))
    }

    @Test
    fun theWakeWordFindsHeyGrumAndGrumA() {
        assertTrue(GrumEyeScript.isWakeWord("헤이 구름"))
        assertTrue(GrumEyeScript.isWakeWord("헤이 구름, 이거 봐"))
        assertTrue(GrumEyeScript.isWakeWord("구름아"))
        assertTrue(GrumEyeScript.isWakeWord("구름야 뭐 보고 있어"))
        assertTrue(!GrumEyeScript.isWakeWord("구름이 예뻐"))
        assertTrue(!GrumEyeScript.isWakeWord(""))
    }

    @Test
    fun theOwnerCanStopByVoice() {
        assertTrue(GrumEyeScript.isStopCommand("멈춰"))
        assertTrue(GrumEyeScript.isStopCommand("그만해"))
        assertTrue(GrumEyeScript.isStopCommand("정지"))
        assertTrue(GrumEyeScript.isStopCommand("끝"))
        assertTrue(GrumEyeScript.isStopCommand("스톱"))
        assertTrue(GrumEyeScript.isStopCommand("그만 멈춰줘"))
        assertTrue(GrumEyeScript.isStopCommand("stop"))
        assertTrue(!GrumEyeScript.isStopCommand("VCB 진공 차단기"))
        assertTrue(!GrumEyeScript.isStopCommand(""))
    }

    @Test
    fun aFreshFrameIsWantedSoonerInATalk() {
        assertTrue(GrumEyeScript.shouldRecapture(null, GrumEyeScript.FRAME_MAX_AGE_MS))
        assertTrue(GrumEyeScript.FRAME_MAX_AGE_MS <= 10_000L)
    }

    @Test
    fun quizAnswersAreComparedByTheirWords() {
        assertTrue(GrumEyeScript.quizAnswerMatches("VCB 진공 차단기", "VCB : 진공 차단기 / ACB : 기중 차단기"))
        assertTrue(!GrumEyeScript.quizAnswerMatches("몰라 모르겠어", "단로기 / 무부하 상태에서 회로를 개폐"))
        assertTrue(GrumEyeScript.quizAnswerMatches("무부하 상태에서 회로를 개폐하고 점검 수리 시 회로를 분리해요", "무부하 상태에서 회로를 개폐 / 점검·수리 시 회로를 확실하게 분리"))
    }

    @Test
    fun aMemoTitleIsNamedByKindAndTime() {
        assertEquals("악상 · 12월 18일 14:02", GrumEyeScript.memoTitle("악상", "12월 18일 14:02"))
        assertEquals("메모 · 방금", GrumEyeScript.memoTitle("", ""))
    }

    @Test
    fun aProblemIsSpokenAsItsAnswerLine() {
        val reply = "핵심 공식: V = IR\n풀이: 220V ÷ 22Ω = 10A\n정답: 10A (②번)"
        assertEquals("정답: 10A (②번)", GrumEyeScript.forSolveSpeech(reply))
        // No 정답 marker: the last line is read.
        assertEquals("따라서 5Ω이다.", GrumEyeScript.forSolveSpeech("공식: R = V/I\n따라서 5Ω이다."))
        // One-line answer and empty reply both stay safe.
        assertEquals("3번", GrumEyeScript.forSolveSpeech("3번"))
        assertTrue(GrumEyeScript.forSolveSpeech("  ").isEmpty())
    }
}
