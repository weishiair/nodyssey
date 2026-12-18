package io.github.plaza.designsys.component

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import platform.UIKit.UIViewController
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame

class AdaptiveModalSheetTest {
    @Test
    fun `a replacement sheet waits for dismissal and presents from the remaining controller`() = runTest {
        val outgoing = SheetController().apply { dismissing = true }
        val remaining = SheetController().apply { child = outgoing }
        val host = SheetController().apply { child = remaining }

        val presenter = async(start = CoroutineStart.UNDISPATCHED) { awaitIdlePresenter(host) }
        assertFalse(presenter.isCompleted)

        remaining.child = null
        outgoing.dismissing = false
        assertSame(remaining, presenter.await())
    }
}

private class SheetController : UIViewController(nibName = null, bundle = null) {
    var child: UIViewController? = null
    var dismissing = false

    override fun presentedViewController(): UIViewController? = child

    override fun isBeingDismissed(): Boolean = dismissing
}
