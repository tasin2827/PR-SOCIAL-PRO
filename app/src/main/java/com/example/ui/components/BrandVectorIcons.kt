package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.subscription.PaymentMethod
import com.example.ui.theme.ButtonBlueDeep
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ButtonBlueNavy
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.SunsetGold

/**
 * Signature multi-color Instagram camera vector badge.
 */
@Composable
fun InstagramLogoBadge(
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF58529),
                        Color(0xFFDD2A7B),
                        Color(0xFF8134AF),
                        Color(0xFF515BD4)
                    ),
                    start = Offset(0f, Float.POSITIVE_INFINITY),
                    end = Offset(Float.POSITIVE_INFINITY, 0f)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.68f)) {
            val stroke = (this.size.minDimension * 0.13f).coerceAtLeast(1.4f)
            val corner = this.size.minDimension * 0.28f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(stroke * 0.5f, stroke * 0.5f),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = stroke)
            )
            drawCircle(
                color = Color.White,
                radius = this.size.minDimension * 0.22f,
                center = center,
                style = Stroke(width = stroke)
            )
            drawCircle(
                color = Color.White,
                radius = this.size.minDimension * 0.075f,
                center = Offset(this.size.width * 0.76f, this.size.height * 0.24f)
            )
        }
    }
}

/**
 * Crisp black X (Twitter) logo badge.
 */
@Composable
fun TwitterXLogoBadge(
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF0F1419))
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.56f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = (w * 0.14f).coerceAtLeast(1.5f)
            drawLine(
                color = Color.White,
                start = Offset(w * 0.16f, h * 0.14f),
                end = Offset(w * 0.84f, h * 0.86f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.84f, h * 0.14f),
                end = Offset(w * 0.16f, h * 0.86f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Crisp PR Social Pro monogram square badge.
 */
@Composable
fun PrBrandBadge(
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(ButtonBlueLight, ButtonBlueDeep, ButtonBlueNavy)
                )
            )
            .border(1.dp, ButtonBlueGlow.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "PR",
            color = Color.White,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp
        )
    }
}

/**
 * Sleek circular glowing User Profile Avatar displaying initials or person icon.
 */
@Composable
fun UserProfileAvatar(
    displayNameOrEmail: String,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val initials = rememberInitials(displayNameOrEmail)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(ButtonBlueLight.copy(alpha = 0.28f), ButtonBlueNavy)
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(listOf(ButtonBlueGlow, ButtonBlueDeep)),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (initials.isNotEmpty()) {
            Text(
                text = initials,
                color = Color.White,
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.Bold
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = "User Avatar",
                tint = ButtonBlueGlow,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}

private fun rememberInitials(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    val base = if (clean.contains("@")) clean.substringBefore("@") else clean
    val parts = base.split(" ", ".", "_", "-")
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
    return when {
        parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> clean.take(1).uppercase()
    }
}

/**
 * Circular glowing Developer Support headset avatar.
 */
@Composable
fun DeveloperSupportAvatar(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(ButtonBlueLight, ButtonBlueDeep, ButtonBlueNavy)
                )
            )
            .border(1.5.dp, ButtonBlueGlow.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.SupportAgent,
            contentDescription = "Developer Support",
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

/**
 * Blue Telegram paper-plane vector logo badge.
 */
@Composable
fun TelegramLogoBadge(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF38BDF8), Color(0xFF0284C7))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.56f)) {
            val w = this.size.width
            val h = this.size.height
            val plane = Path().apply {
                moveTo(w * 0.94f, h * 0.14f)
                lineTo(w * 0.04f, h * 0.48f)
                lineTo(w * 0.34f, h * 0.60f)
                lineTo(w * 0.78f, h * 0.28f)
                lineTo(w * 0.44f, h * 0.66f)
                lineTo(w * 0.78f, h * 0.90f)
                close()
            }
            drawPath(plane, color = Color.White)
            val tail = Path().apply {
                moveTo(w * 0.34f, h * 0.60f)
                lineTo(w * 0.41f, h * 0.86f)
                lineTo(w * 0.52f, h * 0.72f)
                close()
            }
            drawPath(tail, color = Color.White.copy(alpha = 0.72f))
        }
    }
}

