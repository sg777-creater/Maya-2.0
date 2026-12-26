package com.example.bridge

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.MayaApplication
import com.example.data.model.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional, Play-policy-aware AccessibilityService bridge strictly scoped in XML to
 * WhatsApp, WhatsApp Business, and YouTube.
 * Reads visible text snapshots solely in memory for drafting replies; never sends messages silently.
 */
class MayaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val root = rootInActiveWindow ?: return
        val snippets = mutableListOf<String>()
        collectVisibleText(root, snippets, limit = 12)
        if (snippets.isEmpty()) return

        val appLabel = when (pkg) {
            "com.whatsapp" -> "WhatsApp"
            "com.whatsapp.w4b" -> "WhatsApp Business"
            "com.google.android.youtube" -> "YouTube"
            else -> return
        }

        (application as? MayaApplication)?.container?.screenContextProvider?.updateSnapshot(
            ScreenSnapshot(
                appPackage = pkg,
                appLabel = appLabel,
                senderName = if (pkg.contains("whatsapp")) snippets.firstOrNull()?.take(32) else null,
                visibleText = snippets.joinToString(" · ").take(600),
                capturedVia = "AccessibilityBridge",
            ),
        )
    }

    override fun onInterrupt() {
        // No persistent audio or actions to hold.
    }

    override fun onDestroy() {
        _isConnected.value = false
        super.onDestroy()
    }

    private fun collectVisibleText(node: AccessibilityNodeInfo?, out: MutableList<String>, limit: Int) {
        if (node == null || out.size >= limit) return
        if (!node.isPassword) {
            val txt = node.text?.toString()?.trim()
            if (!txt.isNullOrBlank() && txt.length in 2..160) {
                out.add(txt)
            }
        }
        for (i in 0 until node.childCount) {
            if (out.size >= limit) break
            collectVisibleText(node.getChild(i), out, limit)
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
