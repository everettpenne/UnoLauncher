package com.jake.duolauncher.keyboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.everettpenne.unolab.IDictation
import com.everettpenne.unolab.IDictationSink

/** Uno Keyboard's line to Uno Lab's dictation (IDictation.aidl). Uno Lab opens the microphone, in its own process, and has no network
 * permission; this side is sent how loud the microphone is while you speak and the words when you finish. No audio comes here.
 *
 * The bind passes this keyboard's standing as the app on screen to Uno Lab ([Context.BIND_INCLUDE_CAPABILITIES]), which is what lets
 * Lab hear the microphone while it has nothing on screen itself. Callbacks arrive on the main thread.
 */
class DictationClient(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onState(state: Int) {}
        fun onLevel(level: Float) {}
        fun onText(text: String) {}
        fun onTidy(raw: String, tidy: String) {}
        fun onError(code: Int) {}
    }

    private val main = Handler(Looper.getMainLooper())
    private var service: IDictation? = null
    private var bound = false
    private var pending: (() -> Unit)? = null

    /** The dictation in hand. Each start() has a sink of its own, and one that is no longer current is not listened to: the last
     * words of a dictation that was cancelled must not end, or be written into, the one begun after it. */
    private var sink: Sink? = null

    private inner class Sink : IDictationSink.Stub() {
        private inline fun mine(crossinline call: () -> Unit) { main.post { if (sink === this) call() } }
        override fun onState(state: Int) = mine {
            // Listening has begun (no limit while it lasts: Lab ends it itself after five minutes), or it is all over.
            if (state == 1 || state == 0) main.removeCallbacks(watchdog)
            listener.onState(state)
        }
        override fun onLevel(level: Float) = mine { listener.onLevel(level) }
        override fun onText(text: String?) = mine { listener.onText(text.orEmpty()) }
        override fun onTidy(raw: String?, tidy: String?) = mine { listener.onTidy(raw.orEmpty(), tidy.orEmpty()) }
        override fun onError(code: Int) = mine { listener.onError(code) }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { service = IDictation.Stub.asInterface(binder); pending?.invoke(); pending = null }
        override fun onServiceDisconnected(name: ComponentName?) { service = null; fail() }
        // Uno Lab was updated or stopped: this line is dead for good, so it is let go and the next start() binds afresh.
        override fun onBindingDied(name: ComponentName?) { unbind(); fail() }
        override fun onNullBinding(name: ComponentName?) { unbind(); fail() }
    }

    /** Ends the dictation in hand, if there is one, as failed. */
    private fun fail() { if (sink != null) { sink = null; pending = null; main.removeCallbacks(watchdog); listener.onError(ERROR_FAILED) } }

    private fun unbind() { if (bound) runCatching { context.unbindService(connection) }; bound = false; service = null }

    /** Uno Lab has gone quiet: it never began listening, or never came back with the words. The strip must not be left waiting. */
    private val watchdog = Runnable { runCatching { service?.cancel() }; fail() }

    /** Begins listening, binding first if need be. False when Uno Lab is not there to bind to. */
    fun start(before: String, flags: Int): Boolean {
        val mine = Sink().also { sink = it }
        val go = { runCatching { service?.start(before, flags, mine) }.onFailure { if (sink === mine) listener.onError(ERROR_FAILED) }; Unit }
        main.removeCallbacks(watchdog); main.postDelayed(watchdog, START_MS)
        if (service != null) { go(); return true }
        pending = go
        if (!bound) bound = runCatching {
            context.bindService(Intent().setComponent(ComponentName(LAB, "$LAB.DictationService")), connection,
                Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES)
        }.getOrDefault(false)
        return bound
    }

    fun stop() { main.removeCallbacks(watchdog); main.postDelayed(watchdog, WRITE_MS); runCatching { service?.stop() }.onFailure { fail() } }
    fun cancel() { pending = null; sink = null; main.removeCallbacks(watchdog); runCatching { service?.cancel() } }

    /** Lets Uno Lab go: called when the keyboard hides, so nothing is left listening. */
    fun release() {
        cancel(); unbind()
    }

    companion object {
        const val LAB = "com.everettpenne.unolab"
        const val SETUP_ACTION = "com.everettpenne.unolab.DICTATION_SETUP"
        const val ERROR_NO_PERMISSION = 1
        const val ERROR_NO_MODEL = 2
        const val ERROR_FAILED = 4
        /** How long Uno Lab has to begin listening, and then to write down what it heard, before the strip gives up on it. */
        const val START_MS = 5_000L
        const val WRITE_MS = 90_000L

        /** Uno Lab is installed, is really Uno Lab, and has dictation. "Really": signed with Lab's own pinned key, or, for the Uno Dev
         * test build only, with the same key as this build (a Lab built on the same machine). */
        @Suppress("DEPRECATION")
        fun available(context: Context): Boolean = runCatching {
            val pm = context.packageManager
            val info = pm.getPackageInfo(LAB, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info.signingInfo?.apkContentsSigners?.mapTo(mutableSetOf()) { com.jake.duolauncher.UpdateSecurity.sha256Hex(it.toByteArray()) }.orEmpty()
            val trusted = com.jake.duolauncher.search.LabTrust.trusted(signers) ||
                (context.packageName.endsWith(".dev") && pm.checkSignatures(context.packageName, LAB) == android.content.pm.PackageManager.SIGNATURE_MATCH)
            trusted && pm.resolveService(Intent().setComponent(ComponentName(LAB, "$LAB.DictationService")), 0) != null
        }.getOrDefault(false)

        /** Opens Uno Lab where the microphone is allowed and the speech model is checked. */
        fun openSetup(context: Context) {
            runCatching { context.startActivity(Intent(SETUP_ACTION).setPackage(LAB).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
