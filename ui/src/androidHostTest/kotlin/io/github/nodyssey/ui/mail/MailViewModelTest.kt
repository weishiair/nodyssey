package io.github.nodyssey.ui.mail

import io.github.nodyssey.data.mail.DefaultMailRepository
import io.github.nodyssey.data.mail.MailAttachment
import io.github.nodyssey.data.mail.MailAuthMode
import io.github.nodyssey.data.mail.MailConnection
import io.github.nodyssey.data.mail.MailCredentialStore
import io.github.nodyssey.data.mail.MailDraft
import io.github.nodyssey.data.mail.MailError
import io.github.nodyssey.data.mail.MailException
import io.github.nodyssey.data.mail.MailFolder
import io.github.nodyssey.data.mail.MailListFilter
import io.github.nodyssey.data.mail.MailMessage
import io.github.nodyssey.data.mail.MailPage
import io.github.nodyssey.data.mail.MailReadStates
import io.github.nodyssey.data.mail.MailRepository
import io.github.nodyssey.data.mail.MailTag
import io.github.nodyssey.data.mail.Mailbox
import io.github.nodyssey.data.mail.OutgoingMail
import io.github.nodyssey.data.mail.SavedMailDraft
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MailViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `closing waits for the save and a new compose automatically resumes the latest draft`() = runTest(dispatcher) {
        val written = CompletableDeferred<Unit>()
        val saved = mutableMapOf<String, SavedMailDraft>()
        val repository = FakeMailRepository().apply {
            readDraftsAnswer = { saved.values.toList() }
            saveDraftAnswer = { id, draft ->
                written.await()
                saved[id] = SavedMailDraft(id, draft, savedAt = 1)
            }
        }
        val draft = MailDraft(mailboxId = 7, to = "incomplete@", subject = "Unsent", body = "First version")
        val composer = MailComposeViewModel(repository, generation = 1, selectedMailboxId = 7)
        advanceUntilIdle()
        composer.edit(draft)
        composer.saveAndClose()
        advanceUntilIdle()
        assertNull(composer.uiState.value.nextAction)

        written.complete(Unit)
        advanceUntilIdle()
        assertEquals(MailComposeAction.CLOSE, composer.uiState.value.nextAction)
        val id = saved.keys.single()
        val older = SavedMailDraft("older", draft.copy(subject = "Older draft"), savedAt = 0)
        saved[older.id] = older
        val restored = MailComposeViewModel(repository, generation = 1, selectedMailboxId = null)
        advanceUntilIdle()
        assertEquals(draft, restored.uiState.value.draft)

        val latest = draft.copy(body = "Second version")
        restored.edit(latest)
        restored.startBlank()
        advanceUntilIdle()
        assertFalse(restored.uiState.value.draft.hasText)
        assertEquals(mapOf(id to SavedMailDraft(id, latest, savedAt = 1), older.id to older), saved)

        val selected = MailComposeViewModel(repository, generation = 1, selectedMailboxId = null, existingDraftId = older.id)
        advanceUntilIdle()
        assertEquals(older.draft, selected.uiState.value.draft)
    }

    @Test
    fun `pressing Send twice while a request is pending submits only one message`() = runTest(dispatcher) {
        val waiting = CompletableDeferred<Unit>()
        val submitted = mutableListOf<OutgoingMail>()
        val repository = FakeMailRepository().apply {
            sendAnswer = { message ->
                submitted += message
                waiting.await()
            }
        }
        val composer = MailComposeViewModel(repository, generation = 1, selectedMailboxId = 7)
        advanceUntilIdle()
        val message = OutgoingMail(7, listOf("test@example.org"), "Hello", "Message")
        composer.edit(MailDraft(mailboxId = 7, to = "test@example.org", subject = "Hello", body = "Message"))

        composer.send()
        composer.send()
        advanceUntilIdle()
        assertTrue(composer.uiState.value.sending)
        assertEquals(listOf(message), submitted)

        waiting.complete(Unit)
        advanceUntilIdle()
        composer.send()
        advanceUntilIdle()
        assertTrue(composer.uiState.value.submitted)
        assertEquals(listOf(message), submitted)
    }

    @Test
    fun `send rejection keeps the draft and the server reason until the connection changes`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply {
            sendAnswer = { throw MailException(MailError.INVALID_INPUT, 400, "Sending quota reached") }
        }
        val composer = MailComposeViewModel(repository, generation = 1, selectedMailboxId = 7)
        advanceUntilIdle()
        val draft = MailDraft(mailboxId = 7, to = "test@example.org", subject = "Hello", body = "Message")
        composer.edit(draft)

        composer.send()
        advanceUntilIdle()
        assertEquals(draft, composer.uiState.value.draft)
        assertEquals(400, composer.uiState.value.responseStatus)
        assertEquals("Sending quota reached", composer.uiState.value.rejection)

        repository.connection.value = MailConnection(initialized = true, generation = 2, connected = true)
        advanceUntilIdle()
        assertTrue(composer.uiState.value.expired)
        assertFalse(composer.uiState.value.draft.hasText)
    }

    @Test
    fun `a partially completed move reloads the inbox and leaves the failed message selected`() = runTest(dispatcher) {
        val moves = mutableListOf<Long>()
        val second = MAIL.copy(id = 22)
        val repository = FakeMailRepository().apply {
            inboxAnswer = { _, _ ->
                val messages = if (moves.isEmpty()) listOf(MAIL, second) else listOf(second)
                MailPage(messages, null, messages.size)
            }
            moveAnswer = { id, _ ->
                if (id == second.id) throw MailException(MailError.RATE_LIMITED)
                moves += id
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        inbox.toggleSelection()
        inbox.selectVisible()
        advanceUntilIdle()
        inbox.moveSelected(15)
        advanceUntilIdle()

        assertEquals(listOf(MAIL.id), moves)
        assertEquals(listOf(second.id), inbox.uiState.value.messages.map(MailMessage::id))
        assertEquals(setOf(second.id), inbox.uiState.value.selectedIds)
        assertEquals(MailError.RATE_LIMITED, inbox.uiState.value.mailboxActionError)
    }

    @Test
    fun `web session locks non-inbox management while keeping inbox and spam readable`() = runTest(dispatcher) {
        var folderCalls = 0
        var tagCalls = 0
        var moveCalls = 0
        var flagCalls = 0
        var aliasCalls = 0
        val requestedFolders = mutableListOf<io.github.nodyssey.data.mail.MailFolderScope>()
        val repository = FakeMailRepository().apply {
            connection.value = MailConnection(initialized = true, generation = 1, connected = true, authMode = MailAuthMode.WEB_SESSION)
            listAnswer = { _, _, filter ->
                requestedFolders += filter.folder
                MailPage(listOf(MAIL), null, 1)
            }
            foldersAnswer = {
                folderCalls++
                listOf(MailFolder(5, "Custom"))
            }
            tagsAnswer = {
                tagCalls++
                listOf(MailTag(3, "Important"))
            }
            moveAnswer = { _, _ -> moveCalls++ }
            flagAnswer = { _, _ -> flagCalls++ }
            checkAliasAnswer = {
                aliasCalls++
                true
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()

        inbox.changeFilter(MailListFilter(folder = io.github.nodyssey.data.mail.MailSystemFolder.SENT))
        inbox.changeFilter(MailListFilter(folder = MailFolder(5, "Custom")))
        inbox.changeFilter(MailListFilter(tagId = 3))
        inbox.loadFolders()
        inbox.loadTags()
        inbox.createTag("Work")
        inbox.toggleFlag(MAIL)
        inbox.toggleSelection()
        inbox.selectVisible()
        inbox.moveSelected(5)
        inbox.setSelectedTag(3, true)
        inbox.checkAlias("alias@example.org")
        advanceUntilIdle()

        assertEquals(io.github.nodyssey.data.mail.MailSystemFolder.INBOX, inbox.uiState.value.filter.folder)
        assertNull(inbox.uiState.value.filter.tagId)
        assertEquals(0, folderCalls)
        assertEquals(0, tagCalls)
        assertEquals(0, moveCalls)
        assertEquals(0, flagCalls)
        assertEquals(0, aliasCalls)

        inbox.changeFilter(MailListFilter(folder = io.github.nodyssey.data.mail.MailSystemFolder.SPAM))
        advanceUntilIdle()
        assertEquals(io.github.nodyssey.data.mail.MailSystemFolder.SPAM, inbox.uiState.value.filter.folder)
        assertEquals(listOf<io.github.nodyssey.data.mail.MailFolderScope>(io.github.nodyssey.data.mail.MailSystemFolder.SPAM), requestedFolders)
    }

    @Test
    fun `compose requires api key under web session but still loads saved draft for reading`() = runTest(dispatcher) {
        var sent = 0
        val saved = SavedMailDraft(
            id = "legacy-draft",
            draft = MailDraft(mailboxId = 7, to = "old@example.org", subject = "Old Draft", body = "Keep this text"),
            savedAt = 100L,
        )
        val repository = FakeMailRepository().apply {
            connection.value = MailConnection(initialized = true, generation = 1, connected = true, authMode = MailAuthMode.WEB_SESSION)
            readDraftsAnswer = { listOf(saved) }
            sendAnswer = { sent++ }
        }
        val composer = MailComposeViewModel(repository, generation = 1, selectedMailboxId = 7, existingDraftId = saved.id)
        advanceUntilIdle()

        assertTrue(composer.uiState.value.requiresApiKey)
        assertFalse(composer.uiState.value.canSend)
        assertEquals(saved.draft, composer.uiState.value.draft)
        composer.edit(MailDraft(mailboxId = 7, to = "new@example.org", subject = "Changed", body = "Ignored"))
        assertEquals(saved.draft, composer.uiState.value.draft)
        composer.send()
        advanceUntilIdle()

        assertEquals(0, sent)
        assertFalse(composer.uiState.value.submitted)

        composer.openDrafts()
        assertEquals(MailComposeAction.OPEN_DRAFTS, composer.uiState.value.nextAction)
    }

    @Test
    fun `web session inbox exposes saved draft count for recovery`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply {
            connection.value = MailConnection(initialized = true, generation = 1, connected = true, authMode = MailAuthMode.WEB_SESSION)
            readDraftsAnswer = {
                listOf(
                    SavedMailDraft("d1", MailDraft(subject = "One", body = "Body 1"), 1L),
                    SavedMailDraft("d2", MailDraft(subject = "Two", body = "Body 2"), 2L),
                )
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()

        assertEquals(2, inbox.uiState.value.draftCount)
    }

    @Test
    fun `global inbox checks update an empty inbox without another screen request and reject stale snapshots`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply { inboxAnswer = { _, _ -> MailPage(emptyList(), null, 0) } }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        val requests = repository.offsets.size
        repository.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(1, null, MailPage(listOf(MAIL), null, 1))
        advanceUntilIdle()
        assertEquals(listOf(21L), inbox.uiState.value.messages.map { it.id })
        assertEquals(requests, repository.offsets.size)
        repository.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(0, null, MailPage(emptyList(), null, 0))
        advanceUntilIdle()
        assertEquals(listOf(21L), inbox.uiState.value.messages.map { it.id })
        repository.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(1, 9, MailPage(emptyList(), null, 0))
        advanceUntilIdle()
        assertEquals(listOf(21L), inbox.uiState.value.messages.map { it.id })
    }

    @Test
    fun `an arrival while manual refresh is loading is applied after the older request completes`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply { inboxAnswer = { _, _ -> MailPage(emptyList(), null, 0) } }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        val gate = CompletableDeferred<MailPage>()
        repository.inboxAnswer = { _, _ -> gate.await() }
        inbox.refresh()
        advanceUntilIdle()
        assertTrue(inbox.uiState.value.loading)
        repository.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(1, null, MailPage(listOf(MAIL), null, 1))
        advanceUntilIdle()
        gate.complete(MailPage(emptyList(), null, 0))
        advanceUntilIdle()
        assertFalse(inbox.uiState.value.loading)
        assertEquals(listOf(21L), inbox.uiState.value.messages.map { it.id })
    }

    @Test
    fun `api to native web switch keeps the current inbox through challenge and cancellation then reconnects`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher)
        harness.saved = "sk_live_example"
        harness.forumCode = 468
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        val generation = viewModel.uiState.value.generation
        viewModel.authorize()
        advanceUntilIdle()
        assertEquals(MailError.CHALLENGE, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.connected)
        assertEquals(MailAuthMode.API_KEY, viewModel.uiState.value.authMode)
        assertEquals(generation, viewModel.uiState.value.generation)
        assertNull(viewModel.uiState.value.selectedMailboxId)
        assertEquals("sk_live_example", harness.saved)
        viewModel.authorizeOnWebsite()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.authorizing)
        viewModel.cancelAuthorization()
        viewModel.completeAuthorization("late-session")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.authorizing)
        assertEquals("sk_live_example", harness.saved)
        harness.forumCode = 200
        viewModel.authorize()
        advanceUntilIdle()
        assertEquals("web:synthetic-session", harness.saved)
        assertTrue(viewModel.uiState.value.generation > generation)
        assertEquals(MailAuthMode.WEB_SESSION, viewModel.uiState.value.authMode)
        assertNull(viewModel.uiState.value.selectedMailboxId)
        assertFalse(viewModel.uiState.value.connecting)
    }

    @Test
    fun `authorization survives its reset event and cancellation rejects later token polls`() = runTest(dispatcher) {
        var saved = ""
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val store = object : MailCredentialStore {
            var defaultMailboxId: Long? = null

            override suspend fun read() = saved
            override suspend fun save(key: String) {
                saved = key
            }
            override suspend fun readDefaultMailboxId() = defaultMailboxId
            override suspend fun saveDefaultMailboxId(id: Long?) {
                defaultMailboxId = id
            }
            override suspend fun clearDefaultMailboxId() {
                defaultMailboxId = null
            }
            override suspend fun clear() {
                saved = ""
            }
        }
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                calls++
                gate.await()
                return HttpResponse(
                    code = 200,
                    url = request.url,
                    headers = emptyMap(),
                    body = """{"owned":[{"id":7,"address":"a@example.org"}],"shared":[]}""",
                )
            }
        }
        val repository = DefaultMailRepository(store, transport, AppDispatchers(dispatcher, dispatcher))
        val viewModel = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorizeOnWebsite()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.authorizing)
        viewModel.completeAuthorization("example-session")
        viewModel.completeAuthorization("example-session")
        advanceUntilIdle()
        assertEquals(1, calls)
        viewModel.cancelAuthorization()
        viewModel.completeAuthorization("late-session")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("", saved)
        assertFalse(viewModel.uiState.value.authorizing)
        assertFalse(viewModel.uiState.value.connecting)
        assertFalse(repository.connection.value.connected)
    }

    @Test
    fun `native challenge opens web authorization and verification resumes the native exchange`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher)
        harness.forumCode = 468
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorize()
        advanceUntilIdle()
        assertEquals(MailError.CHALLENGE, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.authorizing)
        assertFalse(viewModel.uiState.value.connecting)
        assertTrue(viewModel.uiState.value.challengeVerificationAvailable)
        assertTrue(viewModel.uiState.value.verifyingChallenge)
        assertEquals("", harness.saved)
        assertEquals(0, harness.callbacks)
        harness.forumCode = 200
        viewModel.retryAfterChallengeVerification()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.connected)
        assertFalse(viewModel.uiState.value.connecting)
        assertFalse(viewModel.uiState.value.authorizing)
        assertNull(viewModel.uiState.value.error)
        assertEquals("web:synthetic-session", harness.saved)
        assertEquals(1, harness.callbacks)
        assertEquals(2, harness.grants)
    }

    @Test
    fun `a rejected verification retries once and waits for an explicit web recovery before trying again`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher).apply { forumCode = 468 }
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorize()
        advanceUntilIdle()
        viewModel.retryAfterChallengeVerification()
        advanceUntilIdle()
        assertEquals(2, harness.grants)
        assertFalse(viewModel.uiState.value.authorizing)
        assertFalse(viewModel.uiState.value.verifyingChallenge)
        assertFalse(viewModel.uiState.value.connecting)
        assertEquals(MailError.CHALLENGE, viewModel.uiState.value.error)
        assertEquals("", harness.saved)
        viewModel.retryAfterChallengeVerification()
        advanceUntilIdle()
        assertEquals(2, harness.grants)
        viewModel.openChallengeVerification()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.authorizing)
        assertTrue(viewModel.uiState.value.verifyingChallenge)
        harness.forumCode = 200
        viewModel.retryAfterChallengeVerification()
        advanceUntilIdle()
        assertEquals(3, harness.grants)
        assertEquals(1, harness.callbacks)
        assertEquals("web:synthetic-session", harness.saved)
    }

    @Test
    fun `cancelling challenge recovery ignores late verification and browser tokens`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher).apply { forumCode = 468 }
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorize()
        advanceUntilIdle()
        viewModel.cancelAuthorization()
        harness.forumCode = 200
        viewModel.retryAfterChallengeVerification()
        viewModel.completeAuthorization("late-session")
        advanceUntilIdle()
        assertEquals(1, harness.grants)
        assertEquals(0, harness.callbacks)
        assertEquals("", harness.saved)
        assertFalse(viewModel.uiState.value.authorizing)
        assertFalse(viewModel.uiState.value.verifyingChallenge)
        assertFalse(viewModel.uiState.value.connected)
    }

    @Test
    fun `a browser token arriving before the verification poll completes the same authorization once`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher).apply { forumCode = 468 }
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorize()
        advanceUntilIdle()
        viewModel.completeAuthorization("browser-session")
        viewModel.retryAfterChallengeVerification()
        advanceUntilIdle()
        assertEquals("web:browser-session", harness.saved)
        assertEquals(1, harness.grants)
        assertEquals(0, harness.callbacks)
        assertTrue(viewModel.uiState.value.connected)
        assertFalse(viewModel.uiState.value.authorizing)
        assertFalse(viewModel.uiState.value.verifyingChallenge)
        assertFalse(viewModel.uiState.value.connecting)
    }

    @Test
    fun `opening the inbox defaults to all mailboxes even after a previous single mailbox selection`() = runTest(dispatcher) {
        val repository = FakeMailRepository()
        val first = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()

        first.selectMailbox(9)
        advanceUntilIdle()
        assertEquals(9L, repository.savedDefaultMailboxId)

        val reopened = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        assertNull(reopened.uiState.value.selectedMailboxId)
        assertNull(repository.savedDefaultMailboxId)

        repository.availableMailboxes = listOf(Mailbox(7, "a@example.org"))
        repository.savedDefaultMailboxId = 99
        val afterMailboxRemoval = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        assertNull(afterMailboxRemoval.uiState.value.selectedMailboxId)
        assertNull(repository.savedDefaultMailboxId)
    }

    @Test
    fun `repeated native taps grant once and cancellation rejects a late signature before callback`() = runTest(dispatcher) {
        val harness = NativeAuthorizationHarness(dispatcher)
        val gate = CompletableDeferred<Unit>()
        harness.forumWait = { withContext(NonCancellable) { gate.await() } }
        val viewModel = MailInboxViewModel(harness.repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.authorize()
        viewModel.authorize()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.connecting)
        assertFalse(viewModel.uiState.value.authorizing)
        assertEquals(1, harness.grants)
        viewModel.cancelAuthorization()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.connecting)
        assertFalse(viewModel.uiState.value.connected)
        assertEquals("", harness.saved)
        assertEquals(0, harness.callbacks)
        harness.forumWait = {}
        viewModel.authorize()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.connected)
        assertEquals(2, harness.grants)
        assertEquals(1, harness.callbacks)
    }

    @Test
    fun `switching mailboxes ignores a late page from the previous mailbox`() = runTest(dispatcher) {
        val pending = CompletableDeferred<MailPage>()
        val repository = FakeMailRepository().apply {
            inboxAnswer = { mailbox, _ ->
                if (mailbox == null) {
                    withContext(NonCancellable) { pending.await() }
                } else {
                    MailPage(listOf(MailMessage(22, 9, subject = "second inbox")), null, 1)
                }
            }
        }
        val viewModel = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        // Switching while the first inbox is loading must use the already known mailbox list.
        viewModel.selectMailbox(9)
        advanceUntilIdle()
        pending.complete(MailPage(listOf(MAIL), null, 1))
        advanceUntilIdle()
        assertEquals(9L, viewModel.uiState.value.selectedMailboxId)
        assertEquals(listOf(22L), viewModel.uiState.value.messages.map { it.id })
    }

    @Test
    fun `overlapping pages deduplicate and repeated load taps issue only one request`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply {
            inboxAnswer = { _, offset ->
                if (offset == 0) {
                    MailPage(listOf(MAIL), 1, 2)
                } else {
                    MailPage(listOf(MAIL, MailMessage(22, 7)), null, 2)
                }
            }
        }
        val viewModel = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        viewModel.loadMore()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(21L, 22L), viewModel.uiState.value.messages.map { it.id })
        assertEquals(listOf(0, 1), repository.offsets)
        assertNull(viewModel.uiState.value.nextOffset)
    }

    @Test
    fun `unified inbox paginates across mailbox boundaries and switching filters resets its offset`() = runTest(dispatcher) {
        val calls = mutableListOf<Pair<Long?, Int>>()
        val second = MailMessage(22, 9, toAddress = "b@example.org")
        val older = MailMessage(20, 9, toAddress = "b@example.org")
        val repository = FakeMailRepository().apply {
            savedDefaultMailboxId = 7
            inboxAnswer = { mailbox, offset ->
                calls += mailbox to offset
                when {
                    mailbox == 9L -> MailPage(listOf(second, older), null, 2)
                    offset == 0 -> MailPage(listOf(second, MAIL), 2, 3)
                    else -> MailPage(listOf(MAIL, older), null, 3)
                }
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        assertNull(inbox.uiState.value.selectedMailboxId)
        assertEquals(listOf(22L, 21L), inbox.uiState.value.messages.map { it.id })
        inbox.loadMore()
        inbox.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(22L, 21L, 20L), inbox.uiState.value.messages.map { it.id })

        inbox.selectMailbox(9)
        advanceUntilIdle()
        assertEquals(listOf(9L, 9L), inbox.uiState.value.messages.map { it.mailboxId })
        assertNull(inbox.uiState.value.nextOffset)
        inbox.selectMailbox(null)
        advanceUntilIdle()
        assertEquals(listOf(22L, 21L), inbox.uiState.value.messages.map { it.id })
        assertEquals(listOf(null to 0, null to 2, 9L to 0, null to 0), calls)
        assertNull(repository.savedDefaultMailboxId)
    }

    @Test
    fun `an old single inbox snapshot cannot replace all mailbox messages after switching back`() = runTest(dispatcher) {
        val pending = CompletableDeferred<MailPage>()
        val second = MailMessage(22, 9)
        val repository = FakeMailRepository().apply {
            inboxAnswer = { mailbox, _ ->
                if (mailbox == 7L) withContext(NonCancellable) { pending.await() } else MailPage(listOf(second, MAIL), null, 2)
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        inbox.selectMailbox(7)
        advanceUntilIdle()
        inbox.selectMailbox(null)
        advanceUntilIdle()
        repository.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(1, 7, MailPage(listOf(MAIL), null, 1))
        pending.complete(MailPage(listOf(MAIL), null, 1))
        advanceUntilIdle()
        assertNull(inbox.uiState.value.selectedMailboxId)
        assertEquals(listOf(22L, 21L), inbox.uiState.value.messages.map { it.id })
    }

    @Test
    fun `all read prevents duplicate operations and mailbox switches and reports partial failure without success`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Int>()
        val repository = FakeMailRepository().apply { allReadAnswer = { gate.await() } }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        inbox.markAllRead()
        inbox.markAllRead()
        inbox.selectMailbox(9)
        advanceUntilIdle()
        assertEquals(listOf<Long?>(null), repository.allReadMailboxes)
        assertNull(inbox.uiState.value.selectedMailboxId)
        assertTrue(inbox.uiState.value.markingAllRead)
        gate.completeExceptionally(MailException(MailError.RATE_LIMITED))
        advanceUntilIdle()
        assertFalse(inbox.uiState.value.markingAllRead)
        assertFalse(inbox.uiState.value.allReadComplete)
        assertEquals(MailError.RATE_LIMITED, inbox.uiState.value.markAllReadError)
        repository.allReadAnswer = { 1 }
        inbox.markAllRead()
        advanceUntilIdle()
        assertNull(inbox.uiState.value.markAllReadError)
        assertTrue(inbox.uiState.value.allReadComplete)
    }

    @Test
    fun `a late all read completion cannot report success for a replacement account`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Int>()
        val repository = FakeMailRepository().apply { allReadAnswer = { withContext(NonCancellable) { gate.await() } } }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        inbox.markAllRead()
        advanceUntilIdle()
        repository.connect("synthetic-replacement")
        advanceUntilIdle()
        gate.complete(1)
        advanceUntilIdle()
        assertFalse(inbox.uiState.value.markingAllRead)
        assertFalse(inbox.uiState.value.allReadComplete)
        assertNull(inbox.uiState.value.markAllReadError)
        assertEquals(2L, inbox.uiState.value.generation)
    }

    @Test
    fun `read changes reach the inbox and a refused write restores unread state`() = runTest(dispatcher) {
        val response = CompletableDeferred<Unit>()
        val repository = FakeMailRepository().apply {
            readAnswer = {
                response.await()
                throw MailException(MailError.PERMISSION)
            }
        }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        advanceUntilIdle()
        val detail = MailDetailViewModel(repository, 7, 21)
        advanceUntilIdle()
        assertTrue(detail.uiState.value.message!!.isRead)
        assertTrue(inbox.uiState.value.messages.single().isRead)
        response.complete(Unit)
        advanceUntilIdle()
        assertFalse(detail.uiState.value.message!!.isRead)
        assertFalse(inbox.uiState.value.messages.single().isRead)
        assertEquals(MailError.PERMISSION, detail.uiState.value.error)
    }

    @Test
    fun `disconnect clears open details and a later connection cannot revive the old route`() = runTest(dispatcher) {
        val repository = FakeMailRepository().apply { detailMail = MAIL.copy(bodyText = "Your verification code: 012345") }
        val inbox = MailInboxViewModel(repository, AppDispatchers(dispatcher, dispatcher))
        val detail = MailDetailViewModel(repository, 7, 21)
        advanceUntilIdle()
        assertEquals("Your verification code: 012345", detail.uiState.value.body)
        assertEquals("012345", detail.uiState.value.verificationCode)
        repository.disconnect()
        advanceUntilIdle()
        assertTrue(detail.uiState.value.expired)
        assertNull(detail.uiState.value.message)
        assertEquals("", detail.uiState.value.body)
        assertNull(detail.uiState.value.verificationCode)
        assertTrue(inbox.uiState.value.messages.isEmpty())
        repository.connect("ignored")
        advanceUntilIdle()
        assertTrue(detail.uiState.value.expired)
        assertNull(detail.uiState.value.message)
    }
}

