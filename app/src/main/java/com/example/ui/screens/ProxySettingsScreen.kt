package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.proxy.ProxyMode
import com.example.proxy.UpstreamProxyType
import com.example.service.AutomationForegroundService
import com.example.stats.StatsRepository
import com.example.ui.components.AlarmSpeakerBadge
import com.example.ui.components.AnimatedDialogEntrance
import com.example.ui.components.ObsidianCard
import com.example.ui.components.ProxyShieldBadge
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.StaggeredCardReveal
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ProxySettingsScreen(
    service: AutomationForegroundService?,
    statsRepo: StatsRepository,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stats by statsRepo.stats.collectAsStateWithLifecycle()

    if (service == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground),
            contentAlignment = Alignment.Center
        ) {
            Text("Loading Proxy & Settings...", style = MaterialTheme.typography.titleMedium)
        }
        return
    }

    val proxyState by service.proxyManager.state.collectAsStateWithLifecycle()
    val isAlarmRinging by service.alarmManager.isRinging.collectAsStateWithLifecycle()

    var showNordCountryDialog by remember { mutableStateOf(false) }
    var countrySearch by remember { mutableStateOf("") }
    var profileLabel by remember { mutableStateOf("") }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SunsetOrange,
        unfocusedBorderColor = SunsetOrange.copy(alpha = 0.35f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = TextSecondary,
        unfocusedLabelColor = TextMuted,
        cursorColor = SunsetOrange
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SunsetOrange.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        radius = size.maxDimension * 0.6f
                    )
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Proxy & Engine Settings", style = MaterialTheme.typography.headlineLarge)

            // Proxy Status + Verify IP Card
            StaggeredCardReveal(index = 0) {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            ProxyShieldBadge(isError = proxyState.isFailSafeBlocked, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = proxyState.statusText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (proxyState.isFailSafeBlocked) CrimsonError else TextPrimary
                                )
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (proxyState.isVerifyingIp) {
                            val syncTransition = rememberInfiniteTransition(label = "proxy_sync_rot")
                            val angle by syncTransition.animateFloat(
                                initialValue = 0f,
                                targetValue = 360f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(900, easing = LinearEasing),
                                    repeatMode = RepeatMode.Restart
                                ),
                                label = "sync_angle"
                            )
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = "Verifying IP",
                                tint = ButtonBlueGlow,
                                modifier = Modifier.graphicsLayer { rotationZ = angle }
                            )
                        } else {
                            PulsingStatusDot(
                                color = if (proxyState.isFailSafeBlocked) CrimsonError else EmeraldActive,
                                active = !proxyState.isFailSafeBlocked
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = proxyState.verifiedIpText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontFamily = JetBrainsMonoFamily
                        )
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShimmerGradientButton(
                            text = "Apply Proxy",
                            onClick = { scope.launch { service.proxyManager.applyProxy() } },
                            modifier = Modifier.weight(1f),
                            testTag = "apply_proxy_button"
                        )
                        ShimmerGradientButton(
                            text = "Verify App IP",
                            icon = Icons.Filled.NetworkCheck,
                            isLoading = proxyState.isVerifyingIp,
                            onClick = { scope.launch { service.proxyManager.verifyCurrentIp() } },
                            modifier = Modifier.weight(1f),
                            testTag = "verify_ip_button"
                        )
                    }
                }
            }

            // Mode Selector Card
            StaggeredCardReveal(index = 1) {
            ObsidianCard {
                Text("Connection Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProxyMode.entries.forEach { mode ->
                        val selected = proxyState.mode == mode
                        ShimmerGradientButton(
                            text = if (selected) "✓ ${mode.label}" else mode.label,
                            onClick = { service.proxyManager.updateDraft { it.copy(mode = mode) } },
                            modifier = Modifier.fillMaxWidth(),
                            minHeight = 46.dp,
                            testTag = "proxy_mode_${mode.name}"
                        )
                    }
                }

                AnimatedContent(
                    targetState = proxyState.mode,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false)
                    },
                    label = "proxy_mode_panel"
                ) { activeMode ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        when (activeMode) {
                    ProxyMode.DIRECT -> {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Split-Tunnel VPN Tip: In ExpressVPN or Bitdefender VPN, enable Split Tunneling and route 'PR Social Pro' through your chosen country IP while excluding other apps.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    ProxyMode.NORD_VPN -> {
                        Spacer(Modifier.height(12.dp))
                        ShimmerGradientButton(
                            text = "Country: ${proxyState.selectedNordCountry.name} (${proxyState.selectedNordCountry.code})",
                            icon = Icons.Filled.Public,
                            onClick = { showNordCountryDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "select_nord_country"
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = proxyState.nordUsername,
                            onValueChange = { v -> service.proxyManager.updateDraft { it.copy(nordUsername = v) } },
                            label = { Text("NordVPN Service Username") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = proxyState.nordPassword,
                            onValueChange = { v -> service.proxyManager.updateDraft { it.copy(nordPassword = v) } },
                            label = { Text("NordVPN Service Password") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ProxyMode.CUSTOM -> {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UpstreamProxyType.entries.forEach { type ->
                                ShimmerGradientButton(
                                    text = if (proxyState.customType == type) "✓ ${type.name}" else type.name,
                                    onClick = { service.proxyManager.updateDraft { it.copy(customType = type) } },
                                    modifier = Modifier.weight(1f),
                                    minHeight = 42.dp
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = proxyState.customHost,
                                onValueChange = { v -> service.proxyManager.updateDraft { it.copy(customHost = v) } },
                                label = { Text("Host / IP") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = proxyState.customPort,
                                onValueChange = { v -> service.proxyManager.updateDraft { it.copy(customPort = v) } },
                                label = { Text("Port") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = proxyState.customUsername,
                            onValueChange = { v -> service.proxyManager.updateDraft { it.copy(customUsername = v) } },
                            label = { Text("Username (Optional)") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = proxyState.customPassword,
                            onValueChange = { v -> service.proxyManager.updateDraft { it.copy(customPassword = v) } },
                            label = { Text("Password (Optional)") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = profileLabel,
                                onValueChange = { profileLabel = it },
                                label = { Text("Profile Label (e.g. US #1)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                            ShimmerGradientButton(
                                text = "Save",
                                icon = Icons.Filled.Save,
                                onClick = {
                                    service.proxyManager.saveCustomProfile(profileLabel)
                                    profileLabel = ""
                                },
                                minHeight = 50.dp
                            )
                        }
                    }
                }
                }
            }
            }
            }

            if (proxyState.savedProfiles.isNotEmpty()) {
                ObsidianCard {
                    Text("Saved Proxy Profiles", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    proxyState.savedProfiles.forEach { prof ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianCardElevated)
                                .border(1.dp, SunsetBorderBrush, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prof.label, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "${prof.type.name} • ${prof.host}:${prof.port}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ShimmerGradientButton(
                                    text = "Use",
                                    onClick = {
                                        service.proxyManager.applyProfile(prof)
                                        scope.launch { service.proxyManager.applyProxy() }
                                    },
                                    minHeight = 40.dp
                                )
                                IconButton(onClick = { service.proxyManager.deleteProfile(prof.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete profile", tint = CrimsonError)
                                }
                            }
                        }
                    }
                }
            }

            // Captcha Alarm Volume & Anti-Ban Delay Sliders
            ObsidianCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AlarmSpeakerBadge(size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Captcha / Block Alarm Volume: ${(stats.alarmVolume * 100).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Slider(
                    value = stats.alarmVolume,
                    onValueChange = { v ->
                        statsRepo.setAlarmVolume(v)
                        service.alarmManager.updateVolume(v)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = SunsetOrange,
                        activeTrackColor = SunsetOrange
                    )
                )
                ShimmerGradientButton(
                    text = if (isAlarmRinging) "Stop Test Alarm" else "Test Captcha Alarm",
                    onClick = {
                        if (isAlarmRinging) service.alarmManager.stopAlarm()
                        else service.alarmManager.startAlarm()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "test_alarm_button"
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Anti-Ban Follow Delay: ${stats.antiBanDelaySec}s (+jitter)",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = stats.antiBanDelaySec.toFloat(),
                    onValueChange = { statsRepo.setAntiBanDelay(it.roundToInt()) },
                    valueRange = 3f..6f,
                    steps = 2,
                    colors = SliderDefaults.colors(
                        thumbColor = SunsetOrange,
                        activeTrackColor = SunsetOrange
                    )
                )
            }

            // 24/7 Background Permissions Card
            ObsidianCard {
                Text("24/7 Screen-Off & Termux Persistence", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val overlayGranted = remember(permissionRefreshTick) { Settings.canDrawOverlays(context) }
                ShimmerGradientButton(
                    text = if (overlayGranted) "✓ Screen-Off 1px Overlay Granted" else "Grant Screen-Off Overlay Permission",
                    icon = Icons.Filled.Layers,
                    onClick = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "grant_overlay_button"
                )
                Spacer(Modifier.height(8.dp))
                val ignoringBattery = remember(permissionRefreshTick) {
                    val pm = context.getSystemService(PowerManager::class.java)
                    pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                }
                ShimmerGradientButton(
                    text = if (ignoringBattery) "✓ Unrestricted Battery Enabled" else "Disable Battery Optimization (24/7)",
                    icon = Icons.Filled.BatteryChargingFull,
                    onClick = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }.onFailure {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "disable_battery_opt_button"
                )
            }

            // Sign Out
            ShimmerGradientButton(
                text = "Sign Out",
                icon = Icons.Filled.Logout,
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth(),
                testTag = "sign_out_button"
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showNordCountryDialog) {
        val filtered = remember(countrySearch, proxyState.nordCountries) {
            if (countrySearch.isBlank()) proxyState.nordCountries
            else proxyState.nordCountries.filter {
                it.name.contains(countrySearch, ignoreCase = true) ||
                    it.code.contains(countrySearch, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showNordCountryDialog = false },
            containerColor = ObsidianCardSolid,
            title = { Text("Select NordVPN Country (${proxyState.nordCountries.size})", color = TextPrimary) },
            text = {
                AnimatedDialogEntrance {
                Column(modifier = Modifier.height(360.dp)) {
                    OutlinedTextField(
                        value = countrySearch,
                        onValueChange = { countrySearch = it },
                        label = { Text("Search country...") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filtered.forEach { country ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ObsidianCardElevated)
                                    .clickable {
                                        service.proxyManager.updateDraft { it.copy(selectedNordCountry = country) }
                                        showNordCountryDialog = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(country.name, color = TextPrimary)
                                Text(country.code, color = SunsetOrange, fontFamily = JetBrainsMonoFamily)
                            }
                        }
                    }
                }
                }
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Close",
                    onClick = { showNordCountryDialog = false }
                )
            }
        )
    }
}
