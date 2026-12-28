package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.subscription.PaymentMethod
import com.example.ui.components.AnimatedDialogEntrance
import com.example.ui.components.AnimatedStatCounter
import com.example.ui.components.BentoStatTile
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PaymentMethodBadge
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.StaggeredCardReveal
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.config.FirebaseBootstrap
import com.example.wallet.IgShopCategory
import com.example.wallet.PurchasedIgAccount
import com.example.wallet.ReferralCommissionRecord
import com.example.wallet.WalletRepository
import com.example.wallet.WalletViewModel
import com.example.wallet.formatBdtAmount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    walletViewModel: WalletViewModel
) {
    val context = LocalContext.current
    val uiState by walletViewModel.uiState.collectAsStateWithLifecycle()
    val profile = uiState.profile
    val refCfg = uiState.referralSettings
    val currentUser = remember { FirebaseBootstrap.auth(context)?.currentUser }
    val currentUid = remember(currentUser) { currentUser?.uid.orEmpty() }
    val currentEmail = remember(currentUser) { currentUser?.email.orEmpty() }
    val walletRepo = remember(context) { WalletRepository(context.applicationContext) }
    val coroutineScope = rememberCoroutineScope()
    val referralCommissions by remember(currentUid, walletRepo) {
        walletRepo.observeReferralCommissions(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val liveReferralCount by remember(currentUid, walletRepo) {
        walletRepo.observeLiveReferralCount(currentUid)
    }.collectAsStateWithLifecycle(initialValue = 0)

    var showDepositSheet by remember { mutableStateOf(false) }
    var showWithdrawSheet by remember { mutableStateOf(false) }
    var categoryToConfirm by remember { mutableStateOf<IgShopCategory?>(null) }
    var retroCodeInput by remember { mutableStateOf("") }
    var isLinkingReferrer by remember { mutableStateOf(false) }
    var retroLinkError by remember { mutableStateOf<String?>(null) }
    var retroLinkSuccess by remember { mutableStateOf<String?>(null) }
    var retroLinkedLocally by remember { mutableStateOf(false) }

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
                            ButtonBlueGlow.copy(alpha = 0.14f),
                            SunsetOrange.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        radius = size.maxDimension * 0.65f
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
            // Feedback banner
            item {
                val activeMessage = uiState.errorMessage ?: uiState.infoMessage
                val isError = !uiState.errorMessage.isNullOrBlank()
                AnimatedVisibility(visible = !activeMessage.isNullOrBlank()) {
                    ObsidianCard(
                        borderColor = if (isError) CrimsonError.copy(alpha = 0.7f) else EmeraldActive.copy(alpha = 0.7f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (isError) CrimsonError else EmeraldActive
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            ShimmerGradientButton(
                                text = "OK",
                                onClick = { walletViewModel.clearMessages() },
                                minHeight = 40.dp,
                                testTag = "wallet_dismiss_message_button"
                            )
                        }
                    }
                }
            }

            // Hero Wallet Balance Card
            item {
                StaggeredCardReveal(index = 0) {
                    ObsidianCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ButtonBlueGlow.copy(alpha = 0.18f))
                                    .border(1.dp, ButtonBlueGlow.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountBalanceWallet,
                                    contentDescription = "Wallet Balance",
                                    tint = ButtonBlueGlow,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "IN-APP WALLET",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                )
                                AnimatedStatCounter(
                                    text = profile.formattedBalanceBdt(),
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        color = SunsetGold,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    )
                                )
                                Text(
                                    text = "≈ ${profile.formattedBalanceUsd()} USD • Min Deposit ${formatBdtAmount(refCfg.minDepositBdt)} • Min Withdraw ${formatBdtAmount(refCfg.minWithdrawBdt)}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = TextSecondary,
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ShimmerGradientButton(
                                text = "Deposit",
                                icon = Icons.Filled.AddCircleOutline,
                                onClick = { showDepositSheet = true },
                                modifier = Modifier.weight(1f),
                                testTag = "wallet_deposit_button"
                            )
                            ShimmerGradientButton(
                                text = "Withdraw",
                                icon = Icons.Filled.Outbox,
                                onClick = { showWithdrawSheet = true },
                                modifier = Modifier.weight(1f),
                                testTag = "wallet_withdraw_button"
                            )
                        }
                    }
                }
            }

            // Refer & Earn Card
            item {
                StaggeredCardReveal(index = 1) {
                    ObsidianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SunsetOrange.copy(alpha = 0.16f))
                                    .border(1.dp, SunsetBorderBrush, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CardGiftcard,
                                    contentDescription = "Refer and Earn",
                                    tint = SunsetGold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Refer & Earn", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Earn ${formatPercentLabel(refCfg.commissionPercent)}% instant cash into your wallet every time your referred friends purchase or renew any package!",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianCardElevated)
                                .border(1.dp, SunsetBorderBrush, RoundedCornerShape(12.dp))
                                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "YOUR REFERRAL CODE",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                )
                                Text(
                                    text = profile.referralCode.ifBlank { "Generating..." },
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        color = SunsetGold,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            ShimmerGradientButton(
                                text = "Copy",
                                icon = Icons.Filled.ContentCopy,
                                enabled = profile.referralCode.isNotBlank(),
                                onClick = { copyToClipboard(context, "Referral Code", profile.referralCode) },
                                minHeight = 48.dp,
                                testTag = "copy_referral_code_button"
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BentoStatTile(
                                label = "Total Referrals",
                                value = "$liveReferralCount",
                                valueColor = ButtonBlueGlow,
                                subtitle = "${uiState.referrals.count { it.rewardCredited }} rewarded",
                                tabularValue = true,
                                animateValue = true,
                                modifier = Modifier.weight(1f)
                            )
                            BentoStatTile(
                                label = "Refer Earnings",
                                value = formatBdtAmount(profile.referralEarningsBdt),
                                valueColor = EmeraldActive,
                                subtitle = "Credited to wallet",
                                tabularValue = true,
                                animateValue = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Retroactive Referrer Claim Card (shown only if user has no referrer linked yet)
            if (currentUid.isNotBlank() && profile.referredBy.isBlank() && !retroLinkedLocally) {
                item {
                    StaggeredCardReveal(index = 2) {
                        ObsidianCard(
                            borderColor = SunsetOrange.copy(alpha = 0.45f),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Text(
                                text = "Did someone invite you? Link Referrer",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Missed entering a referral code during sign-up? Enter it once below to credit your inviter.",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = retroCodeInput,
                                    onValueChange = {
                                        retroCodeInput = it.uppercase(Locale.US)
                                        retroLinkError = null
                                    },
                                    label = { Text("Enter their Referral Code") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("retro_referrer_code_input")
                                )
                                ShimmerGradientButton(
                                    text = "Link Referrer",
                                    isLoading = isLinkingReferrer,
                                    enabled = !isLinkingReferrer && retroCodeInput.isNotBlank(),
                                    onClick = {
                                        retroLinkError = null
                                        retroLinkSuccess = null
                                        isLinkingReferrer = true
                                        coroutineScope.launch {
                                            val res = walletRepo.linkPastReferrer(
                                                currentUid = currentUid,
                                                currentEmail = currentEmail,
                                                enteredCode = retroCodeInput
                                            )
                                            isLinkingReferrer = false
                                            if (res.isSuccess) {
                                                val msg = res.getOrNull() ?: "Referrer linked successfully!"
                                                retroLinkSuccess = msg
                                                retroLinkedLocally = true
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            } else {
                                                retroLinkError = res.exceptionOrNull()?.localizedMessage
                                                    ?: "Could not link referral code."
                                            }
                                        }
                                    },
                                    minHeight = 48.dp,
                                    testTag = "retro_link_referrer_button"
                                )
                            }
                            if (!retroLinkError.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = retroLinkError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall.copy(color = CrimsonError)
                                )
                            }
                        }
                    }
                }
            } else if (!retroLinkSuccess.isNullOrBlank()) {
                item {
                    ObsidianCard(
                        borderColor = EmeraldActive.copy(alpha = 0.6f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Text(
                            text = retroLinkSuccess.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(color = EmeraldActive)
                        )
                    }
                }
            }

            // Buy Instagram ID Shop Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InstagramLogoBadge(size = 24.dp)
                    Text(
                        text = "Buy Instagram ID (${uiState.shopCategories.size})",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
            }

            if (uiState.shopCategories.isEmpty()) {
                item {
                    ObsidianCard(contentPadding = PaddingValues(14.dp)) {
                        Text(
                            text = if (uiState.isLoadingShop) {
                                "Loading Instagram ID shop..."
                            } else {
                                "No Instagram ID categories available right now. Check back soon."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                        )
                    }
                }
            } else {
                items(uiState.shopCategories, key = { it.id }) { cat ->
                    val inStock = cat.availableStock > 0
                    val stockColor = if (inStock) EmeraldActive else CrimsonError
                    StaggeredCardReveal(index = 2) {
                        ObsidianCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    InstagramLogoBadge(size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.title,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        if (cat.description.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = cat.description,
                                                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = cat.formattedPriceBdt(),
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            color = SunsetGold,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                    Text(
                                        text = cat.formattedPriceUsd(),
                                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(stockColor.copy(alpha = 0.14f))
                                        .border(1.dp, stockColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Inventory2,
                                        contentDescription = null,
                                        tint = stockColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (inStock) "${cat.availableStock} in stock" else "Out of Stock",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = stockColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                ShimmerGradientButton(
                                    text = if (inStock) "Buy ID" else "Out of Stock",
                                    icon = Icons.Filled.ShoppingBag,
                                    enabled = inStock && !uiState.isBusy,
                                    isLoading = uiState.isBusy,
                                    onClick = { categoryToConfirm = cat },
                                    minHeight = 48.dp,
                                    testTag = "buy_ig_category_${cat.id}"
                                )
                            }
                        }
                    }
                }
            }

            // My Purchased IG IDs
            if (uiState.purchasedAccounts.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "Purchased Accounts",
                            tint = EmeraldActive,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "My Purchased IG IDs (${uiState.purchasedAccounts.size})",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                }
                items(uiState.purchasedAccounts, key = { it.id }) { acc ->
                    PurchasedAccountCard(account = acc, context = context)
                }
            }

            // Recent Wallet Activity (Referral Commissions)
            if (referralCommissions.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Wallet Activity",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                items(referralCommissions.take(20), key = { "comm_${it.id}" }) { comm ->
                    ReferralCommissionCard(record = comm)
                }
            }

            // Recent Deposits
            if (uiState.deposits.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Deposits",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                items(uiState.deposits.take(8), key = { "dep_${it.id}" }) { dep ->
                    val statusColor = statusBadgeColor(dep.status)
                    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatBdtAmount(dep.amountBdt)} • ${dep.method.uppercase()}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "TrxID: ${dep.trxId}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                )
                                if (dep.status.lowercase() in listOf("rejected", "declined") && dep.rejectReason.isNotBlank()) {
                                    Text(
                                        text = "Reason: ${dep.rejectReason}",
                                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonError)
                                    )
                                }
                            }
                            Text(
                                text = dep.status.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            // Recent Withdrawals
            if (uiState.withdrawals.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Withdrawals",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                items(uiState.withdrawals.take(8), key = { "wd_${it.id}" }) { wd ->
                    val statusColor = statusBadgeColor(wd.status)
                    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatBdtAmount(wd.amountBdt)} • ${wd.method.uppercase()}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "To: ${wd.receiverAccount}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                )
                                if (wd.status.lowercase() in listOf("rejected", "declined") && wd.rejectReason.isNotBlank()) {
                                    Text(
                                        text = "Reason: ${wd.rejectReason}",
                                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonError)
                                    )
                                }
                            }
                            Text(
                                text = wd.status.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    // Confirm IG ID Purchase Dialog
    categoryToConfirm?.let { cat ->
        AlertDialog(
            onDismissRequest = { categoryToConfirm = null },
            containerColor = ObsidianCardSolid,
            title = { Text("Confirm Purchase", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = cat.title,
                        style = MaterialTheme.typography.titleMedium.copy(color = SunsetGold)
                    )
                    Text(
                        text = "Deduct ${cat.formattedPriceBdt()} (${cat.formattedPriceUsd()}) from your wallet balance (${profile.formattedBalanceBdt()})?",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                    )
                }
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Confirm Buy",
                    isLoading = uiState.isBusy,
                    onClick = {
                        categoryToConfirm = null
                        walletViewModel.purchaseAccount(cat)
                    },
                    testTag = "confirm_buy_ig_button"
                )
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { categoryToConfirm = null }
                ) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }

    // Purchased Account Success Dialog
    uiState.lastPurchasedAccount?.let { purchased ->
        AlertDialog(
            onDismissRequest = { walletViewModel.dismissPurchasedDialog() },
            containerColor = ObsidianCardSolid,
            icon = {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Purchased",
                    tint = EmeraldActive,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = { Text("Account Purchased!", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = purchased.title,
                        style = MaterialTheme.typography.titleMedium.copy(color = SunsetGold)
                    )
                    CredentialCopyRow(
                        label = "Username",
                        value = purchased.username,
                        context = context,
                        testTag = "purchased_dialog_copy_username"
                    )
                    CredentialCopyRow(
                        label = "Password",
                        value = purchased.password,
                        context = context,
                        testTag = "purchased_dialog_copy_password"
                    )
                    if (purchased.twoFactorCode.isNotBlank()) {
                        CredentialCopyRow(
                            label = "2FA Code",
                            value = purchased.twoFactorCode,
                            context = context,
                            testTag = "purchased_dialog_copy_2fa"
                        )
                    }
                    if (purchased.postPurchaseNote.isNotBlank()) {
                        Text(
                            text = purchased.postPurchaseNote,
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                }
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Done",
                    onClick = { walletViewModel.dismissPurchasedDialog() },
                    testTag = "purchased_dialog_done_button"
                )
            }
        )
    }

    // Deposit Bottom Sheet
    if (showDepositSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var method by remember { mutableStateOf(PaymentMethod.BKASH) }
        var amountInput by remember { mutableStateOf("") }
        var senderInput by remember { mutableStateOf("") }
        var trxIdInput by remember { mutableStateOf("") }
        var screenshotUri by remember { mutableStateOf<Uri?>(null) }

        val photoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) screenshotUri = uri
        }

        ModalBottomSheet(
            onDismissRequest = { showDepositSheet = false },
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
                    Text("Deposit to Wallet", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Minimum deposit: ${formatBdtAmount(refCfg.minDepositBdt)} • Balance updates after admin verification.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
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
                                minHeight = 48.dp,
                                testTag = "wallet_deposit_method_${pm.id}"
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = method,
                        transitionSpec = {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false)
                        },
                        label = "wallet_deposit_method_card"
                    ) { activeMethod ->
                        val accountNumber = uiState.paymentSettings.numberFor(activeMethod)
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
                                    PaymentMethodBadge(method = activeMethod, size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(activeMethod.accountLabel, style = MaterialTheme.typography.bodySmall.copy(color = TextMuted))
                                        Text(
                                            text = accountNumber,
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                color = SunsetGold,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                            )
                                        )
                                    }
                                }
                                ShimmerGradientButton(
                                    text = "Copy",
                                    icon = Icons.Filled.ContentCopy,
                                    onClick = { copyToClipboard(context, activeMethod.displayName, accountNumber) },
                                    minHeight = 48.dp
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("Deposit Amount (BDT)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallet_deposit_amount_input")
                    )

                    OutlinedTextField(
                        value = senderInput,
                        onValueChange = { senderInput = it },
                        label = {
                            Text(if (method == PaymentMethod.BINANCE) "Your Binance Pay ID / Email" else "Sender Number")
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallet_deposit_sender_input")
                    )

                    OutlinedTextField(
                        value = trxIdInput,
                        onValueChange = { trxIdInput = it },
                        label = {
                            Text(if (method == PaymentMethod.BINANCE) "Binance Order / Reference ID" else "Unique TrxID")
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallet_deposit_trxid_input")
                    )

                    ShimmerGradientButton(
                        text = if (screenshotUri == null) {
                            if (method == PaymentMethod.BINANCE) "Select Binance Screenshot (Required)" else "Attach Screenshot (Optional)"
                        } else {
                            "Change Screenshot"
                        },
                        icon = Icons.Filled.Image,
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "wallet_deposit_screenshot_button"
                    )

                    if (screenshotUri != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = screenshotUri,
                                contentDescription = "Selected deposit screenshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldActive)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Screenshot ready (compressed <150KB)",
                                style = MaterialTheme.typography.bodySmall.copy(color = EmeraldActive)
                            )
                        }
                    }

                    ShimmerGradientButton(
                        text = "Submit ${method.displayName} Deposit",
                        isLoading = uiState.isBusy,
                        onClick = {
                            walletViewModel.submitDeposit(
                                method = method,
                                amountText = amountInput,
                                senderInput = senderInput,
                                trxIdInput = trxIdInput,
                                screenshotUri = screenshotUri
                            ) {
                                showDepositSheet = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "wallet_submit_deposit_button"
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    // Withdraw Bottom Sheet
    if (showWithdrawSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var method by remember { mutableStateOf(PaymentMethod.BKASH) }
        var receiverInput by remember { mutableStateOf("") }
        var amountInput by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { showWithdrawSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianCardSolid
        ) {
            AnimatedDialogEntrance {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Withdraw Balance", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Available: ${profile.formattedBalanceBdt()} (${profile.formattedBalanceUsd()}) • Minimum: ${formatBdtAmount(refCfg.minWithdrawBdt)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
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
                                minHeight = 48.dp,
                                testTag = "wallet_withdraw_method_${pm.id}"
                            )
                        }
                    }

                    OutlinedTextField(
                        value = receiverInput,
                        onValueChange = { receiverInput = it },
                        label = {
                            Text(if (method == PaymentMethod.BINANCE) "Your Binance Pay ID / Email" else "Receiver ${method.displayName} Number")
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallet_withdraw_receiver_input")
                    )

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("Withdraw Amount (BDT)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallet_withdraw_amount_input")
                    )

                    ShimmerGradientButton(
                        text = "Submit ${method.displayName} Withdrawal",
                        isLoading = uiState.isBusy,
                        onClick = {
                            walletViewModel.submitWithdrawal(
                                method = method,
                                receiverAccount = receiverInput,
                                amountText = amountInput
                            ) {
                                showWithdrawSheet = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "wallet_submit_withdraw_button"
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PurchasedAccountCard(
    account: PurchasedIgAccount,
    context: Context
) {
    val dateLabel = remember(account.purchasedAtMillis) {
        if (account.purchasedAtMillis <= 0L) "" else {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(account.purchasedAtMillis))
        }
    }
    ObsidianCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    InstagramLogoBadge(size = 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = account.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (dateLabel.isNotBlank()) "${formatBdtAmount(account.priceBdt)} • $dateLabel" else formatBdtAmount(account.priceBdt),
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
            }

            CredentialCopyRow(
                label = "Username",
                value = account.username,
                context = context,
                testTag = "copy_ig_username_${account.id}"
            )
            CredentialCopyRow(
                label = "Password",
                value = account.password,
                context = context,
                testTag = "copy_ig_password_${account.id}"
            )
            if (account.twoFactorCode.isNotBlank()) {
                CredentialCopyRow(
                    label = "2FA Code",
                    value = account.twoFactorCode,
                    context = context,
                    testTag = "copy_ig_2fa_${account.id}"
                )
            }
            if (account.postPurchaseNote.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AmberWarning.copy(alpha = 0.10f))
                        .border(1.dp, AmberWarning.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = account.postPurchaseNote,
                        style = MaterialTheme.typography.bodySmall.copy(color = AmberWarning)
                    )
                }
            }
        }
    }
}

@Composable
private fun CredentialCopyRow(
    label: String,
    value: String,
    context: Context,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianCardElevated)
            .border(1.dp, ButtonBlueGlow.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { copyToClipboard(context, label, value) },
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                tint = ButtonBlueGlow,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ReferralCommissionCard(
    record: ReferralCommissionRecord
) {
    val dateLabel = remember(record.timestampMillis) {
        if (record.timestampMillis <= 0L) "" else {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(record.timestampMillis))
        }
    }
    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Referral Bonus (${formatPercentLabel(record.percent)}%)",
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = "From ${record.fromUserEmail.ifBlank { "referred user" }} • Package ${formatPlainBdt(record.packagePriceBdt)} ৳",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (dateLabel.isNotBlank()) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "+৳${formatPlainBdt(record.amountBdt)}",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = EmeraldActive,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                )
            )
        }
    }
}

private fun formatPercentLabel(percent: Double): String {
    return if (percent % 1.0 == 0.0) {
        percent.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", percent).trimEnd('0').trimEnd('.')
    }
}

private fun formatPlainBdt(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount)
    }
}

private fun statusBadgeColor(status: String): Color = when (status.lowercase()) {
    "approved", "accepted", "active", "verified", "completed", "success" -> EmeraldActive
    "rejected", "declined" -> CrimsonError
    else -> AmberWarning
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}
