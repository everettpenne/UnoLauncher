package com.everettpenne.unolab;

/** Receives one dictation from Uno Lab as it goes. Text is only ever sent at the end: nothing is shown while you speak. */
oneway interface IDictationSink {
    /** 1 listening, 2 writing down what was heard, 3 tidying, 0 finished. */
    void onState(int state);
    /** How loud the microphone is now, 0 to 1, about twenty times a second while listening. Numbers only: no audio leaves Uno Lab. */
    void onLevel(float level);
    /** What was said, as spoken. Sent once, after stop(). Empty when nothing was heard. */
    void onText(String text);
    /** The same words tidied (fillers gone, corrections applied), to put in place of [raw]. Sent only when tidying is on and passed its checks. */
    void onTidy(String raw, String tidy);
    /** 1 the microphone is not allowed, 2 no speech model, 3 the microphone gave nothing, 4 failed. */
    void onError(int code);
}
