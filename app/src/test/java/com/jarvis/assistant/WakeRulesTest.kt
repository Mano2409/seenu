package com.jarvis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeRulesTest {
    private val mom = WakeContact("Amma", "+91 98765 43210")
    private val dad = WakeContact("Appa", "09123456789")
    private val family = listOf(mom, dad)
    private val min = 60_000L

    @Test fun timeWindowIs5To9() {
        assertFalse(WakeRules.inTimeWindow(4, 5, 9))
        assertTrue(WakeRules.inTimeWindow(5, 5, 9))
        assertTrue(WakeRules.inTimeWindow(8, 5, 9))
        assertFalse(WakeRules.inTimeWindow(9, 5, 9))
    }

    @Test fun numbersMatchInDifferentFormats() {
        assertEquals(mom, WakeRules.findByNumber(family, "9876543210"))
        assertEquals(mom, WakeRules.findByNumber(family, "+919876543210"))
        assertEquals(dad, WakeRules.findByNumber(family, "+91 91234 56789"))
        assertNull(WakeRules.findByNumber(family, "+91 90000 00000"))
        assertNull(WakeRules.findByNumber(family, "123"))
    }

    @Test fun namesMatchIgnoringCaseAndSpaces() {
        assertEquals(mom, WakeRules.findByName(family, "  amma "))
        assertNull(WakeRules.findByName(family, "Amma Family Group"))
        assertNull(WakeRules.findByName(family, ""))
    }

    @Test fun firstCallDoesNotTrigger() {
        val (times, reached) = WakeRules.registerCall(emptyList(), 1000 * min, 2)
        assertEquals(1, times.size)
        assertFalse(reached)
    }

    @Test fun secondCallWithin30MinutesTriggers_MomThenDadCounts() {
        val (afterMom, _) = WakeRules.registerCall(emptyList(), 1000 * min, 2)
        val (_, reached) = WakeRules.registerCall(afterMom, 1000 * min + 12 * min, 2)
        assertTrue(reached)
    }

    @Test fun oldCallsAreForgotten() {
        val (afterFirst, _) = WakeRules.registerCall(emptyList(), 1000 * min, 2)
        val (times, reached) = WakeRules.registerCall(afterFirst, 1000 * min + 31 * min, 2)
        assertEquals(1, times.size)
        assertFalse(reached)
    }

    @Test fun awakePhrases() {
        assertTrue(WakeRules.isAwakePhrase("I'm awake"))
        assertTrue(WakeRules.isAwakePhrase("i woke up"))
        assertTrue(WakeRules.isAwakePhrase("OK Seenu I am up"))
        assertTrue(WakeRules.isAwakePhrase("stop"))
        assertFalse(WakeRules.isAwakePhrase("five more minutes"))
        assertFalse(WakeRules.isAwakePhrase(""))
    }

    @Test fun whatsAppIncomingText() {
        assertTrue(WakeRules.looksLikeIncomingWhatsAppCall("Incoming voice call"))
        assertTrue(WakeRules.looksLikeIncomingWhatsAppCall("Incoming video call"))
        assertFalse(WakeRules.looksLikeIncomingWhatsAppCall("Ongoing voice call"))
        assertFalse(WakeRules.looksLikeIncomingWhatsAppCall("Missed voice call"))
    }
}
