package com.nuanban.app.ui.helper

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.data.Peer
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
class HelperViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun onScanned_binds_and_refreshes_peers() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val api = FakeApi(bindElderId = "elder-77", peersResult = listOf(Peer("elder-77", "奶奶", "elder")))
        val vm = HelperViewModel(api, store)

        vm.onScanned(PairingPayload.encode("elder-77", "ABC234"))
        advanceUntilIdle()

        assertEquals("ABC234", api.lastBindCode)
        assertEquals("elder-77", vm.state.value.lastBoundElderId)
        assertEquals(listOf(Peer("elder-77", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun onScanned_rejects_bad_qr() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val vm = HelperViewModel(FakeApi(), store)
        vm.onScanned("https://evil.example")
        advanceUntilIdle()
        assertEquals("二维码无效", vm.state.value.error)
    }
}