private val MAIL = MailMessage(21, 7, bodyText = "private words")

private class NativeAuthorizationHarness(dispatcher: kotlinx.coroutines.CoroutineDispatcher) {
    var saved = ""
    var forumCode = 200
    var grants = 0
    var callbacks = 0
    var forumWait: suspend () -> Unit = {}
    private val store = object : MailCredentialStore {
        var defaultMailboxId: Long? = null

        override suspend fun read() = saved
        override suspend fun clear() {
            saved = ""
        }
        override suspend fun save(key: String) {
            saved = key
        }

        override suspend fun readDefaultMailboxId() = defaultMailboxId

        override suspend fun saveDefaultMailboxId(id: Long?) {
            defaultMailboxId = id
        }

        override suspend fun clearDefaultMailboxId() {
            defaultMailboxId = null
        }
    }
    private val forum = object : HttpTransport {
        override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
            grants++
            forumWait()
            return HttpResponse(forumCode, request.url, emptyMap(), """{"success":true,"links":["https://seek.li"],"data":{"id":123},"wtf":456,"sign":"synthetic"}""")
        }
    }
    private val mail = object : HttpTransport {
        override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
            val body = when {
                request.url.endsWith("/auth/providers") -> """{"providers":[{"id":"nodeseek","enabled":true,"type":"oauth_popup","providerType":"nodeseek","config":{"origin":"https://www.nodeseek.com","popup_url":"https://www.nodeseek.com/connect?target=NodeMailDev","source":"ns-connect","target":"NodeMailDev"}}]}"""

                request.url.endsWith("/callback") -> {
                    callbacks++
                    """{"token":"synthetic-session"}"""
                }

                request.url.endsWith("/mailboxes") -> if (request.url.contains("/v1/")) {
                    """{"data":[{"id":7,"address":"a@example.org"}]}"""
                } else {
                    """{"owned":[{"id":7,"address":"a@example.org"}]}"""
                }

                request.url.contains("/v1/") -> """{"data":null,"pagination":{"total":0,"offset":0,"limit":20}}"""

                else -> """{"mails":[],"total":0,"limit":20,"offset":0}"""
            }
            return HttpResponse(200, request.url, emptyMap(), body)
        }
    }
    val repository = DefaultMailRepository(store, mail, AppDispatchers(dispatcher, dispatcher), authorizationHttp = forum)
}

