package io.github.nodyssey.benchmark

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
 * then copy the pulled `*-baseline-prof.txt` from
 * `benchmark/build/outputs/connected_android_test_additional_output/` over
 * `app/src/main/baseline-prof.txt` and commit the diff. Regenerate when the startup path changes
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
            pressHome()
            startActivityAndWait()
            // A fresh install opens on the welcome pages instead, and the generator always runs on
            // a fresh install: waiting for the feed alone would time out on every iteration and
            // record nothing past them. Skipping is remembered, so only the first iteration skips.
            device.wait(Until.hasObject(By.pkg(APP).text(Pattern.compile("$FEED_TAB|$SKIP_ONBOARDING"))), LAUNCH_TIMEOUT_MS)
            device.findObject(By.pkg(APP).text(SKIP_ONBOARDING))?.click()
            // The feed has drawn once its tab label is on screen; scrolling from there exercises
            // the row composables and the paging window the way a reader's first minute does.
            device.wait(Until.hasObject(By.pkg(APP).text(FEED_TAB)), LAUNCH_TIMEOUT_MS)
            val list = device.findObject(By.pkg(APP).scrollable(true)) ?: return@collect
            repeat(3) {
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
            readOneThread(list)
        }
    }

    /**
     * Opens whichever row is on screen and reads a few screens of it.
     *
     * Any row will do — the profile is about the code a thread runs, not about which thread — and
     * every wait is allowed to time out, like the feed's above: a run on a device that cannot reach
     * the site still records the launch, which is better than a run that records nothing.
     */
    private fun MacrobenchmarkScope.readOneThread(feed: UiObject2) {
        feed.findObject(By.clickable(true))?.click() ?: return
        // The thread's app bar has a back button and the feed's does not.
        if (!device.wait(Until.hasObject(By.pkg(APP).desc(BACK)), LAUNCH_TIMEOUT_MS)) return
        // Content has arrived once the comment header is drawn ("评论 · 12"). A long opening post
        // can hold it below the fold, so a miss here costs only the wait and the reading goes on.
        device.wait(Until.hasObject(By.pkg(APP).textStartsWith(THREAD_HEADER)), CONTENT_TIMEOUT_MS)
        // The tallest scroller is the thread itself; a code block that scrolls sideways is one too.
        device.findObjects(By.pkg(APP).scrollable(true)).maxByOrNull { it.visibleBounds.height() }?.let { thread ->
            repeat(3) {
                thread.fling(Direction.DOWN)
                device.waitForIdle()
            }
        }
        device.pressBack()
        device.waitForIdle()
    }

    private companion object {
        const val APP = "io.github.nodyssey"
        const val LAUNCH_TIMEOUT_MS = 30_000L
        const val CONTENT_TIMEOUT_MS = 10_000L
        const val FEED_TAB = "首页"
        const val SKIP_ONBOARDING = "跳过"
        const val BACK = "返回"
        const val THREAD_HEADER = "评论 · "
    }
}
