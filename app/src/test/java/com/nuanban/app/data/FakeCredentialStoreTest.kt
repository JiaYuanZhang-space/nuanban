package com.nuanban.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FakeCredentialStoreTest {
    @Test fun starts_empty() = runBlocking {
        assertNull(FakeCredentialStore().load())
    }

    @Test fun saves_and_loads() = runBlocking {
        val store = FakeCredentialStore()
        val c = Credentials(deviceId = "d1", token = "t1", name = "奶奶")
        store.save(c)
        assertEquals(c, store.load())
    }

    @Test fun clear_removes() = runBlocking {
        val store = FakeCredentialStore()
        store.save(Credentials("d1", "t1", "奶奶"))
        store.clear()
        assertNull(store.load())
    }

    @Test fun saves_and_loads_mode() = runBlocking {
        val store = FakeCredentialStore()
        assertNull(store.loadMode())
        store.saveMode("elder")
        assertEquals("elder", store.loadMode())
        store.saveMode(null)
        assertNull(store.loadMode())
    }

    @Test fun clear_also_wipes_mode() = runBlocking {
        val store = FakeCredentialStore()
        store.saveMode("helper")
        store.clear()
        assertNull(store.loadMode())
    }
}
