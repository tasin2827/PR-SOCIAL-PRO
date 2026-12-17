package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationPreferences
import com.example.automation.AutomationSpeed
import com.example.ui.theme.ButtonBlueDeep
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.DashboardCardBorder
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun HumanTouchSpeedDialog(
    prefs: AutomationPreferences,
    onDismiss: () -> Unit
) {
    val settings by prefs.settings.collectAsStateWithLifecycle()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AnimatedDialogEntrance {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                shape = RoundedCornerShape(20.dp),
                color = DashboardCardColor,
                border = BorderStroke(1.dp, DashboardCardBorder)
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ButtonBlueLight.copy(alpha = 0.18f))
                                .border(1.dp, ButtonBlueGlow.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = "Human Touch & Speed",
                                tint = ButtonBlueGlow,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Human Touch & Speed",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "Natural finger taps, hourly quota & pacing",
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("human_touch_dialog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = TextSecondary
                        )
                    }
                }

                // Human Touch Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianCardElevated)
                        .border(1.dp, DashboardCardBorder, RoundedCornerShape(16.dp))
                        .clickable { prefs.setHumanTouchEnabled(!settings.humanTouchEnabled) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Human Touch",
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                        )
                        Text(
                            text = "Simulate natural human finger taps & micro-jitter",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = settings.humanTouchEnabled,
                        onCheckedChange = { prefs.setHumanTouchEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = ButtonBlueLight,
                            uncheckedThumbColor = TextMuted,
                            uncheckedTrackColor = DashboardCardColor
                        ),
                        modifier = Modifier.testTag("human_touch_switch")
                    )
                }

                // Follows / Hour Limit
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Follows / Hour",
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                        )
                        Text(
                            text = if (settings.hourlyFollowLimit < 0) {
                                "Used: ${settings.recentFollowsLastHour} / ∞"
                            } else {
                                "Used: ${settings.recentFollowsLastHour} / ${settings.hourlyFollowLimit}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(color = ButtonBlueGlow)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutomationPreferences.HOURLY_LIMIT_OPTIONS.forEach { limit ->
                            val selected = settings.hourlyFollowLimit == limit
                            val label = if (limit < 0) "Unlimited (∞)" else "$limit/hr"
                            val chipShape = RoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .testTag("hourly_limit_chip_$limit")
                                    .heightIn(min = 48.dp)
                                    .clip(chipShape)
                                    .background(Color.Transparent, chipShape)
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) ButtonBlueLight else ChipSlateBorder,
                                        shape = chipShape
                                    )
                                    .clickable { prefs.setHourlyFollowLimit(limit) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = if (selected) Color.White else TextMuted,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Smart IG Safety Cooldown Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianCardElevated)
                        .border(1.dp, DashboardCardBorder, RoundedCornerShape(16.dp))
                        .clickable { prefs.setSmartIgCooldownEnabled(!settings.smartIgCooldownEnabled) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart IG Safety Cooldown",
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                        )
                        Text(
                            text = "Adds a healthy account cool-down buffer after hitting the hourly limit so your Instagram ID stays safe during 24H runs.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = settings.smartIgCooldownEnabled,
                        onCheckedChange = { prefs.setSmartIgCooldownEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = ButtonBlueLight,
                            uncheckedThumbColor = TextMuted,
                            uncheckedTrackColor = DashboardCardColor
                        ),
                        modifier = Modifier.testTag("smart_ig_cooldown_switch")
                    )
                }

                // Automation Speed
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = null,
                            tint = ButtonBlueGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Automation Speed",
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                        )
                    }

                    AutomationSpeed.entries.forEach { preset ->
                        val selected = settings.speed == preset
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("speed_preset_${preset.id}")
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .background(
                                    if (selected) ButtonBlueDeep.copy(alpha = 0.24f) else ObsidianCardElevated
                                )
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) ButtonBlueLight else ChipSlateBorder,
                                    shape = shape
                                )
                                .clickable { prefs.setSpeed(preset) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = if (selected) Color.White else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = ButtonBlueGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                ShimmerGradientButton(
                    text = "Done",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "human_touch_dialog_done"
                )
            }
        }
        }
    }
}
