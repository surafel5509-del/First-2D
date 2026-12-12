package dev.first2d.platform

import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import dev.first2d.runtime.CanvasScreen
import kotlin.math.roundToInt

/** Expose the Canvas controls as real, named virtual buttons. */
@Suppress("DEPRECATION")
internal class CanvasAccessibility(private val view: View, private val screen: CanvasScreen) : AccessibilityNodeProvider() {
    private var focused = HOST_VIEW_ID

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
        if (virtualViewId == HOST_VIEW_ID) return AccessibilityNodeInfo.obtain(view).apply {
            view.onInitializeAccessibilityNodeInfo(this)
            screen.actions.indices.forEach { addChild(view, it) }
        }
        val action = screen.actions.getOrNull(virtualViewId) ?: return null
        val scale = view.resources.displayMetrics.density
        val pos = IntArray(2).also(view::getLocationOnScreen)
        val bounds = with(action.bounds) {
            Rect((x * scale).roundToInt(), (y * scale).roundToInt(), (right * scale).roundToInt(), (bottom * scale).roundToInt())
        }
        bounds.offset(view.paddingLeft, view.paddingTop)
        return AccessibilityNodeInfo.obtain().apply {
            setSource(view, virtualViewId); setParent(view)
            className = "android.widget.Button"
            packageName = view.context.packageName
            contentDescription = action.label
            setBoundsInParent(bounds)
            bounds.offset(pos[0], pos[1]); setBoundsInScreen(bounds)
            isVisibleToUser = true; isEnabled = true; isClickable = true; isFocusable = true
            isAccessibilityFocused = virtualViewId == focused
            addAction(AccessibilityNodeInfo.ACTION_CLICK)
            addAction(if (isAccessibilityFocused) AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                else AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        }
    }

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (virtualViewId == HOST_VIEW_ID) return view.performAccessibilityAction(action, arguments)
        val area = screen.actions.getOrNull(virtualViewId)?.bounds ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> {
                screen.down(-1, area.cx, area.cy); screen.up(-1, area.cx, area.cy)
                view.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            }
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                val focus = action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS
                focused = if (focus) virtualViewId else HOST_VIEW_ID
                val event = AccessibilityEvent.obtain(if (focus) AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED
                    else AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                event.setSource(view, virtualViewId)
                event.packageName = view.context.packageName
                view.parent?.requestSendAccessibilityEvent(view, event)
            }
            else -> return false
        }
        return true
    }
}
