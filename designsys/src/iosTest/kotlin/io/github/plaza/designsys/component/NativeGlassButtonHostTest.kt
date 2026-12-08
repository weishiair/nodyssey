@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.plaza.designsys.component

import androidx.compose.ui.graphics.Color
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventPrimaryActionTriggered
import platform.UIKit.UILayoutFittingCompressedSize
import platform.UIKit.UIView
import platform.UIKit.UIVisualEffectView
import platform.UIKit.accessibilityElementsHidden
import platform.UIKit.labelColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reusing UIKit controls must not retain the factory's account or publish an operation twice.
 * The toolbar's plain-button configuration exercises the same dispatch on every supported iOS.
 */
class NativeGlassButtonHostTest {
    @Test
    fun `a reused button uses the current action rather than the factory action`() {
        val opened = mutableListOf<String>()
        val initial = GlassAction("Open account", { opened += "previous account" }, title = "Open")
        val host = NativeGlassButtonHost(initial, grouped = true)
        host.update(initial, UIColor.blueColor, dark = false, scale = 1f)
        host.update(initial.copy(onClick = { opened += "current account" }), UIColor.blueColor, dark = false, scale = 1f)

        host.view.sendActionsForControlEvents(UIControlEventPrimaryActionTriggered)

        assertEquals(listOf("current account"), opened)
    }

    @Test
    fun `a queued native action cannot publish again after entering the loading state`() {
        var published = 0
        val ready = GlassAction("Publish", { published++ }, title = "Publish")
        val host = NativeGlassButtonHost(ready, grouped = true)
        host.update(ready, UIColor.blueColor, dark = false, scale = 1f)
        host.view.sendActionsForControlEvents(UIControlEventPrimaryActionTriggered)
        host.update(ready.copy(loading = true), UIColor.blueColor, dark = false, scale = 1f)

        // Direct dispatch models an action already queued before the control was disabled.
        host.view.sendActionsForControlEvents(UIControlEventPrimaryActionTriggered)

        assertFalse(host.view.enabled)
        assertEquals(1, published)
        host.update(ready, UIColor.blueColor, dark = false, scale = 1f)
        host.view.sendActionsForControlEvents(UIControlEventPrimaryActionTriggered)
        assertEquals(2, published)
    }

    @Test
    fun `grouped prominent action keeps plain toolbar background while reporting visual swaps`() {
        val page = GlassAction("Page", {}, title = "1", subtitle = "/ 10")
        val refresh = GlassAction("Refresh", {}, symbol = "arrow.clockwise", prominent = true)
        val host = NativeGlassButtonHost(page, grouped = true)
        host.update(page, UIColor.grayColor, dark = false, scale = 1f)

        assertTrue(host.hasVisualChange(refresh))
        host.update(refresh, UIColor.blueColor, dark = false, scale = 1f)

        assertFalse(host.hasVisualChange(refresh))
        assertNull(host.view.configuration?.baseBackgroundColor)
    }

    @Test
    fun `horizontal toolbar keeps trailing button inside narrow bounds without clipping`() {
        val host = NativeGlassToolbarHost(vertical = false)
        val actions = listOf(
            GlassAction("Mark selected as read", {}, title = "Mark all selected as read", symbol = "checkmark.circle"),
            GlassAction("Move selected", {}, title = "Move to another folder", symbol = "folder"),
            GlassAction("Tags", {}, title = "Tags", symbol = "tag"),
        )
        host.update(actions, UIColor.labelColor, UIColor.blueColor, Color.White, dark = false, scale = 1f)
        val toolbarWidth = 240.0
        host.view.setFrame(CGRectMake(0.0, 0.0, toolbarWidth, 56.0))
        host.view.layoutIfNeeded()

        val arranged = host.stack.arrangedSubviews
        assertEquals(3, arranged.size)
        val trailingButton = arranged.last() as UIView
        val frameInContent = host.view.contentView.convertRect(trailingButton.frame, fromView = host.stack)
        val (rightEdge, width) = frameInContent.useContents { (origin.x + size.width) to size.width }
        assertTrue(rightEdge <= toolbarWidth + 0.5, "Trailing button overflowed toolbar: rightEdge=$rightEdge")
        assertTrue(width >= 44.0, "Trailing button was squashed below tappable width: width=$width")
    }

