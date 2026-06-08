package com.nuanban.app.ui.helper

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.ElderCode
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

    @Test fun load_populates_deviceId_and_peers() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(peersResult = listOf(Peer("and-elder", "奶奶", "elder")))
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.load()
        advanceUntilIdle()

        assertEquals("and-h", vm.state.value.deviceId)
        assertEquals(listOf(Peer("and-elder", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun bind_from_scanned_qr_binds_and_refreshes() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(bindElderId = "and-elder", peersResult = listOf(Peer("and-elder", "奶奶", "elder")))
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.bind(ElderCode.encode("and-elder"))
        advanceUntilIdle()

        assertEquals("and-elder", api.lastBindCode)
        assertEquals("and-elder", vm.state.value.lastBoundElderId)
        assertEquals(listOf(Peer("and-elder", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun bind_from_typed_plain_code_works() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(bindElderId = "and-elder")
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.bind("and-elder")
        advanceUntilIdle()

        assertEquals("and-elder", api.lastBindCode)
    }

    @Test fun bind_rejects_blank_code() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())
        vm.bind("nuanban:")
        advanceUntilIdle()
        assertEquals("编号无效", vm.state.value.error)
    }

    @Test fun deletePeer_calls_api_and_refreshes() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(peersResult = emptyList())
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.deletePeer("and-elder")
        advanceUntilIdle()

        assertEquals("and-elder", api.lastDeletedPeer)
        assertEquals(emptyList<Peer>(), vm.state.value.peers)
    }

    @Test fun setAlias_overrides_display_name() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())

        vm.setAlias("and-elder", "妈妈")
        advanceUntilIdle()

        assertEquals("妈妈", vm.state.value.displayName(Peer("and-elder", "PEM-TL00", "elder")))
        assertEquals("PEM-TL00", vm.state.value.displayName(Peer("other", "PEM-TL00", "elder")))
    }
}
