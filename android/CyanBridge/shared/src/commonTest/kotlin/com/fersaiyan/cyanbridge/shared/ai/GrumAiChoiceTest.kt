package com.fersaiyan.cyanbridge.shared.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The home screen's AI chips: stored value round trip, the retired SKY label, and what each one claims. */
class GrumAiChoiceTest {
    @Test
    fun storedValueRoundTripsAndUnknownFallsBackToGrum() {
        GrumAiChoice.entries.forEach { choice ->
            assertEquals(choice, GrumAiChoice.fromWire(choice.wire), choice.wire)
            assertEquals(choice, GrumAiChoice.fromWire(" ${choice.wire.uppercase()} "), choice.wire)
        }
        assertEquals(GrumAiChoice.GRUM, GrumAiChoice.fromWire(null))
        assertEquals(GrumAiChoice.GRUM, GrumAiChoice.fromWire(""))
        assertEquals(GrumAiChoice.GRUM, GrumAiChoice.fromWire("chatgpt"))
        // "스카이 기본" was retired (owner 2026-12-18): an install that still stores it lands on 구름이.
        assertEquals(GrumAiChoice.GRUM, GrumAiChoice.fromWire("sky"))
    }

    @Test
    fun everyChoiceNamesItsOwnLiveButton() {
        val labels = GrumAiChoice.entries.map { it.liveButtonLabel }
        assertEquals(labels.size, labels.distinct().size)
        assertTrue(labels.all { it.endsWith("라이브") })
        assertEquals("구름이랑 라이브", GrumAiChoice.GRUM.liveButtonLabel)
        assertEquals("제미나이랑 라이브", GrumAiChoice.GEMINI.liveButtonLabel)
        assertTrue(GrumAiChoice.entries.none { it.label.contains("스카이") })
    }
}