/**
 * Green/Teal WhatsApp phone-chat vector logo badge.
 */
@Composable
fun WhatsAppLogoBadge(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF25D366), Color(0xFF0D9488))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.58f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = (w * 0.11f).coerceAtLeast(1.8f)
            // Outer speech circle + bottom-left tail
            drawCircle(
                color = Color.White,
                radius = w * 0.40f,
                center = Offset(w * 0.52f, h * 0.48f),
                style = Stroke(width = stroke)
            )
            val tail = Path().apply {
                moveTo(w * 0.22f, h * 0.74f)
                lineTo(w * 0.12f, h * 0.92f)
                lineTo(w * 0.33f, h * 0.84f)
            }
            drawPath(
                path = tail,
                color = Color.White,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Minimalist handset arc inside
            val phone = Path().apply {
                moveTo(w * 0.39f, h * 0.34f)
                quadraticTo(w * 0.44f, h * 0.58f, w * 0.66f, h * 0.62f)
            }
            drawPath(
                path = phone,
                color = Color.White,
                style = Stroke(width = stroke * 1.15f, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Red/Blue Setup Video Guide play badge.
 */
@Composable
fun VideoGuideBadge(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFFEF4444), ButtonBlueDeep)
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = "Video Guide",
            tint = Color.White,
            modifier = Modifier.size(size * 0.60f)
        )
    }
}

/**
 * Distinct payment method badges for bKash, Nagad, and Binance Pay.
 */
@Composable
fun PaymentMethodBadge(
    method: PaymentMethod,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    when (method) {
        PaymentMethod.BKASH -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFFE2136E))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "b",
                    color = Color.White,
                    fontSize = (size.value * 0.56f).sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        PaymentMethod.NAGAD -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFF7941D), Color(0xFFED1C24))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "N",
                    color = Color.White,
                    fontSize = (size.value * 0.52f).sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        PaymentMethod.BINANCE -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF181A20))
                    .border(1.dp, Color(0xFFF3BA2F).copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.58f)) {
                    val c = center
                    val r = this.size.minDimension * 0.42f
                    val diamond = Path().apply {
                        moveTo(c.x, c.y - r)
                        lineTo(c.x + r, c.y)
                        lineTo(c.x, c.y + r)
                        lineTo(c.x - r, c.y)
                        close()
                    }
                    drawPath(diamond, color = Color(0xFFF3BA2F))
                    val inner = r * 0.40f
                    val cutout = Path().apply {
                        moveTo(c.x, c.y - inner)
                        lineTo(c.x + inner, c.y)
                        lineTo(c.x, c.y + inner)
                        lineTo(c.x - inner, c.y)
                        close()
                    }
                    drawPath(cutout, color = Color(0xFF181A20))
                }
            }
        }
    }
}

@Composable
fun ProxyShieldBadge(
    isError: Boolean = false,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val tint = if (isError) Color(0xFFEF4444) else Color(0xFF38BDF8)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Shield,
            contentDescription = "Proxy Shield",
            tint = tint,
            modifier = Modifier.size(size * 0.58f)
        )
    }
}

@Composable
fun AlarmSpeakerBadge(
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFFEF4444).copy(alpha = 0.16f))
            .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.NotificationsActive,
            contentDescription = "Captcha Alarm",
            tint = Color(0xFFF87171),
            modifier = Modifier.size(size * 0.58f)
        )
    }
}

@Composable
fun TrophyBadge(
    size: Dp = 30.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(SunsetGold.copy(alpha = 0.16f))
            .border(1.dp, SunsetGold.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.EmojiEvents,
            contentDescription = "Earnings Trophy",
            tint = SunsetGold,
            modifier = Modifier.size(size * 0.6f)
        )
    }
}

@Composable
fun HourglassBadge(
    size: Dp = 30.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(ObsidianCardElevated)
            .border(1.dp, ButtonBlueGlow.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.HourglassTop,
            contentDescription = "Performance Window",
            tint = ButtonBlueGlow,
            modifier = Modifier.size(size * 0.6f)
        )
    }
}
