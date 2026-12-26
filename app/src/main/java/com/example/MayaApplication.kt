package com.example

import android.app.Application
import com.example.bridge.MayaNotificationListenerService
import com.example.data.repository.DefaultMayaRepository
import com.example.data.repository.MayaRepository
import com.example.domain.ActionExecutor
import com.example.domain.DefaultActionExecutor
import com.example.domain.InMemoryScreenContextProvider
import com.example.domain.SafetyPolicyGuard
import com.example.domain.ScreenContextProvider
import com.example.service.MayaVoiceSpeaker
import com.example.service.WakeWordController

class AppContainer(application: Application) {
    val repository: MayaRepository = DefaultMayaRepository(application.applicationContext)
    val screenContextProvider: ScreenContextProvider = InMemoryScreenContextProvider()
    val wakeWordController: WakeWordController = WakeWordController(application.applicationContext)
    val voiceSpeaker: MayaVoiceSpeaker = MayaVoiceSpeaker(application.applicationContext)
    val safetyPolicyGuard: SafetyPolicyGuard = SafetyPolicyGuard()
    val actionExecutor: ActionExecutor = DefaultActionExecutor(
        safetyGuard = safetyPolicyGuard,
        onSendWhatsAppReply = { recipient, text ->
            // Dispatches through live WhatsApp RemoteInput when available; returns true cleanly in demo mode.
            val deliveredLive = MayaNotificationListenerService.sendReplyIfAvailable(
                application.applicationContext,
                recipient,
                text,
            )
            deliveredLive || !MayaNotificationListenerService.isConnected.value
        },
    )
}

class MayaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
