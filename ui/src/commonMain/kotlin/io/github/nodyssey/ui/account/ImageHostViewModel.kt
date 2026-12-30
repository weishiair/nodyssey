package io.github.nodyssey.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.imagehost.ConfigProblem
import io.github.nodyssey.data.imagehost.CustomHostFields
import io.github.nodyssey.data.imagehost.HostedImage
import io.github.nodyssey.data.imagehost.ImageHostConfig
import io.github.nodyssey.data.imagehost.ImageHostError
import io.github.nodyssey.data.imagehost.ImageHostException
import io.github.nodyssey.data.imagehost.ImageHostProvider
import io.github.nodyssey.data.imagehost.ImageHostRepository
import io.github.nodyssey.data.imagehost.hasImageHostOrigin
import io.github.nodyssey.data.imagehost.normalizedSiteUrl
import io.github.nodyssey.data.imagehost.sameImageHostOrigin
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.imagehost_connected_notice
import io.github.nodyssey.ui.resources.imagehost_deleted
import io.github.nodyssey.ui.resources.imagehost_error_account_changed
import io.github.nodyssey.ui.resources.imagehost_key_cleared
import io.github.nodyssey.ui.resources.imagehost_key_not_stored
import io.github.nodyssey.ui.resources.imagehost_key_saved
import io.github.nodyssey.ui.resources.status_network_title
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

/**
 * State holder for 图床.
 *
 * The screen exists because NodeSeek has no image host of its own: the forum stores Markdown, and
 * every inline picture on it is a link to somewhere else. Which somewhere is the user's decision —
 * six of them are on offer, from the one the forum's own extension uses to a server they run
 * themselves — so this screen is a *connection*, not a preference. It says which host is selected,
 * takes the credential that host wants, and then shows what is stored on the other end, because a
 * connection nobody can see the far side of is just a checkmark.
 *
 * The token is never echoed back into the field after it is saved. [ImageHostUiState.savedTokenMask]
 * is what the screen shows; the real value stays in [storedToken] here and in the settings store, so
 * a settings page left open on a desk does not display a working credential. Editing the address
 * without re-pasting the token is still allowed — an empty token field on save means "keep the one
 * you have", which is the only way that edit could work at all.
 */
