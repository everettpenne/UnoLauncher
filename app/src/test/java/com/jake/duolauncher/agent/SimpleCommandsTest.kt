package com.jake.duolauncher.agent

import com.jake.duolauncher.search.agent.SimpleCommands
import org.junit.After
import org.junit.Assert.fail
import org.junit.Ignore
import org.junit.Test

/** The plain commands the launcher reads without a model: each phrasing gives one exact step, and anything more is left alone. */
class SimpleCommandsTest {
    private var asked = ""
    private fun read(q: String): String? = SimpleCommands.read(q.also { asked = it })?.steps?.joinToString(" + ") { step ->
        step.tool.name + step.params.values.filterValues { it.isNotEmpty() }.entries.joinToString("") { " ${it.key}=${it.value}" }
    }

    /** Every phrasing in a table is checked, and all that are read wrong are reported together. */
    private val wrong = ArrayList<String>()
    private fun assertEquals(expected: String?, actual: String?) { if (expected != actual) wrong += "\"$asked\": expected <$expected> but was <$actual>" }
    private fun assertNull(actual: String?) = assertEquals(null, actual)

    @After fun allReadRight() { if (wrong.isNotEmpty()) fail(wrong.joinToString("\n")) }

    @Test fun alarms() {
        // Kept as said: the parser reads it whole, and "tomorrow" is what the alarm's day is checked against.
        assertEquals("alarm when=8am tomorrow morning", read("Can you set an alarm for 8am tomorrow morning?"))
        assertEquals("alarm when=7", read("set an alarm for 7"))
        assertEquals("alarm when=6:30", read("ok then wake me up at 6:30"))
        assertEquals("alarm when=8 tonight", read("set an alarm for 8 tonight"))
        assertEquals("alarm when=in 45 minutes", read("wake me up in 45 minutes"))
        assertEquals("alarm when=half past six", read("Set an alarm for half past six, please"))
        assertEquals("alarm when=5:45am", read("set a 5:45am alarm"))
        assertEquals("alarms_show", read("show me my alarms"))
        assertEquals("alarms_show", read("what alarms do I have set?"))
        assertEquals("alarm_cancel", read("turn off my alarm"))
        assertEquals("alarm_cancel when=7am", read("cancel my 7am alarm"))
    }

    @Test fun whatIsNotAnAlarmIsLeftToTheModel() {
        assertNull(read("set an alarm"))
        assertNull(read("wake me up early tomorrow"))
        assertNull(read("set an alarm for 7 every weekday"))
        assertNull(read("set an alarm for 30 minutes before my first meeting"))
        assertNull(read("I don't see the alarm you set"))
        assertNull(read("open the clock app that you just set that alarm in"))
        assertNull(read("why is the sky blue?"))
        assertNull(read("5:30"))
        assertNull(read("yes"))
    }

    @Test fun timersAndStopwatch() {
        assertEquals("timer length=10 minutes", read("set a timer for 10 minutes"))
        assertEquals("timer length=25 minute", read("start a 25 minute timer"))
        assertEquals("timer length=90 seconds", read("count down 90 seconds"))
        assertEquals("timer_cancel", read("cancel the timer"))
        assertEquals("stopwatch action=start", read("start the stopwatch"))
        assertEquals("stopwatch action=stop", read("Stop the stopwatch."))
        assertEquals("stopwatch action=reset", read("reset the stopwatch"))
        // Two things at once are the model's.
        // Two plain commands said together are done together, with no model asked.
        assertEquals("timer length=25 minute + torch on=true", read("start a 25 minute timer and turn on the torch"))
        assertEquals("alarm when=6:30 + timer length=ten minute", read("set an alarm for 6:30 and start a ten minute timer"))
        // A part that leans on another, or the same thing twice, is the model's.
        assertNull(read("set a timer for 5 minutes and call it eggs"))
        assertNull(read("turn the torch on and turn the torch off"))
        assertNull(read("set a timer for the cake"))
    }

    /** A length with "and" in it is one length, not two things. Fails today: the "and/then/also" guard in SimpleCommands.clock is
     *  applied to the length itself, so "an hour and a half" is left to the model. */
    @Test fun aLengthWithAndInItIsOneLength() {
        assertEquals("timer length=an hour and a half", read("timer for an hour and a half"))
    }

    @Test fun switches() {
        assertEquals("torch on=true", read("turn on the flashlight"))
        assertEquals("torch on=false", read("turn the torch off again"))
        assertEquals("focus on=true", read("turn do not disturb on"))
        assertEquals("volume level=30%", read("set the volume to 30 percent"))
        assertEquals("volume level=up", read("a bit louder"))
        assertEquals("volume level=mute", read("mute it"))
        assertEquals("brightness level=80%", read("turn the brightness up to 80%"))
        assertEquals("brightness level=down", read("dim the screen"))
        assertEquals("ringer mode=silent", read("put my phone on silent"))
        assertEquals("media action=pause", read("pause the music"))
        assertEquals("media action=next", read("next song"))
        assertNull(read("next"))
        assertNull(read("play despacito"))
        assertNull(read("set the volume to 300 percent"))
    }

    @Test fun appsAndNotes() {
        assertEquals("open_app app=clock", read("open the clock app"))
        assertEquals("open_app app=youtube", read("open youtube"))
        assertEquals("note text=buy oat milk and stamps", read("make a note: buy oat milk and stamps"))
        assertEquals("note text=Call Dr. Lee about Friday", read("Note to self: Call Dr. Lee about Friday"))
        assertNull(read("open maps and navigate home"))
        assertNull(read("take me to wifi settings"))
        assertNull(read("show me"))
    }
}
