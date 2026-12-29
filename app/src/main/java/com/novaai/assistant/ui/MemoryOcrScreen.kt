package com.novaai.assistant.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.MemoryFact
import kotlinx.coroutines.launch

@Composable
fun MemoryOcrScreen(
    companion: CompanionPreset,
    facts: List<MemoryFact>,
    screenControlSupported: Boolean,
    onSaveFact: (String, String) -> Pair<Boolean, String>,
    onDeleteFact: (Long) -> Unit,
    onRunOcr: suspend (Uri) -> String,
    onRunLiveScreenOcr: suspend () -> String,
    onAskNovaAboutText: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var keyInput by remember { mutableStateOf("") }
    var valueInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var ocrText by remember { mutableStateOf("") }
    var ocrLoading by remember { mutableStateOf(false) }

    val filteredFacts = remember(facts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) facts
        else facts.filter {
            it.key.contains(q, ignoreCase = true) || it.value.contains(q, ignoreCase = true)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            ocrLoading = true
            ocrText = "Scanning image offline (Latin + Devanagari)…"
            scope.launch {
                ocrText = onRunOcr(uri)
                ocrLoading = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Void)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Memory Vault & Offline OCR",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = NovaColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = NovaColors.Emerald)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SQLite WAL • SecretGuard blocks OTP, PIN, API keys & cards",
                    fontSize = 12.sp,
                    color = NovaColors.Emerald
                )
            }
        }

        // Offline ML Kit OCR Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = NovaColors.Surface,
                border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "On-Device OCR (Hindi + English)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NovaColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { imagePicker.launch("image/*") },
                            enabled = !ocrLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = companion.accentColor,
                                contentColor = NovaColors.Void
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.DocumentScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Image", fontSize = 12.sp)
                        }
                        if (screenControlSupported) {
                            OutlinedButton(
                                onClick = {
                                    ocrLoading = true
                                    ocrText = "Capturing screen & scanning offline…"
                                    scope.launch {
                                        ocrText = onRunLiveScreenOcr()
                                        ocrLoading = false
                                    }
                                },
                                enabled = !ocrLoading,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, NovaColors.Emerald),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Screenshot, contentDescription = null, tint = NovaColors.Emerald)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Screen", fontSize = 12.sp, color = NovaColors.Emerald)
                            }
                        }
                    }
                    if (ocrText.isNotEmpty()) {
                        Text(text = ocrText, fontSize = 13.sp, color = NovaColors.TextPrimary)
                        Button(
                            onClick = { onAskNovaAboutText("Explain this text:\n$ocrText") },
                            colors = ButtonDefaults.buttonColors(containerColor = NovaColors.SurfaceRaised),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Ask ${companion.name} About This", color = companion.accentColor)
                        }
                    }
                }
            }
        }

        // Add Memory Fact Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = NovaColors.Surface,
                border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Add Memory Fact",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NovaColors.TextPrimary
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Key (e.g. user_name, city)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = companion.accentColor,
                            unfocusedBorderColor = NovaColors.SurfaceStroke,
                            focusedTextColor = NovaColors.TextPrimary,
                            unfocusedTextColor = NovaColors.TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = valueInput,
                        onValueChange = { valueInput = it },
                        label = { Text("Value") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = companion.accentColor,
                            unfocusedBorderColor = NovaColors.SurfaceStroke,
                            focusedTextColor = NovaColors.TextPrimary,
                            unfocusedTextColor = NovaColors.TextPrimary
                        )
                    )
                    Button(
                        onClick = {
                            val (ok, msg) = onSaveFact(keyInput, valueInput)
                            feedback = msg
                            if (ok) {
                                keyInput = ""
                                valueInput = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = companion.secondaryColor,
                            contentColor = NovaColors.TextPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save to SQLite")
                    }
                    if (feedback.isNotEmpty()) {
                        Text(
                            text = feedback,
                            fontSize = 12.sp,
                            color = if (feedback.startsWith("Blocked")) NovaColors.Rose else NovaColors.Emerald
                        )
                    }
                }
            }
        }

        // Search Memory
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search saved memories…", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = companion.accentColor,
                    unfocusedBorderColor = NovaColors.SurfaceStroke,
                    focusedTextColor = NovaColors.TextPrimary,
                    unfocusedTextColor = NovaColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Saved Facts (${filteredFacts.size})",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = NovaColors.TextSecondary
            )
        }

        items(filteredFacts, key = { it.id }) { fact ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = NovaColors.SurfaceRaised,
                border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fact.key, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = companion.accentColor)
                        Text(fact.value, fontSize = 13.sp, color = NovaColors.TextPrimary)
                    }
                    IconButton(onClick = { onDeleteFact(fact.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = NovaColors.Rose)
                    }
                }
            }
        }
    }
}
