package io.github.nodyssey.ui.settings

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import io.github.nodyssey.data.proxy.DataStoreProxySettings
import io.github.nodyssey.data.proxy.ProxyConfig
import io.github.nodyssey.data.proxy.ProxyConfigProblem
import io.github.nodyssey.data.proxy.ProxyConnectionFailure
import io.github.nodyssey.data.proxy.ProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxyScope
import io.github.nodyssey.data.proxy.ProxySettings
import io.github.nodyssey.data.proxy.ProxyType
import io.github.nodyssey.data.security.PlaintextSecretCipher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class ProxySettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeProxySettings()
    private val tester = FakeProxyConnectionTester()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** The screen is a draft. A host typed halfway is not a proxy anyone asked to route through. */
    @Test
    fun `no field reaches storage until 保存`() = runTest(dispatcher) {
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.updateHost("127.0.0.1")
        viewModel.updatePort("789")
        viewModel.setForumOnly(true)
        advanceUntilIdle()

        assertEquals(ProxyConfig(), settings.saved.value)
    }

    /**
     * The master switch is the exception, and it has to be: 保存 is only offered while the proxy is on,
     * so a switch that waited for it would turn on and never off again.
     */
    @Test
    fun `关掉主开关不用点保存`() = runTest(dispatcher) {
        settings.saved.value = ProxyConfig(enabled = true, host = "127.0.0.1", port = 7890)
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.setEnabled(false)
        advanceUntilIdle()

        assertEquals(
            ProxyConfig(enabled = false, host = "127.0.0.1", port = 7890),
            settings.saved.value,
        )
    }

    /** The switch writes its own flag; the address the user is halfway through typing is not its business. */
    @Test
    fun `toggling the switch keeps the draft, on disk and on screen`() = runTest(dispatcher) {
        settings.saved.value = ProxyConfig(host = "127.0.0.1", port = 7890)
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.updateHost("10.0.0.2")
        viewModel.setEnabled(true)
        advanceUntilIdle()

        assertEquals("127.0.0.1", settings.saved.value.host)
        assertEquals(true, settings.saved.value.enabled)
        assertEquals("10.0.0.2", viewModel.uiState.value.hostInput)
    }

    @Test
    fun `保存 commits the draft, scope included`() = runTest(dispatcher) {
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.setEnabled(true)
        viewModel.updateHost(" 127.0.0.1 ")
        viewModel.updatePort("7890")
        viewModel.setForumOnly(true)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(
            ProxyConfig(enabled = true, host = "127.0.0.1", port = 7890, scope = ProxyScope.FORUM_ONLY),
            settings.saved.value,
        )
        assertNull(viewModel.uiState.value.problem)
    }

    /** An address with no port is the typo this screen exists to catch before OkHttp does. */
    @Test
    fun `an incomplete address is refused rather than saved`() = runTest(dispatcher) {
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.setEnabled(true)
        viewModel.updateHost("127.0.0.1")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(ProxyConfigProblem.INVALID_PORT, viewModel.uiState.value.problem)
        // The switch is on because the switch writes itself; the address it refused is not on disk.
        assertEquals(ProxyConfig(enabled = true), settings.saved.value)
        assertEquals(0, tester.calls)
    }

    @get:Rule
    val directory = TemporaryFolder()

    @Test
    fun `testing B leaves A active and reopening reads A until explicit save`() = runTest(dispatcher) {
        val store = PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                directory.root.resolve("proxy.preferences_pb").toOkioPath()
            },
            scope = backgroundScope,
        )
        val persisted = DataStoreProxySettings(store, PlaintextSecretCipher())
        val original = ProxyConfig(enabled = true, host = "a.invalid", port = 8080)
        persisted.save(original)
        val viewModel = ProxySettingsViewModel(persisted, tester)
        runCurrent()
        viewModel.updateHost(" b.invalid ")
        viewModel.updatePort("1080")
        viewModel.setType(ProxyType.SOCKS)
        viewModel.setForumOnly(true)
        viewModel.updateUsername("draft")
        viewModel.updatePassword("sample")
        val draft = ProxyConfig(true, ProxyType.SOCKS, "b.invalid", 1080, "draft", "sample", ProxyScope.FORUM_ONLY)
        val pending = CompletableDeferred<Unit>()
        tester.pending = pending
        viewModel.test()
        runCurrent()
        assertEquals(draft, tester.tested)
        assertEquals(original, persisted.config.first())
        pending.complete(Unit)
        runCurrent()
        assertEquals(false, viewModel.uiState.value.testing)
        val reopened = ProxySettingsViewModel(persisted, tester)
        runCurrent()
        assertEquals(original, reopened.uiState.value.toConfig())
        viewModel.save()
        runCurrent()
        assertEquals(draft, persisted.config.first())
    }

    @Test
    fun `cancelling a probe leaves the saved proxy available for the next visit`() = runTest(dispatcher) {
        val original = ProxyConfig(enabled = true, host = "a.invalid", port = 8080)
        settings.saved.value = original
        val pending = CompletableDeferred<Unit>()
        tester.pending = pending
        val viewModel = ProxySettingsViewModel(settings, tester)
        runCurrent()
        viewModel.updateHost("b.invalid")
        viewModel.test()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.testing)
        pending.cancel()
        runCurrent()
        assertEquals(false, viewModel.uiState.value.testing)
        assertNull(viewModel.uiState.value.message)
        assertEquals(original, settings.saved.value)
    }

    @Test
    fun `a late failure is not attributed to the next draft`() = runTest(dispatcher) {
        settings.saved.value = ProxyConfig(enabled = true, host = "a.invalid", port = 8080)
        val pending = CompletableDeferred<Unit>()
        tester.pending = pending
        tester.result = Result.failure(UnknownHostException())
        val viewModel = ProxySettingsViewModel(settings, tester)
        runCurrent()
        viewModel.updateHost("b.invalid")
        viewModel.test()
        runCurrent()
        viewModel.updateHost("c.invalid")
        pending.complete(Unit)
        runCurrent()
        assertNull(viewModel.uiState.value.testFailure)
        assertNull(viewModel.uiState.value.message)
        assertEquals(false, viewModel.uiState.value.testing)
    }

    @Test
    fun `测试连接 keeps a diagnostic failure until the config changes`() = runTest(dispatcher) {
        tester.result = Result.failure(UnknownHostException("private.proxy.example"))
        val viewModel = ProxySettingsViewModel(settings, tester)
        advanceUntilIdle()

        viewModel.setEnabled(true)
        viewModel.updateHost("127.0.0.1")
        viewModel.updatePort("7890")
        viewModel.test()
        advanceUntilIdle()

        assertEquals(ProxyConfig(enabled = true), settings.saved.value)
        assertEquals(
            ProxyConnectionFailure(ProxyConnectionFailure.Kind.DNS, "UnknownHostException"),
            viewModel.uiState.value.testFailure,
        )

        viewModel.updateHost("10.0.0.2")
        assertNull(viewModel.uiState.value.testFailure)
    }
}

