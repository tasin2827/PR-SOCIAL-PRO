package com.example.clone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun CloneManagerDialog(
    onDismiss: () -> Unit,
    onProfilesChanged: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CloneManagerScreen(
            onBack = onDismiss,
            onProfilesChanged = onProfilesChanged
        )
    }
}

@Composable
fun CloneManagerScreen(
    onBack: () -> Unit,
    onProfilesChanged: () -> Unit = {}
) {
    val context = LocalContext.current

    var profiles by remember { mutableStateOf(CloneProfileRepository.loadProfiles(context)) }
    var statuses by remember { mutableStateOf<Map<Int, CloneLiveStatus>>(emptyMap()) }
    var proxies by remember { mutableStateOf<Map<Int, CloneProxyConfig>>(emptyMap()) }
    var limitNotice by remember { mutableStateOf<String?>(null) }
    var showBulkAssign by remember { mutableStateOf(false) }
    var bulkText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<CloneProfile?>(null) }

    fun refreshAll() {
        val list = CloneProfileRepository.loadProfiles(context)
        profiles = list
        proxies = list.associate { it.slotId to CloneProxyRepository.loadProxy(context, it.slotId) }
        statuses = list.associate { it.slotId to CloneProfileRepository.readStatus(context, it.slotId) }
    }

    // Refresh live multi-process status files every 2s
    LaunchedEffect(Unit) {
        refreshAll()
        while (true) {
            delay(2_000L)
            refreshAll()
        }
    }

    val duplicateKeys = remember(proxies) {
        proxies.values
            .filter { it.proxyEnabled }
            .map { it.hostPortKey() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(top = 12.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianCardSolid)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("clone_manager_back")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Spacer(Modifier.width(4.dp))
                Column {
                    Text(
                        text = "Automation Clones (${profiles.size}/$MAX_CLONE_SLOTS)",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "Each clone runs in its own isolated process & IP",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ObsidianCard(contentPadding = PaddingValues(12.dp)) {
                    Text(
                        text = "Up to 30 clones can be saved. For smooth performance, run 2–5 clones at the same time.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShimmerGradientButton(
                            text = "Add Clone",
                            icon = Icons.Filled.Add,
                            onClick = {
                                if (profiles.size >= MAX_CLONE_SLOTS) {
                                    limitNotice = "Maximum 30 clones reached. Delete an unused clone to add a new one."
                                } else {
                                    CloneProfileRepository.createClone(context)
                                    limitNotice = null
                                    refreshAll()
                                    onProfilesChanged()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clone_add_btn")
                        )
                        Box(
                            modifier = Modifier
                                .testTag("clone_bulk_assign_btn")
                                .heightIn(min = 50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(DashboardCardColor)
                                .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                .clickable { showBulkAssign = true }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Bulk Assign\nProxies",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = ButtonBlueGlow,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    limitNotice?.let { msg ->
                        Spacer(Modifier.height(8.dp))
                        Text(msg, color = AmberWarning, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (profiles.isEmpty()) {
                item {
                    ObsidianCard(contentPadding = PaddingValues(24.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Layers, contentDescription = null, tint = ButtonBlueGlow, modifier = Modifier.size(36.dp))
                            Text(
                                text = "No Clones Yet",
                                style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Tap + Add Clone above to create an isolated Instagram worker with its own Proxy, cookies & User-Agent.",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                            )
                        }
                    }
                }
            } else {
                items(profiles, key = { it.slotId }) { profile ->
                    val status = statuses[profile.slotId] ?: CloneLiveStatus(slotId = profile.slotId)
                    val proxyCfg = proxies[profile.slotId] ?: CloneProxyConfig()
                    val isDup = proxyCfg.proxyEnabled &&
                        proxyCfg.hostPortKey().isNotBlank() &&
                        proxyCfg.hostPortKey() in duplicateKeys
                    val isProxyDownActive = proxyCfg.proxyEnabled && status.isProxyDown
                    val displayStateLabel = when {
                        isProxyDownActive -> "Proxy Down"
                        status.stateLabel == "Proxy Required" -> if (status.isRunning) "Running" else "Stopped"
                        else -> status.stateLabel
                    }

                    val dotColor = when {
                        isProxyDownActive -> AmberWarning
                        status.isRunning -> EmeraldActive
                        else -> ButtonBlueGlow
                    }

                    ObsidianCard(
                        borderColor = if (isDup) AmberWarning.copy(alpha = 0.55f) else null,
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier
                            .testTag("clone_card_${profile.slotId}")
                            .clickable { CloneSlotsRegistry.launchWorkspace(context, profile.slotId) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Crisp blue-bordered Serial Number Badge (#1..#30)
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DashboardCardColor)
                                    .border(1.5.dp, ButtonBlueLight, RoundedCornerShape(12.dp))
                                    .testTag("clone_serial_${profile.slotId}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#${profile.slotId}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = ButtonBlueGlow,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    )
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PulsingStatusDot(color = dotColor, active = status.isRunning)
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = displayStateLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = dotColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }

                                Text(
                                    text = when {
                                        !proxyCfg.proxyEnabled -> "Direct IP (No proxy required)"
                                        proxyCfg.isConfigured() -> "IP: ${proxyCfg.shortLabel()}"
                                        else -> "Proxy Incomplete — Tap to configure"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = when {
                                            proxyCfg.proxyEnabled && !proxyCfg.isConfigured() -> AmberWarning
                                            else -> TextSecondary
                                        },
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Follows: ${status.followsDone}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = SunsetGold,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                    Text(
                                        text = status.balanceText,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = EmeraldActive,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                }

                                if (isDup) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Filled.Warning, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = "Duplicate IP detected with another clone",
                                            style = MaterialTheme.typography.labelSmall.copy(color = AmberWarning)
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = { deleteTarget = profile },
                                modifier = Modifier.testTag("clone_delete_${profile.slotId}")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete clone", tint = CrimsonError.copy(alpha = 0.85f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBulkAssign) {
        AlertDialog(
            onDismissRequest = { showBulkAssign = false },
            containerColor = ObsidianCardSolid,
            title = {
                Text("Bulk Assign Proxies (Max 30)", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste up to 30 lines (ip:port:user:pass or socks5://user:pass@ip:port). Missing clones are created automatically.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    OutlinedTextField(
                        value = bulkText,
                        onValueChange = { bulkText = it },
                        minLines = 5,
                        maxLines = 8,
                        placeholder = { Text("185.x.x.x:1080:user:pass") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ButtonBlueLight,
                            unfocusedBorderColor = ChipSlateBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val count = CloneProxyRepository.bulkAssignProxies(context, bulkText)
                        limitNotice = if (count > 0) "Assigned $count proxy config(s) across clones." else "No valid proxy lines found."
                        bulkText = ""
                        showBulkAssign = false
                        refreshAll()
                        onProfilesChanged()
                    }
                ) {
                    Text("Assign", color = ButtonBlueGlow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkAssign = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ObsidianCardSolid,
            title = { Text("Delete ${target.name}?", color = CrimsonError, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This stops :clone${target.slotId}, removes its saved proxy config, and wipes its isolated cookies & WebView data.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        CloneProfileRepository.deleteClone(context, target.slotId)
                        deleteTarget = null
                        refreshAll()
                        onProfilesChanged()
                    }
                ) {
                    Text("Delete", color = CrimsonError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