internal class FakeMailRepository : MailRepository {
    override val inboxUpdates = MutableStateFlow<io.github.nodyssey.data.mail.MailInboxSnapshot?>(null)
    override val arrivals = kotlinx.coroutines.flow.MutableSharedFlow<io.github.nodyssey.data.mail.MailArrival>(extraBufferCapacity = 16)
    override val supportsNativeAuthorization = true
    override val connection = MutableStateFlow(MailConnection(initialized = true, generation = 1, connected = true))
    override val readStates = MutableStateFlow(MailReadStates(generation = 1))
    val offsets = mutableListOf<Int>()
    var savedDefaultMailboxId: Long? = null
    var availableMailboxes = listOf(Mailbox(7, "a@example.org"), Mailbox(9, "b@example.org"))
    var inboxAnswer: suspend (Long?, Int) -> MailPage = { _, _ -> MailPage(listOf(MAIL), null, 1) }
    var readAnswer: suspend () -> Unit = {}
    val allReadMailboxes = mutableListOf<Long?>()
    var allReadAnswer: suspend () -> Int = { 0 }
    var detailMail = MAIL
    var polls = 0
    var pollAnswer: suspend () -> Unit = {}

    override suspend fun checkForNewMessages(): io.github.nodyssey.data.mail.MailArrival? {
        polls++
        pollAnswer()
        return null
    }

