package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.service.MayaMediaProjectionService
import com.example.service.MayaWakeService
import com.example.ui.MayaViewModel
import com.example.ui.components.ActionConfirmationSheet
import com.example.ui.components.MayaTopBar
import com.example.ui.components.VoicePickerSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.screens.SetupScreen
import com.example.ui.theme.MayaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MayaTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME("Maya", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_tab_home"),
    RULES("Rules", Icons.Filled.Tune, Icons.Outlined.Tune, "nav_tab_rules"),
    MEMORY("Memory", Icons.Filled.Psychology, Icons.Outlined.Psychology, "nav_tab_memory"),
    SETUP("Setup", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_tab_setup"),
}

class MainActivity : ComponentActivity() {

    private val viewModel: MayaViewModel by viewModels {
        MayaViewModel.factory((application as MayaApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // MUST run before enableEdgeToEdge(), setContent, ViewModels, or any Firebase AI call.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MayaTheme(darkTheme = state.darkTheme) {
                MayaAppRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun MayaAppRoot(viewModel: MayaViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentTab by rememberSaveable { mutableStateOf(MayaTab.HOME) }
    var showVoicePicker by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = currentTab != MayaTab.HOME) {
        currentTab = MayaTab.HOME
    }

    LaunchedEffect(state.bannerMessage) {
        val msg = state.bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val scaled = decodeScaledBitmap(context, uri, maxDimension = 1280)
            viewModel.attachImage(scaled)
        }
    }

    val wakePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            MayaWakeService.start(context)
        } else {
            viewModel.triggerSimulatedWake()
        }
    }

    val liveTalkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            MayaWakeService.startLiveTalk(context)
            viewModel.startLiveTalkAfterPermission()
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            MayaMediaProjectionService.start(context, result.resultCode, result.data!!)
        }
    }

    fun startWakeWithPermissions() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            MayaWakeService.start(context)
        } else {
            wakePermissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun handleToggleLiveTalk() {
        if (state.liveTalk.isActive) {
            MayaWakeService.stopLiveTalk(context)
            viewModel.toggleLiveTalk()
            return
        }
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            MayaWakeService.startLiveTalk(context)
            viewModel.startLiveTalkAfterPermission()
        } else {
            liveTalkPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun requestMediaProjection() {
        val mgr = context.getSystemService(MediaProjectionManager::class.java)
        mgr?.createScreenCaptureIntent()?.let { intent ->
            runCatching { mediaProjectionLauncher.launch(intent) }
        }
    }

    fun openPhotoPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        MayaTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        MayaTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    MayaTopBar(
                        wakeState = state.wakeState,
                        isMuted = state.isMuted,
                        killSwitchActive = state.killSwitchActive,
                        supabaseModeLabel = "Gemini AI · ${state.selectedAiMode.label}",
                        onToggleMute = viewModel::toggleMute,
                        onToggleKillSwitch = {
                            if (!state.killSwitchActive) MayaWakeService.stop(context)
                            viewModel.toggleKillSwitch()
                        },
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        when (currentTab) {
                            MayaTab.HOME -> HomeScreen(
                                state = state,
                                onTapOrb = viewModel::triggerSimulatedWake,
                                onToggleLiveTalk = ::handleToggleLiveTalk,
                                onOpenVoicePicker = { showVoicePicker = true },
                                onSelectAiMode = viewModel::selectAiMode,
                                onPickImage = ::openPhotoPicker,
                                onClearAttachedImage = viewModel::clearAttachedImage,
                                onClearChat = viewModel::clearChat,
                                onCommandInputChange = viewModel::updateCommandInput,
                                onSubmitCommand = { viewModel.submitCommand() },
                                onToggleAutonomous = viewModel::toggleAutonomousMode,
                                onRunScenario = viewModel::sendQuickScenario,
                                onOpenRulesTab = { currentTab = MayaTab.RULES },
                            )
                            MayaTab.RULES -> RulesScreen(
                                state = state,
                                onToggleRule = viewModel::toggleRule,
                                onAddRule = viewModel::saveNewRule,
                                onDeleteRule = viewModel::deleteRule,
                                onRequestWakePermission = ::startWakeWithPermissions,
                                onRequestMediaProjection = ::requestMediaProjection,
                                onStopMediaProjection = { MayaMediaProjectionService.stop(context) },
                                onOpenNotificationSettings = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                                onOpenAccessibilitySettings = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                                onOpenBatterySettings = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                            )
                            MayaTab.MEMORY -> MemoryScreen(
                                state = state,
                                onAddMemory = viewModel::addMemory,
                                onDeleteMemory = viewModel::deleteMemory,
                            )
                            MayaTab.SETUP -> SetupScreen(
                                state = state,
                                onSaveProfile = viewModel::saveProfile,
                                onToggleVoiceReplies = viewModel::toggleVoiceReplies,
                                onOpenVoicePicker = { showVoicePicker = true },
                                onTestSupabase = viewModel::testSupabase,
                                onSyncSupabaseNow = viewModel::syncSupabaseNow,
                                onSignInSupabase = viewModel::signInSupabase,
                                onSignUpSupabase = viewModel::signUpSupabase,
                                onSignOutSupabase = viewModel::signOutSupabase,
                                onToggleTheme = viewModel::toggleTheme,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVoicePicker) {
        VoicePickerSheet(
            selectedVoiceId = state.selectedVoiceId,
            onSelectVoice = { profile -> viewModel.selectVoice(profile, preview = true) },
            onPreviewVoice = { profile -> viewModel.previewVoice(profile) },
            onDismiss = { showVoicePicker = false },
        )
    }

    state.pendingAction?.let { pending ->
        ActionConfirmationSheet(
            action = pending,
            draftText = state.draftTextEdit,
            onDraftChange = viewModel::updateDraftEdit,
            onApprove = viewModel::approvePendingAction,
            onDismiss = viewModel::dismissPendingAction,
            onEmergencyStop = {
                MayaWakeService.stop(context)
                viewModel.toggleKillSwitch()
            },
        )
    }
}

private suspend fun decodeScaledBitmap(
    context: Context,
    uri: Uri,
    maxDimension: Int,
): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxSide = maxOf(w, h)
                if (maxSide > maxDimension) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } ?: return@runCatching null

        val maxSide = maxOf(raw.width, raw.height)
        if (maxSide <= maxDimension) {
            raw
        } else {
            val scale = maxDimension.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        }
    }.getOrNull()
}
