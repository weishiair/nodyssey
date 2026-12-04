package io.github.nodyssey.ui.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the gallery-save side effect so it outlives the composition: launched from the screen's own
 * scope, a rotation mid-write cancelled the download and dropped the outcome the user was owed.
 *
 * Results flow through a buffered [Channel] rather than a nullable `StateFlow` so consecutive
 * identical outcomes are preserved, a completion during a rotation gap is delivered on re-attach,
 * and an already-displayed notice is never replayed after a configuration change.
 */
class ImageViewerViewModel(
    private val saver: ImageGallerySaver,
) : ViewModel() {

    private val _savingUrls = MutableStateFlow<Set<String>>(emptySet())

    /** URLs currently being written to the gallery, used to disable duplicate taps and show progress. */
    val savingUrls: StateFlow<Set<String>> = _savingUrls.asStateFlow()

    private val _saveEvents = Channel<SaveOutcome>(Channel.BUFFERED)

    /** One-shot outcomes of completed gallery writes, consumed once by the viewer screen. */
    val saveEvents: Flow<SaveOutcome> = _saveEvents.receiveAsFlow()

    fun save(url: String) {
        val previous = _savingUrls.getAndUpdate { it + url }
        if (url in previous) return
        viewModelScope.launch {
            try {
                _saveEvents.trySend(saver.save(url))
            } finally {
                _savingUrls.update { it - url }
            }
        }
    }

    companion object {
        /*
         * Takes the saver as a parameter instead of reading APPLICATION_KEY from CreationExtras:
         * Navigation 3's ViewModelStoreNavEntryDecorator does not supply that key, so the lookup
         * crashed on every open. It was the Android context that used to arrive this way; since step
         * D1 the thing that needs one is `rememberImageGallerySaver`, and the route reads it.
         */
        fun factory(saver: ImageGallerySaver): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { ImageViewerViewModel(saver) }
            }
    }
}
