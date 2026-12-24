package com.example.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueGradient
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.HindSiliguriFontFamily
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

object OnboardingPreferences {
    private const val PREFS_NAME = "pr_social_onboarding_prefs"
    private const val KEY_COMPLETED = "has_completed_onboarding"

    fun isCompleted(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPLETED, false)
    }

    fun markCompleted(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPLETED, true)
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPLETED, false)
            .apply()
    }
}

object OnboardingAnchorKeys {
    const val PERMISSIONS_CARD = "permissions_card"
    const val TRIAL_CARD = "trial_card"
    const val MODE_HOUR_SECTION = "mode_hour_section"
    const val START_BUTTON = "start_button"
    const val NAV_DASHBOARD = "nav_dashboard"
    const val NAV_AUTOMATION = "nav_automation"
    const val NAV_SETTINGS = "nav_settings"
    const val LIVE_TAB_PR_SOCIAL = "live_tab_pr_social"
    const val LIVE_LOGIN_BUTTONS = "live_login_buttons"
    const val TOP_BAR_MORE_MENU = "top_bar_more_menu"
}

@Stable
class OnboardingAnchorRegistry {
    val bounds = mutableStateMapOf<String, Rect>()

    fun set(key: String, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f) {
            bounds[key] = rect
        }
    }

    fun resolve(primaryKey: String, fallbackKey: String? = null): Rect? {
        return bounds[primaryKey] ?: fallbackKey?.let { bounds[it] }
    }
}

fun Modifier.onboardingAnchor(
    registry: OnboardingAnchorRegistry?,
    key: String
): Modifier {
    if (registry == null) return this
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            registry.set(key, coords.boundsInRoot())
        }
    }
}

enum class OnboardingLang { BN, EN }

data class OnboardingStepSpec(
    val id: Int,
    val primaryAnchor: String,
    val fallbackAnchor: String,
    val preferredTab: Int,
    val titleBn: String,
    val bodyBn: String,
    val titleEn: String,
    val bodyEn: String
)

