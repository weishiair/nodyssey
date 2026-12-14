@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.plaza.designsys.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.cinterop.CValue
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGRectZero
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIColor
import platform.UIKit.UIEvent
import platform.UIKit.UIView
import platform.UIKit.accessibilityElementsHidden

/**
 * Clips a native overlay view to an axis-aligned rectangle without using `maskView`.
 *
 * UIKit forbids setting `maskView` on a superview of a `UIVisualEffectView` (such as a `UIButton`
 * whose `UIBackgroundConfiguration` carries a `UIBlurEffect` on pre-iOS 26); doing so can throw a
 * UIKit exception or break blur rendering when the control slides across a window edge. An inner
 * container using `clipsToBounds` achieves the same rectangular clip safely on every iOS version
 * while leaving shadows and glass glow unclipped at rest.
 *
 * [content] is pinned directly to this container with Auto Layout constraints so Compose's
 * `InteropElementLayout` (`userComponentHostView.systemLayoutSizeFittingSize`) solves the full
 * constraint graph of Auto Layout-sized hosts (toolbars, notices and buttons) without interruption.
 */
internal class NativeClipContainer(val content: UIView) : UIView(frame = CGRectZero.readValue()) {
    internal val clipView: UIView = UIView(frame = CGRectZero.readValue()).apply {
        backgroundColor = UIColor.clearColor
        translatesAutoresizingMaskIntoConstraints = false
    }
    private val clipLeft: NSLayoutConstraint
    private val clipTop: NSLayoutConstraint
    private val clipRight: NSLayoutConstraint
    private val clipBottom: NSLayoutConstraint
    private val clipWidth: NSLayoutConstraint
    private val clipHeight: NSLayoutConstraint
    private var clipped = false

    init {
        backgroundColor = UIColor.clearColor
        content.translatesAutoresizingMaskIntoConstraints = false
        addSubview(clipView)
        clipView.addSubview(content)
        clipLeft = clipView.leftAnchor.constraintEqualToAnchor(leftAnchor)
        clipTop = clipView.topAnchor.constraintEqualToAnchor(topAnchor)
        clipRight = clipView.rightAnchor.constraintEqualToAnchor(rightAnchor)
        clipBottom = clipView.bottomAnchor.constraintEqualToAnchor(bottomAnchor)
        clipWidth = clipView.widthAnchor.constraintEqualToConstant(0.0)
        clipHeight = clipView.heightAnchor.constraintEqualToConstant(0.0)
        NSLayoutConstraint.activateConstraints(
            listOf(
                content.leftAnchor.constraintEqualToAnchor(leftAnchor),
                content.rightAnchor.constraintEqualToAnchor(rightAnchor),
                content.topAnchor.constraintEqualToAnchor(topAnchor),
                content.bottomAnchor.constraintEqualToAnchor(bottomAnchor),
                clipLeft,
                clipTop,
                clipRight,
                clipBottom,
            ),
        )
    }

    fun updateClip(
        clipped: Boolean,
        x: Double = 0.0,
        y: Double = 0.0,
        width: Double = 0.0,
        height: Double = 0.0,
        gone: Boolean = false,
    ) {
        var layoutChanged = false
        if (clipped) {
            val w = width.coerceAtLeast(0.0)
            val h = height.coerceAtLeast(0.0)
            if (clipLeft.constant != x) {
                clipLeft.constant = x
                layoutChanged = true
            }
            if (clipTop.constant != y) {
                clipTop.constant = y
                layoutChanged = true
            }
            if (clipWidth.constant != w) {
                clipWidth.constant = w
                layoutChanged = true
            }
            if (clipHeight.constant != h) {
                clipHeight.constant = h
                layoutChanged = true
            }
            if (!this.clipped) {
                clipRight.active = false
                clipBottom.active = false
                clipWidth.active = true
                clipHeight.active = true
                this.clipped = true
                layoutChanged = true
            }
            clipView.clipsToBounds = true
        } else {
            if (clipLeft.constant != 0.0) {
                clipLeft.constant = 0.0
                layoutChanged = true
            }
            if (clipTop.constant != 0.0) {
                clipTop.constant = 0.0
                layoutChanged = true
            }
            if (this.clipped) {
                clipWidth.active = false
                clipHeight.active = false
                clipRight.active = true
                clipBottom.active = true
                this.clipped = false
                layoutChanged = true
            }
            clipView.clipsToBounds = false
        }
        clipView.hidden = gone
        userInteractionEnabled = !gone
        accessibilityElementsHidden = gone
        if (layoutChanged) {
            setNeedsLayout()
            clipView.setNeedsLayout()
        }
    }

    override fun hitTest(point: CValue<CGPoint>, withEvent: UIEvent?): UIView? =
        super.hitTest(point, withEvent)?.takeUnless { it == this || it == clipView }
}

/**
 * Keeps a native glass view inside the clip Compose would give it.
 *
 * Glass is placed as an overlay so it can sample the content behind it, and an overlay sits above
 * the whole canvas: an ancestor's `clip` — the home header folding away under the status bar, or
 * floating thread controls sliding in and out past the window edge — never reaches it. This clips
 * [container] to the part of its slot that is still visible, and stops it taking touches or
 * reaching VoiceOver once nothing is left.
 */
@Composable
internal fun Modifier.clipNativeToCompose(container: NativeClipContainer): Modifier {
    val density = LocalDensity.current.density
    return onGloballyPositioned { coordinates ->
        val origin = coordinates.positionInWindow()
        val visible = coordinates.boundsInWindow()
        val width = coordinates.size.width
        val height = coordinates.size.height
        val whole = visible.width >= width - 0.5f && visible.height >= height - 0.5f
        val gone = visible.width <= 0f || visible.height <= 0f
        if (whole) {
            container.updateClip(clipped = false, gone = false)
        } else if (gone) {
            container.updateClip(clipped = true, gone = true)
        } else {
            container.updateClip(
                clipped = true,
                x = ((visible.left - origin.x) / density).toDouble(),
                y = ((visible.top - origin.y) / density).toDouble(),
                width = (visible.width / density).toDouble(),
                height = (visible.height / density).toDouble(),
                gone = false,
            )
        }
    }
}
