package com.example.bridge

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.MayaApplication
import com.example.data.model.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class ReplyActionTarget(
    val sender: String,
    val appPackage: String,
    val actionIntent: PendingIntent,
    val remoteInputs: Array<RemoteInput>,
)

/**
 * Play-policy-aware NotificationListenerService bridge.
 * Captures WhatsApp / WhatsApp Business message previews into the in-memory [ScreenContextProvider]
 * and caches direct RemoteInput reply targets solely in memory so user-approved drafts can be sent.
 */
class MayaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        replyTargets.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg !in ALLOWED_PACKAGES) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        if (message.isNullOrBlank()) return

        (application as? MayaApplication)?.container?.screenContextProvider?.updateSnapshot(
            ScreenSnapshot(
                appPackage = pkg,
                appLabel = if (pkg.contains("w4b")) "WhatsApp Business" else "WhatsApp",
                senderName = sender,
                visibleText = message.take(500),
                capturedVia = "NotificationListener",
            ),
        )

        val replyAction = notification.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }
        if (!sender.isNullOrBlank() && replyAction != null) {
            replyTargets[sender.lowercase()] = ReplyActionTarget(
                sender = sender,
                appPackage = pkg,
                actionIntent = replyAction.actionIntent,
                remoteInputs = replyAction.remoteInputs,
            )
        }
    }

    companion object {
        private val ALLOWED_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val replyTargets = ConcurrentHashMap<String, ReplyActionTarget>()

        /**
         * Dispatches a user-approved reply via the cached WhatsApp RemoteInput PendingIntent.
         * Returns true if delivered to a live notification, or false if no live target is cached.
         */
        fun sendReplyIfAvailable(context: Context, recipient: String?, text: String): Boolean {
            val key = recipient?.trim()?.lowercase() ?: return false
            val target = replyTargets[key] ?: replyTargets.values.firstOrNull { it.sender.lowercase().contains(key) }
                ?: return false
            return runCatching {
                val intent = Intent()
                val bundle = Bundle()
                target.remoteInputs.forEach { input ->
                    bundle.putCharSequence(input.resultKey, text)
                }
                RemoteInput.addResultsToIntent(target.remoteInputs, intent, bundle)
                target.actionIntent.send(context, 0, intent)
                true
            }.getOrDefault(false)
        }
    }
}
