package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.config.AppConfig
import com.example.subscription.DynamicPaymentSettings
import com.example.subscription.PaymentMethod
import com.example.subscription.PaymentRequestRecord
import com.example.subscription.SubscriptionPackage
import com.example.ui.components.AnimatedDialogEntrance
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PaymentMethodBadge
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueGradient
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SubscriptionModuleSwitcher(
    selectedModule: String,
    isPrActive: Boolean,
    isFamsUpActive: Boolean,
    onSelectModule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val modules = listOf(
        Triple(SubscriptionPackage.MODULE_PR_SOCIAL, "PR Social", isPrActive),
        Triple(SubscriptionPackage.MODULE_FAMSUP, "FamsUpTasks", isFamsUpActive)
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DashboardCardColor)
            .border(1.dp, ChipSlateBorder, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        modules.forEach { (moduleId, label, active) ->
            val selected = selectedModule == moduleId
            val bgColor by animateColorAsState(
                targetValue = if (selected) ButtonBlueLight.copy(alpha = 0.22f) else Color.Transparent,
                animationSpec = tween(180),
                label = "sub_mod_bg_$moduleId"
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) ButtonBlueGlow else Color.Transparent,
                animationSpec = tween(180),
                label = "sub_mod_border_$moduleId"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("subscription_module_tab_$moduleId")
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(if (selected) 1.5.dp else 0.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable { onSelectModule(moduleId) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = if (selected) TextPrimary else TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    if (active) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(EmeraldActive.copy(alpha = 0.20f))
                                .border(1.dp, EmeraldActive.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "ON",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = EmeraldActive,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubscriptionTrialCard(
    selectedModule: String,
    isTrialUsed: Boolean,
    isBusy: Boolean,
    onTrialOpened: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val moduleLabel = if (selectedModule == SubscriptionPackage.MODULE_FAMSUP) "FamsUpTasks" else "PR Social"
    val trialGlowTransition = rememberInfiniteTransition(label = "trial_badge_glow_$selectedModule")
    val trialBadgePulse by trialGlowTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isTrialUsed) 1.0f else 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "trial_pulse"
    )
    val trialGlowAlpha by trialGlowTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = if (isTrialUsed) 0.14f else 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "trial_alpha"
    )
    ObsidianCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = trialBadgePulse
                        scaleY = trialBadgePulse
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(SunsetOrange.copy(alpha = trialGlowAlpha))
                    .border(1.dp, SunsetBorderBrush, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CardGiftcard,
                    contentDescription = null,
                    tint = SunsetGold,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("$moduleLabel 4-Hour Free Trial", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "1 Device = 1 $moduleLabel Trial • Join @autoearn25 & return to activate",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        ShimmerGradientButton(
            text = if (isTrialUsed) "$moduleLabel Trial Already Claimed" else "Claim $moduleLabel 4-Hour Free Trial",
            enabled = !isTrialUsed && !isBusy,
            onClick = {
                onTrialOpened(selectedModule)
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.TELEGRAM_TRIAL_URL))
                    context.startActivity(intent)
                }.onFailure {
                    Toast.makeText(context, "Unable to open Telegram link.", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "claim_trial_button"
        )
    }
}

@Composable
fun SubscriptionPackageCard(
    pkg: SubscriptionPackage,
    codeValue: String,
    isBusy: Boolean,
    fieldColors: TextFieldColors,
    onCodeChange: (String) -> Unit,
    onActivateCode: () -> Unit,
    onBuyClick: () -> Unit
) {
    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(pkg.name, style = MaterialTheme.typography.titleMedium)
                    val moduleBadgeText = when (pkg.normalizedModule()) {
                        SubscriptionPackage.MODULE_COMBO -> "COMBO"
                        SubscriptionPackage.MODULE_FAMSUP -> "FAMSUP"
                        else -> null
                    }
                    if (moduleBadgeText != null) {
                        val badgeColor = if (pkg.isCombo()) EmeraldActive else ButtonBlueGlow
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = moduleBadgeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(pkg.description, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = pkg.formattedBdt(),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = SunsetGold,
                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                    )
                )
                Text(
                    text = "${pkg.formattedUsdOrCents()} • ${pkg.durationDays}d",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = codeValue,
                onValueChange = onCodeChange,
                label = { Text("Secret Activation Code") },
                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, tint = SunsetOrange) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activation_code_input_${pkg.id}")
            )
            ShimmerGradientButton(
                text = "Activate",
                onClick = onActivateCode,
                enabled = codeValue.isNotBlank() && !isBusy,
                minHeight = 52.dp,
                testTag = "activate_code_button_${pkg.id}"
            )
        }

        Spacer(Modifier.height(12.dp))

        ShimmerGradientButton(
            text = "Buy Now • ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()})",
            icon = Icons.Filled.ShoppingBag,
            onClick = onBuyClick,
            modifier = Modifier.fillMaxWidth(),
            testTag = "buy_package_button_${pkg.id}"
        )
    }
}

@Composable
fun RecentPaymentRequestCard(req: PaymentRequestRecord) {
    val statusColor = when (req.status.lowercase()) {
        "approved", "accepted", "active", "verified", "completed", "success" -> EmeraldActive
        "rejected", "declined" -> CrimsonError
        else -> AmberWarning
    }
    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(req.packageName, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = "${req.method.uppercase()} • TrxID: ${req.trxId}",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (req.status.lowercase() in listOf("rejected", "declined") && req.rejectReason.isNotBlank()) {
                    Text(
                        text = "Reason: ${req.rejectReason}",
                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonError)
                    )
                }
            }
            Text(
                text = req.status.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = statusColor,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionCheckoutSheet(
    pkg: SubscriptionPackage,
    paymentSettings: DynamicPaymentSettings,
    isBusy: Boolean,
    fieldColors: TextFieldColors,
    onDismiss: () -> Unit,
    onSubmit: (method: PaymentMethod, senderInput: String, trxIdInput: String, screenshotUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var method by remember(pkg.id) { mutableStateOf(PaymentMethod.BKASH) }
    var senderInput by remember(pkg.id) { mutableStateOf("") }
    var trxIdInput by remember(pkg.id) { mutableStateOf("") }
    var screenshotUri by remember(pkg.id) { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) screenshotUri = uri
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianCardSolid
    ) {
        AnimatedDialogEntrance {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Checkout • ${pkg.name}", style = MaterialTheme.typography.headlineSmall)
                val moduleTag = when (pkg.normalizedModule()) {
                    SubscriptionPackage.MODULE_COMBO -> "Combo (PR Social + FamsUpTasks)"
                    SubscriptionPackage.MODULE_FAMSUP -> "FamsUpTasks Module"
                    else -> "PR Social Module"
                }
                Text(
                    text = "$moduleTag • ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()}) • ${pkg.durationDays} Days",
                    style = MaterialTheme.typography.labelSmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentMethod.entries.forEach { pm ->
                        ShimmerGradientButton(
                            text = if (method == pm) "✓ ${pm.displayName}" else pm.displayName,
                            leadingBadge = { PaymentMethodBadge(method = pm, size = 18.dp) },
                            onClick = { method = pm },
                            modifier = Modifier.weight(1f),
                            minHeight = 46.dp,
                            testTag = "pay_method_${pm.id}"
                        )
                    }
                }

                AnimatedContent(
                    targetState = method,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false)
                    },
                    label = "checkout_method_card"
                ) { activeMethod ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianCardElevated)
                            .border(1.dp, SunsetBorderBrush, RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                val accountNumber = paymentSettings.numberFor(activeMethod)
                                PaymentMethodBadge(method = activeMethod, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeMethod.accountLabel, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = accountNumber,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            color = SunsetGold,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                    Text(
                                        text = if (activeMethod == PaymentMethod.BINANCE) {
                                            "Send exact ${pkg.formattedUsdOrCents()}"
                                        } else {
                                            "Send exact ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()})"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(color = EmeraldActive)
                                    )
                                    if (paymentSettings.paymentNote.isNotBlank()) {
                                        Text(
                                            text = paymentSettings.paymentNote,
                                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                        )
                                    }
                                }
                            }
                            val copyNumber = paymentSettings.numberFor(activeMethod)
                            ShimmerGradientButton(
                                text = "Copy",
                                icon = Icons.Filled.ContentCopy,
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(activeMethod.displayName, copyNumber))
                                    Toast.makeText(context, "Copied $copyNumber", Toast.LENGTH_SHORT).show()
                                },
                                minHeight = 44.dp
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = senderInput,
                    onValueChange = { senderInput = it },
                    label = {
                        Text(if (method == PaymentMethod.BINANCE) "Your Binance Pay ID / Email" else "Sender Number")
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = trxIdInput,
                    onValueChange = { trxIdInput = it },
                    label = {
                        Text(if (method == PaymentMethod.BINANCE) "Binance Order / Reference ID" else "Unique TrxID")
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (method == PaymentMethod.BINANCE) {
                    ShimmerGradientButton(
                        text = if (screenshotUri == null) "Select Binance Payment Screenshot" else "Change Screenshot",
                        icon = Icons.Filled.Image,
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "pick_binance_screenshot"
                    )
                    if (screenshotUri != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = screenshotUri,
                                contentDescription = "Selected payment screenshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldActive)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Screenshot ready (auto-compressed <150KB)",
                                style = MaterialTheme.typography.bodyMedium.copy(color = EmeraldActive)
                            )
                        }
                    }
                }

                ShimmerGradientButton(
                    text = "Submit ${method.displayName} Payment",
                    isLoading = isBusy,
                    onClick = { onSubmit(method, senderInput, trxIdInput, screenshotUri) },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "submit_payment_button"
                )

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
