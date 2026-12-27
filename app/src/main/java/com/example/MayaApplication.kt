package com.example

import android.app.Application
import com.example.ai.MayaAiEngine
import com.example.bridge.MayaNotificationListenerService
import com.example.data.repository.DefaultMayaRepository
import com.example.data.repository.MayaRepository
import com.example.domain.ActionExecutor
import com.example.domain.DefaultActionExecutor
import com.example.domain.InMemoryScreenContextProvider
import com.example.domain.SafetyPolicyGuard
import com.example.domain.ScreenContextProvider
import com.example.service.DeviceContextHelper
import com.example.service.MayaLiveSessionCoordinator
import com.example.service.MayaVoiceSpeaker
import com.example.service.WakeWordController

class AppContainer(application: Application) {
    val appContext = application.applicationContext
    val repository: MayaRepository = DefaultMayaRepository(appContext)
    val screenContextProvider: ScreenContextProvider = InMemoryScreenContextProvider()
    val wakeWordController: WakeWordController = WakeWordController(appContext)
    val voiceSpeaker: MayaVoiceSpeaker = MayaVoiceSpeaker(appContext)
    val aiEngine: MayaAiEngine = MayaAiEngine(appContext)
    val safetyPolicyGuard: SafetyPolicyGuard = SafetyPolicyGuard()
    val actionExecutor: ActionExecutor = DefaultActionExecutor(
        safetyGuard = safetyPolicyGuard,
        onSendWhatsAppReply = { recipient, text ->
            val deliveredLive = MayaNotificationListenerService.sendReplyIfAvailable(
                appContext,
                recipient,
                text,
            )
            deliveredLive || !MayaNotificationListenerService.isConnected.value
        },
        onOpenApp = { target ->
            DeviceContextHelper.launchTarget(appContext, target)
        },
    )
    val liveSession: MayaLiveSessionCoordinator = MayaLiveSessionCoordinator(
        appContext = appContext,
        repository = repository,
        wakeController = wakeWordController,
        screenProvider = screenContextProvider,
        speaker = voiceSpeaker,
        executor = actionExecutor as DefaultActionExecutor,
        aiEngine = aiEngine,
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
