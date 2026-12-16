package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.stats.StatsRepository
import com.example.ui.components.AnimatedStatCounter
import com.example.ui.components.HourglassBadge
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.StaggeredCardReveal
import com.example.ui.components.SunsetButtonGradient
import com.example.ui.components.TrophyBadge
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.util.Locale

@Composable
fun DailyStatsScreen(statsRepo: StatsRepository) {
    val stats by statsRepo.stats.collectAsStateWithLifecycle()
    val logs by statsRepo.logs.collectAsStateWithLifecycle()
    var chartRevealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        chartRevealed = true
    }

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
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrophyBadge(size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Daily Stats & Live Logs", style = MaterialTheme.typography.headlineLarge)
                }
            }

            item {
                StaggeredCardReveal(index = 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ObsidianCard(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InstagramLogoBadge(size = 20.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Today's Tasks", style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.height(6.dp))
                            AnimatedStatCounter(
                                text = "${stats.todayTasks}",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    color = SunsetGold,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )
                            Text(
                                text = "Total: ${stats.totalTasks}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        ObsidianCard(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrophyBadge(size = 20.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Today's Earnings", style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.height(6.dp))
                            AnimatedStatCounter(
                                text = String.format(Locale.US, "+$%.4f", stats.todayEarningsUsd),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    color = EmeraldActive,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )
                            Text(
                                text = "Site: ${stats.siteBalanceText}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            item {
                StaggeredCardReveal(index = 1) {
                    ObsidianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HourglassBadge(size = 24.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Last 7 Days Performance", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(10.dp))
                        if (stats.history.isEmpty()) {
                            Text(
                                "Completed Instagram follow tasks will appear here.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            val maxTasks = (stats.history.maxOfOrNull { it.tasks } ?: 1).coerceAtLeast(1)
                            stats.history.reversed().forEachIndexed { idx, day ->
                                val targetFrac = (day.tasks.toFloat() / maxTasks.toFloat()).coerceIn(0.05f, 1f)
                                val frac by animateFloatAsState(
                                    targetValue = if (chartRevealed) targetFrac else 0f,
                                    animationSpec = tween(
                                        durationMillis = 650,
                                        delayMillis = (idx * 55).coerceAtMost(350),
                                        easing = FastOutSlowInEasing
                                    ),
                                    label = "bar_frac_$idx"
                                )
                                Column(modifier = Modifier.padding(vertical = 5.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = day.date,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                            )
                                        )
                                        Text(
                                            text = "${day.tasks} tasks • $${String.format(Locale.US, "%.4f", day.earningsUsd)}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = EmeraldActive,
                                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                            )
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(ObsidianCardElevated)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(frac)
                                                .fillMaxHeight()
                                                .background(SunsetButtonGradient)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Execution Logs (${logs.size})", style = MaterialTheme.typography.headlineSmall)
                    ShimmerGradientButton(
                        text = "Clear",
                        icon = Icons.Filled.DeleteSweep,
                        onClick = { statsRepo.clearLogs() },
                        minHeight = 42.dp,
                        testTag = "clear_logs_button"
                    )
                }
            }

            if (logs.isEmpty()) {
                item {
                    ObsidianCard {
                        Text(
                            "No logs yet. Start PR Social automation to watch real-time task events.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                items(logs) { entry ->
                    ObsidianCard(contentPadding = PaddingValues(10.dp), animateSize = false) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = entry.timestamp,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = TextMuted,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (entry.isError) CrimsonError else TextPrimary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
