package com.novaai.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaai.assistant.BuildConfig
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.NovaPreferences

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    companion: CompanionPreset,
    prefs: NovaPreferences,
    micGranted: Boolean,
    overlayGranted: Boolean,
    batteryIgnored: Boolean,
    accessibilitySupported: Boolean,
    accessibilityEnabled: Boolean,
    mcpRunning: Boolean,
    mcpEndpoint: String,
    mcpLastRequest: String,
    onTestApiKey: (String, (Boolean, String) -> Unit) -> Unit,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onToggleMcp: () -> Unit
) {
    val context = LocalContext.current
    var apiKey by remember { mutableStateOf(prefs.getApiKey()) }
    var showKey by remember { mutableStateOf(false) }
    var keyTestMsg by remember { mutableStateOf("") }
    var keyTestOk by remember { mutableStateOf(false) }
    var keyTesting by remember { mutableStateOf(false) }

    var selectedModel by remember { mutableStateOf(prefs.getModel()) }
    var selectedVoice by remember { mutableStateOf(prefs.getVoiceName()) }
    var selectedLang by remember { mutableStateOf(prefs.getLanguageMode()) }
    var mcpToken by remember { mutableStateOf(prefs.getMcpToken()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Void)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings & Setup Wizard",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = NovaColors.TextPrimary
        )

        // Gemini Live Config Card with Live Key Test
        SettingsCard("Gemini Live Audio (v1beta)") {
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    prefs.setApiKey(it)
                    keyTestMsg = ""
                },
                label = { Text("Gemini API Key (stored privately on device)") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = companion.accentColor,
                    unfocusedBorderColor = NovaColors.SurfaceStroke,
                    focusedTextColor = NovaColors.TextPrimary,
                    unfocusedTextColor = NovaColors.TextPrimary
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showKey) "Hide key" else "Show key",
                    fontSize = 12.sp,
                    color = companion.accentColor,
                    modifier = Modifier.clickable { showKey = !showKey }
                )
                OutlinedButton(
                    enabled = !keyTesting,
                    onClick = {
                        keyTesting = true
                        keyTestMsg = "Testing key…"
                        onTestApiKey(apiKey) { ok, msg ->
                            keyTestOk = ok
                            keyTestMsg = msg
                            keyTesting = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, companion.accentColor)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = companion.accentColor)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (keyTesting) "Testing…" else "Test API Key", fontSize = 12.sp, color = companion.accentColor)
                }
            }
            if (keyTestMsg.isNotEmpty()) {
                Text(
                    text = keyTestMsg,
                    fontSize = 12.sp,
                    color = if (keyTestOk) NovaColors.Emerald else NovaColors.Rose
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("Model (auto-fallback on HTTP 429)", fontSize = 12.sp, color = NovaColors.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPreferences.AVAILABLE_MODELS.forEach { m ->
                    FilterChip(
                        selected = selectedModel == m,
                        onClick = {
                            selectedModel = m
                            prefs.setModel(m)
                        },
                        label = { Text(m, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = companion.accentColor.copy(alpha = 0.22f),
                            selectedLabelColor = companion.accentColor
                        )
                    )
                }
            }

            Text("Voice (default: Fola)", fontSize = 12.sp, color = NovaColors.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPreferences.AVAILABLE_VOICES.forEach { v ->
                    FilterChip(
                        selected = selectedVoice == v,
                        onClick = {
                            selectedVoice = v
                            prefs.setVoiceName(v)
                        },
                        label = { Text(v, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = companion.secondaryColor.copy(alpha = 0.28f),
                            selectedLabelColor = NovaColors.TextPrimary
                        )
                    )
                }
            }

            Text("Language Mode", fontSize = 12.sp, color = NovaColors.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPreferences.AVAILABLE_LANGUAGES.forEach { l ->
                    FilterChip(
                        selected = selectedLang == l,
                        onClick = {
                            selectedLang = l
                            prefs.setLanguageMode(l)
                        },
                        label = { Text(l, fontSize = 12.sp) }
                    )
                }
            }
        }

        // Complete Permissions Setup Wizard Card
        SettingsCard("Permissions (${BuildConfig.FLAVOR_LABEL})") {
            PermissionRow("Microphone (Voice + Live)", micGranted, "Grant", onRequestMic)
            PermissionRow("Display Over Other Apps (Orb)", overlayGranted, "Allow", onRequestOverlay)
            PermissionRow("Unrestricted Battery (Background)", batteryIgnored, "Allow", onRequestBatteryExemption)
            if (accessibilitySupported) {
                PermissionRow("Accessibility (Screen Control)", accessibilityEnabled, "Enable", onOpenAccessibility)
                if (!accessibilityEnabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NovaColors.Amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, NovaColors.Amber.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Restricted setting फ़िक्स (Android 13–16 / Infinix / Tecno):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NovaColors.Amber
                            )
                            Text(
                                text = "1) पहले 'Open App Info' दबाओ → ऊपर दाएँ ⋮ → 'Allow restricted settings' ऑन करो।\n2) फिर वापस Accessibility → Downloaded apps → Nova AI ON करो।\n3) अगर ⋮ ना दिखे तो Play Store से SAI installer या PC से `adb install -r` से इंस्टॉल करो।",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = NovaColors.TextPrimary
                            )
                            OutlinedButton(
                                onClick = onOpenAppInfo,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NovaColors.Amber)
                            ) {
                                Text("Open App Info (Unlock ⋮)", fontSize = 12.sp, color = NovaColors.Amber)
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "VoiceLite build has zero Accessibility/SMS/NotificationListener permissions for clean Play Protect compatibility.",
                    fontSize = 12.sp,
                    color = NovaColors.Emerald
                )
            }
        }

        // Local Loopback MCP Bridge Card
        SettingsCard("Local Loopback MCP Bridge") {
            Text(
                text = "Endpoint: $mcpEndpoint",
                fontSize = 13.sp,
                color = if (mcpRunning) NovaColors.Emerald else NovaColors.TextSecondary
            )
            Text(text = mcpLastRequest, fontSize = 11.sp, color = NovaColors.TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Token: ${mcpToken.take(12)}••••••••",
                    fontSize = 12.sp,
                    color = NovaColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Nova MCP Token", mcpToken))
                    Toast.makeText(context, "MCP Bearer token copied", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy token", tint = companion.accentColor)
                }
                IconButton(onClick = {
                    mcpToken = prefs.rotateMcpToken()
                    Toast.makeText(context, "Token rotated", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rotate token", tint = NovaColors.Amber)
                }
            }
            Button(
                onClick = onToggleMcp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (mcpRunning) NovaColors.Rose else NovaColors.Violet,
                    contentColor = NovaColors.TextPrimary
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (mcpRunning) "Stop MCP Bridge" else "Start MCP Bridge (127.0.0.1:8789)")
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = NovaColors.Surface,
        border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NovaColors.TextPrimary)
            content()
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, actionText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = NovaColors.TextPrimary, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            StatusPill("Granted ✓", NovaColors.Emerald)
        } else {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NovaColors.SurfaceRaised, contentColor = NovaColors.Cyan)
            ) {
                Text(actionText, fontSize = 12.sp)
            }
        }
    }
}
