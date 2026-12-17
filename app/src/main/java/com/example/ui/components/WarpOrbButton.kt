package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.TunnelConnectionState
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TunnelEmerald
import com.example.ui.theme.WarpAmber
import com.example.ui.theme.WarpGold
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WarpOrbButton(
    connectionState: TunnelConnectionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = connectionState is TunnelConnectionState.Connected
    val isConnecting = connectionState is TunnelConnectionState.Connecting
    val isError = connectionState is TunnelConnectionState.Error

    val primaryColor by animateColorAsState(
        targetValue = when {
            isConnected -> TunnelEmerald
            isConnecting -> WarpGold
            isError -> AlertCoral
            else -> WarpAmber
        },
        animationSpec = tween(400),
        label = "orb_primary_color"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when {
            isConnected -> TelemetryCyan
            isConnecting -> WarpAmber
            isError -> AlertCoral
            else -> WarpGold
        },
        animationSpec = tween(400),
        label = "orb_secondary_color"
    )

    val scale by animateFloatAsState(
        targetValue = if (isConnected) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "orb_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "warp_orb_pulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1200 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_progress"
    )

    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1600 else 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_angle"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(236.dp)
    ) {
        // Animated radar / orbital rings drawn on Canvas
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial glow behind the core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (isConnected) 0.28f else 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            // Expanding pulse ring when connected or connecting
            if (isConnected || isConnecting) {
                val r1 = maxRadius * (0.64f + 0.34f * pulseProgress)
                val a1 = (1f - pulseProgress) * 0.45f
                drawCircle(
                    color = primaryColor.copy(alpha = a1),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx())
                )

                val secondPhase = (pulseProgress + 0.5f) % 1f
                val r2 = maxRadius * (0.64f + 0.34f * secondPhase)
                val a2 = (1f - secondPhase) * 0.3f
                drawCircle(
                    color = secondaryColor.copy(alpha = a2),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // Outer orbital arc
            val orbitRadius = maxRadius * 0.78f
            drawCircle(
                color = primaryColor.copy(alpha = 0.18f),
                radius = orbitRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        primaryColor.copy(alpha = if (isConnected || isConnecting) 0.9f else 0.45f),
                        secondaryColor.copy(alpha = if (isConnected || isConnecting) 0.95f else 0.55f),
                        Color.Transparent
                    )
                ),
                startAngle = orbitAngle,
                sweepAngle = if (isConnecting) 140f else 90f,
                useCenter = false,
                topLeft = Offset(center.x - orbitRadius, center.y - orbitRadius),
                size = androidx.compose.ui.geometry.Size(orbitRadius * 2f, orbitRadius * 2f),
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Orbiting satellite node dot
            val rad = Math.toRadians((orbitAngle + if (isConnecting) 140.0 else 90.0))
            val dotX = center.x + (orbitRadius * cos(rad)).toFloat()
            val dotY = center.y + (orbitRadius * sin(rad)).toFloat()
            drawCircle(
                color = secondaryColor,
                radius = 4.5.dp.toPx(),
                center = Offset(dotX, dotY)
            )
        }

        // Tactile Power Core Button
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(148.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ObsidianSurfaceElevated,
                            ObsidianSurfaceVariant
                        )
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.9f),
                            secondaryColor.copy(alpha = 0.5f)
                        )
                    ),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = primaryColor),
                    role = Role.Button,
                    onClick = onClick
                )
                .testTag("connect_power_button")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = when {
                        isConnected -> Icons.Rounded.Shield
                        isConnecting -> Icons.Rounded.Bolt
                        isError -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.PowerSettingsNew
                    },
                    contentDescription = when {
                        isConnected -> "Отключить VPN"
                        isConnecting -> "Подключение VPN"
                        else -> "Подключить VPN"
                    },
                    tint = primaryColor,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        isConnected -> "ОТКЛЮЧИТЬ"
                        isConnecting -> "ЗАПУСК..."
                        else -> "WARP ON"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = primaryColor
                )
            }
        }
    }
}
