package com.nuanban.app.ui.elder

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.pairing.PairingPayload
import com.nuanban.app.ui.FakeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ElderViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun ensureRegistered_registers_when_empty_and_persists() = runTest(dispatcher) {
        val store = FakeCredentialStore()
        val api = FakeApi(registerResult = Credentials("d1", "t1", "elder", "奶奶"))
        val vm = ElderViewModel(api, store)

        vm.ensureRegistered("奶奶")
        advanceUntilIdle()

        assertEquals("d1", store.load()!!.deviceId)
        assertEquals("elder", store.load()!!.role)
    }

    @Test fun startPairing_produces_qr_payload() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-elder", "t-elder", "elder", "奶奶"))
        val api = FakeApi(pairingCode = "ABC234")
        val vm = ElderViewModel(api, store)

        vm.startPairing()
        advanceUntilIdle()

        val qr = vm.state.value.qrPayload
        assertEquals(PairingPayload.encode("d-elder", "ABC234"), qr)
    }
}
