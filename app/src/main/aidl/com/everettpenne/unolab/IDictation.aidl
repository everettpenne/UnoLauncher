package com.everettpenne.unolab;

import com.everettpenne.unolab.IDictationSink;

/**
 * Uno Lab's dictation, for Uno Keyboard. Only callers signed with Uno's key are served. The microphone is opened here, in Uno Lab, which
 * has no network permission; the keyboard is sent a loudness figure while you speak and the words when you finish, never audio.
 * availability(): 0 ready, 1 the microphone permission is not granted (open Uno Lab to grant it), 2 no speech model.
 * start(): begins listening. [before] is the text before the cursor (may be empty; the keyboard sends none from a private field), used
 *   only to tidy this one dictation and kept nowhere. flags: bit 0 tidy.
 * stop(): finish; what was heard is written down and sent to the sink. cancel(): throw it away.
 * transcribe(): 16 kHz mono 16-bit little-endian PCM read from [pcm] to its end, returned as text (for tests; no microphone).
 * New methods go at the end, so older callers keep working.
 */
interface IDictation {
    int version();
    int availability();
    void start(String before, int flags, IDictationSink sink);
    void stop();
    void cancel();
    String transcribe(in ParcelFileDescriptor pcm);
}