    override suspend fun initialize() = Unit

    override suspend fun beginAuthorization(): Long {
        disconnect()
        return connection.value.generation
    }

    override suspend fun completeAuthorization(generation: Long, token: String) {
        if (generation != connection.value.generation) throw kotlinx.coroutines.CancellationException()
        connection.value = connection.value.copy(connected = true)
    }

    override suspend fun authorize(generation: Long) = completeAuthorization(generation, "synthetic-session")

    override suspend fun cancelAuthorization(generation: Long) {
        if (generation == connection.value.generation) disconnect()
    }

    override suspend fun connect(key: String) {
        connection.value = MailConnection(true, connection.value.generation + 1, true)
        readStates.value = MailReadStates(connection.value.generation)
    }

    override suspend fun defaultMailboxId(generation: Long) = savedDefaultMailboxId

    override suspend fun setDefaultMailboxId(generation: Long, id: Long?) {
        savedDefaultMailboxId = id
    }

    override suspend fun disconnect() {
        connection.value = MailConnection(true, connection.value.generation + 1, false)
        readStates.value = MailReadStates(connection.value.generation)
    }

    override suspend fun mailboxes(generation: Long) = availableMailboxes

    var listAnswer: (suspend (Long?, Int, MailListFilter) -> MailPage)? = null

