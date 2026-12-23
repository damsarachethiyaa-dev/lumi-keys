package com.novakeys.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads the other person's latest messages from the chat on screen, so nothing has to be copied.
 *
 * It only looks when the keyboard asks (you tapped Reply, Meaning or Translate), only in the apps listed
 * in res/xml/access.xml and ALLOWED below, and never stores or logs what it reads.
 */
class NovaAccess : AccessibilityService() {
    companion object {
        @Volatile private var instance: NovaAccess? = null
        private const val MAX_NODES = 3000

        private val ALLOWED = setOf(
            "com.tencent.mm", "com.tencent.mobileqq", "com.whatsapp", "com.whatsapp.w4b",
            "org.telegram.messenger", "com.facebook.orca", "com.instagram.android",
            "jp.naver.line.android", "org.thoughtcrime.securesms"
        )
        private val TIME = Regex("""\d{1,2}[:：]\d{2}""")

        val isOn get() = instance != null

        /** Their messages since your last one, or null if none can be read in [packageName]'s chat. */
        fun readIncoming(packageName: String?): String? {
            if (packageName == null || packageName !in ALLOWED) return null
            return runCatching { instance?.findIncoming(packageName) }.getOrNull()
        }
    }

    private class Line(val text: String, val top: Int, val incoming: Boolean)

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun findIncoming(packageName: String): String? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() != packageName) return null
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels

        val nodes = ArrayList<AccessibilityNodeInfo>()
        collect(root, nodes)
        val box = Rect()
        var inputTop = height
        for (n in nodes) if (n.isEditable) { n.getBoundsInScreen(box); if (box.top in 1 until inputTop) inputTop = box.top }

        val lines = ArrayList<Line>()
        for (n in nodes) {
            if (n.isEditable || !n.isVisibleToUser) continue
            val text = messageText(n) ?: continue
            n.getBoundsInScreen(box)
            if (box.top < height / 10 || box.bottom > inputTop || box.width() <= 0) continue
            val left = box.left
            val right = width - box.right
            // Centred lines are dates and system notices. Theirs hug the left, yours hug the right.
            if (kotlin.math.abs(left - right) < width / 25) continue
            lines.add(Line(text, box.top, left < right))
        }
        lines.sortBy { it.top }
        return lines.takeLastWhile { it.incoming }.takeLast(5).joinToString("\n") { it.text }.ifBlank { null }
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null || out.size >= MAX_NODES) return
        out.add(node)
        for (i in 0 until node.childCount) collect(node.getChild(i), out)
    }

    private fun messageText(n: AccessibilityNodeInfo): String? {
        val cls = n.className?.toString().orEmpty()
        if ("Image" in cls || "Button" in cls) return null
        val t = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()
        // A short line holding a clock time is a timestamp, not a message.
        if (t.isEmpty() || (t.length <= 12 && TIME.containsMatchIn(t))) return null
        return t
    }
}
