package com.nuanban.app.elder

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nuanban.app.rtc.ControlCommand
import com.nuanban.app.rtc.denormX
import com.nuanban.app.rtc.denormY

// 收到控制命令 → 注入点击/滑动/文字/全局键。坐标按本机真实屏幕尺寸还原。
class ControlInjectorService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        ControlBus.injector = { cmd -> handle(cmd) }
    }

    override fun onDestroy() {
        if (ControlBus.injector != null) ControlBus.injector = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private fun handle(cmd: ControlCommand) {
        when (cmd) {
            is ControlCommand.Tap -> tap(denormX(cmd.x, screenW()), denormY(cmd.y, screenH()))
            is ControlCommand.Swipe -> swipe(
                denormX(cmd.x1, screenW()), denormY(cmd.y1, screenH()),
                denormX(cmd.x2, screenW()), denormY(cmd.y2, screenH()), cmd.ms.toLong()
            )
            is ControlCommand.Key -> when (cmd.v) {
                "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            }
            is ControlCommand.Text -> typeText(cmd.v)
        }
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build(),
            null, null
        )
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, ms.coerceIn(50, 5000))).build(),
            null, null
        )
    }

    // 把文字写进当前聚焦的可编辑控件
    private fun typeText(text: String) {
        val root = rootInActiveWindow ?: return
        val node = findFocusedEditable(root) ?: return
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFocusedEditable(child)?.let { return it }
        }
        return null
    }
}
