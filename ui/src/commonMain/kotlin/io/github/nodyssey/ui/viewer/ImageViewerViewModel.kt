package io.github.nodyssey.ui.viewer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One completed gallery write with a unique [id], even when consecutive outcomes match. */
@Immutable
data class ImageSaveEvent(
    val id: Long,
    val outcome: SaveOutcome,
)

/**
 * Owns the gallery-save side effect so it outlives the composition: launched from the screen's own
 * scope, a rotation mid-write cancelled the download and dropped the outcome the user was owed.
 *
 * Unshown outcomes stay in a [StateFlow] queue until the viewer actually begins presenting them.
 * Unlike a `Channel` consumed before gating on a closing sheet or an active undo snackbar, a
 * viewer recreation while waiting keeps the pending outcome intact, while consuming on display
 * start ensures an already-shown notice is never replayed after a later rotation.
 */
class ImageViewerViewModel(
    private val saver: ImageGallerySaver,
) : ViewModel() {

    private var nextRequestSequence = 0L
    private var nextEventId = 0L
    private var latestFailureRequest = 0L

    private val _savingUrls = MutableStateFlow<Set<String>>(emptySet())

    /** URLs currently being written to the gallery, used to disable duplicate taps and show progress. */
    val savingUrls: StateFlow<Set<String>> = _savingUrls.asStateFlow()

    private val _saveEvents = MutableStateFlow<List<ImageSaveEvent>>(emptyList())

    /** Pending completed writes waiting to be presented by the viewer screen. */
    val saveEvents: StateFlow<List<ImageSaveEvent>> = _saveEvents.asStateFlow()

    fun save(url: String) {
        val previous = _savingUrls.getAndUpdate { it + url }
        if (url in previous) return
        val requestSequence = ++nextRequestSequence
        viewModelScope.launch {
            try {
                val outcome = saver.save(url)
                if (outcome != SaveOutcome.SAVED) {
                    latestFailureRequest = maxOf(latestFailureRequest, requestSequence)
                } else if (requestSequence < latestFailureRequest) {
                    // An older write finished successfully after a newer write already failed;
                    // drop the stale success so it cannot overwrite the newer failure notice.
                    return@launch
                }
                val event = ImageSaveEvent(id = ++nextEventId, outcome = outcome)
                _saveEvents.update { it + event }
            } finally {
                _savingUrls.update { it - url }
            }
        }
    }

    /** Marks all pending save outcomes up through [id] as shown. */
    fun consumeSaveEventsThrough(id: Long) {
        _saveEvents.update { events -> events.filter { it.id > id } }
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
