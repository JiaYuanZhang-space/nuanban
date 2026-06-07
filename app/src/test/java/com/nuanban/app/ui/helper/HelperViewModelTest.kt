package com.nuanban.app.ui.helper

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.PairingPayload
import com.nuanban.app.ui.FakeAliasStore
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
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.onScanned(PairingPayload.encode("elder-77", "ABC234"))
        advanceUntilIdle()

        assertEquals("ABC234", api.lastBindCode)
        assertEquals("elder-77", vm.state.value.lastBoundElderId)
        assertEquals(listOf(Peer("elder-77", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun onScanned_rejects_bad_qr() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())
        vm.onScanned("https://evil.example")
        advanceUntilIdle()
        assertEquals("二维码无效", vm.state.value.error)
    }

    @Test fun deletePeer_calls_api_and_refreshes() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val api = FakeApi(peersResult = emptyList())
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.deletePeer("elder-77")
        advanceUntilIdle()

        assertEquals("elder-77", api.lastDeletedPeer)
        assertEquals(emptyList<Peer>(), vm.state.value.peers)
    }

    @Test fun setAlias_overrides_display_name() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())

        vm.setAlias("elder-77", "妈妈")
        advanceUntilIdle()

        val peer = Peer("elder-77", "PEM-TL00", "elder")
        assertEquals("妈妈", vm.state.value.displayName(peer))
        // 无别名时回退到注册名
        assertEquals("PEM-TL00", vm.state.value.displayName(Peer("other", "PEM-TL00", "elder")))
    }
}