val ONBOARDING_STEPS: List<OnboardingStepSpec> = listOf(
    OnboardingStepSpec(
        id = 1,
        primaryAnchor = OnboardingAnchorKeys.PERMISSIONS_CARD,
        fallbackAnchor = OnboardingAnchorKeys.NAV_SETTINGS,
        preferredTab = 0,
        titleBn = "পারমিশন চালু করুন",
        bodyBn = "২৪/৭ স্ক্রিন-অফ অটোমেশন নির্বিঘ্নে চালাতে Overlay, Unrestricted Battery এবং Autostart পারমিশন চালু করুন।",
        titleEn = "Enable Permissions",
        bodyEn = "Turn on Overlay, Unrestricted Battery, and Autostart so 24/7 screen-off automation runs smoothly."
    ),
    OnboardingStepSpec(
        id = 2,
        primaryAnchor = OnboardingAnchorKeys.TRIAL_CARD,
        fallbackAnchor = OnboardingAnchorKeys.NAV_DASHBOARD,
        preferredTab = 0,
        titleBn = "ফ্রি ট্রায়াল বা প্যাকেজ",
        bodyBn = "শুরু করতে ৪ ঘণ্টার ফ্রি ট্রায়াল ক্লেইম করুন অথবা আপনার পছন্দের প্যাকেজ অ্যাক্টিভ করুন।",
        titleEn = "Free Trial or Package",
        bodyEn = "Claim your 4-Hour Free Trial or activate a subscription package right here to unlock automation."
    ),
    OnboardingStepSpec(
        id = 3,
        primaryAnchor = OnboardingAnchorKeys.LIVE_TAB_PR_SOCIAL,
        fallbackAnchor = OnboardingAnchorKeys.NAV_AUTOMATION,
        preferredTab = 1,
        titleBn = "PR Social লগইন করুন",
        bodyBn = "নিচের Automation ট্যাব খুলে PR Social ওয়েবসাইটে আপনার অ্যাকাউন্ট দিয়ে একবার লগইন করে নিন।",
        titleEn = "Log into PR Social",
        bodyEn = "Open the Automation tab and sign in to your pr.social account once inside the live browser."
    ),
    OnboardingStepSpec(
        id = 4,
        primaryAnchor = OnboardingAnchorKeys.LIVE_LOGIN_BUTTONS,
        fallbackAnchor = OnboardingAnchorKeys.NAV_AUTOMATION,
        preferredTab = 1,
        titleBn = "IG ও TT লগইন",
        bodyBn = "উপরের IG Login ও TT Login বাটনে ট্যাপ করে Instagram এবং TikTok অ্যাকাউন্টে লগইন করে রাখুন।",
        titleEn = "IG & TT Login",
        bodyEn = "Tap IG Login and TT Login to keep both your Instagram and TikTok accounts signed in."
    ),
    OnboardingStepSpec(
        id = 5,
        primaryAnchor = OnboardingAnchorKeys.MODE_HOUR_SECTION,
        fallbackAnchor = OnboardingAnchorKeys.NAV_DASHBOARD,
        preferredTab = 0,
        titleBn = "মোড ও সময় বেছে নিন",
        bodyBn = "Instagram Only, TikTok Only বা Both (IG + TT Parallel) মোড এবং কত ঘণ্টা চলবে তা সিলেক্ট করুন।",
        titleEn = "Select Mode & Timer",
        bodyEn = "Choose Instagram Only, TikTok Only, or Both (Parallel) and pick how many hours to run."
    ),
    OnboardingStepSpec(
        id = 6,
        primaryAnchor = OnboardingAnchorKeys.START_BUTTON,
        fallbackAnchor = OnboardingAnchorKeys.NAV_DASHBOARD,
        preferredTab = 0,
        titleBn = "অটোমেশন শুরু করুন",
        bodyBn = "সব প্রস্তুত! Start বাটনে ট্যাপ করলেই ২৪/৭ ব্যাকগ্রাউন্ড ইঞ্জিন স্বয়ংক্রিয়ভাবে কাজ শুরু করবে।",
        titleEn = "Start Automation",
        bodyEn = "Everything is ready! Tap Start to launch the 24/7 background engine automatically."
    ),
    OnboardingStepSpec(
        id = 7,
        primaryAnchor = OnboardingAnchorKeys.TOP_BAR_MORE_MENU,
        fallbackAnchor = OnboardingAnchorKeys.TOP_BAR_MORE_MENU,
        preferredTab = 0,
        titleBn = "মেনু ও সাপোর্ট",
        bodyBn = "উপরের ⋮ মেনু থেকে Human Touch & Speed, এই Setup Guide এবং Developer সাপোর্ট যেকোনো সময় পাবেন।",
        titleEn = "Menu & Support",
        bodyEn = "Tap the ⋮ menu anytime for Human Touch & Speed, replaying this Setup Guide, and Developer support."
    )
)

