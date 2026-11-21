package com.jarvis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyRulesTest {
    private val inClass = ReplyRules.status("class")

    @Test fun englishMessagesAreEnglish() {
        assertEquals(Lang.ENGLISH, ReplyRules.detectLanguage("Where are you?"))
        assertEquals(Lang.ENGLISH, ReplyRules.detectLanguage("Did you eat lunch"))
        assertEquals(Lang.ENGLISH, ReplyRules.detectLanguage("Call me when you are free"))
    }

    @Test fun tanglishMessagesAreTanglish() {
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("Enga irukka da?"))
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("Saptiya?"))
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("eppo veetuku varuviya"))
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("எங்க இருக்க"))
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("Mano saptan aaa"))
    }

    @Test fun topics() {
        assertEquals(Topic.WHERE, ReplyRules.detectTopic("Where are you?"))
        assertEquals(Topic.WHERE, ReplyRules.detectTopic("enga irukka"))
        assertEquals(Topic.WHERE, ReplyRules.detectTopic("hi da mano yanga iruka"))
        assertEquals(Lang.TANGLISH, ReplyRules.detectLanguage("hi da mano yanga iruka"))
        assertEquals(Topic.WHEN, ReplyRules.detectTopic("eppo call pannuva"))
        assertEquals(Topic.WHEN, ReplyRules.detectTopic("When will you come home?"))
        assertEquals(Topic.FOOD, ReplyRules.detectTopic("Saptiya?"))
        assertEquals(Topic.FOOD, ReplyRules.detectTopic("Did you eat?"))
        assertEquals(Topic.OTHER, ReplyRules.detectTopic("Good morning"))
        assertEquals(Topic.OTHER, ReplyRules.detectTopic("This is great")) // "eat" inside "great" is not food
    }

    @Test fun urgentWins() {
        assertEquals(Topic.URGENT, ReplyRules.detectTopic("Urgent, call me now"))
        assertEquals(Topic.URGENT, ReplyRules.detectTopic("emergency, where are you"))
        assertEquals(Topic.URGENT, ReplyRules.detectTopic("avasaram, udane call pannu"))
        assertNull(ReplyRules.reply(Topic.URGENT, Lang.ENGLISH, "Mano", "Amma", inClass, 16))
    }

    @Test fun englishReplies() {
        assertEquals(
            "[Seenu auto-reply] Hi Amma, Mano is in class until 4 PM. He will call you after.",
            ReplyRules.reply(Topic.WHERE, Lang.ENGLISH, "Mano", "Amma", inClass, 16)
        )
        assertEquals(
            "[Seenu auto-reply] Mano will call you back soon.",
            ReplyRules.reply(Topic.WHEN, Lang.ENGLISH, "Mano", "Amma", inClass, null)
        )
    }

    @Test fun tanglishReplies() {
        assertEquals(
            "[Seenu auto-reply] Amma, Mano 4 mani varaikum class la irukaan. Apram call panuvaan.",
            ReplyRules.reply(Topic.WHERE, Lang.TANGLISH, "Mano", "Amma", inClass, 16)
        )
        assertEquals(
            "[Seenu auto-reply] Mano ippo class la irukaan. Saapda solren. Seekiram reply panuvaan.",
            ReplyRules.reply(Topic.FOOD, Lang.TANGLISH, "Mano", "Amma", inClass, 16)
        )
    }

    @Test fun missedCallSms() {
        assertEquals(
            "[Seenu auto-reply] Hi Appa, Mano is busy right now. He will call you back soon.",
            ReplyRules.missedCallSms(Lang.ENGLISH, "Mano", "Appa", ReplyRules.status("busy"), null)
        )
        assertTrue(
            ReplyRules.missedCallSms(Lang.TANGLISH, "Mano", "Amma", inClass, 16).contains("4 mani varaikum")
        )
    }

    @Test fun callRequestsMakeANoteForMe() {
        assertEquals("Amma wants you to call.", ReplyRules.requestNote("Mano ta call panna solu", "Amma"))
        assertEquals("Appa wants you to call.", ReplyRules.requestNote("Call me when you are free", "Appa"))
        assertEquals("", ReplyRules.requestNote("Good morning kanna", "Amma"))
        assertEquals(Topic.WHEN, ReplyRules.detectTopic("Mano ta call panna solu"))
    }

    @Test fun infoGetsTheTimeYouWroteIt() {
        assertEquals("1:20 PM — ate lunch", ReplyRules.addNote("", "ate lunch", 13, 20))
        assertEquals(
            "1:20 PM — ate lunch\n2:05 PM — going to library",
            ReplyRules.addNote("1:20 PM — ate lunch", "  going to library ", 14, 5)
        )
        assertEquals("1:20 PM — ate lunch", ReplyRules.addNote("1:20 PM — ate lunch", "   ", 14, 5))
        assertEquals("b", ReplyRules.removeNoteLine("a\nb", 0))
        assertEquals("12:10 AM", ReplyRules.timeLabel(0, 10))
        assertEquals("12:00 PM", ReplyRules.timeLabel(12, 0))
    }

    @Test fun iAteNowButton() {
        assertEquals("1:15 PM — ate lunch", ReplyRules.addMeal("", 13, 15))
        assertEquals(
            "6:30 PM — home by 7\n8:05 AM — ate breakfast",
            ReplyRules.addMeal("6:30 PM — home by 7", 8, 5)
        )
        // Same meal again: the old time is replaced, other info is kept.
        assertEquals(
            "1:30 PM — at library\n2:30 PM — ate lunch",
            ReplyRules.addMeal("1:00 PM — ate lunch\n1:30 PM — at library", 14, 30)
        )
    }

    @Test fun labelChoices() {
        val t = "[Seenu auto-reply] Mano class la irukaan."
        assertEquals("Mano class la irukaan.", ReplyRules.withLabel(t, ""))
        assertEquals("🤖 Mano class la irukaan.", ReplyRules.withLabel(t, "🤖"))
        assertEquals(t, ReplyRules.withLabel(t, ReplyRules.PREFIX))
        assertEquals("🤖 Hi", ReplyRules.withLabel("Hi", "🤖"))
    }

    @Test fun emojiAndOk() {
        assertTrue(ReplyRules.isEmojiOnly("❤️😘"))
        assertTrue(ReplyRules.isEmojiOnly(" 😂😂 "))
        assertEquals(false, ReplyRules.isEmojiOnly("ok ❤️"))
        assertTrue(ReplyRules.isAck("Ok"))
        assertTrue(ReplyRules.isAck("seri da"))
        assertTrue(ReplyRules.isAck("👍"))
        assertTrue(ReplyRules.isAck("🙏🙏"))
        assertEquals(false, ReplyRules.isAck("❤️"))       // love gets a fun reply, not silence
        assertEquals(false, ReplyRules.isAck("ok, call me")) // a real request is answered
    }

    @Test fun hours() {
        assertEquals("12 PM", ReplyRules.hourEn(12))
        assertEquals("9 AM", ReplyRules.hourEn(9))
        assertEquals("7 PM", ReplyRules.hourEn(19))
        assertEquals("7 mani", ReplyRules.hourTa(19))
    }

    // ---------- Quick suggestions for today's info ----------

    @Test fun nightSuggestsSleepingAndStudying() {
        val s = ReplyRules.suggestNotes(emptyList(), hour = 23, today = 100, note = "")
        assertTrue(s.contains("sleeping"))
        assertTrue(s.contains("studying"))
    }

    @Test fun lunchTimeSuggestsLunch() {
        assertTrue(ReplyRules.suggestNotes(emptyList(), 13, 100, "").contains("ate lunch"))
    }

    @Test fun yourHabitComesFirstAroundTheSameHour() {
        var h = emptyList<ReplyRules.NoteUse>()
        h = ReplyRules.recordNoteUse(h, "Going to library", 17, 98)
        h = ReplyRules.recordNoteUse(h, "going to library", 18, 99) // same thing, close hour: counted twice
        assertEquals(1, h.size)
        assertEquals(2, h[0].count)
        assertEquals("going to library", ReplyRules.suggestNotes(h, 17, 100, "").first())
    }

    @Test fun habitIsNotSuggestedAtAFarAwayHour() {
        val h = ReplyRules.recordNoteUse(emptyList(), "going to library", 17, 99)
        assertTrue("going to library" !in ReplyRules.suggestNotes(h, 8, 100, ""))
    }

    @Test fun thingsAlreadyInTodaysInfoAreNotSuggested() {
        val note = ReplyRules.addNote("", "studying", 22, 5)
        assertTrue("studying" !in ReplyRules.suggestNotes(emptyList(), 22, 100, note))
    }

    @Test fun hourGapWrapsAroundMidnight() {
        assertEquals(2, ReplyRules.hourGap(23, 1))
        assertEquals(0, ReplyRules.hourGap(5, 5))
    }

    @Test fun suggestionEmojis() {
        assertEquals("😴", ReplyRules.emojiFor("sleeping"))
        assertEquals("📚", ReplyRules.emojiFor("studying"))
        assertEquals("🍛", ReplyRules.emojiFor("ate lunch"))
        assertEquals("🚌", ReplyRules.emojiFor("on the way home"))
        assertEquals("🏠", ReplyRules.emojiFor("reached home"))
    }

    // ---------- Amma/Appa call Seenu by name ----------

    @Test fun seenuIsCalledByName() {
        assertTrue(ReplyRules.mentionsSeenu("Seenu, Mano enga?"))
        assertTrue(ReplyRules.mentionsSeenu("seenu mano saptana"))
        assertTrue(ReplyRules.mentionsSeenu("SEENUU where is Mano"))
        assertTrue(ReplyRules.mentionsSeenu("seenukitta kelu"))
        assertTrue(ReplyRules.mentionsSeenu("Cheenu Mano enga"))
        assertTrue(ReplyRules.mentionsSeenu("சீனு மனோ எங்க"))
    }

    @Test fun normalMessagesDoNotCallSeenu() {
        assertTrue(!ReplyRules.mentionsSeenu("Mano saptiya?"))
        assertTrue(!ReplyRules.mentionsSeenu("Where are you?"))
        assertTrue(!ReplyRules.mentionsSeenu("Srinivasan uncle vandhaaru")) // other names are not Seenu
    }

    @Test fun noStatusSaysAwayNotBusy() {
        val r = ReplyRules.reply(Topic.WHERE, Lang.ENGLISH, "Mano", "Amma", ReplyRules.AWAY, null)!!
        assertTrue(r.contains("away from the phone"))
    }
}
