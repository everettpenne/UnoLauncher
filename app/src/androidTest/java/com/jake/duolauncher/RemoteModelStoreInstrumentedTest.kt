package com.jake.duolauncher

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jake.duolauncher.search.RemoteModelStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The remote model's settings on a real Android: the key is sealed by the Keystore, comes back whole, and is not in the file in the clear. */
@RunWith(AndroidJUnit4::class)
class RemoteModelStoreInstrumentedTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun raw() = context.getSharedPreferences("uno_remote_model", Context.MODE_PRIVATE)

    @After fun forget() { raw().edit().clear().commit() }

    @Test fun theKeyIsSealedAndComesBackAndIsForgotten() {
        raw().edit().clear().commit()
        assertNull(RemoteModelStore.config(context))
        RemoteModelStore.setAddress(context, "https://model.example/v1")
        RemoteModelStore.setModel(context, "a-model")
        RemoteModelStore.setKey(context, "placeholder-key-123")
        // Set up but switched off: nothing is used.
        assertNull(RemoteModelStore.config(context))
        assertFalse(RemoteModelStore.ready(context))
        RemoteModelStore.setEnabled(context, true)
        val config = RemoteModelStore.config(context)
        assertNotNull(config)
        assertEquals("https://model.example/v1/chat/completions", config!!.endpoint)
        assertEquals("a-model", config.model)
        assertEquals("placeholder-key-123", config.key)
        assertTrue(RemoteModelStore.ready(context))
        // What is on disk is not the key.
        val stored = raw().getString("key", null)!!
        assertFalse(stored.contains("placeholder-key-123"))
        assertTrue(raw().all.values.none { it.toString().contains("placeholder-key-123") })
        // Sealed fresh each time (a new nonce), and still the same key.
        RemoteModelStore.setKey(context, "placeholder-key-123")
        assertTrue(raw().getString("key", null) != stored)
        assertEquals("placeholder-key-123", RemoteModelStore.config(context)!!.key)
        // An address that is not https is never usable, whatever else is set.
        RemoteModelStore.setAddress(context, "http://model.example/v1")
        assertNull(RemoteModelStore.config(context))
        assertEquals("The address must start with https:// and have no spaces.", RemoteModelStore.settings(context).missing)
        RemoteModelStore.setAddress(context, "https://model.example/v1")
        // Forgotten, it is gone.
        RemoteModelStore.setKey(context, "")
        assertNull(RemoteModelStore.config(context))
        assertFalse(RemoteModelStore.settings(context).hasKey)
    }
}
