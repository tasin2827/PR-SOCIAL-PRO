package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ButtonBlueBorder
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueGradient
import com.example.ui.theme.DashboardCardBorder
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val SunsetButtonGradient = ButtonBlueGradient

val CrimsonStopGradient = ButtonBlueGradient

val SunsetGlowBorder = ButtonBlueBorder

@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    containerColor: Color = DashboardCardColor,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    animateSize: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderStroke = if (borderColor != null) {
        BorderStroke(1.dp, borderColor)
    } else {
        BorderStroke(1.dp, DashboardCardBorder)
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (animateSize) Modifier.animateContentSize() else Modifier),
        shape = shape,
        color = containerColor,
        border = borderStroke
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun ShimmerGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    icon: ImageVector? = null,
    leadingBadge: (@Composable () -> Unit)? = null,
    minHeight: Dp = 48.dp,
    testTag: String = ""
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = tween(110),
        label = "btn_scale"
    )

    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .heightIn(min = minHeight)
            .clip(shape)
            .background(SunsetButtonGradient, shape)
            .border(1.dp, SunsetGlowBorder, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                enabled = enabled && !isLoading,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = Color.White,
                strokeWidth = 2.dp
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leadingBadge != null) {
                    leadingBadge()
                    if (text.isNotEmpty()) Spacer(Modifier.width(7.dp))
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
                }
                if (text.isNotEmpty()) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun HoldToStopButton(
    text: String,
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "hold_to_stop_button"
) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holding) {
        if (holding) {
            val steps = 24
            for (i in 1..steps) {
                delay(50L)
                progress = i / steps.toFloat()
            }
            onStopConfirmed()
            holding = false
            progress = 0f
        } else {
            progress = 0f
        }
    }

    val animatedProgress by animateFloatAsState(targetValue = progress, label = "hold_prog")
    val scale by animateFloatAsState(
        targetValue = if (holding) 0.96f else 1f,
        animationSpec = tween(100),
        label = "hold_scale"
    )
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .testTag(testTag)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .background(CrimsonStopGradient, shape)
            .border(1.dp, ButtonBlueGlow.copy(alpha = 0.35f), shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .background(Color.Black.copy(alpha = 0.35f))
            )
        }
        Text(
            text = if (holding) "Keep Holding to Stop..." else text,
            style = MaterialTheme.typography.labelLarge.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "dot_pulse")
    val coreAlpha by infinite.animateFloat(
        initialValue = if (active) 0.55f else 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    val ringScale by infinite.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_ring_scale"
    )
    val ringAlpha by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_ring_alpha"
    )
    Box(
        modifier = modifier.size(18.dp),
        contentAlignment = Alignment.Center
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        scaleX = ringScale
                        scaleY = ringScale
                        alpha = ringAlpha
                    }
                    .border(1.5.dp, color, CircleShape)
            )
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = coreAlpha * 0.24f))
            )
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (active) coreAlpha else 0.65f))
        )
    }
}

@Composable
fun AnimatedStatCounter(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            val prev = initialState.replace("$", "").replace("+", "").replace(",", "").trim().toDoubleOrNull()
            val next = targetState.replace("$", "").replace("+", "").replace(",", "").trim().toDoubleOrNull()
            val isDecrease = prev != null && next != null && next < prev
            val enterOffset: (Int) -> Int = { if (isDecrease) -it / 2 else it / 2 }
            val exitOffset: (Int) -> Int = { if (isDecrease) it / 2 else -it / 2 }
            (slideInVertically(tween(240, easing = FastOutSlowInEasing), enterOffset) + fadeIn(tween(220))) togetherWith
                (slideOutVertically(tween(180, easing = FastOutSlowInEasing), exitOffset) + fadeOut(tween(160))) using
                SizeTransform(clip = false)
        },
        label = "stat_counter",
        modifier = modifier
    ) { targetText ->
        Text(
            text = targetText,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StaggeredCardReveal(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(18f) }
    val scaleAnim = remember { Animatable(0.96f) }

    LaunchedEffect(Unit) {
        val delayMs = (index * 42L).coerceAtMost(210L)
        if (delayMs > 0L) delay(delayMs)
        launch {
            alphaAnim.animateTo(1f, animationSpec = tween(240, easing = FastOutSlowInEasing))
        }
        launch {
            offsetYAnim.animateTo(0f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        }
        launch {
            scaleAnim.animateTo(1f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaAnim.value
            translationY = offsetYAnim.value
            scaleX = scaleAnim.value
            scaleY = scaleAnim.value
        }
    ) {
        content()
    }
}

@Composable
fun AnimatedDialogEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val visibleState = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visibleState,
        enter = scaleIn(
            initialScale = 0.92f,
            animationSpec = tween(200, easing = FastOutSlowInEasing)
        ) + fadeIn(tween(180)),
        exit = scaleOut(targetScale = 0.95f) + fadeOut(tween(140)),
        modifier = modifier
    ) {
        content()
    }
}

@Composable
fun BentoStatTile(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    subtitle: String? = null,
    tabularValue: Boolean = false,
    animateValue: Boolean = false,
    leadingBadge: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ObsidianCardElevated.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, DashboardCardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (leadingBadge != null) {
                    leadingBadge()
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(5.dp))
            val valueStyle = MaterialTheme.typography.titleMedium.copy(
                color = valueColor,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = if (tabularValue) TabularNumericStyle.fontFeatureSettings else null
            )
            if (animateValue) {
                AnimatedStatCounter(
                    text = value,
                    style = valueStyle,
                    maxLines = 1
                )
            } else {
                Text(
                    text = value,
                    style = valueStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (footer != null) {
                Spacer(Modifier.height(6.dp))
                footer()
            }
        }
    }
}