private class FakeProxySettings : ProxySettings {
    val saved = MutableStateFlow(ProxyConfig())

    override val config: Flow<ProxyConfig> = saved

    override suspend fun save(config: ProxyConfig) {
        saved.value = config
    }

    override suspend fun setEnabled(enabled: Boolean) {
        saved.value = saved.value.copy(enabled = enabled)
    }
}

private class FakeProxyConnectionTester : ProxyConnectionTester {
    var calls = 0
        private set
    var result: Result<Unit> = Result.success(Unit)

    var tested: ProxyConfig? = null
    var pending: CompletableDeferred<Unit>? = null

    override suspend fun test(config: ProxyConfig): Result<Unit> {
        calls++
        tested = config
        pending?.await()
        return result
    }

    /**
     * Enough of the real classification to keep the test about the ViewModel.
     *
     * The real one reads `java.net`'s exception types and lives in `:app` with the client that
     * throws them — see `toProxyConnectionFailure` there, and `ProxyConnectionFailureTest`, which is
     * where that mapping is actually pinned.
     */
    override fun classify(failure: Throwable): ProxyConnectionFailure =
        ProxyConnectionFailure(
            kind =
            if (failure is UnknownHostException) {
                ProxyConnectionFailure.Kind.DNS
            } else {
                ProxyConnectionFailure.Kind.OTHER
            },
            exceptionName = failure::class.simpleName.orEmpty(),
        )
}