    @Test
    fun `pre iOS 26 floating button host mounts blur safely through clip transitions and updates`() {
        val action = GlassAction("Floor", {}, title = "1 / 20")
        val host = NativeGlassButtonHost(action, glassConfiguration = { null })
        val clipHost = NativeClipContainer(host.view)
        host.update(action, UIColor.blueColor, dark = false, scale = 1f, floating = true)
        clipHost.setFrame(CGRectMake(0.0, 0.0, 120.0, 48.0))
        clipHost.layoutIfNeeded()

        assertTrue(host.view.configuration?.background?.visualEffect is UIBlurEffect)
        assertTrue(host.view.hasBlurEffectSubview(), "Expected UIButton to mount a UIVisualEffectView with UIBlurEffect")
        assertNull(host.view.maskView)

        // Simulate ThreadReadingControls sliding across the bottom window edge on open/reply,
        // and header controls folding past the top edge.
        clipHost.updateClip(clipped = true, x = 0.0, y = 18.0, width = 120.0, height = 30.0, gone = false)
        clipHost.layoutIfNeeded()
        assertTrue(clipHost.clipView.clipsToBounds)
        assertFalse(clipHost.clipView.hidden)
        assertTrue(clipHost.userInteractionEnabled)
        assertFalse(clipHost.accessibilityElementsHidden)
        assertNull(host.view.maskView)
        assertNull(clipHost.maskView)
        val (clipTop, clipHeight) = clipHost.clipView.frame.useContents { origin.y to size.height }
        val (contentTop, contentHeight) = host.view.frame.useContents { origin.y to size.height }
        assertEquals(18.0, clipTop)
        assertEquals(30.0, clipHeight)
        assertEquals(-18.0, contentTop)
        assertEquals(48.0, contentHeight)

        clipHost.updateClip(clipped = true, gone = true)
        clipHost.layoutIfNeeded()
        assertTrue(clipHost.clipView.hidden)
        assertFalse(clipHost.userInteractionEnabled)
        assertTrue(clipHost.accessibilityElementsHidden)
        assertNull(host.view.maskView)

        clipHost.updateClip(clipped = false, gone = false)
        clipHost.layoutIfNeeded()
        assertFalse(clipHost.clipView.clipsToBounds)
        assertFalse(clipHost.clipView.hidden)
        assertTrue(clipHost.userInteractionEnabled)
        assertFalse(clipHost.accessibilityElementsHidden)

        host.view.highlighted = true
        host.view.updateConfiguration()
        clipHost.layoutIfNeeded()
        assertTrue(host.view.configuration?.background?.visualEffect is UIBlurEffect)
        assertTrue(host.view.hasBlurEffectSubview(), "Expected blur effect view to survive highlight state updates")

        host.update(action.copy(title = "2 / 20"), UIColor.blueColor, dark = false, scale = 1f, floating = true)
        clipHost.layoutIfNeeded()
        assertTrue(host.view.configuration?.background?.visualEffect is UIBlurEffect)
        assertTrue(host.view.hasBlurEffectSubview(), "Expected blur effect view to survive floor text updates")

        host.update(action, UIColor.blueColor, dark = false, scale = 1f, floating = false)
        assertNull(host.view.configuration?.background?.visualEffect)

        host.update(action.copy(prominent = true), UIColor.blueColor, dark = false, scale = 1f, floating = true)
        assertNull(host.view.configuration?.background?.visualEffect)
    }