    override suspend fun list(generation: Long, mailboxId: Long?, offset: Int, filter: MailListFilter) =
        listAnswer?.invoke(mailboxId, offset, filter) ?: inbox(generation, mailboxId, offset)

    var foldersAnswer: suspend () -> List<MailFolder> = { emptyList() }

    override suspend fun folders(generation: Long): List<MailFolder> = foldersAnswer()

    var sendAnswer: suspend (OutgoingMail) -> Unit = { error("Unexpected send") }

    override suspend fun send(generation: Long, mail: OutgoingMail) = sendAnswer(mail)

    var readDraftsAnswer: suspend () -> List<SavedMailDraft> = { emptyList() }
    var saveDraftAnswer: suspend (String, MailDraft) -> Unit = { _, _ -> error("Unexpected draft save") }

    override suspend fun drafts(generation: Long) = readDraftsAnswer()

    override suspend fun saveDraft(generation: Long, id: String, draft: MailDraft) = saveDraftAnswer(id, draft)

    var tagsAnswer: suspend () -> List<MailTag> = { emptyList() }

    override suspend fun tags(generation: Long): List<MailTag> = tagsAnswer()

    override suspend fun createTag(generation: Long, name: String) = error("Unexpected tag creation")

    override suspend fun setTag(generation: Long, id: Long, tagId: Long, attach: Boolean) = error("Unexpected tag change")