@Composable
fun OnboardingGuideOverlay(
    currentStepIndex: Int,
    registry: OnboardingAnchorRegistry,
    onStepChange: (Int) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeIndex = currentStepIndex.coerceIn(0, ONBOARDING_STEPS.lastIndex)
    val step = ONBOARDING_STEPS[safeIndex]
    val totalSteps = ONBOARDING_STEPS.size
    var lang by remember { mutableStateOf(OnboardingLang.BN) }
    var tooltipSize by remember { mutableStateOf(IntSize.Zero) }
    var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }

    val density = LocalDensity.current
    val pulseTransition = rememberInfiniteTransition(label = "spotlight_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "spotlight_alpha"
    )
    val pulsePadDp by pulseTransition.animateFloat(
        initialValue = 5f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "spotlight_pad"
    )

    val isBn = lang == OnboardingLang.BN
    val activeFont = if (isBn) HindSiliguriFontFamily else MaterialTheme.typography.bodyMedium.fontFamily

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                rootOriginInWindow = Offset(bounds.left, bounds.top)
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { /* consume taps so background controls are not triggered accidentally */ }
            )
    ) {
        val screenWidthPx = with(density) { maxWidth.toPx() }
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val padPx = with(density) { 8.dp.toPx() }
        val pulsePadPx = with(density) { pulsePadDp.dp.toPx() }
        val cornerPx = with(density) { 16.dp.toPx() }
        val gapPx = with(density) { 14.dp.toPx() }
        val edgeMarginPx = with(density) { 14.dp.toPx() }
        val topSafePx = with(density) { 42.dp.toPx() }
        val bottomSafePx = with(density) { 28.dp.toPx() }

        val rawRect = registry.resolve(step.primaryAnchor, step.fallbackAnchor)
        val targetRect = remember(rawRect, rootOriginInWindow, screenWidthPx, screenHeightPx) {
            rawRect?.let { r ->
                Rect(
                    left = (r.left - rootOriginInWindow.x - padPx).coerceAtLeast(4f),
                    top = (r.top - rootOriginInWindow.y - padPx).coerceAtLeast(4f),
                    right = (r.right - rootOriginInWindow.x + padPx).coerceAtMost(screenWidthPx - 4f),
                    bottom = (r.bottom - rootOriginInWindow.y + padPx).coerceAtMost(screenHeightPx - 4f)
                ).takeIf { it.width > 12f && it.height > 12f }
            }
        }

        // Dimmed backdrop with smooth cutout & pulsing electric-blue spotlight ring
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawRect(color = Color.Black.copy(alpha = 0.72f))
            if (targetRect != null) {
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(targetRect.left, targetRect.top),
                    size = Size(targetRect.width, targetRect.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    blendMode = BlendMode.Clear
                )
                // Soft outer breathing ring
                drawRoundRect(
                    color = ButtonBlueGlow.copy(alpha = pulseAlpha * 0.45f),
                    topLeft = Offset(targetRect.left - pulsePadPx, targetRect.top - pulsePadPx),
                    size = Size(targetRect.width + pulsePadPx * 2f, targetRect.height + pulsePadPx * 2f),
                    cornerRadius = CornerRadius(cornerPx + pulsePadPx * 0.6f, cornerPx + pulsePadPx * 0.6f),
                    style = Stroke(width = 2.dp.toPx())
                )
                // Crisp inner electric-blue border
                drawRoundRect(
                    color = ButtonBlueGlow.copy(alpha = 0.92f),
                    topLeft = Offset(targetRect.left, targetRect.top),
                    size = Size(targetRect.width, targetRect.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }

        // Smart tooltip positioning: prefer RIGHT when spacious, else BELOW / ABOVE clamped safely
        val preferredCardWidthPx = with(density) { 330.dp.toPx() }.coerceAtMost(screenWidthPx - edgeMarginPx * 2f)
        val rightSpacePx = targetRect?.let { screenWidthPx - it.right - gapPx - edgeMarginPx } ?: 0f
        val placeToRight = targetRect != null && rightSpacePx >= with(density) { 210.dp.toPx() }
        val cardMaxWidthDp = with(density) {
            (if (placeToRight) rightSpacePx.coerceAtMost(preferredCardWidthPx) else preferredCardWidthPx).toDp()
        }

        val cardW = if (tooltipSize.width > 0) tooltipSize.width.toFloat() else with(density) { cardMaxWidthDp.toPx() }
        val cardH = if (tooltipSize.height > 0) tooltipSize.height.toFloat() else with(density) { 220.dp.toPx() }

        val targetOffset = if (targetRect == null) {
            Offset(
                x = ((screenWidthPx - cardW) / 2f).coerceAtLeast(edgeMarginPx),
                y = ((screenHeightPx - cardH) / 2f).coerceAtLeast(topSafePx)
            )
        } else if (placeToRight) {
            Offset(
                x = (targetRect.right + gapPx).coerceIn(edgeMarginPx, (screenWidthPx - cardW - edgeMarginPx).coerceAtLeast(edgeMarginPx)),
                y = (targetRect.center.y - cardH / 2f).coerceIn(topSafePx, (screenHeightPx - cardH - bottomSafePx).coerceAtLeast(topSafePx))
            )
        } else {
            val centeredX = (targetRect.center.x - cardW / 2f)
                .coerceIn(edgeMarginPx, (screenWidthPx - cardW - edgeMarginPx).coerceAtLeast(edgeMarginPx))
            val belowSpace = screenHeightPx - targetRect.bottom - bottomSafePx
            val y = if (belowSpace >= cardH + gapPx) {
                targetRect.bottom + gapPx
            } else {
                (targetRect.top - cardH - gapPx).coerceIn(topSafePx, (screenHeightPx - cardH - bottomSafePx).coerceAtLeast(topSafePx))
            }
            Offset(centeredX, y)
        }

        val animX by animateDpAsState(
            targetValue = with(density) { targetOffset.x.toDp() },
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "tooltip_x"
        )
        val animY by animateDpAsState(
            targetValue = with(density) { targetOffset.y.toDp() },
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "tooltip_y"
        )

        Surface(
            modifier = Modifier
                .offset { IntOffset(with(density) { animX.toPx() }.roundToInt(), with(density) { animY.toPx() }.roundToInt()) }
                .widthIn(max = cardMaxWidthDp)
                .fillMaxWidth()
                .onSizeChanged { tooltipSize = it }
                .testTag("onboarding_tooltip_card"),
            shape = RoundedCornerShape(20.dp),
            color = ObsidianCardSolid.copy(alpha = 0.96f),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, ButtonBlueGlow.copy(alpha = 0.65f)),
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header row: Step pill + Language toggle (বাংলা default | English)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ButtonBlueLight.copy(alpha = 0.2f))
                                .border(1.dp, ButtonBlueGlow.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = null,
                                tint = SunsetGold,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "${safeIndex + 1} / $totalSteps",
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = ButtonBlueGlow,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    // Compact language toggle with >=48dp touch height
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, ButtonBlueLight.copy(alpha = 0.35f), RoundedCornerShape(999.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LangPillOption(
                            label = "বাংলা",
                            selected = isBn,
                            useBanglaFont = true,
                            onClick = { lang = OnboardingLang.BN },
                            testTag = "onboarding_lang_bn"
                        )
                        LangPillOption(
                            label = "EN",
                            selected = !isBn,
                            useBanglaFont = false,
                            onClick = { lang = OnboardingLang.EN },
                            testTag = "onboarding_lang_en"
                        )
                    }
                }

                // Animated step progress dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(totalSteps) { i ->
                        val active = i == safeIndex
                        val done = i < safeIndex
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 22.dp else 7.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "dot_w_$i"
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        active -> ButtonBlueGlow
                                        done -> ButtonBlueLight.copy(alpha = 0.85f)
                                        else -> Color.White.copy(alpha = 0.2f)
                                    }
                                )
                        )
                    }
                }

                // Animated Step Title & Body
                AnimatedContent(
                    targetState = Triple(safeIndex, lang, step),
                    transitionSpec = {
                        (fadeIn(tween(200)) + scaleIn(initialScale = 0.96f, animationSpec = tween(200)) +
                            slideInHorizontally(tween(220)) { if (targetState.first >= initialState.first) it / 8 else -it / 8 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { if (targetState.first >= initialState.first) -it / 8 else it / 8 })
                    },
                    label = "onboarding_step_content"
                ) { (_, curLang, curStep) ->
                    val showBn = curLang == OnboardingLang.BN
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (showBn) curStep.titleBn else curStep.titleEn,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontFamily = if (showBn) HindSiliguriFontFamily else MaterialTheme.typography.titleMedium.fontFamily,
                                fontSize = if (showBn) 18.sp else 16.sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (showBn) curStep.bodyBn else curStep.bodyEn,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextSecondary,
                                fontFamily = activeFont,
                                fontSize = if (showBn) 14.sp else 13.sp,
                                lineHeight = if (showBn) 22.sp else 19.sp
                            )
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))

                // Footer controls: 1-tap Skip (always visible) + Back + Gradient Next/Finish
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1-tap Skip button (48dp touch target)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onComplete)
                            .padding(horizontal = 8.dp)
                            .testTag("onboarding_skip_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Skip guide",
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isBn) "স্কিপ করুন" else "Skip",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = TextMuted,
                                    fontFamily = activeFont,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (safeIndex > 0) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, ButtonBlueLight.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                    .clickable { onStepChange(safeIndex - 1) }
                                    .testTag("onboarding_back_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = if (isBn) "পেছনে" else "Back",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        val isLast = safeIndex == totalSteps - 1
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ButtonBlueGradient)
                                .border(1.dp, ButtonBlueGlow.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isLast) onComplete() else onStepChange(safeIndex + 1)
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag(if (isLast) "onboarding_finish_button" else "onboarding_next_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when {
                                        isLast && isBn -> "শুরু করুন"
                                        isLast -> "Finish"
                                        isBn -> "পরবর্তী"
                                        else -> "Next"
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = Color.White,
                                        fontFamily = activeFont,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = if (isLast) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LangPillOption(
    label: String,
    selected: Boolean,
    useBanglaFont: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) ButtonBlueLight.copy(alpha = 0.35f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = if (selected) Color.White else TextMuted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontFamily = if (useBanglaFont) HindSiliguriFontFamily else MaterialTheme.typography.labelSmall.fontFamily
            ),
            maxLines = 1
        )
    }
}