    @Test
    fun `clip container preserves Auto Layout measurement for toolbar notice and button hosts`() {
        val toolbarActions = listOf(
            GlassAction("Page", {}, title = "1", subtitle = "/ 10"),
            GlassAction("Previous", {}, symbol = "chevron.up"),
            GlassAction("Next", {}, symbol = "chevron.down"),
        )
        val rawToolbar = NativeGlassToolbarHost(vertical = true).apply {
            update(toolbarActions, UIColor.labelColor, UIColor.blueColor, Color.White, dark = false, scale = 1f)
        }
        val clippedToolbarHost = NativeGlassToolbarHost(vertical = true).apply {
            update(toolbarActions, UIColor.labelColor, UIColor.blueColor, Color.White, dark = false, scale = 1f)
        }
        val clippedToolbar = NativeClipContainer(clippedToolbarHost.view)
        val (rawToolbarW, rawToolbarH) = measureAsComposeInterop(rawToolbar.view, maxWidth = 56.0)
        val (clippedToolbarW, clippedToolbarH) = measureAsComposeInterop(clippedToolbar, maxWidth = 56.0)
        assertTrue(rawToolbarH > 100.0, "Expected expanded vertical toolbar height > 100pt: $rawToolbarH")
        assertEquals(rawToolbarW, clippedToolbarW, 0.5)
        assertEquals(rawToolbarH, clippedToolbarH, 0.5)

        // Partial clip must not shrink or distort the Auto Layout measurement reported to Compose.
        clippedToolbar.updateClip(clipped = true, x = 0.0, y = 0.0, width = 56.0, height = 24.0, gone = false)
        val (partialToolbarW, partialToolbarH) = measureAsComposeInterop(clippedToolbar, maxWidth = 56.0)
        assertEquals(rawToolbarW, partialToolbarW, 0.5)
        assertEquals(rawToolbarH, partialToolbarH, 0.5)

        val rawNotice = NativeGlassNoticeHost().apply {
            update("Reply posted", GlassAction("Undo", {}, title = "Undo"), null, UIColor.blueColor, dark = false, scale = 1f)
        }
        val clippedNoticeHost = NativeGlassNoticeHost().apply {
            update("Reply posted", GlassAction("Undo", {}, title = "Undo"), null, UIColor.blueColor, dark = false, scale = 1f)
        }
        val (rawNoticeW, rawNoticeH) = measureAsComposeInterop(rawNotice.view, maxWidth = 320.0)
        val (clippedNoticeW, clippedNoticeH) = measureAsComposeInterop(NativeClipContainer(clippedNoticeHost.view), maxWidth = 320.0)
        assertTrue(rawNoticeW > 80.0 && rawNoticeH > 32.0, "Expected non-zero notice size: ${rawNoticeW}x$rawNoticeH")
        assertEquals(rawNoticeW, clippedNoticeW, 0.5)
        assertEquals(rawNoticeH, clippedNoticeH, 0.5)

        val floorAction = GlassAction("Floor", {}, title = "1 / 20")
        val rawButton = NativeGlassButtonHost(floorAction, glassConfiguration = { null }).apply {
            update(floorAction, UIColor.blueColor, dark = false, scale = 1f, floating = true)
        }
        val clippedButtonHost = NativeGlassButtonHost(floorAction, glassConfiguration = { null }).apply {
            update(floorAction, UIColor.blueColor, dark = false, scale = 1f, floating = true)
        }
        val (rawButtonW, rawButtonH) = measureAsComposeInterop(rawButton.view, maxWidth = 240.0)
        val (clippedButtonW, clippedButtonH) = measureAsComposeInterop(NativeClipContainer(clippedButtonHost.view), maxWidth = 240.0)
        assertTrue(rawButtonW > 40.0 && rawButtonH > 24.0, "Expected non-zero button size: ${rawButtonW}x$rawButtonH")
        assertEquals(rawButtonW, clippedButtonW, 0.5)
        assertEquals(rawButtonH, clippedButtonH, 0.5)
    }
}

/** Mirrors Compose Multiplatform's `InteropElementLayout.measureFittingSize` Auto Layout harness. */
private fun measureAsComposeInterop(component: UIView, maxWidth: Double): Pair<Double, Double> {
    val hostView = UIView()
    hostView.addSubview(component)
    component.translatesAutoresizingMaskIntoConstraints = false
    val constraints = listOf(
        component.leftAnchor.constraintEqualToAnchor(hostView.leftAnchor),
        component.rightAnchor.constraintEqualToAnchor(hostView.rightAnchor),
        component.topAnchor.constraintEqualToAnchor(hostView.topAnchor),
        component.bottomAnchor.constraintEqualToAnchor(hostView.bottomAnchor),
        hostView.widthAnchor.constraintLessThanOrEqualToConstant(maxWidth),
    )
    NSLayoutConstraint.activateConstraints(constraints)
    val measured = hostView.systemLayoutSizeFittingSize(UILayoutFittingCompressedSize.readValue())
        .useContents { width to height }
    NSLayoutConstraint.deactivateConstraints(constraints)
    component.removeFromSuperview()
    return measured
}

private fun UIView.hasBlurEffectSubview(): Boolean =
    subviews.any { child ->
        val view = child as? UIView ?: return@any false
        (view is UIVisualEffectView && view.effect is UIBlurEffect) || view.hasBlurEffectSubview()
    }
