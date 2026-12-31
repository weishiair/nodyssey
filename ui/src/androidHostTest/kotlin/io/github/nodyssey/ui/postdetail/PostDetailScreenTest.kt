package io.github.nodyssey.ui.postdetail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.size.Size
import io.github.nodyssey.ThreadPreview
import io.github.nodyssey.data.DailyQuota
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.data.settings.PostReplyStyle
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.PostReactions
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.ui.assets.CommentRewardsViewModel
import io.github.nodyssey.ui.assets.LocalCommentRewards
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.image.ImagesDeferredException
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit

/** Screen-level tests for the thread view, including the offline-first error behaviour. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The design targets a 360×800dp compact phone; Robolectric's default window is far
// shorter than any real device and would fail screens that fit fine in the hand.
@Config(qualifiers = "w360dp-h800dp")
class PostDetailScreenTest(private val frostedGlass: Boolean) {
    @get:Rule
    val composeRule = createComposeRule()

    private fun content(
        text: String,
        author: String = "tester",
        /** Null is a page that never carried the tallies, which is what disables the three marks. */
        reactions: PostReactions? = null,
        floor: String? = null,
        blocked: Boolean = false,
    ) = PostContent(
        commentId = text.hashCode().toLong(),
        floor = floor,
        authorName = author,
        authorUid = 1,
        avatarUrl = null,
        isOriginalPoster = false,
        badges = emptyList(),
        createdAtText = "1分钟前",
        createdAtTitle = null,
        categoryTitle = null,
        nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text(text)))),
        reactions = reactions,
        isBlocked = blocked,
    )

    private fun setScreen(
        state: PostDetailUiState,
        onRetry: () -> Unit = {},
        onBack: () -> Unit = {},
        onLinkClick: (String) -> Unit = {},
        onSignIn: () -> Unit = {},
        onReact: (Long, ReactionAction) -> Unit = { _, _ -> },
        onLoadPage: (Int) -> Unit = {},
        onCollect: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onLoadPrevious: () -> Unit = {},
        onJumpToFloor: (String) -> Unit = {},
        onToggleNestedReplies: (() -> Unit)? = null,
        onSelectNestedReplyMode: ((NestedReplyMode) -> Unit)? = null,
        onToggleTreeBranchCollapsed: (Int) -> Unit = {},
        onPeekQuote: ((InlineNode.QuoteRef, Int, String?) -> Unit)? = null,
        onJumpFromQuotePeek: () -> Unit = {},
        onOpenConversation: (Int, Int?) -> Unit = { _, _ -> },
        onScanConversationPages: () -> Unit = {},
        onReturnToOrigin: () -> Unit = {},
        onReadingPositionChange: (Int, String?) -> Unit = { _, _ -> },
        onVisibleAuthorsChange: (Set<Long>) -> Unit = {},
        frostedGlass: Boolean = this.frostedGlass,
    ) {
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = onBack,
                    onOpenBrowser = {},
                    onLinkClick = onLinkClick,
                    onImageClick = {},
                    onRetry = onRetry,
                    onLoadMore = onLoadMore,
                    onLoadPage = onLoadPage,
                    onLoadPrevious = onLoadPrevious,
                    onJumpToFloor = onJumpToFloor,
                    onToggleNestedReplies = onToggleNestedReplies,
                    onSelectNestedReplyMode = onSelectNestedReplyMode,
                    onToggleTreeBranchCollapsed = onToggleTreeBranchCollapsed,
                    onPeekQuote = onPeekQuote,
                    onJumpFromQuotePeek = onJumpFromQuotePeek,
                    onOpenConversation = onOpenConversation,
                    onScanConversationPages = onScanConversationPages,
                    onReturnToOrigin = onReturnToOrigin,
                    onReadingPositionChange = onReadingPositionChange,
                    onVisibleAuthorsChange = onVisibleAuthorsChange,
                    onSignIn = onSignIn,
                    onVerify = {},
                    onReact = onReact,
                    onCollect = onCollect,
                )
            }
        }
    }

    @Test
    fun `a reply toast leaves the thread reading area intact`() = checkReplyToast(sheet = null)

    @Test
    fun `a nested reply shows one toast inside the sheet without reducing its reading area`() =
        checkReplyToast(sheet = ConversationSheetState(rootFloor = 1))

    private fun checkReplyToast(sheet: ConversationSheetState?) {
        val settings = MutableStateFlow(UserSettings(commentRewardsDisplayMode = CommentRewardsDisplayMode.OFF))
        val state = jumpedState(floors = (1..10).toList(), page = 1).copy(conversationSheet = sheet)
        lateinit var rewards: CommentRewardsViewModel
        composeRule.setContent {
            rewards = viewModel {
                CommentRewardsViewModel(MutableStateFlow(SessionState(isSignedIn = true)), AppClock { 0L }, settings) {
                    DailyQuota(14, 20)
                }
            }
            CompositionLocalProvider(LocalCommentRewards provides rewards) {
                PlazaTheme(frostedGlass = frostedGlass) {
                    PostDetailScreen(
                        state = state,
                        postUrl = "https://www.nodeseek.com/post-1-1",
                        onBack = {},
                        onOpenBrowser = {},
                        onImageClick = {},
                        onRetry = {},
                        onLoadMore = {},
                        onVerify = {},
                    )
                }
            }
        }
        val list = composeRule.onAllNodes(hasScrollToIndexAction()).onLast()

        // LazyColumn reports the viewport with its content padding subtracted.
        fun readingHeight(): Float {
            val length = mutableListOf<Float>()
            list.performSemanticsAction(SemanticsActions.GetScrollViewportLength) { it(length) }
            return length.single()
        }

        val height = readingHeight()
        val toast = composeRule.onNodeWithText("还可领", substring = true)
        composeRule.runOnIdle { settings.value = UserSettings() }
        toast.assertDoesNotExist()
        assertEquals(height, readingHeight(), 0.5f)
        composeRule.runOnIdle { rewards.published() }
        val notice = toast.assertIsDisplayed().fetchSemanticsNode()
        val reader = list.fetchSemanticsNode()
        assertSame(reader.root, notice.root)
        assertTrue(notice.boundsInRoot.bottom < reader.boundsInRoot.center.y)
        assertEquals(height, readingHeight(), 0.5f)
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        toast.assertDoesNotExist()
    }

    /** What a feed row hands over, and what the thread then draws before the network answers. */
    private fun rowPreview() =
        ThreadPreview(
            title = "a thread title",
            authorName = "op",
            categoryTitle = "技术",
            categorySlug = "tech",
        )

    /** The sheet and dialog both leave composition before the clipboard write may finish. */
    @Test
    fun `copying the whole title survives closing its selection dialog`() {
        val title = "【出】出一台 OVH KS-2/KS2 8T HDD GRA机房 10G大盘鸡"
        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("previous", "previous clipboard value"))
        setScreen(PostDetailUiState(title = title, body = content("a different body")))

        composeRule.onNodeWithContentDescription("楼层操作").performClick()
        composeRule.onNodeWithText("选择并复制标题").performClick()
        composeRule.onNodeWithText("复制全部").performClick()
        composeRule.waitForIdle()

        assertEquals(title, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Test
    fun `segmented long opening post offers full-body selection dialog covering all segments`() {
        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("previous", "previous clipboard value"))
        val inlines = buildList {
            for (i in 1..120) {
                add(InlineNode.Text("segment-line-$i"))
                if (i < 120) add(InlineNode.LineBreak)
            }
        }
        val longBody = content("ignored").copy(nodes = listOf(RichNode.Paragraph(inlines)))
        val expectedFullBody = longBody.nodes.copyableText()
        setScreen(PostDetailUiState(title = "long thread title", body = longBody))

        composeRule.onNodeWithText("long thread title").performTouchInput { longClick(center) }
        composeRule.onNodeWithText("选择并复制正文").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("选择正文").assertIsDisplayed()
        composeRule.onNodeWithText(expectedFullBody).assertIsDisplayed()
        composeRule.onNodeWithText("复制全部").performClick()
        composeRule.waitForIdle()

        assertEquals(expectedFullBody, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Test
    fun `short unsegmented opening post does not add redundant full-body selection action`() {
        setScreen(PostDetailUiState(title = "short thread title", body = content("short body")))

        composeRule.onNodeWithContentDescription("楼层操作").performClick()
        composeRule.onNodeWithText("选择并复制标题").assertIsDisplayed()
        composeRule.onAllNodesWithText("选择并复制正文").assertCountEquals(0)
    }

    @Test
    fun `jumping to a loaded floor scrolls locally without requesting its server page`() {
        val requested = mutableListOf<String>()
        var position: Pair<Int, String?>? = null
        setScreen(
            // Leave replies below the target so the end-of-list scroll limit cannot clamp it.
            jumpedState(floors = (121..140).toList()),
            onJumpToFloor = { requested += it },
            onReadingPositionChange = { page, floor -> position = page to floor },
        )
        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("127")
        composeRule.onNodeWithText("前往").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("floor 127").assertIsDisplayed()
        assertEquals(13 to "#127", position)
        assertEquals(emptyList<String>(), requested)
    }

    @Test
    fun `jumping to the original page skips the featured copy of the same floor`() {
        val thread = jumpedState(floors = (1..20).toList(), page = 1, pendingScroll = PendingScroll(2, "#12"))
        val original = thread.comments[11]
        val featured = content("featured copy", floor = "#12").copy(commentId = original.commentId, isHot = true)
        var position: Pair<Int, String?>? = null
        setScreen(
            thread.copy(
                comments = listOf(featured) + thread.comments,
                commentPages = List(11) { 1 } + List(10) { 2 },
                lastLoadedPage = 2,
            ),
            onReadingPositionChange = { page, floor -> position = page to floor },
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("floor 12").assertIsDisplayed()
        assertEquals(2 to "#12", position)
    }

    /** 到最新 must wait for the requested page and land at its foot, not its first floor. */
    @Test
    fun `latest waits for the last page before scrolling to its final floor`() {
        var state by mutableStateOf(jumpedState())
        val requests = mutableListOf<Int>()
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-13",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPage = { requests += it },
                    onVerify = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        assertEquals(listOf(40), requests)
        state = jumpedState(floors = (391..400).toList(), page = 40).copy(hasNextPage = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("floor 400").assertIsDisplayed()
    }

    @Test
    fun `the reading scrollbar spans the loaded replies across server page boundaries`() {
        var position: Pair<Int, String?>? = null
        val requested = mutableListOf<Int>()
        setScreen(
            jumpedState(floors = (111..140).toList(), page = 12).copy(
                commentPages = List(10) { 12 } + List(10) { 13 } + List(10) { 14 },
                lastLoadedPage = 14,
            ),
            onLoadPage = { requested += it },
            onReadingPositionChange = { page, floor -> position = page to floor },
        )
        val list = composeRule.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(12)
        readingScrollbar().performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        composeRule.waitForIdle()
        assertEquals(14, position?.first)
        composeRule.onNodeWithText("floor 140").assertIsDisplayed()

        list.performScrollToIndex(22)
        readingScrollbar().performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("floor 111").assertIsDisplayed()
        assertEquals(12, position?.first)
        assertEquals(emptyList<Int>(), requested)
    }

    @Test
    fun `dragging the scrollbar to the loaded bottom waits for release before loading more`() {
        dragScrollbarToLoadedBottom(frostedGlass = frostedGlass)
    }

    private fun dragScrollbarToLoadedBottom(frostedGlass: Boolean) {
        var requests = 0
        setScreen(jumpedState(floors = (121..140).toList()), onLoadMore = { requests++ }, frostedGlass = frostedGlass)
        composeRule.waitForIdle()
        assertEquals(0, requests)
        val scrollbar = readingScrollbar()
        scrollbar.performTouchInput {
            down(Offset(centerX, top + 10f))
            moveTo(Offset(centerX, bottom - 1f), delayMillis = 100)
        }
        composeRule.runOnIdle { assertEquals(0, requests) }
        scrollbar.performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, requests)
    }

    private fun readingScrollbar() = composeRule.onNode(
        SemanticsMatcher("loaded-reply scrollbar") {
            it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.range == 0f..1f
        },
    )

    @Test
    fun `quote source names its author and routes to an unloaded original floor`() {
        var requested: String? = null
        val reply = content("reply", floor = "#121").copy(
            nodes = listOf(
                RichNode.Quote(
                    listOf(
                        RichNode.Paragraph(
                            listOf(
                                InlineNode.QuoteRef("轻舟", "#8", "/post-1-1#8"),
                                InlineNode.Text("quoted text"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        setScreen(jumpedState().copy(comments = listOf(reply), commentPages = listOf(13)), onJumpToFloor = { requested = it })
        composeRule.onNodeWithText("轻舟 · 8楼").assertIsDisplayed().performClick()
        assertEquals("#8", requested)
    }

    /** Renders a thread opened from a feed row, still loading. */
    private fun setThreadArriving(): MutableState<PostDetailUiState> {
        val preview = rowPreview()
        val state =
            mutableStateOf(
                PostDetailUiState(title = preview.title, preview = preview, isLoading = true),
            )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state.value,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                )
            }
        }
        return state
    }

    /** The fetch answering: the same thread, now with its opening post. */
    private fun MutableState<PostDetailUiState>.land() {
        value =
            value.copy(
                isLoading = false,
                body = content("the opening post", author = "op").copy(categoryTitle = "技术"),
            )
        composeRule.waitForIdle()
    }

    /**
     * Unmerged throughout: once the thread arrives the author row becomes clickable and merges its
     * avatar and name into one node, so the merged tree would answer about the block in one state
     * and the bare text in the other, and compare two different things.
     */
    private fun nodeWithText(text: String) =
        composeRule.onNodeWithText(text, useUnmergedTree = true)

    /** The title, the board tag, the author's name, and the letter the avatar falls back to. */
    private val travellers = listOf("a thread title", "技术", "op", "O")

    /**
     * The thread arriving must not replace the nodes the shared elements are landing on.
     *
     * This is the whole cause of a bug worth naming, because the symptom pointed elsewhere: with the
     * loading state and the thread in two different subtrees, the four travelling things were
     * disposed and re-composed the moment the fetch answered. Nothing about that is visible as a
     * "rebuild" — what the reader saw was the avatar arriving, settling, and then flying a second
     * time, sometimes up from below, because the shared-element machinery reads a new node under an
     * old key as a fresh transition and animates it from wherever it was first measured.
     *
     * Semantics ids are the cheapest way to state "same node". They change when a node is composed
     * again; they survive a modifier being added, which is what happens here when the author row
     * becomes clickable.
     */
    @Test
    fun `the thread arriving does not replace the nodes that flew in`() {
        val state = setThreadArriving()
        val before = travellers.associateWith { nodeWithText(it).fetchSemanticsNode().id }

        state.land()

        travellers.forEach {
            assertEquals(
                "$it was composed again when the thread arrived, so it flies a second time",
                before[it],
                nodeWithText(it).fetchSemanticsNode().id,
            )
        }
    }

    @Test
    fun `hiding signatures keeps the post and reply readable in every layout`() {
        val thread = PostDetailUiState(
            title = "t",
            body = content("opening post").copy(signatureNodes = content("author signature").nodes),
            comments = listOf(content("reply body", floor = "#1").copy(signatureNodes = content("reply signature").nodes)),
        )
        var style by mutableStateOf(PostReplyStyle.CARDS)
        var hidden by mutableStateOf(false)
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                CompositionLocalProvider(LocalHideUserSignatures provides hidden) {
                    PostDetailScreen(
                        state = thread.copy(postReplyStyle = style),
                        postUrl = "https://www.nodeseek.com/post-1-1",
                        onBack = {},
                        onOpenBrowser = {},
                        onImageClick = {},
                        onRetry = {},
                        onLoadMore = {},
                        onVerify = {},
                    )
                }
            }
        }

        for (layout in PostReplyStyle.entries) {
            composeRule.runOnIdle { style = layout }
            nodeWithText("author signature").assertIsDisplayed()
            nodeWithText("reply signature").assertIsDisplayed()

            composeRule.runOnIdle { hidden = true }
            nodeWithText("author signature").assertDoesNotExist()
            nodeWithText("reply signature").assertDoesNotExist()
            nodeWithText("opening post").assertIsDisplayed()
            nodeWithText("reply body").assertIsDisplayed()

            composeRule.runOnIdle { hidden = false }
            nodeWithText("author signature").assertIsDisplayed()
            nodeWithText("reply signature").assertIsDisplayed()
        }
    }

    /**
     * The floor is kept and collapsed, not dropped. A reply quoting #2 has to still find a #2 there,
     * and the reader has to be able to see what was hidden without turning blocking off for the app.
     */
    @Test
    fun `collapses a blocked floor into a row that can be opened`() {
        setScreen(
            PostDetailUiState(
                title = "t",
                body = content("the opening post", author = "op"),
                comments =
                listOf(
                    content("blocked reply", floor = "#1", blocked = true),
                    content("ordinary reply", floor = "#2"),
                ),
            ),
        )

        composeRule.onAllNodesWithText("blocked reply").assertCountEquals(0)
        composeRule.onNodeWithText("ordinary reply").assertIsDisplayed()
        composeRule.onNodeWithText("#1 · 已屏蔽用户的评论").assertIsDisplayed()

        composeRule.onNodeWithText("显示").performClick()

        composeRule.onNodeWithText("blocked reply").assertIsDisplayed()
    }

    /** 临时显示被屏蔽内容 opens every floor at once, without touching the network. */
    @Test
    fun `the reveal switch draws blocked floors as ordinary ones`() {
        setScreen(
            PostDetailUiState(
                title = "t",
                body = content("the opening post", author = "op"),
                comments = listOf(content("blocked reply", floor = "#1", blocked = true)),
                showBlockedContent = true,
            ),
        )

        composeRule.onNodeWithText("blocked reply").assertIsDisplayed()
        composeRule.onAllNodesWithText("已屏蔽用户的评论").assertCountEquals(0)
    }

    private fun signedInState(reactions: PostReactions? = PostReactions()) =
        PostDetailUiState(
            title = "t",
            body = content("body", author = "op", reactions = reactions),
            isSignedIn = true,
        )

    /** Confirming is what sends it; dismissing must not. */
    @Test
    fun `confirming the dialog spends the chicken leg`() {
        val sent = mutableListOf<ReactionAction>()
        setScreen(signedInState(), onReact = { _, action -> sent += action })

        composeRule.onNodeWithContentDescription("投喂鸡腿").performClick()
        composeRule.onNodeWithText("取消").performClick()
        assert(sent.isEmpty())

        composeRule.onNodeWithContentDescription("投喂鸡腿").performClick()
        composeRule.onNodeWithText("投喂").performClick()

        assert(sent == listOf(ReactionAction.ChickenLeg)) { "sent $sent" }
    }

    /** 点赞 is free and the site does not confirm it either — the tap is the whole interaction. */
    @Test
    fun `upvoting sends straight away without a dialog`() {
        val sent = mutableListOf<ReactionAction>()
        setScreen(signedInState(), onReact = { _, action -> sent += action })

        composeRule.onNodeWithContentDescription("点赞").performClick()

        assert(sent == listOf(ReactionAction.Upvote)) { "sent $sent" }
    }

    /** Signing in comes before the spend, not after the site has rejected it. */
    @Test
    fun `sends a signed-out reader to sign in instead of reacting`() {
        var signIn = 0
        val sent = mutableListOf<ReactionAction>()
        setScreen(
            PostDetailUiState(title = "t", body = content("body", reactions = PostReactions())),
            onSignIn = { signIn++ },
            onReact = { _, action -> sent += action },
        )

        composeRule.onNodeWithContentDescription("点赞").performClick()

        assert(signIn == 1) { "sign-in asked $signIn times" }
        assert(sent.isEmpty())
    }

    /** A mark already spent cannot be spent again — the site has no undo for any of the three. */
    @Test
    fun `an already spent mark is not clickable`() {
        val sent = mutableListOf<ReactionAction>()
        setScreen(
            signedInState(PostReactions(upvoteCount = 1, upvoted = true)),
            onReact = { _, action -> sent += action },
        )

        composeRule.onNodeWithContentDescription("点赞").performClick()

        assert(sent.isEmpty()) { "sent $sent" }
    }

    /**
     * Null is not false. No fetched page has said which way the toggle points, and a star drawn on a
     * guess is one tap away from silently un-collecting the thread.
     */
    @Test
    fun `no star at all while the collection state is unknown`() {
        setScreen(signedInState())

        composeRule.onAllNodesWithContentDescription("收藏").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("已收藏").assertCountEquals(0)
    }

    /** Same gate as the marks and the editor: the account comes before the action. */
    @Test
    fun `a signed-out reader is sent to sign in instead of collecting`() {
        var signIn = 0
        var collects = 0
        setScreen(
            PostDetailUiState(
                title = "t",
                body = content("body", author = "op", reactions = PostReactions()),
                collected = false,
                collectionCount = 6,
            ),
            onSignIn = { signIn++ },
            onCollect = { collects++ },
        )

        composeRule.onNodeWithContentDescription("收藏").performClick()

        assertEquals(1, signIn)
        assertEquals(0, collects)
    }

    @Test
    fun `collecting from the thread menu also requires sign in`() {
        var signIn = 0
        var collects = 0
        setScreen(
            PostDetailUiState(
                title = "t",
                body = content("body", author = "op", reactions = PostReactions()),
                collected = false,
            ),
            onSignIn = { signIn++ },
            onCollect = { collects++ },
        )

        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.onNodeWithText("收藏").performClick()

        assertEquals(1, signIn)
        assertEquals(0, collects)
    }

    @Test
    fun `an error with nothing cached takes over the screen`() {
        setScreen(PostDetailUiState(body = null, error = SiteError.Cloudflare("https://www.nodeseek.com/page-2")))

        composeRule.onNodeWithText("需要确认一下你不是机器人").assertIsDisplayed()
        composeRule.onNodeWithText("去验证").assertIsDisplayed()
    }

    @Test
    fun `a guest can sign in from a restricted thread opened without a feed preview`() {
        var signIns = 0
        setScreen(
            PostDetailUiState(error = SiteError.LoginRequired),
            onSignIn = { signIns++ },
        )

        composeRule.onNodeWithText("登录").performClick()
        assertEquals(1, signIns)
    }

    /**
     * The 等级不足 wall names the level and offers the way out — and offers *neither* 登录 nor 重试,
     * which is the whole reason it is not [SiteError.LoginRequired]: the reader is signed in already
     * and nothing on this screen raises a level.
     */
    @Test
    fun `a level wall names the level and only offers the way back`() {
        var backs = 0
        setScreen(
            PostDetailUiState(body = null, error = SiteError.LevelRequired(requiredLevel = 5)),
            onBack = { backs++ },
        )

        composeRule.onNodeWithText("这帖要 Lv5 才能看").assertIsDisplayed()
        composeRule.onNodeWithText("登录").assertDoesNotExist()
        composeRule.onNodeWithText("重试").assertDoesNotExist()

        composeRule.onNodeWithText("返回").performClick()

        assertEquals(1, backs)
    }

    @Test
    fun `retrying from the error state is reported`() {
        var retried = false
        setScreen(
            PostDetailUiState(body = null, error = SiteError.Network),
            onRetry = { retried = true },
        )

        composeRule.onNodeWithText("重试").performClick()

        assert(retried)
    }

    /**
     * The behaviour that makes a flaky connection tolerable: a failed refresh reports the failure but
     * leaves the cached thread readable underneath it.
     */
    @Test
    fun `a failed refresh over cached content keeps the thread readable`() {
        setScreen(
            PostDetailUiState(
                title = "cached thread",
                body = content("cached body"),
                comments = listOf(content("cached reply")),
                error = SiteError.Network,
            ),
        )

        composeRule.onNodeWithText("cached body").assertIsDisplayed()
        composeRule.onNodeWithText("cached reply").assertIsDisplayed()
        composeRule.onNodeWithText("网络开小差了").assertDoesNotExist()
    }

    @Test
    fun `a later page never repeats the cached opening post above its replies`() {
        setScreen(jumpedState())

        composeRule.onNodeWithText("the opening post").assertDoesNotExist()
        composeRule.onNodeWithText("floor 121").assertIsDisplayed()
    }

    @Test
    fun `a cached opening post can be reached from a later page`() {
        var requested: String? = null
        setScreen(jumpedState(), onJumpToFloor = { requested = it })
        composeRule.onNodeWithText("查看正文").performClick()
        assertEquals("#0", requested)
    }

    @Test
    fun `a floor jump without a cached body records the actual target floor`() {
        var position: Pair<Int, String?>? = null
        setScreen(
            jumpedState(body = null, pendingScroll = PendingScroll(page = 13, floor = "#124")),
            onReadingPositionChange = { page, floor -> position = page to floor },
        )

        composeRule.onNodeWithText("floor 124").assertIsDisplayed()
        assertEquals(13 to "#124", position)
    }

    @Test
    fun `scrolling back towards the start requests the preceding page without doing so on open`() {
        var requests = 0
        var state by mutableStateOf(jumpedState())
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-13",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPrevious = {
                        requests++
                        state = state.copy(isPrepending = true)
                    },
                    onVerify = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, requests)

        val list = composeRule.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(5)
        // The glass list also extends under the app bar; start on the visible content.
        list.performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.8f) }
        composeRule.waitForIdle()

        assertEquals(1, requests)
    }

    /** This compares the scroll anchor, not the layout: the same floor must not jump after insertion. */
    @Test
    fun `prepending while the header is visible keeps the current reply at its reading position`() =
        assertHeaderPrependKeepsReply(page = 13, firstFloor = 121)

    @Test
    fun `joining page one does not move the reader onto the opening post`() =
        assertHeaderPrependKeepsReply(page = 2, firstFloor = 11)

    @Test
    fun `joining page one with a heavily segmented opening post after scrolling past the header keeps the reply anchored`() {
        val longBodyInlines = buildList {
            for (i in 1..4000) {
                add(InlineNode.Text("opening-line-$i"))
                if (i < 4000) add(InlineNode.LineBreak)
            }
        }
        val longBody = content("the opening post").copy(nodes = listOf(RichNode.Paragraph(longBodyInlines)))
        var state by mutableStateOf(
            jumpedState(page = 2, floors = (11..20).toList()).copy(body = longBody),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-2",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPrevious = { state = state.copy(isPrepending = true) },
                    onVerify = {},
                )
            }
        }
        // Scroll past the header so firstVisibleItemIndex >= headerItemCount, then scroll gently
        // backward within the reply stream to trigger loadPrevious while the header stays off-screen.
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput {
            swipeUp(startY = bottom * 0.75f, endY = bottom * 0.45f)
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput {
            swipeDown(startY = bottom * 0.45f, endY = bottom * 0.52f)
        }
        composeRule.runOnIdle { assertEquals(true, state.isPrepending) }
        val anchorFloor = if (composeRule.onAllNodesWithText("floor 12").fetchSemanticsNodes().isNotEmpty()) {
            "floor 12"
        } else {
            "floor 13"
        }
        val before = composeRule.onNodeWithText(anchorFloor).fetchSemanticsNode().positionInRoot.y
        composeRule.runOnIdle {
            state = state.copy(
                isPrepending = false,
                firstLoadedPage = 1,
                comments = (1..10).map { content("floor $it", floor = "#$it") } + state.comments,
                commentPages = List(10) { 1 } + state.commentPages,
            )
        }
        composeRule.waitForIdle()

        val after = composeRule.onNodeWithText(anchorFloor).fetchSemanticsNode().positionInRoot.y
        assertEquals("$anchorFloor jumped into the segmented opening post on page-1 prepend", before, after, 1f)
        composeRule.onNodeWithText("opening-line-1").assertDoesNotExist()
    }

    private fun assertHeaderPrependKeepsReply(page: Int, firstFloor: Int) {
        var state by mutableStateOf(jumpedState(page = page, floors = (firstFloor until firstFloor + 10).toList()))
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-13",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPrevious = { state = state.copy(isPrepending = true) },
                    onVerify = {},
                )
            }
        }
        val before = composeRule.onNodeWithText("floor $firstFloor").fetchSemanticsNode().positionInRoot.y
        composeRule.onNodeWithText("floor $firstFloor").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 320f)
        }
        composeRule.runOnIdle { assertEquals(true, state.isPrepending) }
        composeRule.runOnIdle {
            state = state.copy(
                isPrepending = false,
                firstLoadedPage = page - 1,
                comments = (firstFloor - 10 until firstFloor).map { content("floor $it", floor = "#$it") } + state.comments,
                commentPages = List(10) { page - 1 } + state.commentPages,
            )
        }
        composeRule.waitForIdle()

        val after = composeRule.onNodeWithText("floor $firstFloor").fetchSemanticsNode().positionInRoot.y
        assertEquals("the reply moved when the preceding page arrived", before, after, 1f)
        composeRule.onNodeWithText("the opening post").assertDoesNotExist()
    }

    @Test
    fun `a pending jump to a deleted floor lands on the next surviving reply`() {
        setScreen(jumpedState(floors = listOf(121, 123) + (129..140), pendingScroll = PendingScroll(page = 13, floor = "#124")))
        composeRule.onNodeWithText("floor 129").assertIsDisplayed()
        composeRule.onNodeWithText("floor 121").assertDoesNotExist()
    }

    @Test
    fun `returning to floor zero lands on the opening post instead of the first reply`() {
        setScreen(jumpedState(page = 1, floors = (1..10).toList(), pendingScroll = PendingScroll(page = 1, floor = "#0")))
        composeRule.onNodeWithText("the opening post").assertIsDisplayed()
    }

    /**
     * The last leg of a notification: the page it named has arrived, and the floor on it has to be
     * the thing the reader is looking at rather than the top of the page.
     */
    @Test
    fun `a pending scroll lands on its floor once the page holding it is loaded`() {
        setScreen(jumpedState(pendingScroll = PendingScroll(page = 13, floor = "#127")))

        composeRule.onNodeWithText("floor 127").assertIsDisplayed()
        // The opening post sits above the whole page and must have scrolled off with it.
        composeRule.onNodeWithText("the opening post").assertDoesNotExist()
    }

    @Test
    fun `a same-page notification waits for the refreshed replies before consuming its jump`() {
        var state by mutableStateOf(
            jumpedState(page = 1, floors = (1..6).toList(), pendingScroll = PendingScroll(page = 1, floor = "#7"))
                .copy(isLoading = true),
        )
        var handled = 0
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onScrollHandled = {
                        handled++
                        state = state.copy(pendingScroll = null)
                    },
                    onVerify = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(0, handled) }

        // Same page and same number of rows: only the refreshed floor and loading gate change.
        state = state.copy(comments = (1..5).plus(7).map { content("floor $it", floor = "#$it") })
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(0, handled) }
        state = state.copy(isLoading = false)

        composeRule.onNodeWithText("floor 7").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1, handled) }
    }

    /** A page jump with no floor named lands on the page's first floor, not back on the opening post. */
    @Test
    fun `a pending scroll to a page lands on that page's first floor`() {
        setScreen(jumpedState(pendingScroll = PendingScroll(page = 13)))

        composeRule.onNodeWithText("floor 121").assertIsDisplayed()
        composeRule.onNodeWithText("the opening post").assertDoesNotExist()
    }

    /**
     * Both pages hold ten floors, so nothing about the *size* of the list changes when one replaces
     * the other. Waiting on the comment count is what made a jump between two equal-length pages
     * arrive and then sit there without scrolling.
     */
    @Test
    fun `a jump between two pages of the same length still scrolls`() {
        var state by mutableStateOf(
            jumpedState(
                floors = (41..50).toList(),
                page = 5,
                pendingScroll = null,
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-5",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                )
            }
        }
        composeRule.onNodeWithText("floor 41").assertIsDisplayed()

        // The order the ViewModel produces: the request to scroll is set when the fetch returns, and
        // the page it asked for arrives afterwards, on Room's own emission.
        state = state.copy(pendingScroll = PendingScroll(page = 13, floor = "#127"))
        composeRule.waitForIdle()
        state = jumpedState(pendingScroll = PendingScroll(page = 13, floor = "#127"))

        composeRule.onNodeWithText("floor 127").assertIsDisplayed()
    }

    /**
     * A notification about a floor on page 1 — most of them, since most threads are one page long.
     *
     * The empty state a thread opens in already claims to hold page 1, so the request was answered
     * against a list with no floors in it: the screen scrolled to index 0, reported the scroll done,
     * and the floors arriving a moment later found nothing left asking to be scrolled to. The reader
     * was left at the top of the post, which is exactly where they would have landed without the
     * floor in the first place.
     */
    @Test
    fun `a pending scroll to a floor on page one waits for that page to arrive`() {
        // The ViewModel's own first emission: the request to scroll is set before anything has been
        // fetched, so the list is empty and its "loaded pages" are still the default 1..1.
        var state by mutableStateOf(
            PostDetailUiState(
                title = "a thread",
                pendingScroll = PendingScroll(page = 1, floor = "#7"),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    // What the ViewModel does with it, and what makes consuming the request against
                    // an empty list unrecoverable rather than merely early.
                    onScrollHandled = { state = state.copy(pendingScroll = null) },
                    onVerify = {},
                )
            }
        }
        composeRule.waitForIdle()

        state = state.copy(
            body = content("the opening post"),
            comments = (1..10).map { content("floor $it", floor = "#$it") },
            commentPages = List(10) { 1 },
            totalPages = 4,
            hasNextPage = true,
        )

        composeRule.onNodeWithText("floor 7").assertIsDisplayed()
    }

    /**
     * A notification about floor #127 opens page 13, and the site serves the opening post on page 1
     * alone — so a thread nobody had read before arrives with floors and no body. The page bar was
     * gated on that body, which left this read with no control that could go back for page 1.
     */
    @Test
    fun `a later-page read without a cached body can jump back to the opening post`() {
        var requested: String? = null
        setScreen(jumpedState(body = null), onJumpToFloor = { requested = it })
        composeRule.onNodeWithContentDescription("正在读第 121 楼，点击跳楼").performClick()
        composeRule.onAllNodesWithText("查看正文")[1].performClick()
        assertEquals("#0", requested)
    }

    /** A spent mark says so on its tile, and the tile no longer spends. */
    @Test
    fun `a spent mark's tile is marked and inert`() {
        val sent = mutableListOf<ReactionAction>()
        setScreen(
            signedInState(PostReactions(dislikeCount = 1, disliked = true)),
            onReact = { _, action -> sent += action },
        )

        composeRule.onNodeWithContentDescription("楼层操作").performClick()
        composeRule.onNodeWithText("已表态").assertIsDisplayed()
        composeRule.onNodeWithText("点踩").performClick()

        composeRule.onAllNodesWithText("是否反对该楼层？这将消耗你两个鸡腿，且不能撤销。").assertCountEquals(0)
        assert(sent.isEmpty()) { "sent $sent" }
    }

    /**
     * A long press on a floor's text selects it and nothing else; the panel answers the header.
     *
     * The card used to listen for the long press as a whole, and a selection's own long press does
     * not consume the pointer — so a press on the text started a selection and raised the panel over
     * it in the same gesture.
     */
    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `a long press on a floor's text does not open its panel`() {
        setScreen(
            PostDetailUiState(
                title = "t",
                body = content("the opening post", author = "op", reactions = PostReactions()),
                comments = listOf(content("a reply to hold", author = "nssk", floor = "#12", reactions = PostReactions())),
                isSignedIn = true,
            ),
        )

        composeRule.onNodeWithText("a reply to hold").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("复制正文").assertCountEquals(0)

        composeRule.onNodeWithText("12楼").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("回复 nssk").assertIsDisplayed()
    }

    @Test
    fun `author lookups follow actually visible reply keys instead of the entire loaded thread`() {
        val seen = mutableListOf<Set<Long>>()
        val state = jumpedState(floors = (121..160).toList()).let { thread ->
            thread.copy(comments = thread.comments.mapIndexed { index, reply -> reply.copy(authorUid = 1000L + index) })
        }
        setScreen(state, onVisibleAuthorsChange = { seen += it })
        composeRule.waitUntil(5_000) { seen.any { it.isNotEmpty() } }
        val first = seen.last { it.isNotEmpty() }
        org.junit.Assert.assertTrue(first.size < 40)
        org.junit.Assert.assertFalse(first.contains(1039))
        // Two header rows, then the last of forty replies.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(41)
        composeRule.waitUntil(5_000) { seen.lastOrNull()?.contains(1039) == true }
        org.junit.Assert.assertFalse(seen.last().contains(1000))
    }

    @Test
    fun `visible author keys survive a prepend and do not load collapsed blocked accounts`() {
        val before = jumpedState(floors = listOf(121, 122)).let { thread ->
            thread.copy(comments = thread.comments.mapIndexed { index, reply -> reply.copy(authorUid = 121L + index) })
        }
        val visibleKey = before.comments[1].commentId!!
        val after = before.copy(comments = listOf(content("earlier", floor = "#120").copy(authorUid = 99)) + before.comments)
        assertEquals(setOf(122L), after.visibleReplyAuthorUids(setOf(visibleKey)))
        val blocked = after.copy(comments = after.comments.map { it.copy(isBlocked = true) })
        assertEquals(emptySet<Long>(), blocked.visibleReplyAuthorUids(setOf(visibleKey)))
        assertEquals(setOf(122L), blocked.copy(showBlockedContent = true).visibleReplyAuthorUids(setOf(visibleKey)))
    }

    @Test
    fun `tapping a quote ref opens quote peek when wired and jumping exposes the return pill`() {
        var peeked: Triple<InlineNode.QuoteRef, Int, String?>? = null
        var jumped = false
        var returned = false
        val floor1 = content("机械硬盘尽量买不同批次", author = "轻舟", floor = "#1")
        val ref = InlineNode.QuoteRef("轻舟", "#1", "/post-1-1#1")
        val floor122 = content("已按建议调整", author = "homelab_er", floor = "#122").copy(
            nodes = listOf(RichNode.Quote(listOf(RichNode.Paragraph(listOf(ref, InlineNode.Text("原话")))))),
        )
        val state = jumpedState(floors = listOf(122), page = 13).copy(
            comments = listOf(floor122),
            commentPages = listOf(13),
            quotePeek = QuotePeekState(
                ref = ref,
                floorNumber = 1,
                targetPage = 1,
                content = floor1,
                originPage = 13,
                originFloor = "#122",
            ),
            returnOrigin = ReturnOrigin(13, "#122"),
        )
        setScreen(
            state = state,
            onPeekQuote = { target, page, floor -> peeked = Triple(target, page, floor) },
            onJumpFromQuotePeek = { jumped = true },
            onReturnToOrigin = { returned = true },
        )

        composeRule.onNodeWithText("轻舟 · 1楼").performClick()
        assertEquals(Triple(ref, 13, "#122"), peeked)

        composeRule.onNodeWithText("跳转至 1楼").assertIsDisplayed().performClick()
        org.junit.Assert.assertTrue(jumped)

        composeRule.onNodeWithText("返回 122楼").assertIsDisplayed().performClick()
        org.junit.Assert.assertTrue(returned)
    }

    @Test
    fun `quote peek loads a sticker-only floor without alt at its original size`() {
        val sticker = InlineNode.Sticker("https://www.nodeseek.com/static/image/sticker/ac/01.png", null)
        val quoted = content("quoted", floor = "#1").copy(nodes = listOf(RichNode.Paragraph(listOf(sticker))))
        val peek = QuotePeekState(InlineNode.QuoteRef("tester", "#1", "/post-1-1#1"), 1, 1, content = quoted)
        val requests = ConcurrentLinkedQueue<Pair<String, Size>>()
        withPreviewLoader(
            interceptor = { chain ->
                requests += chain.request.data.toString() to chain.size
                SuccessResult(ColorImage(width = 64, height = 64), chain.request, DataSource.MEMORY)
            },
        ) {
            setScreen(jumpedState(floors = listOf(122)).copy(quotePeek = peek))
            composeRule.onNodeWithContentDescription("[表情]", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(listOf(sticker.url to Size.ORIGINAL), requests.toList())
        }
    }

    @Test
    fun `nested preview distinguishes broken stickers from images skipped on metered networks`() {
        val parent = content("root", floor = "#1")
        val ref = InlineNode.QuoteRef("tester", "#1", "/post-1-1#1")
        val failed = InlineNode.Sticker("https://img.example/failed.gif", "xhj009")
        val skipped = InlineNode.Sticker("https://img.example/skipped.gif", null)
        val child = content("reply", floor = "#2").copy(nodes = listOf(RichNode.Paragraph(listOf(ref, failed, skipped))))
        withPreviewLoader(
            interceptor = { chain ->
                val error = if (chain.request.data == skipped.url) ImagesDeferredException() else IOException("offline")
                ErrorResult(image = null, request = chain.request, throwable = error)
            },
        ) {
            setScreen(jumpedState(floors = listOf(1, 2), page = 1).copy(comments = listOf(parent, child)))
            composeRule.onNodeWithContentDescription("图片加载失败", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("已开启「仅 Wi-Fi 加载图片」，当前不是 Wi-Fi", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @OptIn(DelicateCoilApi::class)
    private fun withPreviewLoader(interceptor: Interceptor, test: () -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(interceptor) }.build())
        try {
            test()
        } finally {
            SingletonImageLoader.reset()
        }
    }

    @Test
    fun `nested preview pod collapses duplicate child cards and opens the conversation sheet`() {
        var opened: Pair<Int, Int?>? = null
        var scanned = false
        val floor1 = content("一楼主回复", author = "轻舟", floor = "#1")
        val floor2 = content("二楼赞同", author = "homelab_er", floor = "#2").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("轻舟", "#1", "/post-1-1#1"),
                        InlineNode.Text(" 二楼赞同"),
                    ),
                ),
            ),
        )
        val floor3 = content("三楼跟进", author = "过路人", floor = "#3").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("homelab_er", "#2", "/post-1-1#2"),
                        InlineNode.Text(" 三楼跟进"),
                    ),
                ),
            ),
        )
        val floor4 = content("四楼追问", author = "momo", floor = "#4").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("过路人", "#3", "/post-1-1#3"),
                        InlineNode.Text(" 四楼追问"),
                    ),
                ),
            ),
        )
        var state by mutableStateOf(
            PostDetailUiState(
                title = "nested thread",
                body = content("opening"),
                comments = listOf(floor1, floor2, floor3, floor4),
                commentPages = listOf(1, 1, 1, 1),
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 3,
                hasNextPage = true,
                conversationSheet = ConversationSheetState(rootFloor = 1),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onOpenConversation = { root, highlight -> opened = root to highlight },
                    onScanConversationPages = { scanned = true },
                )
            }
        }

        composeRule.onNodeWithText("1楼的对话").assertIsDisplayed()
        composeRule.onNodeWithText("扫描全帖").assertIsDisplayed().performClick()
        org.junit.Assert.assertTrue(scanned)

        // With the sheet closed, the pod expands all 3 children and routes to root #1.
        composeRule.runOnIdle { state = state.copy(conversationSheet = null) }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.onNodeWithText("查看全部 3 条对话").assertIsDisplayed().performClick()
        assertEquals(1 to null, opened)
    }

    @Test
    fun `go to latest lands on the parent pod when the newest floor is folded into an earlier root`() {
        val floor1 = content("根楼内容", author = "轻舟", floor = "#1")
        val middle = (2..9).map { content("普通回复 $it", author = "user$it", floor = "#$it") }
        val floor10 = content("最新回复十楼", author = "homelab_er", floor = "#10").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"),
                        InlineNode.Text(" 最新回复十楼"),
                    ),
                ),
            ),
        )
        setScreen(
            PostDetailUiState(
                postId = 42,
                title = "latest folded",
                body = content("opening"),
                comments = listOf(floor1) + middle + floor10,
                commentPages = List(10) { 1 },
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 1,
                hasNextPage = false,
            ),
        )

        // Scroll away from #1 first, then tap 到最新.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("根楼内容").assertIsDisplayed()
        composeRule.onNodeWithText("最新回复十楼").assertIsDisplayed()
    }

    @Test
    fun `go to latest surfaces a folded newest reply even when its root is the last visible row`() {
        val earlier = (1..6).map { content("普通回复 $it", author = "user$it", floor = "#$it") }
        val floor7 = content("末位根楼七楼", author = "轻舟", floor = "#7")
        val children = (8..10).map { number ->
            val label = if (number == 10) "最新回复十楼" else "子回复 $number"
            content(label, author = "u$number", floor = "#$number").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("轻舟", "#7", "/post-42-1#7"),
                            InlineNode.Text(" $label"),
                        ),
                    ),
                ),
            )
        }
        setScreen(
            PostDetailUiState(
                postId = 42,
                title = "latest folded under last visible root",
                body = content("opening"),
                comments = earlier + floor7 + children,
                commentPages = List(10) { 1 },
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 1,
                hasNextPage = false,
            ),
        )

        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("末位根楼七楼").assertIsDisplayed()
        composeRule.onNodeWithText("最新回复十楼").assertIsDisplayed()
    }

    @Test
    fun `go to latest on an unloaded last page consumes companion page scroll without snapping back to top`() {
        var state by mutableStateOf(jumpedState(floors = (121..130).toList(), page = 13).copy(postId = 42))
        var scrollHandled = 0
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-42-13",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPage = { page -> state = state.copy(isLoading = true) },
                    onScrollHandled = {
                        scrollHandled++
                        state = state.copy(pendingScroll = null)
                    },
                    onVerify = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        composeRule.waitForIdle()

        val tailEarly = (391..396).map { content("末页普通 $it", author = "u$it", floor = "#$it") }
        val floor397 = content("末页根楼397", author = "轻舟", floor = "#397")
        val tailChildren = (398..400).map { number ->
            val text = if (number == 400) "最新四百楼" else "末页子回复 $number"
            content(text, author = "u$number", floor = "#$number").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("轻舟", "#397", "/post-42-40#397"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )
        }
        // Mirror PostDetailViewModel: Room emits the page while loading, then onSuccess drops
        // isLoading and sets PendingScroll(40, floor = null) in one snapshot.
        state = state.copy(
            comments = tailEarly + floor397 + tailChildren,
            commentPages = List(10) { 40 },
            firstLoadedPage = 40,
            lastLoadedPage = 40,
            totalPages = 40,
            hasNextPage = false,
            isLoading = false,
            pendingScroll = PendingScroll(page = 40, floor = null),
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("末页根楼397").assertIsDisplayed()
        composeRule.onNodeWithText("最新四百楼").assertIsDisplayed()
        assertEquals(1, scrollHandled)
    }

    @Test
    fun `go to latest from the adjacent preceding page waits for append before consuming companion page scroll`() {
        val page39 = (381..390).map { content("第三十九页 $it", author = "u$it", floor = "#$it") }
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 42,
                title = "adjacent tail append",
                body = null,
                comments = page39,
                commentPages = List(10) { 39 },
                firstLoadedPage = 39,
                lastLoadedPage = 39,
                totalPages = 40,
                hasNextPage = true,
            ),
        )
        var scrollHandled = 0
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-42-39",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onLoadPage = { state = state.copy(isAppending = true) },
                    onScrollHandled = {
                        scrollHandled++
                        state = state.copy(pendingScroll = null)
                    },
                    onVerify = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        composeRule.waitForIdle()

        val tailEarly = (391..396).map { content("末页普通 $it", author = "u$it", floor = "#$it") }
        val floor397 = content("末页根楼397", author = "轻舟", floor = "#397")
        val tailChildren = (398..400).map { number ->
            val text = if (number == 400) "最新四百楼" else "末页子回复 $number"
            content(text, author = "u$number", floor = "#$number").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("轻舟", "#397", "/post-42-40#397"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )
        }
        // Step 1: Room publishes page 40 while the adjacent append is still in flight.
        state = state.copy(
            comments = page39 + tailEarly + floor397 + tailChildren,
            commentPages = List(10) { 39 } + List(10) { 40 },
            lastLoadedPage = 40,
            hasNextPage = false,
            isAppending = true,
            pendingScroll = null,
        )
        composeRule.waitForIdle()
        assertEquals(0, scrollHandled)

        // Step 2: load().onSuccess clears isAppending and posts PendingScroll(40, floor = null).
        state = state.copy(
            isAppending = false,
            pendingScroll = PendingScroll(page = 40, floor = null),
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("末页根楼397").assertIsDisplayed()
        composeRule.onNodeWithText("最新四百楼").assertIsDisplayed()
        assertEquals(1, scrollHandled)
    }

    @Test
    fun `tapping a quote ref reports the tapped floor's own page instead of the viewport top page`() {
        var peeked: Triple<InlineNode.QuoteRef, Int, String?>? = null
        val ref = InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1")
        val floor120 = content("第十二页最后一层", author = "u120", floor = "#120")
        val floor121 = content("第十三页第一层", author = "u121", floor = "#121").copy(
            nodes = listOf(RichNode.Quote(listOf(RichNode.Paragraph(listOf(ref, InlineNode.Text(" 原文")))))),
        )
        setScreen(
            state = PostDetailUiState(
                postId = 42,
                title = "boundary pages",
                body = null,
                comments = listOf(floor120, floor121),
                commentPages = listOf(12, 13),
                firstLoadedPage = 12,
                lastLoadedPage = 13,
                totalPages = 20,
                hasNextPage = true,
            ),
            onPeekQuote = { target, page, floor -> peeked = Triple(target, page, floor) },
        )

        composeRule.onNodeWithText("轻舟 · 1楼").performClick()
        assertEquals(Triple(ref, 13, "#121"), peeked)
    }

    @Test
    fun `tapping a cross-post quote ref opens the target link instead of peeking the current thread`() {
        var openedUrl: String? = null
        var peeked = false
        val crossRef = InlineNode.QuoteRef("隔壁作者", "#2", "/post-999-1#2")
        val floor5 = content("跨帖提及", author = "u5", floor = "#5").copy(
            nodes = listOf(RichNode.Quote(listOf(RichNode.Paragraph(listOf(crossRef, InlineNode.Text(" 他帖内容")))))),
        )
        setScreen(
            state = PostDetailUiState(
                postId = 42,
                title = "current thread",
                body = content("opening"),
                comments = listOf(floor5),
                commentPages = listOf(1),
            ),
            onLinkClick = { openedUrl = it },
            onPeekQuote = { _, _, _ -> peeked = true },
        )

        composeRule.onNodeWithText("隔壁作者 · 2楼").performClick()
        assertEquals("https://www.nodeseek.com/post-999-1#2", openedUrl)
        org.junit.Assert.assertFalse(peeked)
    }

    @Test
    fun `imageGalleryFor scopes cross-page conversation images instead of falling back to main-thread images`() {
        val mainImage = "https://img.example/main-a.png"
        val crossPageImage = "https://img.example/cross-b.png"
        val floor1 = content("一楼带图", author = "轻舟", floor = "#1").copy(
            nodes = listOf(RichNode.BlockImage(crossPageImage, null)),
        )
        val floor121 = content("主列表带图", author = "u121", floor = "#121").copy(
            nodes = listOf(RichNode.BlockImage(mainImage, null)),
        )
        val state = PostDetailUiState(
            postId = 42,
            title = "images",
            body = null,
            comments = listOf(floor121),
            commentPages = listOf(13),
            firstLoadedPage = 13,
            lastLoadedPage = 13,
            peekedFloors = mapOf(1 to PeekedFloor(floor1, page = 1)),
            conversationSheet = ConversationSheetState(rootFloor = 1),
        )

        assertEquals(listOf(crossPageImage), state.imageGalleryFor(crossPageImage))
        assertEquals(listOf(mainImage), state.imageGalleryFor(mainImage))
        assertEquals(listOf("https://img.example/unlisted.png"), state.imageGalleryFor("https://img.example/unlisted.png"))
    }

    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `conversation sheet keeps constant height while scanning pages and scrolls to newly scanned replies`() {
        val root = content("瓦工，一直有货", author = "余承东Official", floor = "#4")
        fun reply(floor: Int, page: Int, targetAuthor: String, targetFloor: Int, text: String) =
            content(text, author = "user$floor", floor = "#$floor").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef(targetAuthor, "#$targetFloor", "/post-42-$page#$targetFloor"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )

        val initialReply = reply(10, 1, "余承东Official", 4, "大佬，瓦工太高档")
        val moreReplies = listOf(
            reply(16, 2, "user10", 10, "还有一个taxi和小秘书，taxi更平民一点，长一点的文字确保换两行显示"),
            reply(29, 3, "余承东Official", 4, "瓦工这种价格谁会买？都是三网精品和大妈一比，黑的没边了。"),
            reply(31, 4, "user10", 10, "第四页的一条长回复内容，用来撑开整个对话抽屉的高度，让列表超过屏幕"),
            reply(35, 4, "余承东Official", 4, "第四页第二条回复内容，继续把对话抽屉撑到远超单屏可视区域"),
            reply(41, 5, "user10", 10, "第五页第一条回复内容，用来确认跨页扫描后列表能正常向下滚动"),
            reply(45, 5, "余承东Official", 4, "第五页的最后一条隐藏回复，向上滑动必须能滚出来看到它"),
        )
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 42,
                title = "美西三网优化好鸡",
                body = content("主楼正文"),
                comments = listOf(root, initialReply),
                commentPages = listOf(1, 1),
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 5,
                hasNextPage = true,
                conversationSheet = ConversationSheetState(rootFloor = 4),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-42-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onScanConversationPages = {
                        state = state.copy(
                            conversationSheet = state.conversationSheet?.copy(
                                isScanningAllPages = true,
                                scanChecked = 1,
                                scanTotal = 5,
                            ),
                        )
                    },
                )
            }
        }
        composeRule.waitForIdle()
        val initialTitleTop = composeRule.onNodeWithText("4楼的对话").fetchSemanticsNode().boundsInRoot.top
        val initialSheetBounds = composeRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().last().boundsInRoot

        composeRule.onNodeWithText("扫描全帖", substring = true).performClick()
        composeRule.waitForIdle()

        // Simulate incremental page-by-page arrival from Room as extendThread runs.
        for (k in 1..moreReplies.size) {
            val loaded = listOf(root, initialReply) + moreReplies.take(k)
            val pages = listOf(1, 1) + moreReplies.take(k).map { 2 + (k - 1).coerceAtMost(3) }
            state = state.copy(
                comments = loaded,
                commentPages = pages,
                lastLoadedPage = pages.max(),
                hasNextPage = k < moreReplies.size,
                conversationSheet = state.conversationSheet?.copy(
                    isScanningAllPages = k < moreReplies.size,
                    scanChecked = pages.max(),
                    scanTotal = 5,
                ),
            )
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("共 7 条回复").assertIsDisplayed()
        // Sheet top and list viewport remain invariant as replies stream in, avoiding
        // DraggableAnchorsNode.updateAnchors recalculations mid-gesture or mid-scan.
        assertEquals(initialTitleTop, composeRule.onNodeWithText("4楼的对话").fetchSemanticsNode().boundsInRoot.top, 0.5f)
        val afterScanNodes = composeRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes()
        assertEquals(initialSheetBounds, afterScanNodes.last().boundsInRoot)

        // The 7th reply starts off-screen, then scrolls cleanly into view on upward swipes.
        composeRule.onAllNodesWithText("第五页的最后一条隐藏回复", substring = true).assertCountEquals(0)
        repeat(3) {
            composeRule.onAllNodes(hasScrollToIndexAction())[afterScanNodes.lastIndex].performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = top + 40f)
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("第五页的最后一条隐藏回复", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `conversation sheet does not yank scroll back to highlighted floor when scanned pages append`() {
        val root = content("根楼内容", author = "op", floor = "#1")
        fun reply(floor: Int, page: Int, text: String) =
            content(text, author = "u$floor", floor = "#$floor").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("op", "#1", "/post-7-$page#1"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )

        val initialReplies = listOf(
            reply(2, 1, "二楼初始高亮回复"),
            reply(3, 1, "三楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(4, 1, "四楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(5, 1, "五楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(6, 1, "六楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(7, 1, "七楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
        )
        val extraReply = reply(25, 2, "第二页扫出来的最新回复，不应把列表拉回二楼")
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 7,
                title = "scroll stability",
                body = content("正文"),
                comments = listOf(root) + initialReplies,
                commentPages = List(initialReplies.size + 1) { 1 },
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 2,
                hasNextPage = true,
                conversationSheet = ConversationSheetState(rootFloor = 1, highlightFloor = 2),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-7-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                )
            }
        }
        composeRule.waitForIdle()
        val highlightedBefore = composeRule.onAllNodesWithText("二楼初始高亮回复", substring = true).fetchSemanticsNodes()
        assertEquals(2, highlightedBefore.size)

        // Reader scrolls down to the bottom of the currently loaded conversation.
        val sheetListIndex = composeRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().lastIndex
        repeat(3) {
            composeRule.onAllNodes(hasScrollToIndexAction())[sheetListIndex].performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = top + 40f)
            }
            composeRule.waitForIdle()
        }
        val seventhBefore = composeRule.onNodeWithText("七楼长一点的填充回复内容", substring = true).fetchSemanticsNode().boundsInRoot

        // A later scanned page appends #25; scroll must stay near #7 rather than snapping back to #2.
        state = state.copy(
            comments = listOf(root) + initialReplies + extraReply,
            commentPages = List(initialReplies.size + 1) { 1 } + 2,
            lastLoadedPage = 2,
            hasNextPage = false,
        )
        composeRule.waitForIdle()
        val seventhAfter = composeRule.onNodeWithText("七楼长一点的填充回复内容", substring = true).fetchSemanticsNode().boundsInRoot
        assertEquals(seventhBefore.top, seventhAfter.top, 0.5f)

        // A published reply, unlike the scan, must override the reader's earlier drag.
        val published = reply(26, 3, "published reply")
        state = state.copy(
            comments = state.comments + List(8) { reply(10 + it, 2, "filler") } + published,
            commentPages = state.commentPages + List(8) { 2 } + 3,
            lastLoadedPage = 3,
            totalPages = 3,
            conversationSheet = ConversationSheetState(rootFloor = 1, publishedFloor = 26),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("published reply", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `conversation sheet keeps reading position when scan re-roots under an earlier ancestor`() {
        fun reply(floor: Int, page: Int, targetAuthor: String, targetFloor: Int, text: String) =
            content(text, author = "u$floor", floor = "#$floor").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef(targetAuthor, "#$targetFloor", "/post-8-$page#$targetFloor"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )

        val ancestor = content("十一楼更早的根楼内容", author = "u11", floor = "#11")
        val floor31 = reply(31, 4, "u11", 11, "三十一楼原本被当作临时根楼")
        val children31 = listOf(
            reply(32, 4, "u31", 31, "三十二楼初始高亮回复，切根后不应把读者拉回这里"),
            reply(35, 4, "u31", 31, "三十五楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(36, 4, "u31", 31, "三十六楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(37, 4, "u31", 31, "三十七楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(38, 4, "u31", 31, "三十八楼长一点的填充回复内容，用来把对话列表高度撑开方便测试滚动"),
            reply(39, 4, "u31", 31, "三十九楼读者正在阅读的底部回复"),
        )
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 8,
                title = "reroot stability",
                body = null,
                comments = listOf(floor31) + children31,
                commentPages = List(children31.size + 1) { 4 },
                firstLoadedPage = 4,
                lastLoadedPage = 4,
                totalPages = 4,
                hasNextPage = false,
                conversationSheet = ConversationSheetState(rootFloor = 31, highlightFloor = 32),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-8-4",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Reader manually scrolls down to #39.
        val sheetListIndex = composeRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().lastIndex
        repeat(4) {
            composeRule.onAllNodes(hasScrollToIndexAction())[sheetListIndex].performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = top + 40f)
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("三十九楼读者正在阅读的底部回复", substring = true).assertIsDisplayed()

        // Scanning earlier pages brings in #11 and re-roots the open conversation from #31 -> #11
        // while keeping highlightFloor = 32; reader must stay at #39 instead of snapping to #32.
        state = state.copy(
            comments = listOf(ancestor, floor31) + children31,
            commentPages = listOf(2) + List(children31.size + 1) { 4 },
            firstLoadedPage = 2,
            conversationSheet = ConversationSheetState(rootFloor = 11, highlightFloor = 32),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("11楼的对话").assertIsDisplayed()
        composeRule.onNodeWithText("三十九楼读者正在阅读的底部回复", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `conversation sheet sub-threshold downward drag snaps back without locking upward scroll`() {
        val root = content("主楼四楼内容", author = "余承东Official", floor = "#4")
        fun reply(floor: Int, text: String) =
            content(text, author = "u$floor", floor = "#$floor").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("余承东Official", "#4", "/post-42-1#4"),
                            InlineNode.Text(" $text"),
                        ),
                    ),
                ),
            )

        val replies = listOf(
            reply(10, "十楼回复内容，用于铺开对话列表高度"),
            reply(16, "十六楼回复内容，用于铺开对话列表高度，确保内容远超可视区域"),
            reply(29, "二十九楼回复内容，用于铺开对话列表高度，确保内容远超可视区域"),
            reply(31, "三十一楼回复内容，用于铺开对话列表高度，确保内容远超可视区域"),
            reply(35, "三十五楼回复内容，用于铺开对话列表高度，确保内容远超可视区域"),
            reply(41, "四十一楼回复内容，用于铺开对话列表高度，确保内容远超可视区域"),
            reply(45, "四十五楼最底部的隐藏回复，回弹后仍须能上滑看到"),
        )
        var dismissed = false
        val state = PostDetailUiState(
            postId = 42,
            title = "drag recovery",
            body = content("正文"),
            comments = listOf(root) + replies,
            commentPages = List(replies.size + 1) { 1 },
            firstLoadedPage = 1,
            lastLoadedPage = 1,
            totalPages = 1,
            hasNextPage = false,
            conversationSheet = ConversationSheetState(rootFloor = 4),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-42-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onCloseConversation = { dismissed = true },
                )
            }
        }
        composeRule.waitForIdle()

        val initialTitleTop = composeRule.onNodeWithText("4楼的对话").fetchSemanticsNode().boundsInRoot.top
        val sheetListIndex = composeRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().lastIndex
        composeRule.onAllNodesWithText("四十五楼最底部的隐藏回复", substring = true).assertCountEquals(0)

        // Drag gently downward from the top of the sheet list without reaching the dismiss threshold.
        composeRule.onAllNodes(hasScrollToIndexAction())[sheetListIndex].performTouchInput {
            swipeDown(startY = top + 60f, endY = top + 120f, durationMillis = 600)
        }
        composeRule.waitForIdle()

        assertEquals(false, dismissed)
        assertEquals(initialTitleTop, composeRule.onNodeWithText("4楼的对话").fetchSemanticsNode().boundsInRoot.top, 0.5f)

        // Immediately swiping upward must still scroll all the way to the bottom reply.
        repeat(4) {
            composeRule.onAllNodes(hasScrollToIndexAction())[sheetListIndex].performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = top + 40f)
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("四十五楼最底部的隐藏回复", substring = true).assertIsDisplayed()
    }

    @Test
    fun `go to latest explicitly reports last page and folded newest floor when already cached`() {
        val reported = mutableListOf<Pair<Int, String?>>()
        val page1Replies = (1..7).map { floor ->
            content("page one reply #$floor", author = "u$floor", floor = "#$floor")
        }
        val foldedLastPage = (8..10).map { floor ->
            content("reply #$floor", author = "u$floor", floor = "#$floor").copy(
                nodes = listOf(
                    RichNode.Paragraph(
                        listOf(
                            InlineNode.QuoteRef("u7", "#7", "/post-1-1#7"),
                            InlineNode.Text(" folded reply #$floor"),
                        ),
                    ),
                ),
            )
        }
        setScreen(
            PostDetailUiState(
                postId = 1,
                title = "cached folded latest",
                body = content("opening post"),
                comments = page1Replies + foldedLastPage,
                commentPages = List(7) { 1 } + List(3) { 2 },
                firstLoadedPage = 1,
                lastLoadedPage = 2,
                totalPages = 2,
                hasNextPage = false,
            ),
            onReadingPositionChange = { page, floor -> reported += page to floor },
        )

        composeRule.onNodeWithContentDescription("点击跳楼", substring = true).performClick()
        composeRule.onNodeWithText("到最新").performClick()
        composeRule.waitForIdle()

        assertEquals(2 to "#10", reported.lastOrNull())
    }

    @Test
    @Config(shadows = [NoopMagnifier::class])
    fun `scrolling to the bottom of a cached multi-page thread reports the lone last-page floor`() {
        val reported = mutableListOf<Pair<Int, String?>>()
        val page1Replies = (1..10).map { floor ->
            content("第一页第 $floor 楼，拉长一点让列表需要滚动到底部", author = "u$floor", floor = "#$floor")
        }
        val loneLastPageReply = content("第二页唯一一条最新回复", author = "u11", floor = "#11")
        setScreen(
            PostDetailUiState(
                postId = 1,
                title = "single reply on last page",
                body = content("opening post"),
                comments = page1Replies + loneLastPageReply,
                commentPages = List(10) { 1 } + 2,
                firstLoadedPage = 1,
                lastLoadedPage = 2,
                totalPages = 2,
                hasNextPage = false,
            ),
            onReadingPositionChange = { page, floor -> reported += page to floor },
        )

        repeat(4) {
            composeRule.onNode(hasScrollToIndexAction()).performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = top + 40f)
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("第二页唯一一条最新回复").assertIsDisplayed()
        assertEquals(2 to "#11", reported.lastOrNull())
    }

    @Test
    fun `tree mode renders inline descendants without duplicate parent refs, collapses branches, and switches mode`() {
        val selectedModes = mutableListOf<NestedReplyMode>()
        val floor1 = content("现在不用模板了", author = "路远湖平", floor = "#1")
        val floor3 = content("有现成的肯定用现成的", author = "kyrie", floor = "#3").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("路远湖平", "#1", "/post-1-1#1"),
                        InlineNode.Text(" 有现成的肯定用现成的"),
                    ),
                ),
            ),
        )
        val floor13 = content("不一定模板很多功能用不上", author = "路远湖平", floor = "#13").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("kyrie", "#3", "/post-1-1#3"),
                        InlineNode.Text(" 不一定模板很多功能用不上"),
                    ),
                ),
            ),
        )
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 1,
                title = "tree thread",
                body = content("opening"),
                comments = listOf(floor1, floor3, floor13),
                commentPages = listOf(1, 1, 1),
                firstLoadedPage = 1,
                lastLoadedPage = 1,
                totalPages = 1,
                hasNextPage = false,
                nestedReplyMode = NestedReplyMode.TREE,
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onSelectNestedReplyMode = { mode ->
                        selectedModes += mode
                        state = state.copy(nestedReplyMode = mode)
                    },
                    onToggleTreeBranchCollapsed = { floor ->
                        val next =
                            if (floor in state.collapsedTreeFloors) {
                                state.collapsedTreeFloors - floor
                            } else {
                                state.collapsedTreeFloors + floor
                            }
                        state = state.copy(collapsedTreeFloors = next)
                    },
                )
            }
        }

        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("有现成的肯定用现成的").assertIsDisplayed()
        composeRule.onNodeWithText("不一定模板很多功能用不上").assertIsDisplayed()

        // Collapse #3's branch (the second collapse button after #1's).
        composeRule.onAllNodesWithContentDescription("收起回复")[1].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("不一定模板很多功能用不上").assertCountEquals(0)
        composeRule.onNodeWithText("展开 1 条回复").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("不一定模板很多功能用不上").assertIsDisplayed()

        // Switch mode right from the comments header dropdown.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("树状").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("归组").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(NestedReplyMode.GROUPED), selectedModes)
    }

    @Test
    fun `firstIndexOfPage in tree mode prefers target page root, then target page child, before later pages`() {
        val floor1 = content("page 1 root", author = "u1", floor = "#1")
        val floor11 = content("page 2 child", author = "u11", floor = "#11").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" reply p2")))),
        )
        val floor12 = content("page 2 second child", author = "u12", floor = "#12").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" reply p2b")))),
        )
        val floor21 = content("page 3 root", author = "u21", floor = "#21")

        // When every reply on page 2 is nested under page 1's #1, jumping to page 2 must land on #11
        // (index 2 + 1 = 3) rather than overshooting to page 3's root #21 (index 2 + 3 = 5).
        val allChildrenState = PostDetailUiState(
            postId = 1,
            title = "page jump tree",
            body = content("opening"),
            comments = listOf(floor1, floor11, floor12, floor21),
            commentPages = listOf(1, 2, 2, 3),
            firstLoadedPage = 1,
            lastLoadedPage = 3,
            totalPages = 3,
            nestedReplyMode = NestedReplyMode.TREE,
        )
        val allChildrenIndex = ReadingIndex(allChildrenState)
        assertEquals(listOf(1, 11, 12, 21), allChildrenIndex.treeRows.map { it.floorNumber })
        assertEquals(3, allChildrenState.firstIndexOfPage(2, allChildrenIndex))

        // When page 2 also has its own root #15, jumping to page 2 lands on #15 (slot 3 -> item 5)
        // rather than hoisted child #11 inside page 1's tree.
        val floor15 = content("page 2 root", author = "u15", floor = "#15")
        val withRootState = allChildrenState.copy(
            comments = listOf(floor1, floor11, floor12, floor15, floor21),
            commentPages = listOf(1, 2, 2, 2, 3),
        )
        val withRootIndex = ReadingIndex(withRootState)
        assertEquals(listOf(1, 11, 12, 15, 21), withRootIndex.treeRows.map { it.floorNumber })
        assertEquals(5, withRootState.firstIndexOfPage(2, withRootIndex))

        // When page 2 is completely empty, page 3 only has a nested child #21, and page 4 has a
        // root #31, jumping to page 2 must land on page 3's #21 (slot 1 -> item 3), not page 4's #31.
        val floor21Child = content("page 3 child", author = "u21", floor = "#21").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" reply p3")))),
        )
        val floor31Root = content("page 4 root", author = "u31", floor = "#31")
        val emptyPage2State = allChildrenState.copy(
            comments = listOf(floor1, floor21Child, floor31Root),
            commentPages = listOf(1, 3, 4),
            lastLoadedPage = 4,
            totalPages = 4,
        )
        val emptyPage2Index = ReadingIndex(emptyPage2State)
        assertEquals(listOf(1, 21, 31), emptyPage2Index.treeRows.map { it.floorNumber })
        assertEquals(3, emptyPage2State.firstIndexOfPage(2, emptyPage2Index))
    }

    @Test
    fun `pending page scroll in tree mode expands collapsed ancestors hiding the target page before scrolling`() {
        val floor1 = content("page 1 root", author = "u1", floor = "#1")
        val floor11 = content("page 2 child", author = "u11", floor = "#11").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" reply p2")))),
        )
        val floor21 = content("page 3 root", author = "u21", floor = "#21")
        val expandedRequests = mutableListOf<Int>()
        var scrollHandled = 0
        var state by mutableStateOf(
            PostDetailUiState(
                postId = 1,
                title = "collapsed page jump",
                body = content("opening"),
                comments = listOf(floor1, floor11, floor21),
                commentPages = listOf(1, 2, 3),
                firstLoadedPage = 1,
                lastLoadedPage = 3,
                totalPages = 3,
                nestedReplyMode = NestedReplyMode.TREE,
                collapsedTreeFloors = setOf(1),
                pendingScroll = PendingScroll(page = 2, floor = null),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onExpandTreeAncestors = { floor ->
                        expandedRequests += floor
                        val ancestors = ReadingIndex(state).nestedGraph.ancestorFloorsOf(floor).toSet()
                        state = state.copy(collapsedTreeFloors = state.collapsedTreeFloors - ancestors)
                    },
                    onScrollHandled = {
                        scrollHandled++
                        state = state.copy(pendingScroll = null)
                    },
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(listOf(11), expandedRequests)
        assertEquals(emptySet<Int>(), state.collapsedTreeFloors)
        assertEquals(1, scrollHandled)
        composeRule.onNodeWithText("reply p2").assertIsDisplayed()
    }

    @Test
    fun `nested multi-target preview peeks single other target from parent origin and opens thread for multiple`() {
        val peeked = mutableListOf<Triple<String, Int, String?>>()
        val opened = mutableListOf<Pair<Int, Int?>>()
        val floor1 = content("一楼原文", author = "segukami", floor = "#1")
        val floor2 = content("二楼原文", author = "Dream-Painter", floor = "#2")
        val floor3 = content("三楼原文", author = "other", floor = "#3")
        val replyTwo = content("共同回复正文", author = "okmomakz", floor = "#4").copy(
            nodes = listOf(
                RichNode.Paragraph(listOf(InlineNode.QuoteRef("segukami", "#1", "/post-1-1#1"))),
                RichNode.Paragraph(listOf(InlineNode.QuoteRef("Dream-Painter", "#2", "/post-1-1#2"))),
                RichNode.Paragraph(listOf(InlineNode.Text("共同回复正文"))),
            ),
        )
        val replyOpAndTwo = content("同时回复主楼正文", author = "alice", floor = "#5").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("op", "#0", "/post-1-1#0"),
                        InlineNode.Text(" "),
                        InlineNode.QuoteRef("Dream-Painter", "#2", "/post-1-1#2"),
                        InlineNode.Text(" 同时回复主楼正文"),
                    ),
                ),
            ),
        )
        val replyThree = content("三目标回复正文", author = "bob", floor = "#6").copy(
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("segukami", "#1", "/post-1-1#1"),
                        InlineNode.Text(" "),
                        InlineNode.QuoteRef("Dream-Painter", "#2", "/post-1-1#2"),
                        InlineNode.Text(" "),
                        InlineNode.QuoteRef("other", "#3", "/post-1-1#3"),
                        InlineNode.Text(" 三目标回复正文"),
                    ),
                ),
            ),
        )
        setScreen(
            PostDetailUiState(
                postId = 1,
                title = "multi-target preview",
                body = content("主楼内容", author = "op", floor = "#0"),
                comments = listOf(floor1, floor2, floor3, replyTwo, replyOpAndTwo, replyThree),
                commentPages = listOf(1, 1, 1, 2, 2, 2),
                commentSourcePages = listOf(1, 1, 1, 2, 2, 2),
                firstLoadedPage = 1,
                lastLoadedPage = 2,
                totalPages = 2,
                hasNextPage = false,
            ),
            onPeekQuote = { ref, originPage, originFloor -> peeked += Triple(ref.floor, originPage, originFloor) },
            onOpenConversation = { root, highlight -> opened += root to highlight },
        )

        // Under #1, tapping "同时回复 #2" peeks #2 and records #1 (page 1) as the return origin.
        composeRule.onNodeWithText("同时回复 #2").performClick()
        assertEquals(listOf(Triple("#2", 1, "#1")), peeked)
        assertEquals(emptyList<Pair<Int, Int?>>(), opened)

        // Under #1, tapping the collapsed multi-target line opens #1's conversation focused on #6.
        composeRule.onNodeWithText("同时回复另外 2 层").performClick()
        assertEquals(listOf(1 to 6), opened)
        assertEquals(1, peeked.size)

        // Under #2, tapping "同时回复主楼" peeks #0 and records #2 (page 1) as the return origin.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("同时回复主楼").performClick()
        assertEquals(Triple("#0", 1, "#2"), peeked.last())
    }

    @Test
    fun `tree mode offers direct conversation scan link and more-menu entry only while pages remain unscanned`() {
        val opened = mutableListOf<Pair<Int, Int?>>()
        val floor1 = content("一楼根回复", author = "u1", floor = "#1")
        val floor2 = content("二楼子回复", author = "u2", floor = "#2").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" 二楼子回复")))),
        )
        val floor3 = content("三楼独立回复", author = "u3", floor = "#3")
        val peekedCrossPage = content("跨页缓存回复", author = "u25", floor = "#25").copy(
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-1-1#1"), InlineNode.Text(" 跨页回复")))),
        )
        val readingViews = ReadingViewCache()
        var state by mutableStateOf(
            readingViews.viewOf(
                PostDetailUiState(
                    postId = 1,
                    title = "multi-page tree",
                    body = content("主楼"),
                    comments = listOf(floor1, floor2, floor3),
                    commentPages = listOf(1, 1, 1),
                    firstLoadedPage = 1,
                    lastLoadedPage = 1,
                    totalPages = 3,
                    hasNextPage = true,
                    nestedReplyMode = NestedReplyMode.TREE,
                ),
            ),
        )
        composeRule.setContent {
            PlazaTheme(frostedGlass = frostedGlass) {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-1-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = {},
                    onVerify = {},
                    onOpenConversation = { root, highlight -> opened += root to highlight },
                )
            }
        }

        // Expanded tree on a multi-page thread shows a single bottom conversation scan link (not on standalone #3).
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("查看对话 · 可扫描其余页").assertCountEquals(1)
        composeRule.onNodeWithText("查看对话 · 可扫描其余页").assertIsDisplayed().performClick()
        assertEquals(listOf(1 to null), opened)

        // Collapsing #1 hides the scan link rather than stacking a second button under the expand pill.
        state = readingViews.viewOf(state.copy(collapsedTreeFloors = setOf(1)))
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("查看对话 · 可扫描其余页").assertCountEquals(0)
        composeRule.onNodeWithText("展开 1 条回复").assertIsDisplayed()

        // Standalone #3 still exposes "查看对话" in its more-actions menu while unscanned pages remain.
        val moreButtons = composeRule.onAllNodesWithContentDescription("楼层操作").fetchSemanticsNodes()
        composeRule.onAllNodesWithContentDescription("楼层操作")[moreButtons.lastIndex].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("查看对话").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(3 to null, opened.last())

        // Known out-of-band cross-page replies take precedence over the generic scan link.
        state = readingViews.viewOf(
            state.copy(
                collapsedTreeFloors = emptySet(),
                peekedFloors = mapOf(25 to PeekedFloor(peekedCrossPage, page = 3)),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("查看其余 1 条跨页回复").assertIsDisplayed()
        composeRule.onAllNodesWithText("查看对话 · 可扫描其余页").assertCountEquals(0)

        // Partial out-of-band scan (page 2 of 3) still leaves page 3 unscanned, so the entry stays visible.
        state = readingViews.viewOf(
            state.copy(
                peekedFloors = emptyMap(),
                scannedConversationPages = setOf(2),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("查看对话 · 可扫描其余页").assertCountEquals(1)

        // Completing the scan of pages 2 and 3 while staying on page 1 (totalPages still 3) hides both
        // the tree scan link and standalone #3's "查看对话" menu entry.
        state = readingViews.viewOf(
            state.copy(
                scannedConversationPages = setOf(2, 3),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("查看对话 · 可扫描其余页").assertCountEquals(0)
        val afterScannedMore = composeRule.onAllNodesWithContentDescription("楼层操作").fetchSemanticsNodes()
        composeRule.onAllNodesWithContentDescription("楼层操作")[afterScannedMore.lastIndex].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("查看对话").assertCountEquals(0)
    }

    /** One page of a long thread, loaded on its own — what a jump or a notification produces. */
    private fun jumpedState(
        floors: List<Int> = (121..130).toList(),
        page: Int = 13,
        pendingScroll: PendingScroll? = null,
        /** Null is a thread nobody had cached: the site puts the opening post on page 1 only. */
        body: PostContent? = content("the opening post"),
    ) = PostDetailUiState(
        title = "a long thread",
        body = body,
        comments = floors.map { content("floor $it", floor = "#$it") },
        commentPages = List(floors.size) { page },
        firstLoadedPage = page,
        lastLoadedPage = page,
        totalPages = 40,
        hasNextPage = true,
        pendingScroll = pendingScroll,
    )
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "glass={0}")
        fun modes() = listOf(false, true)
    }
}
