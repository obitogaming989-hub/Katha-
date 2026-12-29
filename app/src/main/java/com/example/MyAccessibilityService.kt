package com.example

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Lightweight AccessibilityService that executes screen navigation and scroll gestures.
 * Works on Android 7.0 (API 24) and newer with zero Google libraries.
 */
class MyAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally lightweight: we only act on explicit user commands.
    }

    override fun onInterrupt() {
        // Nothing heavy running in the background.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun performBack(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun performHome(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun openNotifications(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    }

    /**
     * Scrolls the current screen down by dispatching an upward swipe gesture
     * and falling back to ACTION_SCROLL_FORWARD on the first scrollable node.
     */
    fun scrollDown(): Boolean {
        val gestureOk = dispatchVerticalSwipe(scrollDown = true)
        if (gestureOk) return true
        return performNodeScroll(forward = true)
    }

    /**
     * Scrolls the current screen up by dispatching a downward swipe gesture
     * and falling back to ACTION_SCROLL_BACKWARD on the first scrollable node.
     */
    fun scrollUp(): Boolean {
        val gestureOk = dispatchVerticalSwipe(scrollDown = false)
        if (gestureOk) return true
        return performNodeScroll(forward = false)
    }

    private fun dispatchVerticalSwipe(scrollDown: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        if (width <= 0f || height <= 0f) return false

        val centerX = width * 0.5f
        val startY = if (scrollDown) height * 0.72f else height * 0.28f
        val endY = if (scrollDown) height * 0.28f else height * 0.72f

        val path = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        return try {
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun performNodeScroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return findAndScrollNode(root, action)
    }

    private fun findAndScrollNode(node: AccessibilityNodeInfo?, action: Int): Boolean {
        if (node == null) return false
        if (node.isScrollable && node.performAction(action)) {
            return true
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (findAndScrollNode(child, action)) {
                return true
            }
        }
        return false
    }

    companion object {
        @Volatile
        var instance: MyAccessibilityService? = null
            private set

        /**
         * Returns true if our AccessibilityService is turned on in Android Settings.
         */
        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val expected = "${context.packageName}/${MyAccessibilityService::class.java.name}"
            val expectedShort = "${context.packageName}/.${MyAccessibilityService::class.java.simpleName}"
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expected, ignoreCase = true) ||
                    component.equals(expectedShort, ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }
    }
}