class ImageHostViewModel(
    private val repository: ImageHostRepository,
    private val sessionRepository: SessionRepository? = null,
    private val profileRepository: ProfileRepository? = null,
    private val site: Site = ActiveSite.current,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ImageHostUiState(supportsAutoConnect = site == Site.NODESEEK && repository.supportsNodeImageAutoConnect),
    )
    val uiState: StateFlow<ImageHostUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var connectJob: Job? = null

    /** The live configuration for the selected host. Credentials never live on [ImageHostUiState]. */
    private var storedConfig: ImageHostConfig = ImageHostConfig(ImageHostProvider.DEFAULT)

    /**
     * Origin that owns the current custom header/form secrets in the editor, so temporarily invalid
     * intermediate URL edits (e.g. typing `%20`) do not wipe same-origin credentials while any valid
     * cross-origin address still clears them immediately.
     */
    private var customSecretsOrigin: String = ""
    private var stateGeneration: Int = 0
    private var opSeq: Long = 0L
    private val deletedAtSeq = mutableMapOf<String, Long>()

    init {
        // Only the *selection* is collected. Collecting the configuration too would overwrite what
        // the user is typing every time the store re-emits, which it does on every save.
        repository.selected
            .distinctUntilChanged()
            .onEach { provider -> load(provider) }
            .launchIn(viewModelScope)
    }

    fun selectProvider(provider: ImageHostProvider) {
        if (provider == _uiState.value.provider) return
        viewModelScope.launch { repository.select(provider) }
    }

    fun updateSiteUrl(value: String) {
        var cleared = false
        _uiState.update { state ->
            val clearSecrets =
                state.provider == ImageHostProvider.CUSTOM &&
                    value.hasImageHostOrigin() &&
                    customSecretsOrigin.isNotBlank() &&
                    !sameImageHostOrigin(customSecretsOrigin, value)
            cleared = clearSecrets
            state.copy(
                siteUrlInput = value,
                custom = if (clearSecrets) state.custom.copy(headerValue = "", formFields = "") else state.custom,
                problem = null,
            )
        }
        if (cleared) customSecretsOrigin = ""
    }

    fun updateToken(value: String) =
        _uiState.update { it.copy(tokenInput = value, problem = null) }

    fun updateCustom(transform: (CustomHostFields) -> CustomHostFields) {
        var nextOrigin: String? = null
        _uiState.update { state ->
            val updated = transform(state.custom)
            if (updated.headerValue != state.custom.headerValue || updated.formFields != state.custom.formFields) {
                nextOrigin =
                    if (updated.headerValue.isNotBlank() || updated.formFields.isNotBlank()) {
                        state.siteUrlInput.takeIf { it.hasImageHostOrigin() }.orEmpty()
                    } else {
                        ""
                    }
            }
            state.copy(custom = updated, problem = null)
        }
        nextOrigin?.let { customSecretsOrigin = it }
    }

    fun toggleCustomFields() =
        _uiState.update { it.copy(customFieldsExpanded = !it.customFieldsExpanded) }

    fun toggleManualKey() =
        _uiState.update { it.copy(manualKeyExpanded = !it.manualKeyExpanded) }

    fun expandManualKey() =
        _uiState.update { it.copy(manualKeyExpanded = true) }

    fun connectNodeImage() {
        val state = _uiState.value
        if (site != Site.NODESEEK || state.provider != ImageHostProvider.NODE_IMAGE || !state.supportsAutoConnect || state.isConnectingNodeImage) {
            return
        }
        if (sessionRepository != null && !sessionRepository.state.value.isSignedIn) {
            _uiState.update { it.copy(message = AccountMessage.Failure(SiteError.LoginRequired)) }
            return
        }
        val startState = sessionRepository?.state?.value
        val startRevision = sessionRepository?.accountRevision
        val checkCurrent: () -> Unit = {
            if (sessionRepository != null && startState != null && startRevision != null) {
                val now = sessionRepository.state.value
                if (!now.isSignedIn ||
                    now.fingerprint != startState.fingerprint ||
                    sessionRepository.accountRevision != startRevision
                ) {
                    throw SessionChangedException()
                }
            }
        }
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            _uiState.update { it.copy(isConnectingNodeImage = true, problem = null, deleting = null) }
            runCatchingExceptCancellation {
                val expectedUid = profileRepository?.let { it.selfUid.value ?: it.profile().uid }
                checkCurrent()
                val config = repository.connectNodeImage(expectedUid = expectedUid, checkCurrent = checkCurrent)
                checkCurrent()
                config
            }.onSuccess { config ->
                if (_uiState.value.provider != ImageHostProvider.NODE_IMAGE) {
                    _uiState.update { it.copy(isConnectingNodeImage = false) }
                    return@onSuccess
                }
                val persisted = repository.config(ImageHostProvider.NODE_IMAGE).first()
                if (config.secret.isNotBlank() && persisted.secret != config.secret.trim()) {
                    storedConfig = persisted
                    _uiState.update {
                        it.copy(
                            isConnectingNodeImage = false,
                            connected = persisted.isConfigured,
                            credentialMask = persisted.secret.mask(),
                            problem = null,
                            deleting = null,
                            message = AccountMessage.Info(Res.string.imagehost_key_not_stored),
                        )
                    }
                    return@onSuccess
                }
                val previousConfig = storedConfig
                storedConfig = persisted
                customSecretsOrigin = ""
                if (!persisted.sameHostConnection(previousConfig)) advanceGeneration()
                _uiState.update {
                    it.copy(
                        isConnectingNodeImage = false,
                        tokenInput = "",
                        manualKeyExpanded = false,
                        connected = true,
                        credentialMask = config.secret.mask(),
                        siteUrlInput = config.siteUrl,
                        problem = null,
                        deleting = null,
                        images = emptyList(),
                        imagesError = null,
                    )
                }
                refresh(announceMessage = Res.string.imagehost_connected_notice)
            }.onFailure { throwable ->
                val message = when (throwable) {
                    is SessionChangedException -> AccountMessage.Info(Res.string.imagehost_error_account_changed)
                    is SiteException -> AccountMessage.Failure(throwable.error)
                    is ImageHostException -> AccountMessage.Info(throwable.error.messageRes())
                    else -> AccountMessage.Info(Res.string.status_network_title)
                }
                _uiState.update {
                    it.copy(
                        isConnectingNodeImage = false,
                        message = message,
                    )
                }
            }
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isConnectingNodeImage) return
        // A blank field means "unchanged" only on the same origin: changing servers must never
        // carry the previous server's credential along. Clearing a credential is what 断开 is for.
        val token = state.tokenInput.trim().ifBlank {
            if (!state.provider.needsSiteUrl || sameImageHostOrigin(storedConfig.siteUrl, state.siteUrlInput)) storedConfig.token else ""
        }
        val custom =
            if (
                state.provider == ImageHostProvider.CUSTOM &&
                customSecretsOrigin.isNotBlank() &&
                !sameImageHostOrigin(customSecretsOrigin, state.siteUrlInput)
            ) {
                state.custom.copy(headerValue = "", formFields = "")
            } else {
                state.custom
            }
        val config = state.copy(custom = custom).toConfig(token = token)
        val problem = config.problem()
        if (problem != null) {
            _uiState.update { it.copy(problem = problem) }
            return
        }
        viewModelScope.launch {
            val previousConfig = storedConfig
            repository.save(config)
            // Read the whole record back rather than assume the write took. A secret goes to disk
            // through the Android Keystore (iOS stores it as typed, out of backup), and a device
            // that refuses to encrypt aborts the entire edit rather than storing plaintext or
            // wiping an existing key (see `DataStoreImageHostSettings.save`, and the tests that
            // pin it). Comparing every persisted field catches both a refused new credential and an
            // address/custom-field edit aborted because the existing secret beside it could not be
            // re-encrypted.
            val persisted = repository.config(config.provider).first()
            if (!config.matchesPersisted(persisted)) {
                storedConfig = persisted
                customSecretsOrigin = customOriginFor(persisted)
                _uiState.update {
                    it.copy(
                        connected = persisted.isConfigured,
                        credentialMask = persisted.secret.mask(),
                        problem = null,
                        deleting = null,
                        message = AccountMessage.Info(Res.string.imagehost_key_not_stored),
                    )
                }
                return@launch
            }
            val changedHost = !persisted.sameHostConnection(previousConfig)
            storedConfig = persisted
            customSecretsOrigin = customOriginFor(persisted)
            if (changedHost) advanceGeneration()
            _uiState.update {
                it.copy(
                    tokenInput = "",
                    manualKeyExpanded = false,
                    connected = true,
                    credentialMask = persisted.secret.mask(),
                    siteUrlInput = persisted.siteUrl,
                    custom = persisted.custom,
                    problem = null,
                    deleting = null,
                    images = if (changedHost) emptyList() else it.images,
                    imagesError = null,
                )
            }
            refresh(announceMessage = Res.string.imagehost_key_saved)
        }
    }

    fun requestDisconnect() = _uiState.update { it.copy(confirmingDisconnect = true) }

    fun dismissDisconnect() = _uiState.update { it.copy(confirmingDisconnect = false) }

    fun confirmDisconnect() {
        val provider = _uiState.value.provider
        connectJob?.cancel()
        connectJob = null
        viewModelScope.launch {
            repository.disconnect(provider)
            loadJob?.cancel()
            val isCustom = provider == ImageHostProvider.CUSTOM
            storedConfig =
                if (isCustom) {
                    ImageHostConfig(provider)
                } else {
                    storedConfig.copy(provider = provider, token = "")
                }
            customSecretsOrigin = ""
            advanceGeneration()
            _uiState.update {
                it.copy(
                    confirmingDisconnect = false,
                    isConnectingNodeImage = false,
                    connected = false,
                    credentialMask = null,
                    tokenInput = "",
                    // A custom host loses its whole record, so the fields on screen go with it —
                    // see [ImageHostSettings.disconnect]. Leaving the address and the paths sitting
                    // in the inputs of a host that no longer exists is how 断开 came to read as
                    // "nothing was deleted": the next 保存 would write the same host straight back.
                    siteUrlInput = if (isCustom) "" else it.siteUrlInput,
                    custom = if (isCustom) CustomHostFields() else it.custom,
                    images = emptyList(),
                    isLoadingImages = false,
                    imagesError = ImageHostError.NotConfigured,
                    deleting = null,
                    message = AccountMessage.Info(Res.string.imagehost_key_cleared),
                )
            }
        }
    }

    fun refresh(
        announceOnSuccess: Boolean = false,
        announceMessage: StringResource? = if (announceOnSuccess) Res.string.imagehost_key_saved else null,
    ) {
        loadJob?.cancel()
        val generation = stateGeneration
        val refreshSeq = ++opSeq
        loadJob = viewModelScope.launch {
            val state = _uiState.value
            val config = state.toConfig(storedConfig.token)
            val blocker = when {
                !config.provider.browsable -> ImageHostError.Unsupported
                !config.isConfigured -> ImageHostError.NotConfigured
                else -> null
            }
            if (blocker != null) {
                _uiState.update {
                    it.copy(
                        isLoadingImages = false,
                        images = emptyList(),
                        imagesError = blocker,
                        message = announceMessage?.let(AccountMessage::Info) ?: it.message,
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(isLoadingImages = true, imagesError = null) }
            runCatchingExceptCancellation { repository.images() }
                .onSuccess { images ->
                    if (stateGeneration != generation) return@onSuccess
                    val visible = images.filterNot { img ->
                        deletedAtSeq[img.id]?.let { deletedSeq -> deletedSeq > refreshSeq } == true
                    }
                    _uiState.update {
                        it.copy(
                            isLoadingImages = false,
                            images = visible,
                            imagesError = null,
                            message = announceMessage?.let(AccountMessage::Info) ?: it.message,
                        )
                    }
                }.onFailure { throwable ->
                    if (stateGeneration != generation) return@onFailure
                    _uiState.update {
                        it.copy(
                            isLoadingImages = false,
                            imagesError = throwable.toImageHostError(),
                            // The save itself did land even when the listing did not: half these
                            // hosts authenticate the two calls differently, and silence here would
                            // read as "the token was rejected".
                            message = announceMessage?.let(AccountMessage::Info) ?: it.message,
                        )
                    }
                }
        }
    }

    fun requestDelete(item: HostedImage) {
        if (_uiState.value.isConnectingNodeImage) return
        _uiState.update { it.copy(deleting = item) }
    }

    fun dismissDelete() = _uiState.update { it.copy(deleting = null) }

    fun confirmDelete() {
        if (_uiState.value.isConnectingNodeImage) return
        val target = _uiState.value.deleting ?: return
        val config = storedConfig
        val generation = stateGeneration
        viewModelScope.launch {
            _uiState.update { it.copy(deleting = null) }
            runCatchingExceptCancellation { repository.delete(target, config) }
                .onSuccess {
                    if (stateGeneration != generation) return@onSuccess
                    deletedAtSeq[target.id] = ++opSeq
                    _uiState.update { state ->
                        state.copy(
                            images = state.images.filterNot { it.id == target.id },
                            message = AccountMessage.Info(Res.string.imagehost_deleted),
                        )
                    }
                }.onFailure { throwable ->
                    if (stateGeneration != generation) return@onFailure
                    _uiState.update {
                        it.copy(message = AccountMessage.Info(throwable.toImageHostError().messageRes()))
                    }
                }
        }
    }

    fun consumeMessage() = _uiState.update { it.copy(message = null) }

    private suspend fun load(provider: ImageHostProvider) {
        connectJob?.cancel()
        connectJob = null
        val config = repository.config(provider).first()
        storedConfig = config
        customSecretsOrigin = customOriginFor(config)
        advanceGeneration()
        _uiState.update {
            it.copy(
                isLoading = false,
                provider = provider,
                siteUrlInput = config.siteUrl,
                // Blank, always: switching to a host shows whether it is connected, never with what.
                tokenInput = "",
                manualKeyExpanded = false,
                isConnectingNodeImage = false,
                connected = config.isConfigured,
                credentialMask = config.secret.mask(),
                custom = config.custom,
                problem = null,
                deleting = null,
                images = emptyList(),
                imagesError = null,
            )
        }
        refresh()
    }

    private fun advanceGeneration() {
        stateGeneration++
        deletedAtSeq.clear()
    }

    private fun customOriginFor(config: ImageHostConfig): String =
        if (
            config.provider == ImageHostProvider.CUSTOM &&
            (config.custom.headerValue.isNotBlank() || config.custom.formFields.isNotBlank()) &&
            config.siteUrl.hasImageHostOrigin()
        ) {
            config.siteUrl
        } else {
            ""
        }

    private class SessionChangedException : Exception()

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ImageHostViewModel(
                    repository = container.imageHostRepository,
                    sessionRepository = container.sessionRepository,
                    profileRepository = container.profileRepository,
                )
            }
        }
    }
}

