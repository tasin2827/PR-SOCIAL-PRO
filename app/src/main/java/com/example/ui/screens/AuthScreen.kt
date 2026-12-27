package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthRepository
import com.example.auth.AuthViewModel
import com.example.config.AuthMode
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
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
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
    val context = LocalContext.current
    val authMode = uiState.authMode
    val showGoogleAuth = authMode == AuthMode.GOOGLE_ONLY || authMode == AuthMode.BOTH
    val showEmailAuth = authMode == AuthMode.EMAIL_ONLY || authMode == AuthMode.BOTH

    var isSignUpMode by rememberSaveable { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var referralCode by remember { mutableStateOf("") }
    var showGoogleReferralField by rememberSaveable { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var resetEmail by remember { mutableStateOf("") }

    val webClientId = remember(context) { AuthRepository.resolveDefaultWebClientId(context) }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (data == null && activityResult.resultCode != Activity.RESULT_OK) {
            viewModel.setAuthLoading(false)
            return@rememberLauncherForActivityResult
        }
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken.orEmpty().trim()
            if (idToken.isNotBlank()) {
                viewModel.signInWithGoogleIdToken(idToken, referralCode)
            } else {
                viewModel.setAuthError(
                    "Google Sign-In did not return an ID token. Verify your SHA-1 & Web Client ID in Firebase Console."
                )
            }
        } catch (e: ApiException) {
            when (e.statusCode) {
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED -> {
                    viewModel.setAuthLoading(false)
                }
                CommonStatusCodes.DEVELOPER_ERROR -> {
                    viewModel.setAuthError(
                        "Google Sign-In setup incomplete (code 10). Add your SHA-1 fingerprint & Web Client ID in Firebase Console and update google-services.json."
                    )
                }
                else -> {
                    viewModel.setAuthError(
                        "Google Sign-In failed (code ${e.statusCode}). Please try again."
                    )
                }
            }
        } catch (e: Exception) {
            viewModel.setAuthError(e.localizedMessage ?: "Google Sign-In failed. Please try again.")
        }
    }

    fun launchGoogleSignIn() {
        onClearDeviceError()
        viewModel.clearMessages()
        if (webClientId.isBlank()) {
            viewModel.setAuthError(
                "Google Sign-In is not configured yet in google-services.json (missing Web OAuth client ID). Enable Google Sign-In in Firebase Console, add your SHA-1 fingerprint, and replace app/google-services.json."
            )
            return
        }
        val activity = context.findActivity()
        if (activity == null) {
            viewModel.setAuthError("Unable to open Google Sign-In right now.")
            return
        }
        try {
            viewModel.setAuthLoading(true)
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(webClientId)
                .requestEmail()
                .build()
            val client = GoogleSignIn.getClient(activity, gso)
            // Clear cached selection so users can pick any Google account reliably
            client.signOut().addOnCompleteListener {
                googleSignInLauncher.launch(client.signInIntent)
            }
        } catch (e: Exception) {
            viewModel.setAuthError(e.localizedMessage ?: "Could not launch Google Sign-In.")
        }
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
                    text = when {
                        authMode == AuthMode.GOOGLE_ONLY -> "Welcome"
                        isSignUpMode -> "Create Account"
                        else -> "Login"
                    },
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        authMode == AuthMode.GOOGLE_ONLY -> "Continue with Google to access your bound device"
                        isSignUpMode -> "Bind this account securely to your device"
                        else -> "Sign in to your bound device"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
                Spacer(Modifier.height(14.dp))

                val safeInitialError = if (
                    showEmailAuth && isSignUpMode && initialDeviceError == AuthRepository.SESSION_CONFLICT_MESSAGE
                ) {
                    null
                } else {
                    initialDeviceError
                }
                val combinedError = uiState.errorMessage ?: safeInitialError
                AnimatedVisibility(visible = !combinedError.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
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

                if (showGoogleAuth) {
                    GoogleContinueButton(
                        isLoading = uiState.isLoading,
                        onClick = { launchGoogleSignIn() },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (authMode == AuthMode.GOOGLE_ONLY) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Instant sign-up & login • No password needed",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showGoogleReferralField = !showGoogleReferralField }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CardGiftcard,
                                contentDescription = null,
                                tint = SunsetOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Have a referral code? (Optional)",
                                style = MaterialTheme.typography.labelLarge.copy(color = ButtonBlueGlow)
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showGoogleReferralField) {
                                    Icons.Filled.ExpandLess
                                } else {
                                    Icons.Filled.ExpandMore
                                },
                                contentDescription = if (showGoogleReferralField) {
                                    "Hide referral code field"
                                } else {
                                    "Show referral code field"
                                },
                                tint = ButtonBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = showGoogleReferralField) {
                            Column {
                                OutlinedTextField(
                                    value = referralCode,
                                    onValueChange = {
                                        referralCode = it.uppercase().take(20)
                                        viewModel.clearMessages()
                                    },
                                    label = { Text("Referral Code (Optional)") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.CardGiftcard,
                                            contentDescription = null,
                                            tint = SunsetOrange
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auth_google_referral_input")
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }

                if (authMode == AuthMode.BOTH) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = TextMuted.copy(alpha = 0.25f)
                        )
                        Text(
                            text = "OR",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = TextMuted,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = TextMuted.copy(alpha = 0.25f)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                if (showEmailAuth) {
                AnimatedVisibility(visible = isSignUpMode) {
                    Column {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; viewModel.clearMessages() },
                            label = { Text("Full Name") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = SunsetOrange) },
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
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = SunsetOrange) },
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
                    label = { Text("Password (min 6 chars)") },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = SunsetOrange) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password",
                                tint = TextSecondary
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input")
                )

                AnimatedVisibility(visible = isSignUpMode) {
                    val mismatch = confirmPassword.isNotEmpty() && confirmPassword != password
                    Column {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it; viewModel.clearMessages() },
                            label = { Text("Confirm Password") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = SunsetOrange) },
                            trailingIcon = {
                                IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                    Icon(
                                        imageVector = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle confirm password",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            isError = mismatch,
                            supportingText = if (mismatch) {
                                { Text("Passwords do not match", color = CrimsonError) }
                            } else null,
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_confirm_password_input")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = referralCode,
                            onValueChange = { referralCode = it.uppercase().take(20); viewModel.clearMessages() },
                            label = { Text("Referral Code (Optional)") },
                            leadingIcon = { Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = SunsetOrange) },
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
                            viewModel.signUp(name, email, password, confirmPassword, referralCode)
                        } else {
                            viewModel.login(email, password)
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
                            viewModel.clearMessages()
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

    if (showForgotDialog && showEmailAuth) {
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
                        label = { Text("Email") },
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun GoogleContinueButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = { if (!isLoading) onClick() },
        enabled = !isLoading,
        shape = shape,
        color = Color(0xFFFFFFFF),
        contentColor = Color(0xFF111827),
        shadowElevation = 4.dp,
        modifier = modifier
            .height(54.dp)
            .border(1.dp, Color(0xFFCBD5E1).copy(alpha = 0.7f), shape)
            .testTag("auth_google_sign_in_button")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                    color = Color(0xFF2563EB)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Connecting to Google...",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF111827),
                        fontSize = 15.sp
                    )
                )
            } else {
                GoogleGMark(size = 22.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Continue with Google",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF111827),
                        fontSize = 15.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GoogleGMark(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeWidth = this.size.minDimension * 0.21f
        val inset = strokeWidth / 2f
        val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        // Red (top)
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -140f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow (left)
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 138f,
            sweepAngle = 82f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green (bottom)
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 42f,
            sweepAngle = 98f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue (right arc)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -12f,
            sweepAngle = 56f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue horizontal crossbar
        drawRect(
            color = Color(0xFF4285F4),
            topLeft = Offset(this.size.width * 0.50f, this.size.height * 0.50f - strokeWidth * 0.48f),
            size = Size(this.size.width * 0.49f, strokeWidth * 0.96f)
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

    // Phase timings:
    // 0.00..0.35: pointer glides onto Follow button
    // 0.35..0.50: ripple expands (scale 0.4 -> 1.5, fading out) + button tap bounce (0.92 -> 1.0)
    // 0.50..0.85: button flips to "Following ✓" (#10B981) + glowing "+$0.0024" badge floats upward & fades
    // 0.85..1.00: smooth reset fade back to initial state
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

            // Right Interactive Button + Touch Ripple + Pointer Dot + Floating Reward
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(end = 2.dp)
            ) {
                // Expanding touch ripple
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

                // Follow / Following button pill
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

                // Floating +$0.0024 reward badge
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

                // Glowing pointer / touch dot gliding onto the Follow button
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

