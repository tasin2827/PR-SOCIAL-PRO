package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthRepository
import com.example.auth.AuthViewModel
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PrBrandBadge
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private data class AuthHeroHeadline(
    val title: String,
    val subtitle: String
)

private val AUTH_HERO_HEADLINES = listOf(
    AuthHeroHeadline(
        title = "Automate Your PR Social",
        subtitle = "Hands-free Instagram follow automation"
    ),
    AuthHeroHeadline(
        title = "Earning While Sleeping",
        subtitle = "24/7 smart background task engine"
    ),
    AuthHeroHeadline(
        title = "Human-Touch Precision",
        subtitle = "Natural pacing with built-in safety"
    )
)

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    initialDeviceError: String? = null,
    onClearDeviceError: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var isSignUpMode by rememberSaveable { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var telegramUsername by remember { mutableStateOf("") }
    var referralCode by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var resetEmail by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SunsetOrange,
        unfocusedBorderColor = SunsetOrange.copy(alpha = 0.35f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = TextSecondary,
        unfocusedLabelColor = TextMuted,
        cursorColor = SunsetOrange
    )

    val ambientTransition = rememberInfiniteTransition(label = "auth_ambient_glow")
    val orbShift by ambientTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_shift"
    )

    var headlineIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3200L)
            headlineIndex = (headlineIndex + 1) % AUTH_HERO_HEADLINES.size
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060913))
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        // Ambient animated glow orbs + subtle micro-dot grid behind upper AuthScreen
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dotSpacing = 24.dp.toPx()
            val dotRadius = 1.dp.toPx()
            val maxGridY = size.height * 0.58f
            var y = dotSpacing * 0.5f
            while (y < maxGridY) {
                var x = dotSpacing * 0.5f
                while (x < size.width) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.05f),
                        radius = dotRadius,
                        center = Offset(x, y)
                    )
                    x += dotSpacing
                }
                y += dotSpacing
            }

            val orb1Center = Offset(
                x = size.width * (0.22f + 0.14f * orbShift),
                y = size.height * (0.14f + 0.05f * orbShift)
            )
            val orb1Radius = size.maxDimension * (0.42f + 0.06f * orbShift)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2563EB).copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = orb1Center,
                    radius = orb1Radius
                ),
                center = orb1Center,
                radius = orb1Radius
            )

            val orb2Center = Offset(
                x = size.width * (0.82f - 0.12f * orbShift),
                y = size.height * (0.24f - 0.04f * orbShift)
            )
            val orb2Radius = size.maxDimension * (0.36f + 0.05f * (1f - orbShift))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0EA5E9).copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = orb2Center,
                    radius = orb2Radius
                ),
                center = orb2Center,
                radius = orb2Radius
            )
        }

        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrBrandBadge(size = 48.dp)
                InstagramLogoBadge(size = 38.dp)
            }

            Spacer(Modifier.height(12.dp))

            AnimatedContent(
                targetState = AUTH_HERO_HEADLINES[headlineIndex],
                transitionSpec = {
                    (fadeIn(tween(360)) + slideInVertically(tween(360)) { it / 3 }) togetherWith
                        (fadeOut(tween(240)) + slideOutVertically(tween(240)) { -it / 3 })
                },
                label = "auth_rotating_headlines"
            ) { item ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.SansSerif,
                            color = TextSecondary
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            AutoFollowShowcaseWidget(modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(18.dp))

            ObsidianCard {
                Text(
                    text = if (isSignUpMode) "Create Account" else "Login",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isSignUpMode) {
                        "Bind this account securely to your device"
                    } else {
                        "Sign in to your bound device"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
                Spacer(Modifier.height(14.dp))

                val safeInitialError = if (
                    isSignUpMode && initialDeviceError == AuthRepository.SESSION_CONFLICT_MESSAGE
                ) {
                    null
                } else {
                    initialDeviceError
                }
                val combinedError = uiState.errorMessage ?: safeInitialError
                val showForceLogin = !isSignUpMode && (
                    uiState.showForceLoginOption ||
                        combinedError == AuthRepository.SESSION_CONFLICT_MESSAGE
                    )

                AnimatedVisibility(visible = !combinedError.isNullOrBlank()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (showForceLogin) 10.dp else 12.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CrimsonError.copy(alpha = 0.16f))
                                .border(1.dp, CrimsonError.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = combinedError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = CrimsonError,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                        if (showForceLogin) {
                            ShimmerGradientButton(
                                text = "Force Login & End Other Session",
                                onClick = {
                                    onClearDeviceError()
                                    viewModel.loginWithEmail(
                                        email = email,
                                        password = password,
                                        forceLogin = true
                                    )
                                },
                                isLoading = uiState.isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                testTag = "auth_force_login_button"
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = !uiState.infoMessage.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(EmeraldActive.copy(alpha = 0.15f))
                            .border(1.dp, EmeraldActive.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = uiState.infoMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium.copy(color = EmeraldActive)
                        )
                    }
                }

                AnimatedVisibility(visible = isSignUpMode) {
                    Column {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; viewModel.clearMessages() },
                            label = { Text("Your Name") },
                            placeholder = { Text("Your Name") },
                            leadingIcon = {
                                Icon(Icons.Filled.Person, contentDescription = null, tint = SunsetOrange)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_name_input")
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; viewModel.clearMessages() },
                    label = { Text("Email Address") },
                    placeholder = { Text("Email Address") },
                    leadingIcon = {
                        Icon(Icons.Filled.Email, contentDescription = null, tint = SunsetOrange)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_email_input")
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; viewModel.clearMessages() },
                    label = { Text("Password (min 6 characters)") },
                    placeholder = { Text("Password (min 6 characters)") },
                    leadingIcon = {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = SunsetOrange)
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password",
                                tint = TextSecondary
                            )
                        }
                    },
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input")
                )

                AnimatedVisibility(visible = isSignUpMode) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = telegramUsername,
                            onValueChange = { telegramUsername = it.take(40); viewModel.clearMessages() },
                            label = { Text("Telegram Username (Optional)") },
                            placeholder = { Text("@username") },
                            leadingIcon = {
                                Icon(Icons.Filled.AlternateEmail, contentDescription = null, tint = SunsetOrange)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_telegram_input")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = referralCode,
                            onValueChange = {
                                referralCode = it.uppercase().take(20)
                                viewModel.clearMessages()
                            },
                            label = { Text("Referral Code (Optional)") },
                            placeholder = { Text("Referral Code (Optional)") },
                            leadingIcon = {
                                Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = SunsetOrange)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_referral_code_input")
                        )
                    }
                }

                AnimatedVisibility(visible = !isSignUpMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                resetEmail = email
                                showForgotDialog = true
                            },
                            modifier = Modifier.testTag("auth_forgot_button")
                        ) {
                            Text(
                                text = "Forgot Password?",
                                style = MaterialTheme.typography.labelLarge.copy(color = ButtonBlueGlow)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                ShimmerGradientButton(
                    text = if (isSignUpMode) "Create Account" else "Login",
                    onClick = {
                        onClearDeviceError()
                        if (isSignUpMode) {
                            viewModel.signUpWithEmail(
                                name = name,
                                email = email,
                                password = password,
                                telegramUsername = telegramUsername,
                                referralCode = referralCode
                            )
                        } else {
                            viewModel.loginWithEmail(
                                email = email,
                                password = password,
                                forceLogin = false
                            )
                        }
                    },
                    isLoading = uiState.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "auth_submit_button"
                )

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            isSignUpMode = !isSignUpMode
                            onClearDeviceError()
                            viewModel.setSignUpMode(isSignUpMode)
                        },
                        modifier = Modifier.testTag("auth_switch_mode_link")
                    ) {
                        Text(
                            text = if (isSignUpMode) "Already have an account? " else "New user? ",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                        )
                        Text(
                            text = if (isSignUpMode) "Login" else "Sign Up",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = ButtonBlueGlow,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = EmeraldActive,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Anti-Clone + 1-Device Hardware Protection Active",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                )
            }
        }
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            containerColor = ObsidianCardSolid,
            title = { Text("Reset Password", color = TextPrimary) },
            text = {
                Column {
                    Text(
                        "Enter your registered email to receive a reset link.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it },
                        label = { Text("Email Address") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Send Reset Link",
                    onClick = {
                        viewModel.sendPasswordReset(resetEmail)
                        showForgotDialog = false
                    }
                )
            },
            dismissButton = {
                ShimmerGradientButton(
                    text = "Cancel",
                    onClick = { showForgotDialog = false }
                )
            }
        )
    }
}