data class ImageHostUiState(
    val isLoading: Boolean = true,
    val provider: ImageHostProvider = ImageHostProvider.DEFAULT,
    val supportsAutoConnect: Boolean = false,
    val isConnectingNodeImage: Boolean = false,
    val manualKeyExpanded: Boolean = false,
    val siteUrlInput: String = "",
    val tokenInput: String = "",
    /** Whether what is *stored* for this host is complete enough to upload with. */
    val connected: Boolean = false,
    /** `cfbe……ac3f`, or null when this host holds no secret. Never the credential itself. */
    val credentialMask: String? = null,
    val custom: CustomHostFields = CustomHostFields(),
    /** The six extra fields only 自定义图床 has; collapsed until asked for. */
    val customFieldsExpanded: Boolean = false,
    /** Set when a save was refused, and cleared by the next keystroke. */
    val problem: ConfigProblem? = null,
    val confirmingDisconnect: Boolean = false,
    val isLoadingImages: Boolean = false,
    val images: List<HostedImage> = emptyList(),
    val imagesError: ImageHostError? = null,
    val deleting: HostedImage? = null,
    val message: AccountMessage? = null,
) {
    val totalBytes: Long get() = images.sumOf { it.sizeBytes }

    /**
     * The inputs as a configuration.
     *
     * [token] is passed in rather than read from [tokenInput] because the stored one is not on this
     * object — the screen must not be handed a live credential just so it can be validated.
     */
    internal fun toConfig(token: String) = ImageHostConfig(
        provider = provider,
        siteUrl = siteUrlInput,
        token = token,
        custom = custom,
    )
}

