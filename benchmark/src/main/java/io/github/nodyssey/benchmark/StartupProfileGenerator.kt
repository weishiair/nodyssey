package io.github.nodyssey.benchmark

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Walks the journey `app/src/main/baseline-prof.txt` is a record of.
 *
 * The output is *which methods ran*, so the journey is the one every session actually starts with:
 * cold launch to the drawn feed, the first screens of scrolling, then one thread opened and read a
 * few screens down. Everything on that path — the dependency graph, Room opening, the feed's paging
 * machinery, Compose's first measure-and-draw — gets compiled ahead of time on install instead of
 * being interpreted while the user watches the skeleton screen.
 *
 * The thread is there because it is the heaviest screen in the app and the one every session opens
 * next: the post parser, the rich-text renderer and the detail screen were all absent from the
 * profile the feed-only journey recorded, so the first thread read after an install or an update
 * ran interpreted.
 *
 * Run on a booted emulator (API 33+; profile capture from an unrooted shell starts there) against
 * the **nonMinified** variant — capturing from the R8 build records the names R8 invented for that
 * one build, and a committed profile has to speak source names:
 *
 *     ./gradlew :benchmark:connectedNonMinifiedAndroidTest \
 *         -Pandroid.testInstrumentationRunnerArguments.class=io.github.nodyssey.benchmark.StartupProfileGenerator
 *
 * then fold the pulled `*-baseline-prof.txt` from
 * `benchmark/build/outputs/connected_android_test_additional_output/` into
 * `app/src/main/baseline-prof.txt` with `benchmark/merge-baseline-profile.sh` — merged, never
 * copied over, because one recording covers one environment — and commit the diff. Regenerate when the startup path changes
 * shape — a new screen on the launch journey, a swapped paging library — not on every release; a
 * profile is a hint list, and a slightly stale one still compiles almost all of the right methods.
 */
@RunWith(AndroidJUnit4::class)
class StartupProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() {
        baselineProfileRule.collect(packageName = APP) {
            scrollReadingList(openFeed())
            scrollReadingList(openThread())
            device.pressBack()
            check(device.wait(Until.gone(By.pkg(APP).desc(READING_POSITION)), CONTENT_TIMEOUT_MS)) {
                "Back did not leave the thread"
            }
            check(device.wait(Until.hasObject(By.pkg(APP).desc(REPLY_COUNT)), CONTENT_TIMEOUT_MS)) {
                "Back did not restore the feed"
            }
        }
    }
}

internal const val APP = "io.github.nodyssey"
private const val CONTENT_TIMEOUT_MS = 30_000L

// tab_home, onboarding_skip, post_reply_count and the two reading position labels in :ui.
private val SKIP_GUIDE = Pattern.compile("跳过|略過|Skip")
private val HOME_OR_SKIP = Pattern.compile("首页|首頁|Home|${SKIP_GUIDE.pattern()}")
private val REPLY_COUNT = Pattern.compile("""\d+ (?:回复|回覆|replies)""")
private val READING_POSITION = Pattern.compile(
    """正在读.*，点击跳楼|正在讀.*，點擊跳樓|Reading (?:the original post|floor \d+)\. Tap to jump\.""",
)

internal fun MacrobenchmarkScope.openFeed(): UiObject2 {
    pressHome()
    startActivityAndWait()
    check(device.wait(Until.hasObject(By.pkg(APP).text(HOME_OR_SKIP)), CONTENT_TIMEOUT_MS)) {
        "Neither the home tab nor onboarding appeared"
    }
    // The guide overlays the live feed, so the home tab and Skip can be present together.
    device.waitForIdle()
    val skip = By.pkg(APP).text(SKIP_GUIDE)
    device.findObject(skip)?.let {
        it.click()
        check(device.wait(Until.gone(skip), CONTENT_TIMEOUT_MS)) { "Onboarding did not close" }
    }
    val post = checkNotNull(device.wait(Until.findObject(By.pkg(APP).desc(REPLY_COUNT)), CONTENT_TIMEOUT_MS)) {
        "No posts loaded in the feed"
    }
    return readingList(post.visibleCenter.x)
}

internal fun MacrobenchmarkScope.openThread(): UiObject2 {
    // Both feed densities expose a reply count. Prefer a busy thread over a pinned row or a
    // one-screen post. The counter is part of the clickable card, not a separate button.
    val counters = device.findObjects(By.pkg(APP).desc(REPLY_COUNT))
    val counter = checkNotNull(counters.maxByOrNull { it.contentDescription.substringBefore(' ').toInt() }) {
        "No feed row with a reply count is visible"
    }
    generateSequence(counter) { it.parent }.first { it.isClickable }.click()

    // The jump control requires hasContent in all three layouts. Unlike the reply header it is
    // visible even when a long opening post pushes the replies below the fold.
    val position = checkNotNull(device.wait(Until.findObject(By.pkg(APP).desc(READING_POSITION)), CONTENT_TIMEOUT_MS)) {
        "The thread did not load; check site access and permissions"
    }
    device.waitForIdle()
    return readingList(position.visibleCenter.x)
}

private fun MacrobenchmarkScope.readingList(paneX: Int): UiObject2 {
    // The other pane can still contain the feed; the board pager and code blocks scroll sideways.
    val bounds = Rect()
    return onElement(timeoutMs = CONTENT_TIMEOUT_MS) {
        getBoundsInScreen(bounds)
        packageName == APP && isVisibleToUser && isScrollable && paneX in bounds.left until bounds.right &&
            actionList.contains(AccessibilityAction.ACTION_SCROLL_DOWN)
    }.apply { setGestureMarginPercentage(0.2f) }
}

internal fun MacrobenchmarkScope.scrollReadingList(list: UiObject2) {
    for (screen in 1..3) {
        val canContinue = list.fling(Direction.DOWN)
        device.waitForIdle()
        if (!canContinue) break
    }
    list.fling(Direction.UP)
    device.waitForIdle()
}
