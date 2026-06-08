package com.nuanban.app.ui.elder

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.pairing.ElderCode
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

    @Test fun load_exposes_deviceId_and_permanent_qr() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-elder", "t-elder", "奶奶"))
        val vm = ElderViewModel(store)

        vm.load()
        advanceUntilIdle()

        assertEquals("and-elder", vm.state.value.deviceId)
        assertEquals(ElderCode.encode("and-elder"), vm.state.value.qrPayload)
    }

    @Test fun load_sets_error_when_unregistered() = runTest(dispatcher) {
        val vm = ElderViewModel(FakeCredentialStore())
        vm.load()
        advanceUntilIdle()
        assertEquals("未注册", vm.state.value.error)
    }
}
