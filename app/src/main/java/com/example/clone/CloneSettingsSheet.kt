package com.example.clone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.automation.AutomationPreferences
import com.example.automation.AutomationSpeed
import com.example.proxy.NordCountry
import com.example.proxy.ProxyUiState
import com.example.ui.components.ObsidianCard
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloneSettingsSheet(
    slotId: Int,
    onDismiss: () -> Unit,
    onSavedAndApply: (CloneProfile, CloneProxyConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialProfile = remember(slotId) {
        CloneProfileRepository.getProfile(context, slotId)
            ?: CloneProfile(slotId = slotId, name = "Clone #$slotId")
    }
    val initialProxy = remember(slotId) { CloneProxyRepository.loadProxy(context, slotId) }

    var cloneName by remember { mutableStateOf(initialProfile.name) }
    var proxyEnabled by remember { mutableStateOf(initialProxy.proxyEnabled) }
    var selectedType by remember { mutableStateOf(initialProxy.type) }
    var quickPasteText by remember { mutableStateOf("") }
    var quickParseNote by remember { mutableStateOf<String?>(null) }

    var host by remember { mutableStateOf(initialProxy.host) }
    var portText by remember { mutableStateOf(if (initialProxy.port > 0) initialProxy.port.toString() else "") }
    var username by remember { mutableStateOf(initialProxy.username) }
    var password by remember { mutableStateOf(initialProxy.password) }
    var showPassword by remember { mutableStateOf(false) }
    var countryLabel by remember { mutableStateOf(initialProxy.countryLabel) }

    var nordCountries by remember { mutableStateOf(ProxyUiState.DEFAULT_NORD_COUNTRIES) }
    var selectedNordCountry by remember {
        mutableStateOf(
            NordCountry(
                initialProxy.nordCountryId,
                initialProxy.nordCountryName,
                initialProxy.nordCountryCode
            )
        )
    }
    var nordDropdownExpanded by remember { mutableStateOf(false) }

    var testingIp by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<CloneProxyTestResult?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }

    // Extra per-clone options
    var uaPresetId by remember { mutableStateOf(initialProfile.settings.userAgentPresetId) }
    var customUa by remember { mutableStateOf(initialProfile.settings.customUserAgent) }
    var humanTouchOn by remember { mutableStateOf(initialProfile.settings.humanTouchEnabled) }
    var hourlyLimit by remember { mutableIntStateOf(initialProfile.settings.hourlyFollowLimit) }
    var smartCooldownOn by remember { mutableStateOf(initialProfile.settings.smartIgCooldownEnabled) }
    var speedId by remember { mutableStateOf(initialProfile.settings.speedId) }

    LaunchedEffect(Unit) {
        if (selectedType == CloneProxyType.NORD_VPN) {
            nordCountries = CloneProxyRepository.refreshNordCountries()
        }
    }

    val duplicateSlots = remember(slotId, proxyEnabled, host, portText, selectedType) {
        if (!proxyEnabled || selectedType == CloneProxyType.NORD_VPN) emptyList()
        else {
            val port = portText.trim().toIntOrNull() ?: 0
            CloneProxyRepository.findDuplicateSlots(context, slotId, host, port)
        }
    }

    fun buildDraftProxy(): CloneProxyConfig {
        val portNum = portText.trim().toIntOrNull() ?: if (selectedType == CloneProxyType.NORD_VPN) 89 else 0
        val res = testResult
        return CloneProxyConfig(
            proxyEnabled = proxyEnabled,
            type = selectedType,
            host = if (selectedType == CloneProxyType.NORD_VPN) "" else host.trim(),
            port = portNum,
            username = username.trim(),
            password = password,
            countryLabel = countryLabel.trim(),
            nordCountryId = selectedNordCountry.id,
            nordCountryName = selectedNordCountry.name,
            nordCountryCode = selectedNordCountry.code,
            verifiedIp = if (res?.success == true) res.ip else initialProxy.verifiedIp,
            verifiedCountry = if (res?.success == true) res.country else initialProxy.verifiedCountry,
            verifiedCountryCode = if (res?.success == true) res.countryCode else initialProxy.verifiedCountryCode,
            verifiedLatencyMs = if (res?.success == true) res.latencyMs else initialProxy.verifiedLatencyMs,
            lastVerifiedAtMs = if (res?.success == true) System.currentTimeMillis() else initialProxy.lastVerifiedAtMs
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ButtonBlueLight,
        unfocusedBorderColor = ChipSlateBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = ButtonBlueGlow,
        unfocusedLabelColor = TextMuted,
        cursorColor = ButtonBlueGlow
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianCardSolid,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clone #$slotId Settings & Proxy",
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "Strictly isolated to Clone #$slotId only",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("clone_settings_close")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // Clone Name
            OutlinedTextField(
                value = cloneName,
                onValueChange = { cloneName = it },
                label = { Text("Clone Name / Label") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clone_name_input")
            )

            // Proxy Section (Optional)
            ObsidianCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "ISOLATED PROXY (OPTIONAL)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = ButtonBlueGlow,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Use Proxy for Clone #$slotId (Optional)",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            text = if (proxyEnabled) {
                                "Strict proxy routing enforced for :clone$slotId"
                            } else {
                                "Direct IP mode (No proxy required)"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (proxyEnabled) EmeraldActive else TextMuted
                            )
                        )
                    }
                    Switch(
                        checked = proxyEnabled,
                        onCheckedChange = { enabled ->
                            proxyEnabled = enabled
                            saveError = null
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = ButtonBlueLight),
                        modifier = Modifier.testTag("clone_proxy_enabled_switch")
                    )
                }

                if (!proxyEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DashboardCardColor)
                            .border(1.dp, ButtonBlueLight.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Direct IP mode (No proxy required). Clone #$slotId can open and start immediately using your normal connection. Turn the switch ON anytime to attach an isolated proxy.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                } else {
                    Spacer(Modifier.height(10.dp))

                    // Protocol Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    CloneProxyType.entries.forEach { pt ->
                        val selected = selectedType == pt
                        Box(
                            modifier = Modifier
                                .testTag("clone_proto_${pt.name}")
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DashboardCardColor)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) ButtonBlueLight else ChipSlateBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    selectedType = pt
                                    testResult = null
                                    if (pt == CloneProxyType.NORD_VPN) {
                                        scope.launch { nordCountries = CloneProxyRepository.refreshNordCountries() }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = pt.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = if (selected) ButtonBlueGlow else TextMuted,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (selectedType != CloneProxyType.NORD_VPN) {
                    // Quick-Paste Auto-Parser
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = quickPasteText,
                            onValueChange = { quickPasteText = it },
                            label = { Text("Quick-Paste (ip:port:user:pass)") },
                            placeholder = { Text("socks5://user:pass@ip:port") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clone_quick_paste_input")
                        )
                        Box(
                            modifier = Modifier
                                .testTag("clone_quick_parse_btn")
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianCardElevated)
                                .border(1.dp, ButtonBlueLight.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .clickable {
                                    val parsed = parseQuickPasteProxy(quickPasteText, selectedType)
                                    if (parsed != null) {
                                        selectedType = parsed.type
                                        host = parsed.host
                                        portText = parsed.port.toString()
                                        username = parsed.username
                                        password = parsed.password
                                        testResult = null
                                        quickParseNote = "Parsed ${parsed.type.label} -> ${parsed.host}:${parsed.port}"
                                    } else {
                                        quickParseNote = "Invalid format. Use ip:port or ip:port:user:pass"
                                    }
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.ContentPaste,
                                contentDescription = "Parse proxy",
                                tint = ButtonBlueGlow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    quickParseNote?.let { note ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (note.startsWith("Parsed")) EmeraldActive else AmberWarning
                            )
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it; testResult = null },
                            label = { Text("Host / IP") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1.7f)
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5); testResult = null },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it; testResult = null },
                        label = { Text("Username (optional)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; testResult = null },
                        label = { Text("Password (optional)") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password",
                                    tint = TextSecondary
                                )
                            }
                        },
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = countryLabel,
                        onValueChange = { countryLabel = it },
                        label = { Text("Country Label (optional)") },
                        placeholder = { Text("e.g., Germany / US Residential") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    // NordVPN 100+ Countries SSL Proxy (Port 89)
                    Text(
                        text = "Uses NordVPN SSL Proxy (Port 89). Enter Service Credentials from Nord Account.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DashboardCardColor)
                                .border(1.dp, ChipSlateBorder, RoundedCornerShape(12.dp))
                                .clickable { nordDropdownExpanded = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Public, contentDescription = null, tint = ButtonBlueGlow, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${countryCodeToFlag(selectedNordCountry.code)} ${selectedNordCountry.name} (${selectedNordCountry.code})",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                                )
                            }
                            Text("Change", style = MaterialTheme.typography.labelMedium.copy(color = ButtonBlueGlow))
                        }
                        DropdownMenu(
                            expanded = nordDropdownExpanded,
                            onDismissRequest = { nordDropdownExpanded = false },
                            modifier = Modifier.background(ObsidianCardSolid)
                        ) {
                            nordCountries.forEach { c ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "${countryCodeToFlag(c.code)} ${c.name} (${c.code})",
                                            color = TextPrimary
                                        )
                                    },
                                    onClick = {
                                        selectedNordCountry = c
                                        nordDropdownExpanded = false
                                        testResult = null
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it; testResult = null },
                        label = { Text("NordVPN Service Username") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; testResult = null },
                        label = { Text("NordVPN Service Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password",
                                    tint = TextSecondary
                                )
                            }
                        },
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (duplicateSlots.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberWarning.copy(alpha = 0.12f))
                            .border(1.dp, AmberWarning.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Duplicate IP warning: same host:port also used by Clone ${duplicateSlots.joinToString { "#$it" }}",
                            style = MaterialTheme.typography.bodySmall.copy(color = AmberWarning)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                // Test Proxy & Check IP Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clone_test_proxy_btn")
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DashboardCardColor)
                        .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .clickable(enabled = !testingIp) {
                            testingIp = true
                            testResult = null
                            val draft = buildDraftProxy()
                            scope.launch {
                                testResult = CloneProxyRepository.testProxy(draft)
                                testingIp = false
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (testingIp) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ButtonBlueGlow)
                        Spacer(Modifier.width(8.dp))
                        Text("Testing proxy & checking real IP...", color = ButtonBlueGlow, style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = ButtonBlueGlow, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Test Proxy & Check IP", color = ButtonBlueGlow, style = MaterialTheme.typography.labelLarge)
                    }
                }

                testResult?.let { res ->
                    Spacer(Modifier.height(8.dp))
                    val c = if (res.success) EmeraldActive else CrimsonError
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.copy(alpha = 0.12f))
                            .border(1.dp, c.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (res.success) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = c,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (res.success) {
                                "Connected: ${res.ip} • ${res.countryFlag} ${res.country.ifBlank { res.countryCode }} • ${res.latencyMs}ms"
                            } else {
                                "Failed: ${res.errorMessage}"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(color = c, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
                }
            }

            // Per-Clone User-Agent Section
            ObsidianCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "CLONE USER-AGENT",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = ButtonBlueGlow,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserAgentPresets.ALL.forEach { preset ->
                        val selected = uaPresetId == preset.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DashboardCardColor)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) ButtonBlueLight else ChipSlateBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { uaPresetId = preset.id }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = if (selected) ButtonBlueGlow else TextPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ButtonBlueGlow, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (uaPresetId == UserAgentPresets.ID_CUSTOM) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customUa,
                        onValueChange = { customUa = it },
                        label = { Text("Custom User-Agent") },
                        colors = fieldColors,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Per-Clone Automation Options
            ObsidianCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "CLONE HUMAN TOUCH & SAFETY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = ButtonBlueGlow,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Human Touch Simulation", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text("Natural tap jitter & micro-swipes", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = humanTouchOn,
                        onCheckedChange = { humanTouchOn = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = ButtonBlueLight)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart IG Safety Cooldown", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text("Rest buffer after hourly limit", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = smartCooldownOn,
                        onCheckedChange = { smartCooldownOn = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = ButtonBlueLight)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Speed", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted))
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutomationSpeed.entries.forEach { spd ->
                        val selected = speedId == spd.id
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DashboardCardColor)
                                .border(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) ButtonBlueLight else ChipSlateBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { speedId = spd.id }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                spd.label,
                                color = if (selected) ButtonBlueGlow else TextMuted,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Follows per Hour", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted))
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutomationPreferences.HOURLY_LIMIT_OPTIONS.forEach { lim ->
                        val selected = hourlyLimit == lim
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DashboardCardColor)
                                .border(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) ButtonBlueLight else ChipSlateBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { hourlyLimit = lim }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (lim < 0) "∞" else "$lim/hr",
                                color = if (selected) ButtonBlueGlow else TextMuted,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }

            saveError?.let {
                Text(it, color = CrimsonError, style = MaterialTheme.typography.bodySmall)
            }

            ShimmerGradientButton(
                text = if (proxyEnabled) "Save & Apply Proxy" else "Save Settings (Direct IP)",
                icon = Icons.Filled.Save,
                onClick = {
                    val draftProxy = buildDraftProxy()
                    if (proxyEnabled && !draftProxy.isConfigured()) {
                        saveError = if (selectedType == CloneProxyType.NORD_VPN) {
                            "Enter NordVPN service username and password"
                        } else {
                            "Enter a valid proxy Host and Port (1–65535)"
                        }
                        return@ShimmerGradientButton
                    }
                    saveError = null
                    val cleanName = cloneName.trim().ifBlank { "Clone #$slotId" }
                    val settings = CloneExtraSettings(
                        userAgentPresetId = uaPresetId,
                        customUserAgent = customUa.trim(),
                        humanTouchEnabled = humanTouchOn,
                        hourlyFollowLimit = hourlyLimit,
                        smartIgCooldownEnabled = smartCooldownOn,
                        speedId = speedId
                    )
                    CloneProfileRepository.renameClone(context, slotId, cleanName)
                    CloneProfileRepository.updateSettings(context, slotId, settings)
                    CloneProxyRepository.saveProxy(context, slotId, draftProxy)
                    onSavedAndApply(
                        initialProfile.copy(name = cleanName, settings = settings),
                        draftProxy
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clone_save_proxy_btn")
            )
        }
    }
}