    var checkAliasAnswer: suspend (String) -> Boolean = { error("Unexpected address check") }

    override suspend fun checkAddress(generation: Long, address: String) = checkAliasAnswer(address)

    override suspend fun createMailbox(generation: Long, address: String) = error("Unexpected mailbox creation")

    override suspend fun attachments(generation: Long, mailId: Long): List<MailAttachment> = emptyList()

    override suspend fun downloadAttachment(generation: Long, mailId: Long, attachment: MailAttachment) = error("Unexpected download")

    var flagAnswer: suspend (Long, Boolean) -> Unit = { _, _ -> error("Unexpected flag request") }

    override suspend fun flag(generation: Long, id: Long, flagged: Boolean) = flagAnswer(id, flagged)

    var moveAnswer: suspend (Long, Long?) -> Unit = { _, _ -> error("Unexpected move request") }

    override suspend fun move(generation: Long, id: Long, folderId: Long?) = moveAnswer(id, folderId)

    override suspend fun inbox(generation: Long, mailboxId: Long?, offset: Int): MailPage {
        offsets += offset
        return inboxAnswer(mailboxId, offset)
    }

    override suspend fun detail(generation: Long, mailboxId: Long, id: Long) = detailMail

    override suspend fun markAllRead(generation: Long, mailboxId: Long?): Int {
        allReadMailboxes += mailboxId
        return allReadAnswer()
    }

    override suspend fun markRead(generation: Long, mail: MailMessage, read: Boolean) {
        readStates.value = MailReadStates(generation, mapOf(mail.id to read))
        try {
            readAnswer()
        } catch (error: Exception) {
            readStates.value = MailReadStates(generation)
            throw error
        }
    }
}
