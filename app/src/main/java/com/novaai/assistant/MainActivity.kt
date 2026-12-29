package com.novaai.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.overlay.FloatingOrbService
import com.novaai.assistant.ui.HomeScreen
import com.novaai.assistant.ui.LiveCallScreen
import com.novaai.assistant.ui.MemoryOcrScreen
import com.novaai.assistant.ui.NovaColors
import com.novaai.assistant.ui.NovaTheme
import com.novaai.assistant.ui.SettingsScreen

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {
    private val micPermissionState = mutableStateOf(false)
    private val overlayPermissionState = mutableStateOf(false)
    private val batteryIgnoredState = mutableStateOf(false)

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshPermissions()

        val app = application as NovaApplication
        setContent {
            NovaTheme {
                NovaAppShell(
                    app = app,
                    micGranted = micPermissionState.value,
                    overlayGranted = overlayPermissionState.value,
                    batteryIgnored = batteryIgnoredState.value,
                    onRequestMic = { requestAudioPermissions() },
                    onRequestOverlay = { openOverlaySettings() },
                    onRequestBatteryExemption = { requestBatteryExemption() },
                    onOpenAppInfo = { openAppInfoSettings() },
                    onOpenAccessibility = { openAccessibilitySettings() },
                    onToggleOverlay = { toggleOverlayService() },
                    onToggleTorch = {
                        val msg = app.deviceController.toggleTorch()
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun refreshPermissions() {
        micPermissionState.value = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        overlayPermissionState.value = Settings.canDrawOverlays(this)
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        batteryIgnoredState.value = pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestAudioPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        micLauncher.launch(perms.toTypedArray())
    }

    private fun openOverlaySettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryExemption() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            }.onFailure {
                openAppInfoSettings()
            }
        }
    }

    private fun openAppInfoSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
    }

    private fun openAccessibilitySettings() {
        if ((application as NovaApplication).screenBridge.isSupported()) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        } else {
            Toast.makeText(this, "VoiceLite build does not include Accessibility.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleOverlayService() {
        if (FloatingOrbService.running.value) {
            stopService(Intent(this, FloatingOrbService::class.java))
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            openOverlaySettings()
            return
        }
        val intent = Intent(this, FloatingOrbService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }.onFailure {
            Toast.makeText(this, "Overlay error: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun NovaAppShell(
    app: NovaApplication,
    micGranted: Boolean,
    overlayGranted: Boolean,
    batteryIgnored: Boolean,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleTorch: () -> Unit
) {
    val tabs = remember {
        listOf(
            NavTab("Home", Icons.Rounded.Home),
            NavTab("Live", Icons.Rounded.AutoAwesome),
            NavTab("Vault", Icons.Rounded.Memory),
            NavTab("Settings", Icons.Rounded.Settings)
        )
    }
    var selectedTab by remember { mutableIntStateOf(0) }

    val companionId by app.prefs.selectedCompanionId.collectAsState()
    val companion = CompanionPreset.byId(companionId)
    val voiceState by app.liveEngine.voiceState.collectAsState()
    val statusText by app.liveEngine.statusText.collectAsState()
    val amplitude by app.audioEngine.amplitude.collectAsState()
    val muted by app.audioEngine.muted.collectAsState()
    val messages by app.liveEngine.messages.collectAsState()
    val liveUser by app.liveEngine.liveUserCaption.collectAsState()
    val liveModel by app.liveEngine.liveModelCaption.collectAsState()
    val pendingSafety by app.liveEngine.pendingSafety.collectAsState()
    val overlayRunning by FloatingOrbService.running.collectAsState()
    val accessibilityEnabled by app.screenBridge.enabledFlow.collectAsState()
    val mcpRunning by app.mcpServer.isRunning.collectAsState()
    val mcpEndpoint by app.mcpServer.endpointUrl.collectAsState()
    val mcpLastReq by app.mcpServer.lastRequestSummary.collectAsState()

    var facts by remember { mutableStateOf(app.memoryDb.listFacts()) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) {
            facts = app.memoryDb.listFacts()
        }
    }

    Scaffold(
        containerColor = NovaColors.Void,
        bottomBar = {
            NavigationBar(containerColor = NovaColors.Surface) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = companion.accentColor,
                            selectedTextColor = companion.accentColor,
                            indicatorColor = companion.accentColor.copy(alpha = 0.14f),
                            unselectedIconColor = NovaColors.TextSecondary,
                            unselectedTextColor = NovaColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab_transition"
            ) { tab ->
                when (tab) {
                    0 -> HomeScreen(
                        selectedCompanion = companion,
                        onSelectCompanion = { app.prefs.setCompanionId(it.id) },
                        voiceState = voiceState,
                        statusText = statusText,
                        amplitude = amplitude,
                        overlayRunning = overlayRunning,
                        mcpRunning = mcpRunning,
                        screenControlEnabled = accessibilityEnabled,
                        screenControlSupported = app.screenBridge.isSupported(),
                        recentMessages = messages,
                        onStartLive = {
                            selectedTab = 1
                            if (!micGranted) onRequestMic()
                            else if (!app.liveEngine.isConnected()) app.liveEngine.startSession()
                        },
                        onQuickMic = {
                            selectedTab = 1
                            if (!micGranted) onRequestMic()
                            else app.liveEngine.startQuickVoiceCommand()
                        },
                        onToggleOverlay = onToggleOverlay,
                        onToggleMcp = {
                            if (app.mcpServer.isRunning.value) app.mcpServer.stop() else app.mcpServer.start()
                        },
                        onToggleTorch = onToggleTorch,
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenAppInfo = onOpenAppInfo
                    )

                    1 -> LiveCallScreen(
                        companion = companion,
                        voiceState = voiceState,
                        statusText = statusText,
                        amplitude = amplitude,
                        muted = muted,
                        liveUserCaption = liveUser,
                        liveModelCaption = liveModel,
                        messages = messages,
                        pendingSafety = pendingSafety,
                        onStartLive = {
                            if (!micGranted) onRequestMic() else app.liveEngine.startSession()
                        },
                        onStopLive = { app.liveEngine.stopSession() },
                        onQuickMic = {
                            if (!micGranted) onRequestMic() else app.liveEngine.startQuickVoiceCommand()
                        },
                        onToggleMute = { app.audioEngine.setMuted(!muted) },
                        onInterrupt = { app.liveEngine.interruptSpeaking() },
                        onClearChat = { app.liveEngine.clearHistory() },
                        onSendPrompt = { app.liveEngine.sendTextPrompt(it) },
                        onConfirmSafety = { app.liveEngine.confirmPendingSafety() },
                        onDismissSafety = { app.liveEngine.dismissPendingSafety() }
                    )

                    2 -> MemoryOcrScreen(
                        companion = companion,
                        facts = facts,
                        screenControlSupported = app.screenBridge.isSupported(),
                        onSaveFact = { k, v ->
                            val res = app.memoryDb.saveFact(k, v)
                            if (res.first) facts = app.memoryDb.listFacts()
                            res
                        },
                        onDeleteFact = { id ->
                            app.memoryDb.deleteFact(id)
                            facts = app.memoryDb.listFacts()
                        },
                        onRunOcr = { uri ->
                            app.ocrEngine.recognizeFromUri(uri).fold(
                                onSuccess = { it.combinedText },
                                onFailure = { "OCR failed: ${it.message}" }
                            )
                        },
                        onRunLiveScreenOcr = { app.liveEngine.runLiveScreenOcr() },
                        onAskNovaAboutText = { prompt ->
                            selectedTab = 1
                            app.liveEngine.sendTextPrompt(prompt)
                        }
                    )

                    3 -> SettingsScreen(
                        companion = companion,
                        prefs = app.prefs,
                        micGranted = micGranted,
                        overlayGranted = overlayGranted,
                        batteryIgnored = batteryIgnored,
                        accessibilitySupported = app.screenBridge.isSupported(),
                        accessibilityEnabled = accessibilityEnabled,
                        mcpRunning = mcpRunning,
                        mcpEndpoint = mcpEndpoint,
                        mcpLastRequest = mcpLastReq,
                        onTestApiKey = { key, cb -> app.liveEngine.testApiKey(key, cb) },
                        onRequestMic = onRequestMic,
                        onRequestOverlay = onRequestOverlay,
                        onRequestBatteryExemption = onRequestBatteryExemption,
                        onOpenAppInfo = onOpenAppInfo,
                        onOpenAccessibility = onOpenAccessibility,
                        onToggleMcp = {
                            if (app.mcpServer.isRunning.value) app.mcpServer.stop() else app.mcpServer.start()
                        }
                    )
                }
            }
        }
    }
}
