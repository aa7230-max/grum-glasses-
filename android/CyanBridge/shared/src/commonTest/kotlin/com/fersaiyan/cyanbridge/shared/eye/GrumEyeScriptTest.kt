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
}