@Composable
private fun AutoFollowShowcaseWidget(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "auto_follow_demo_loop")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "demo_progress"
    )

    val isFollowing = progress in 0.50f..0.90f
    val cardAlpha = when {
        progress < 0.08f -> (progress / 0.08f).coerceIn(0.65f, 1f)
        progress > 0.92f -> 1f - ((progress - 0.92f) / 0.08f) * 0.35f
        else -> 1f
    }

    val pointerT = (progress / 0.35f).coerceIn(0f, 1f)
    val pointerEase = pointerT * pointerT * (3f - 2f * pointerT)
    val pointerAlpha = when {
        progress < 0.05f -> (progress / 0.05f).coerceIn(0f, 1f)
        progress in 0.05f..0.48f -> 1f
        progress in 0.48f..0.58f -> 1f - ((progress - 0.48f) / 0.10f)
        else -> 0f
    }

    val rippleProgress = if (progress in 0.35f..0.52f) {
        ((progress - 0.35f) / 0.17f).coerceIn(0f, 1f)
    } else 0f
    val rippleScale = 0.4f + 1.1f * rippleProgress
    val rippleAlpha = if (progress in 0.35f..0.52f) (1f - rippleProgress) * 0.72f else 0f

    val buttonScale = when {
        progress in 0.35f..0.50f -> {
            val tapT = (progress - 0.35f) / 0.15f
            1f - 0.08f * sin(tapT * PI).toFloat()
        }
        progress in 0.50f..0.60f -> {
            val popT = (progress - 0.50f) / 0.10f
            1f + 0.04f * sin(popT * PI).toFloat()
        }
        else -> 1f
    }

    val rewardT = if (progress in 0.50f..0.85f) {
        ((progress - 0.50f) / 0.35f).coerceIn(0f, 1f)
    } else 0f
    val rewardAlpha = when {
        progress !in 0.50f..0.85f -> 0f
        rewardT < 0.22f -> rewardT / 0.22f
        rewardT > 0.72f -> (1f - rewardT) / 0.28f
        else -> 1f
    }
    val rewardOffsetYDp = 8f - (30f * rewardT)

    val pillShape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(88.dp)
            .clip(pillShape)
            .background(Color(0xFF0F172A).copy(alpha = 0.85f))
            .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.55f), pillShape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .graphicsLayer { alpha = cardAlpha }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFF09433),
                                    Color(0xFFE6683C),
                                    Color(0xFFDC2743),
                                    Color(0xFFCC2366),
                                    Color(0xFFBC1888)
                                )
                            )
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    InstagramLogoBadge(size = 26.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@creator_hub",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            fontSize = 15.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Follow on Instagram",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.SansSerif,
                            color = TextSecondary,
                            fontSize = 12.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(end = 2.dp)
            ) {
                if (rippleAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                scaleX = rippleScale
                                scaleY = rippleScale
                                alpha = rippleAlpha
                            }
                            .border(2.dp, Color(0xFF60A5FA), CircleShape)
                            .background(Color(0xFF3B82F6).copy(alpha = 0.24f), CircleShape)
                    )
                }

                val btnShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = buttonScale
                            scaleY = buttonScale
                        }
                        .clip(btnShape)
                        .background(
                            brush = if (isFollowing) {
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF10B981), Color(0xFF059669))
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF2563EB), Color(0xFF1D4ED8))
                                )
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isFollowing) "Following" else "Follow",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.SansSerif,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            ),
                            maxLines = 1
                        )
                        if (isFollowing) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                if (rewardAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = 0,
                                    y = rewardOffsetYDp.dp.toPx().roundToInt()
                                )
                            }
                            .graphicsLayer { alpha = rewardAlpha }
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF064E3B).copy(alpha = 0.92f))
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.85f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "+\$0.0024",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.SansSerif,
                                color = Color(0xFF34D399),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp
                            ),
                            maxLines = 1
                        )
                    }
                }

                if (pointerAlpha > 0.01f) {
                    val startOffsetX = -46f
                    val startOffsetY = 20f
                    val curOffsetX = startOffsetX * (1f - pointerEase)
                    val curOffsetY = startOffsetY * (1f - pointerEase)
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = curOffsetX.dp.toPx().roundToInt(),
                                    y = curOffsetY.dp.toPx().roundToInt()
                                )
                            }
                            .graphicsLayer { alpha = pointerAlpha }
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF60A5FA).copy(alpha = 0.92f))
                            .border(2.dp, Color.White, CircleShape)
                    )
                }
            }
        }
    }
}
