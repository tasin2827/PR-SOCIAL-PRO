package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.config.AppConfig
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DeveloperSupportDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AnimatedDialogEntrance {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                shape = RoundedCornerShape(22.dp),
                color = ObsidianCardSolid,
                border = androidx.compose.foundation.BorderStroke(1.dp, SunsetBorderBrush)
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        DeveloperSupportAvatar(size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Developer Support",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = "Official channels, direct contact & help",
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
                                maxLines = 2
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("dev_dialog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close Developer Support",
                            tint = TextSecondary
                        )
                    }
                }

                // 1) Telegram Channel / Group
                SupportChannelCard(
                    badge = { TelegramLogoBadge(size = 40.dp) },
                    title = "Telegram Channel / Group",
                    handle = "@autoearn25",
                    subtitle = "Updates, notices & community",
                    buttonLabel = "Join",
                    testTag = "dev_card_telegram_group",
                    onClick = { openExternalLink(context, AppConfig.TELEGRAM_GROUP_URL) }
                )

                // 2) Developer WhatsApp
                SupportChannelCard(
                    badge = { WhatsAppLogoBadge(size = 40.dp) },
                    title = "Developer WhatsApp",
                    handle = "01586121973",
                    subtitle = "Direct WhatsApp support",
                    buttonLabel = "Chat",
                    testTag = "dev_card_whatsapp",
                    onClick = { openExternalLink(context, AppConfig.DEVELOPER_WHATSAPP_URL) }
                )

                // 3) Developer Telegram
                SupportChannelCard(
                    badge = { TelegramLogoBadge(size = 40.dp) },
                    title = "Developer Telegram",
                    handle = "@tasinjami",
                    subtitle = "Direct Telegram support",
                    buttonLabel = "Message",
                    testTag = "dev_card_telegram_dm",
                    onClick = { openExternalLink(context, AppConfig.DEVELOPER_TELEGRAM_URL) }
                )

                // 4) Setup Video Guide
                SupportChannelCard(
                    badge = { VideoGuideBadge(size = 40.dp) },
                    title = "Setup Video Guide",
                    handle = "24/7 Walkthrough",
                    subtitle = "How to setup & run 24/7",
                    buttonLabel = "Watch",
                    testTag = "dev_card_setup_guide",
                    onClick = { openExternalLink(context, AppConfig.SETUP_GUIDE_URL) }
                )

                Text(
                    text = "App version & name (${AppConfig.APP_NAME}) are included automatically for faster support.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                )

                ShimmerGradientButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "dev_dialog_bottom_close"
                )
            }
        }
        }
    }
}

@Composable
private fun SupportChannelCard(
    badge: @Composable () -> Unit,
    title: String,
    handle: String,
    subtitle: String,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(shape)
            .background(ObsidianCardElevated)
            .border(1.dp, SunsetBorderBrush, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            badge()
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = handle,
                    style = MaterialTheme.typography.labelLarge.copy(
                        color = ButtonBlueGlow,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        ShimmerGradientButton(
            text = buttonLabel,
            onClick = onClick,
            minHeight = 42.dp
        )
    }
}

private fun openExternalLink(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open link: $url", Toast.LENGTH_SHORT).show()
    }
}
