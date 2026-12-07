package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import io.github.nodyssey.core.NodeSeekSite

/**
 * Whether 识别剪贴板中的帖子 exists on this platform — and so whether 设置 shows its switch.
 *
 * Android and iOS. On iOS, `NativeShell` checks the item's types, `changeCount`, and `detectPatterns`
 * for a web link before reading `UIPasteboard`. Non-link text and own copies do not request paste
 * permission; reading an external link still can. The desktop build has nowhere worth the read.
 */
internal expect val clipboardPostPromptSupported: Boolean

/**
 * Reads the clipboard's text, but only when it holds something this reader has not looked at yet.
 *
 * Null when there is nothing new: the same clip as last time, a clip this app wrote itself, or one
 * that is not text. Called on Android when the window gains focus, which on Android 10+ is the only
 * time an app other than the keyboard is allowed to read the clipboard at all. Returns null on
 * platforms that either do not support clipboard prompting or perform an async pattern-gated read in
 * their platform shell instead (see `IosClipboardPostReader`).
 */
@Composable
internal expect fun rememberNewClipboardText(): () -> String?

/** A thread link found on the clipboard, in the one spelling the app stores and opens. */
internal data class ClipboardPost(val url: String, val postId: Long, val page: Int, val floor: String? = null)

/**
 * The thread worth offering for [text], or null when there is none.
 *
 * Only this site's own thread links count — anything else on the clipboard is somebody else's
 * business, and a space or a notification link is not something a reader copies meaning to come
 * back and read. [lastOffered] is the link the prompt last asked about, in [ClipboardPost.url]'s
 * spelling: asking twice about one link is how a helpful prompt becomes one the reader switches off.
 * The canonical form keeps the floor and normalizes spellings such as
 * `http://nodeseek.com/post-1-1#03` and `https://www.nodeseek.com/post-1-1#3`.
 */
internal fun clipboardPostToOffer(text: String?, lastOffered: String?): ClipboardPost? {
    val candidate = text?.take(MAX_CLIPBOARD_SCAN_LENGTH) ?: return null
    val url = WEB_URL.find(candidate)?.value?.trimEnd(*TRAILING_PUNCTUATION) ?: return null
    val route = NodeSeekSite.parseInternalRoute(url) as? NodeSeekSite.InternalRoute.Post ?: return null
    val canonical = NodeSeekSite.BASE_URL + NodeSeekSite.postPath(route.postId, route.page) + route.floor.orEmpty()
    if (canonical == lastOffered) return null
    return ClipboardPost(url = canonical, postId = route.postId, page = route.page, floor = route.floor)
}

/** A link pasted mid-sentence still counts; a clipboard holding a whole article is not scanned to its end. */
private const val MAX_CLIPBOARD_SCAN_LENGTH = 2_000

/** Ends at whitespace, at markup, or at the full-width comma, full stop or closing brackets of a Chinese sentence. */
private val WEB_URL = Regex("https?://[^\\s<>\"'\uFF0C\u3002\uFF09\u3011]+", RegexOption.IGNORE_CASE)

/** What a sentence leaves stuck to the end of a link it quotes. */
private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ')', ']', '!', '?', ';', ':')
