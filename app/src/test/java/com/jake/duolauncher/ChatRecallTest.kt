package com.jake.duolauncher

import com.jake.duolauncher.search.ChatRecall
import com.jake.duolauncher.search.ChatTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Questions about the conversation are read out of the conversation, with no model asked. */
class ChatRecallTest {
    private fun turn(said: String, reply: String, kind: ChatTurn.Kind = ChatTurn.Kind.DONE) = ChatTurn(0, said, reply, kind)
    private val chat = listOf(
        turn("why is the sky blue?", "Sunlight scatters in the air.", ChatTurn.Kind.ANSWER),
        turn("set an alarm for 6am", "Alarm set for 6:00 AM tomorrow"),
        turn("set an alarm", "What time should the alarm be for?", ChatTurn.Kind.ASKED),
        // A changed task keeps everything said for it: its last line is the newest words.
        turn("set a timer for 10 minutes\nmake it 30", "Timer set for 30 minutes"),
    )

    @Test fun theWholeConversationIsReadBack() {
        for (said in listOf("Recite our conversation to me", "recap", "summarize this conversation", "can you repeat our conversation?", "what have we talked about so far?")) {
            val reply = ChatRecall.answer(said, chat)!!
            assertTrue(said, reply.startsWith("This conversation so far:\nYou: why is the sky blue?\nMe: Sunlight scatters in the air."))
            assertTrue(said, reply.endsWith("You: make it 30\nMe: Timer set for 30 minutes"))
        }
        val long = List(30) { turn("say $it", "said $it", ChatTurn.Kind.ANSWER) }
        val reply = ChatRecall.answer("recite our conversation", long)!!
        assertTrue(reply.startsWith("The last ${ChatRecall.MAX_TURNS} exchanges of this conversation:\nYou: say 18"))
    }

    @Test fun whatWasSaidAndWhatWasDoneAreToldApart() {
        assertEquals("You said “make it 30”, and I replied: Timer set for 30 minutes", ChatRecall.answer("what did I just say?", chat))
        assertEquals("The first thing you said in this conversation was “why is the sky blue?”.", ChatRecall.answer("What was the first thing I asked you in this conversation?", chat))
        assertEquals("For “make it 30”: Timer set for 30 minutes", ChatRecall.answer("what did you just do?", chat))
        assertEquals("You asked “make it 30”. Timer set for 30 minutes", ChatRecall.answer("what did I just ask you to remind me about?", chat))
        // Only what was done: the answer and the question back are not things set.
        assertEquals("In this conversation:\n• Alarm set for 6:00 AM tomorrow\n• Timer set for 30 minutes",
            ChatRecall.answer("what alarms and reminders have you set for me in this conversation?", chat))
        assertEquals("In this conversation:\n• Alarm set for 6:00 AM tomorrow\n• Timer set for 30 minutes", ChatRecall.answer("what have you done so far?", chat))
    }

    @Test fun nothingDoneAndNothingSaidAreSaidPlainly() {
        val talk = chat.take(1)
        assertEquals("I haven't done anything on the phone in this conversation yet.", ChatRecall.answer("what did you just do?", talk))
        assertEquals("I haven't done anything on the phone in this conversation yet.", ChatRecall.answer("what have you done?", talk))
        assertTrue(ChatRecall.answer("recite our conversation", emptyList())!!.startsWith("This is the start of our conversation"))
    }

    @Test fun anythingElseIsNotAQuestionAboutTheConversation() {
        for (said in listOf("what did you do yesterday?", "what did I say to Sam?", "what's my next alarm?", "tell me about conversation design", "what can you do?",
            "why is the sky blue?", "set an alarm for 7", "what did the fox say", "recite a poem", "what have you done to my phone")) {
            assertFalse(said, ChatRecall.asks(said))
            assertNull(said, ChatRecall.answer(said, chat))
        }
    }
}