internal fun Throwable.toImageHostError(): ImageHostError =
    (this as? ImageHostException)?.error ?: ImageHostError.Network

/** Enough of the token to tell two of them apart, and far too little to use. */
private fun String.mask(): String? = when {
    isBlank() -> null
    length <= MASK_EDGE * 2 -> "*".repeat(length)
    else -> "${take(MASK_EDGE)}……${takeLast(MASK_EDGE)}"
}

private fun ImageHostConfig.matchesPersisted(persisted: ImageHostConfig): Boolean {
    if (persisted.token.trim() != token.trim()) return false
    if (persisted.siteUrl.normalizedSiteUrl() != siteUrl.normalizedSiteUrl()) return false
    if (provider != ImageHostProvider.CUSTOM) return true
    return persisted.custom.fileField.trim() == custom.fileField.trim() &&
        persisted.custom.headerName.trim() == custom.headerName.trim() &&
        persisted.custom.headerValue.trim() == custom.headerValue.trim() &&
        persisted.custom.formFields.trim() == custom.formFields.trim() &&
        persisted.custom.urlPath.trim() == custom.urlPath.trim() &&
        persisted.custom.urlPrefix.trim() == custom.urlPrefix.trim()
}

private fun ImageHostConfig.sameHostConnection(other: ImageHostConfig): Boolean {
    if (provider != other.provider) return false
    if (siteUrl.normalizedSiteUrl() != other.siteUrl.normalizedSiteUrl()) return false
    if (token.trim() != other.token.trim()) return false
    if (provider != ImageHostProvider.CUSTOM) return true
    return custom.headerName.trim() == other.custom.headerName.trim() &&
        custom.headerValue.trim() == other.custom.headerValue.trim() &&
        custom.formFields.trim() == other.custom.formFields.trim()
}

private const val MASK_EDGE = 4
