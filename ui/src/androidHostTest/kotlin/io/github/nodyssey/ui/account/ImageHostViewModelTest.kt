package io.github.nodyssey.ui.account

import io.github.nodyssey.core.NodeImageSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.imagehost.ConfigProblem
import io.github.nodyssey.data.imagehost.CustomHostFields
import io.github.nodyssey.data.imagehost.HostedImage
import io.github.nodyssey.data.imagehost.ImageHostConfig
import io.github.nodyssey.data.imagehost.ImageHostError
import io.github.nodyssey.data.imagehost.ImageHostException
import io.github.nodyssey.data.imagehost.ImageHostProvider
import io.github.nodyssey.data.imagehost.ImageHostRepository
import io.github.nodyssey.data.imagehost.ImageHostUpload
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.imagehost_connected_notice
import io.github.nodyssey.ui.resources.imagehost_error_account_changed
import io.github.nodyssey.ui.resources.imagehost_error_account_mismatch
import io.github.nodyssey.ui.resources.imagehost_key_not_stored
import io.github.plaza.core.net.SessionCookieStore
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
private const val OTHER_KEY = "1|lskytokenthatisnothexadecimal"

@OptIn(ExperimentalCoroutinesApi::class)
class ImageHostViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeImageHostRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `with nothing connected the screen says so instead of showing an empty gallery`() = runTest(dispatcher) {
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.connected)
        assertEquals(ImageHostError.NotConfigured, state.imagesError)
        assertEquals(0, repository.imagesCalls)
    }

    /**
     * The credential is the one string on this screen that would let somebody else upload under the
     * account, so it never goes back into the field or the state — only a fingerprint of it does.
     */
    @Test
    fun `a saved credential is never echoed back, only masked`() = runTest(dispatcher) {
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateToken(KEY)
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.connected)
        assertEquals("", state.tokenInput)
        assertEquals("0123……cdef", state.credentialMask)
        assertFalse("the full key must not be reachable from state", state.toString().contains(KEY))
    }

    @Test
    fun `something that is not a NodeImage key is refused before any request`() = runTest(dispatcher) {
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateToken("粘贴错了")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(ConfigProblem.IMPLAUSIBLE_TOKEN, viewModel.uiState.value.problem)
        assertTrue(repository.saved.isEmpty())
    }

    /**
     * Switching hosts must not carry one host's credential to another, and must not make the user
     * re-paste the one they had. Each host's fields are its own.
     */
    @Test
    fun `each host keeps its own credential across a switch`() = runTest(dispatcher) {
        repository.store(
            ImageHostConfig(ImageHostProvider.LSKY_PRO, siteUrl = "https://img.example.com", token = OTHER_KEY),
        )
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateToken(KEY)
        viewModel.save()
        advanceUntilIdle()
        assertEquals("0123……cdef", viewModel.uiState.value.credentialMask)

        viewModel.selectProvider(ImageHostProvider.LSKY_PRO)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ImageHostProvider.LSKY_PRO, state.provider)
        assertEquals("https://img.example.com", state.siteUrlInput)
        assertEquals("", state.tokenInput)
        assertEquals("1|ls……imal", state.credentialMask)

        viewModel.selectProvider(ImageHostProvider.NODE_IMAGE)
        advanceUntilIdle()
        assertEquals("0123……cdef", viewModel.uiState.value.credentialMask)
    }

    @Test
    fun `changing origin cannot send the saved key to another server`() = runTest(dispatcher) {
        repository.store(ImageHostConfig(ImageHostProvider.LSKY_PRO, "https://old.example.com", OTHER_KEY))
        repository.select(ImageHostProvider.LSKY_PRO)
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()
        val calls = repository.imagesCalls
        for (url in listOf("https://new.example.com", "http://old.example.com", "https://old.example.com:8443")) {
            viewModel.updateSiteUrl(url)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(ConfigProblem.MISSING_TOKEN, viewModel.uiState.value.problem)
        }
        assertTrue(repository.saved.isEmpty())
        assertEquals(calls, repository.imagesCalls)
    }

    @Test
    fun `custom credentials are cleared when switching servers`() = runTest(dispatcher) {
        val fields = CustomHostFields(headerValue = "secret", formFields = "token=old")
        repository.store(ImageHostConfig(ImageHostProvider.CUSTOM, "https://old.example.com", custom = fields))
        repository.select(ImageHostProvider.CUSTOM)
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()
        viewModel.updateSiteUrl("https://old.example.com/path")
        assertEquals(fields, viewModel.uiState.value.custom)
        viewModel.updateSiteUrl("https://new.example.com/upload")
        assertEquals("", viewModel.uiState.value.custom.headerValue)
        assertEquals("", viewModel.uiState.value.custom.formFields)
        viewModel.updateCustom { it.copy(headerValue = "new secret") }
        viewModel.updateSiteUrl("https://third.example.com/upload")
        viewModel.save()
        advanceUntilIdle()
        assertEquals("", repository.saved.single().custom.headerValue)
        assertEquals("", repository.saved.single().custom.formFields)
    }

    /** Editing the path on the same origin keeps the stored token without re-pasting it. */
    @Test
    fun `a same origin path change keeps the saved key`() = runTest(dispatcher) {
        repository.store(
            ImageHostConfig(ImageHostProvider.LSKY_PRO, siteUrl = "https://old.example.com", token = OTHER_KEY),
        )
        repository.select(ImageHostProvider.LSKY_PRO)
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateSiteUrl("https://OLD.example.com:443/api")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(OTHER_KEY, repository.saved.last().token)
        assertEquals("https://OLD.example.com:443/api", repository.saved.last().siteUrl)
    }

    @Test
    fun `a stale delete finishing after switching hosts does not touch the active host`() = runTest(dispatcher) {
        val shared = item("shared")
        val deleteGate = CompletableDeferred<Unit>()
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        repository.store(ImageHostConfig(ImageHostProvider.LSKY_PRO, siteUrl = "https://img.example.com", token = OTHER_KEY))
        repository.images = listOf(shared)
        repository.deleteGate = deleteGate
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.requestDelete(shared)
        viewModel.confirmDelete()
        runCurrent()

        viewModel.selectProvider(ImageHostProvider.LSKY_PRO)
        advanceUntilIdle()
        assertEquals(listOf(shared), viewModel.uiState.value.images)

        deleteGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(ImageHostProvider.LSKY_PRO, viewModel.uiState.value.provider)
        assertEquals(listOf(shared), viewModel.uiState.value.images)
        assertNull(viewModel.uiState.value.message)
        assertEquals(listOf(ImageHostProvider.NODE_IMAGE to "shared"), repository.deletedWithConfig)
    }

    @Test
    fun `editing a custom url through a temporarily invalid intermediate keeps credentials when still same origin`() =
        runTest(dispatcher) {
            val fields = CustomHostFields(headerValue = "secret", formFields = "token=old")
            repository.store(ImageHostConfig(ImageHostProvider.CUSTOM, "https://old.example.com/upload", custom = fields))
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            // Typing "%20path" passes through an unparseable "%" intermediate; credentials must survive.
            viewModel.updateSiteUrl("https://old.example.com/upload%")
            assertEquals(fields, viewModel.uiState.value.custom)

            viewModel.updateSiteUrl("https://old.example.com/upload%20path")
            viewModel.save()
            advanceUntilIdle()

            assertEquals("secret", repository.saved.single().custom.headerValue)
            assertEquals("token=old", repository.saved.single().custom.formFields)
        }

    @Test
    fun `clearing one custom secret while the url is blank still clears the remaining secret on another server`() =
        runTest(dispatcher) {
            val fields = CustomHostFields(headerValue = "secretA", formFields = "token=fromA")
            repository.store(ImageHostConfig(ImageHostProvider.CUSTOM, "https://a.example.com/upload", custom = fields))
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            viewModel.updateSiteUrl("")
            viewModel.updateCustom { it.copy(headerValue = "") }
            viewModel.updateSiteUrl("https://b.example.com/upload")
            viewModel.save()
            advanceUntilIdle()

            assertEquals("", viewModel.uiState.value.custom.headerValue)
            assertEquals("", viewModel.uiState.value.custom.formFields)
            assertEquals("", repository.saved.single().custom.headerValue)
            assertEquals("", repository.saved.single().custom.formFields)
        }

    @Test
    fun `retrying a cross-origin custom save after keystore refusal keeps the new server credentials`() =
        runTest(dispatcher) {
            val oldFields = CustomHostFields(headerValue = "secretA", formFields = "token=fromA")
            repository.store(ImageHostConfig(ImageHostProvider.CUSTOM, "https://a.example.com/upload", custom = oldFields))
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            viewModel.updateSiteUrl("https://b.example.com/upload")
            viewModel.updateCustom { it.copy(headerValue = "secretB", formFields = "token=fromB") }

            repository.keyStoreRefuses = true
            viewModel.save()
            advanceUntilIdle()
            assertEquals(AccountMessage.Info(Res.string.imagehost_key_not_stored), viewModel.uiState.value.message)
            assertEquals("secretB", viewModel.uiState.value.custom.headerValue)
            assertEquals("token=fromB", viewModel.uiState.value.custom.formFields)

            repository.keyStoreRefuses = false
            viewModel.save()
            advanceUntilIdle()

            val persisted = repository.config(ImageHostProvider.CUSTOM).first()
            assertEquals("https://b.example.com/upload", persisted.siteUrl)
            assertEquals("secretB", persisted.custom.headerValue)
            assertEquals("token=fromB", persisted.custom.formFields)
        }

    @Test
    fun `stored custom credentials under a legacy userinfo url are cleared when switching servers and refused if saved as-is`() =
        runTest(dispatcher) {
            val legacyFields = CustomHostFields(headerValue = "legacyHeader", formFields = "token=legacyForm")
            repository.store(
                ImageHostConfig(
                    provider = ImageHostProvider.CUSTOM,
                    siteUrl = "https://user:pass@old.example.com/upload",
                    custom = legacyFields,
                ),
            )
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            viewModel.save()
            advanceUntilIdle()
            assertEquals(ConfigProblem.BAD_SITE_URL, viewModel.uiState.value.problem)
            assertTrue(repository.saved.isEmpty())

            viewModel.updateSiteUrl("https://new.example.com/upload")
            assertEquals("", viewModel.uiState.value.custom.headerValue)
            assertEquals("", viewModel.uiState.value.custom.formFields)

            viewModel.save()
            advanceUntilIdle()
            assertEquals("", repository.saved.single().custom.headerValue)
            assertEquals("", repository.saved.single().custom.formFields)
        }

    @Test
    fun `typing a server url character by character after entering custom credentials preserves them until saved then clears on later host switch`() =
        runTest(dispatcher) {
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            viewModel.updateCustom { it.copy(headerValue = "secretB", formFields = "token=fromB") }

            val targetUrl = "https://img.example.com/upload"
            for (length in 1..targetUrl.length) {
                viewModel.updateSiteUrl(targetUrl.substring(0, length))
                assertEquals("secretB", viewModel.uiState.value.custom.headerValue)
                assertEquals("token=fromB", viewModel.uiState.value.custom.formFields)
            }

            viewModel.save()
            advanceUntilIdle()
            assertEquals("secretB", repository.saved.single().custom.headerValue)
            assertEquals("token=fromB", repository.saved.single().custom.formFields)

            viewModel.updateSiteUrl("https://other.example.com/upload")
            assertEquals("", viewModel.uiState.value.custom.headerValue)
            assertEquals("", viewModel.uiState.value.custom.formFields)
        }

    @Test
    fun `saving unchanged settings while a delete is in flight still removes the deleted image`() = runTest(dispatcher) {
        val target = item("only")
        val deleteGate = CompletableDeferred<Unit>()
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        repository.images = listOf(target)
        repository.deleteGate = deleteGate
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.requestDelete(target)
        viewModel.confirmDelete()
        runCurrent()

        // Saving identical settings triggers a refresh while delete is still waiting on the server.
        viewModel.save()
        advanceUntilIdle()
        assertEquals(listOf(target), viewModel.uiState.value.images)

        deleteGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("only"), repository.deleted)
        assertTrue(viewModel.uiState.value.images.isEmpty())
    }

    @Test
    fun `a refresh started before a delete completes cannot resurrect the deleted image`() = runTest(dispatcher) {
        val target = item("only")
        val deleteGate = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Unit>()
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        repository.images = listOf(target)
        repository.deleteGate = deleteGate
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.requestDelete(target)
        viewModel.confirmDelete()
        runCurrent()

        repository.imagesGate = refreshGate
        viewModel.save()
        runCurrent()

        deleteGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.images.isEmpty())

        refreshGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.images.isEmpty())
    }

    /**
     * Two of the six publish an upload endpoint and nothing else. An empty gallery would read as
     * "the host lost your images", and the recovery for that is nothing like the real one.
     */
    @Test
    fun `a host with no listing endpoint says so rather than showing nothing`() = runTest(dispatcher) {
        repository.store(ImageHostConfig(ImageHostProvider.IMGBB, token = "imgbbkey"))
        repository.select(ImageHostProvider.IMGBB)
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.connected)
        assertEquals(ImageHostError.Unsupported, viewModel.uiState.value.imagesError)
        assertEquals("a host with no list must not be asked for one", 0, repository.imagesCalls)
    }

    @Test
    fun `connecting loads what is already on the host`() = runTest(dispatcher) {
        repository.images = listOf(item("abc"), item("def"))
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateToken(KEY)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.images.size)
    }

    /** Deleting is irreversible, so it goes through a confirmation and nothing happens without one. */
    @Test
    fun `delete is confirmed before it happens and removes the row after`() = runTest(dispatcher) {
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        repository.images = listOf(item("abc"), item("def"))
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.requestDelete(item("abc"))
        advanceUntilIdle()
        assertEquals("abc", viewModel.uiState.value.deleting?.id)
        assertTrue("nothing may be deleted on request alone", repository.deleted.isEmpty())

        viewModel.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("abc"), repository.deleted)
        assertEquals(listOf("def"), viewModel.uiState.value.images.map { it.id })
    }

    @Test
    fun `a rejected key is reported as a key problem, not an empty gallery`() = runTest(dispatcher) {
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        repository.failure = ImageHostException(ImageHostError.InvalidKey)
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        assertEquals(ImageHostError.InvalidKey, viewModel.uiState.value.imagesError)
    }

    @Test
    fun `disconnecting forgets the credential and stops offering the gallery`() = runTest(dispatcher) {
        repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.requestDisconnect()
        viewModel.confirmDisconnect()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.connected)
        assertNull(state.credentialMask)
        assertEquals(ImageHostError.NotConfigured, state.imagesError)
    }

    /**
     * The one host whose credential may legitimately be empty is also the one whose 断开 could not
     * work: clearing only the secret left an address, field names and a path — a configuration that
     * is still complete, so the next visit said 已连接 and every attachment still went to that
     * server. There was no other way to remove it either, because an empty address is refused by
     * the validator before it can be saved over the old one.
     */
    @Test
    fun `disconnecting a custom host removes the whole configuration, fields on screen included`() =
        runTest(dispatcher) {
            repository.store(
                ImageHostConfig(
                    provider = ImageHostProvider.CUSTOM,
                    siteUrl = "https://img.example.com/api/upload",
                    custom = CustomHostFields(fileField = "smfile", headerValue = "secret", urlPath = "data.url"),
                ),
            )
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.connected)

            viewModel.requestDisconnect()
            viewModel.confirmDisconnect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.connected)
            assertEquals("", state.siteUrlInput)
            assertEquals(CustomHostFields(), state.custom)
            assertFalse(repository.config(ImageHostProvider.CUSTOM).first().isConfigured)
        }

    /**
     * A credential is stored through the platform's key store, and a device that refuses to encrypt
     * stores nothing rather than the credential in the clear. Announcing 已保存 over that is how a
     * refused write becomes a save button that appears to do nothing: the fingerprint on screen is
     * of a credential that never landed, and the next visit says 未连接 with an empty field.
     */
    @Test
    fun `a credential the key store refused is reported rather than announced as saved`() = runTest(dispatcher) {
        repository.keyStoreRefuses = true
        val viewModel = ImageHostViewModel(repository)
        advanceUntilIdle()

        viewModel.updateToken(KEY)
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse("a credential that was not stored is not a connection", state.connected)
        assertNull(state.credentialMask)
        assertEquals(AccountMessage.Info(Res.string.imagehost_key_not_stored), state.message)
    }

    @Test
    fun `an aborted site-url edit when the key store refuses is reported rather than announced as saved`() =
        runTest(dispatcher) {
            repository.store(
                ImageHostConfig(ImageHostProvider.LSKY_PRO, siteUrl = "https://old.example.com", token = OTHER_KEY),
            )
            repository.select(ImageHostProvider.LSKY_PRO)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            repository.keyStoreRefuses = true
            viewModel.updateSiteUrl("https://old.example.com/v2")
            viewModel.save()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue("existing working host must remain connected", state.connected)
            assertEquals("1|ls……imal", state.credentialMask)
            assertEquals(
                "https://old.example.com",
                repository.config(ImageHostProvider.LSKY_PRO).first().siteUrl,
            )
            assertEquals(AccountMessage.Info(Res.string.imagehost_key_not_stored), state.message)
        }

    @Test
    fun `an aborted custom host edit when the key store refuses is reported rather than announced as saved`() =
        runTest(dispatcher) {
            repository.store(
                ImageHostConfig(
                    provider = ImageHostProvider.CUSTOM,
                    siteUrl = "https://old.example.com/upload",
                    custom = CustomHostFields(fileField = "file", headerValue = "secret", urlPath = "data.url"),
                ),
            )
            repository.select(ImageHostProvider.CUSTOM)
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()

            repository.keyStoreRefuses = true
            viewModel.updateCustom { it.copy(urlPath = "data.link") }
            viewModel.save()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.connected)
            assertEquals("data.url", repository.config(ImageHostProvider.CUSTOM).first().custom.urlPath)
            assertEquals(AccountMessage.Info(Res.string.imagehost_key_not_stored), state.message)
        }

    @Test
    fun `iOS security check external recovery opens NodeImage site and expands manual key entry`() =
        runTest(dispatcher) {
            val viewModel = ImageHostViewModel(repository)
            advanceUntilIdle()
            var openedUrl: String? = null

            assertFalse(viewModel.uiState.value.manualKeyExpanded)
            openNodeImageInExternalBrowser(viewModel) { openedUrl = it }
            assertEquals(NodeImageSite.SITE_URL, openedUrl)
            assertTrue(viewModel.uiState.value.manualKeyExpanded)

            openNodeImageInExternalBrowser(viewModel) { openedUrl = it }
            assertTrue("repeated external recovery must keep manual key expanded", viewModel.uiState.value.manualKeyExpanded)
        }

    @Test
    fun `one-tap NodeImage connect stores masked credential, loads images and announces success`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        repository.autoConnectKey = KEY
        repository.images = listOf(item("abc"))
        val session = fakeSession(signedIn = true)
        val profile = fakeProfile(uid = 42L)
        val viewModel = ImageHostViewModel(repository, session, profile, Site.NODESEEK)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.supportsAutoConnect)
        viewModel.toggleManualKey()
        assertTrue(viewModel.uiState.value.manualKeyExpanded)

        viewModel.connectNodeImage()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(42L, repository.lastExpectedUid)
        assertTrue(state.connected)
        assertFalse(state.isConnectingNodeImage)
        assertFalse(state.manualKeyExpanded)
        assertEquals("0123……cdef", state.credentialMask)
        assertFalse(state.toString().contains(KEY))
        assertEquals(1, state.images.size)
        assertEquals(AccountMessage.Info(Res.string.imagehost_connected_notice), state.message)
    }

    @Test
    fun `one-tap NodeImage connect asks to sign in when forum session is signed out`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        val viewModel = ImageHostViewModel(repository, fakeSession(signedIn = false), fakeProfile(uid = null), Site.NODESEEK)
        advanceUntilIdle()

        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertEquals(0, repository.autoConnectCalls)
        assertEquals(AccountMessage.Failure(SiteError.LoginRequired), viewModel.uiState.value.message)
    }

    @Test
    fun `one-tap NodeImage connect forwards Cloudflare challenge and account mismatch errors`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        val challenge = SiteError.Cloudflare("https://www.nodeseek.com/connect?target=NodeImage")
        repository.autoConnectFailure = SiteException(challenge)
        val viewModel = ImageHostViewModel(repository, fakeSession(signedIn = true), fakeProfile(uid = 42L), Site.NODESEEK)
        advanceUntilIdle()

        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertEquals(AccountMessage.Failure(challenge), viewModel.uiState.value.message)
        assertFalse(viewModel.uiState.value.isConnectingNodeImage)

        repository.autoConnectFailure = ImageHostException(ImageHostError.AccountMismatch)
        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertEquals(AccountMessage.Info(Res.string.imagehost_error_account_mismatch), viewModel.uiState.value.message)
    }

    @Test
    fun `one-tap NodeImage connect aborts if forum session changes mid-flight`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        val session = fakeSession(signedIn = true)
        repository.onBeforeAutoConnectCheck = { session.beginAccountChange() }
        val viewModel = ImageHostViewModel(repository, session, fakeProfile(uid = 42L), Site.NODESEEK)
        advanceUntilIdle()

        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.connected)
        assertEquals(AccountMessage.Info(Res.string.imagehost_error_account_changed), viewModel.uiState.value.message)
    }

    @Test
    fun `one-tap NodeImage connect is disabled on DeepFlood and ignores direct connect calls`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        val viewModel = ImageHostViewModel(repository, fakeSession(signedIn = true), fakeProfile(uid = 42L), Site.DEEPFLOOD)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.supportsAutoConnect)
        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertEquals(0, repository.autoConnectCalls)
        assertFalse(viewModel.uiState.value.connected)
    }

    @Test
    fun `one-tap NodeImage connect resolves current forum uid when selfUid is not yet cached`() = runTest(dispatcher) {
        repository.autoConnectSupported = true
        repository.autoConnectKey = KEY
        val viewModel = ImageHostViewModel(
            repository = repository,
            sessionRepository = fakeSession(signedIn = true),
            profileRepository = fakeProfile(uid = null, loadedUid = 99L),
            site = Site.NODESEEK,
        )
        advanceUntilIdle()

        viewModel.connectNodeImage()
        advanceUntilIdle()

        assertEquals(99L, repository.lastExpectedUid)
        assertTrue(viewModel.uiState.value.connected)
    }

    @Test
    fun `one-tap NodeImage connect clears stale delete confirmation, ignores delete while syncing and clears stale images`() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val oldImage = item("old")
            val newImage = item("new")
            repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
            repository.images = listOf(oldImage)
            repository.autoConnectSupported = true
            repository.onBeforeAutoConnectCheck = { gate.await() }
            val viewModel = ImageHostViewModel(
                repository = repository,
                sessionRepository = fakeSession(signedIn = true),
                profileRepository = fakeProfile(uid = 42L),
                site = Site.NODESEEK,
            )
            advanceUntilIdle()

            viewModel.requestDelete(oldImage)
            assertEquals(oldImage, viewModel.uiState.value.deleting)

            repository.images = listOf(newImage)
            viewModel.connectNodeImage()
            runCurrent()

            assertTrue(viewModel.uiState.value.isConnectingNodeImage)
            assertNull(viewModel.uiState.value.deleting)
            viewModel.requestDelete(oldImage)
            assertNull(viewModel.uiState.value.deleting)
            viewModel.confirmDelete()
            assertTrue(repository.deleted.isEmpty())

            gate.complete(Unit)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.deleting)
            assertEquals(listOf(newImage), viewModel.uiState.value.images)
            assertTrue(repository.deleted.isEmpty())
        }

    @Test
    fun `a refusing key store during NodeImage sync keeps the previous working key and images intact`() =
        runTest(dispatcher) {
            val rotatedKey = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
            val existingImage = item("kept")
            repository.store(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = KEY))
            repository.images = listOf(existingImage)
            repository.autoConnectSupported = true
            repository.autoConnectKey = rotatedKey
            val viewModel = ImageHostViewModel(
                repository = repository,
                sessionRepository = fakeSession(signedIn = true),
                profileRepository = fakeProfile(uid = 42L),
                site = Site.NODESEEK,
            )
            advanceUntilIdle()

            repository.keyStoreRefuses = true
            viewModel.connectNodeImage()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue("existing working key must remain connected", state.connected)
            assertEquals("0123……cdef", state.credentialMask)
            assertEquals(listOf(existingImage), state.images)
            assertEquals(KEY, repository.config(ImageHostProvider.NODE_IMAGE).first().token)
            assertEquals(AccountMessage.Info(Res.string.imagehost_key_not_stored), state.message)
        }

    private fun fakeSession(signedIn: Boolean): SessionRepository {
        val store = object : SessionCookieStore {
            override fun cookieHeader(url: String): String? = if (signedIn) "session=abc" else null
            override fun setCookie(url: String, cookie: String) = Unit
            override suspend fun removeAll() = Unit
            override fun flush() = Unit
        }
        return SessionRepository(SessionCookies(NodeSeekSite.configFor(Site.NODESEEK), store))
    }

    private fun fakeProfile(uid: Long?, loadedUid: Long? = uid): ProfileRepository = object : ProfileRepository {
        override val selfUid: StateFlow<Long?> = MutableStateFlow(uid)
        override suspend fun profile(refresh: Boolean): UserProfile =
            UserProfile(uid = loadedUid ?: error("no profile"), name = "reader", avatarUrl = "")
        override suspend fun profile(uid: Long): UserProfile = throw UnsupportedOperationException()
    }

    private fun item(id: String) = HostedImage(
        id = id,
        fileName = "$id.webp",
        url = "https://cdn.nodeimage.com/i/$id.webp",
        uploadTime = "2026-07-28T04:04:11Z",
        sizeBytes = 1214,
        mimeType = "image/webp",
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
private class FakeImageHostRepository : ImageHostRepository {
    private val configs = MutableStateFlow(emptyMap<ImageHostProvider, ImageHostConfig>())
    private val chosen = MutableStateFlow(ImageHostProvider.NODE_IMAGE)

    var images: List<HostedImage> = emptyList()
    var failure: ImageHostException? = null
    var autoConnectSupported = false
    var autoConnectKey: String = KEY
    var autoConnectFailure: Throwable? = null
    var autoConnectCalls = 0
    var lastExpectedUid: Long? = null
    var onBeforeAutoConnectCheck: (suspend () -> Unit)? = null

    /** A device whose Keystore turns every write down. See [save]. */
    var keyStoreRefuses = false
    var deleteGate: CompletableDeferred<Unit>? = null
    var imagesGate: CompletableDeferred<Unit>? = null
    val deleted = mutableListOf<String>()
    val deletedWithConfig = mutableListOf<Pair<ImageHostProvider, String>>()
    val saved = mutableListOf<ImageHostConfig>()
    var imagesCalls = 0

    override val supportsNodeImageAutoConnect: Boolean get() = autoConnectSupported

    override suspend fun connectNodeImage(expectedUid: Long?, checkCurrent: () -> Unit): ImageHostConfig {
        autoConnectCalls++
        lastExpectedUid = expectedUid
        autoConnectFailure?.let { throw it }
        onBeforeAutoConnectCheck?.invoke()
        checkCurrent()
        val config = ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = autoConnectKey)
        save(config)
        if (config(ImageHostProvider.NODE_IMAGE).first().secret == config.secret.trim()) {
            select(ImageHostProvider.NODE_IMAGE)
        }
        return config
    }

    /** Seeds a host as if it had been configured on a previous visit. */
    fun store(config: ImageHostConfig) {
        configs.value = configs.value + (config.provider to config)
    }

    override val selected: Flow<ImageHostProvider> = chosen

    override fun config(provider: ImageHostProvider): Flow<ImageHostConfig> =
        configs.map { it[provider] ?: ImageHostConfig(provider) }

    override val current: Flow<ImageHostConfig> = chosen.flatMapLatest { config(it) }

    override suspend fun select(provider: ImageHostProvider) {
        chosen.value = provider
    }

    override suspend fun save(config: ImageHostConfig) {
        saved += config
        // Mirrors `DataStoreImageHostSettings.save`: when the key store refuses to encrypt a
        // non-blank secret, the write is aborted so an empty store stays empty while an already
        // stored working credential survives untouched.
        if (keyStoreRefuses && config.secret.isNotBlank()) return
        store(config)
    }

    /**
     * What `DataStoreImageHostSettings.disconnect` does, host for host.
     *
     * Modelled rather than simplified to a blanket reset: the difference between the two — a custom
     * host keeping an address that still counts as configured — is the bug this fake used to hide.
     */
    override suspend fun disconnect(provider: ImageHostProvider) {
        val existing = configs.value[provider] ?: ImageHostConfig(provider)
        store(
            if (provider == ImageHostProvider.CUSTOM) {
                ImageHostConfig(provider)
            } else {
                existing.copy(token = "")
            },
        )
    }

    override suspend fun upload(
        upload: ImageHostUpload,
        onProgress: (Float) -> Unit,
    ): HostedImage = throw UnsupportedOperationException("not used by this screen")

    override suspend fun images(): List<HostedImage> {
        imagesCalls++
        imagesGate?.await()
        if (!current.first().provider.browsable) throw ImageHostException(ImageHostError.Unsupported)
        failure?.let { throw it }
        return images
    }

    override suspend fun delete(image: HostedImage) {
        delete(image, current.first())
    }

    override suspend fun delete(image: HostedImage, config: ImageHostConfig) {
        deleteGate?.await()
        failure?.let { throw it }
        deleted += image.id
        deletedWithConfig += config.provider to image.id
    }
}
