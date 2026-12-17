package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TunnelConnectionState
import com.example.model.WarpTunnelMode
import com.example.ui.WarpUiState
import com.example.ui.components.WarpOrbButton
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.AlertCoralContainer
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TunnelEmerald
import com.example.ui.theme.TunnelEmeraldContainer
import com.example.ui.theme.WarpAmber
import com.example.ui.theme.WarpAmberContainer
import com.example.ui.theme.WarpGold
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun TunnelScreen(
    uiState: WarpUiState,
    onToggleConnection: () -> Unit,
    onOpenServers: () -> Unit,
    onSelectTunnelMode: (WarpTunnelMode) -> Unit,
    onRefreshTrace: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val connState = uiState.connectionState
    val isConnected = connState is TunnelConnectionState.Connected
    val isConnecting = connState is TunnelConnectionState.Connecting

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isConnected) {
        while (isConnected) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        if (isConnected) Color(0xFF091612) else Color(0xFF140D0A),
                        ObsidianBg,
                        ObsidianBg
                    )
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Brand & Plan / Trace Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "WarpGate",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = if (uiState.credentials.isWarpPlus) WarpAmberContainer else ObsidianSurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.credentials.isWarpPlus) WarpAmber else ObsidianOutline
                            )
                        ) {
                            Text(
                                text = if (uiState.credentials.isWarpPlus) "WARP+" else "WARP",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.credentials.isWarpPlus) WarpGold else TelemetryCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = if (uiState.credentials.isProvisioned) {
                            "WireGuard · ${uiState.credentials.addressV4.substringBefore("/")}"
                        } else {
                            "Инициализация ключей..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Live Trace Pill
                Surface(
                    color = ObsidianSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp, end = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        uiState.traceResult.warpStatus == "on" ||
                                            uiState.traceResult.warpStatus == "plus" -> TunnelEmerald
                                        uiState.traceResult.errorMessage != null -> AlertCoral
                                        else -> WarpAmber
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (uiState.traceResult.colo != "—") {
                                "${uiState.traceResult.colo} · ${uiState.traceResult.countryCode}"
                            } else {
                                "Сеть"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = onRefreshTrace,
                            modifier = Modifier.testTag("refresh_trace_button")
                        ) {
                            if (uiState.traceResult.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = WarpAmber
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Обновить диагностику сети",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Orbital Power Core
            WarpOrbButton(
                connectionState = connState,
                onClick = onToggleConnection
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Status Headline
            val statusTitle = when (connState) {
                is TunnelConnectionState.Connected -> "Туннель защищён"
                is TunnelConnectionState.Connecting -> "Установка соединения..."
                is TunnelConnectionState.Error -> "Ошибка подключения"
                TunnelConnectionState.Disconnected -> "Защита отключена"
            }
            val statusColor = when (connState) {
                is TunnelConnectionState.Connected -> TunnelEmerald
                is TunnelConnectionState.Connecting -> WarpGold
                is TunnelConnectionState.Error -> AlertCoral
                TunnelConnectionState.Disconnected -> MaterialTheme.colorScheme.onBackground
            }
            Text(
                text = statusTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = statusColor
            )

            val subtitleText = when (connState) {
                is TunnelConnectionState.Connected -> {
                    val elapsedSec = ((nowMillis - connState.connectedAtMillis) / 1000L).coerceAtLeast(0L)
                    val exitLoc = if (uiState.traceResult.countryCode != "—") {
                        " · Выход ${uiState.traceResult.countryCode} (${uiState.traceResult.colo})"
                    } else {
                        ""
                    }
                    "Сессия ${formatDuration(elapsedSec)} · UDP :${connState.effectivePort}$exitLoc"
                }
                is TunnelConnectionState.Connecting ->
                    "Рукопожатие WireGuard с ${connState.server.cityNameRu}..."
                is TunnelConnectionState.Error -> connState.message
                TunnelConnectionState.Disconnected ->
                    "Нажмите для шифрования трафика через WARP"
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (connState is TunnelConnectionState.Error) AlertCoral else MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Live Telemetry Strip when Connected
            AnimatedVisibility(
                visible = connState is TunnelConnectionState.Connected,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                if (connState is TunnelConnectionState.Connected) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TelemetryTile(
                                icon = Icons.Rounded.ArrowDownward,
                                label = "Загрузка",
                                value = formatSpeed(connState.rxSpeedBps),
                                subValue = "Всего ${formatBytes(connState.rxBytes)}",
                                accentColor = TunnelEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryTile(
                                icon = Icons.Rounded.ArrowUpward,
                                label = "Отдача",
                                value = formatSpeed(connState.txSpeedBps),
                                subValue = "Всего ${formatBytes(connState.txBytes)}",
                                accentColor = TelemetryCyan,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Active Country Server Picker Card
            val activeServer = uiState.effectiveServer
            Card(
                onClick = onOpenServers,
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isConnected) TunnelEmerald.copy(alpha = 0.45f) else ObsidianOutline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("selected_server_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianSurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = activeServer?.flagEmoji ?: "🌐",
                            fontSize = 26.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (uiState.isAutoSelected) "Авто · " else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = WarpAmber
                            )
                            Text(
                                text = activeServer?.countryNameRu ?: "Выбор страны",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (activeServer != null) {
                                val kind = if (activeServer.isCustom) "Свой WG" else "WARP Anycast"
                                "$kind · ${activeServer.cityNameRu} (${activeServer.iataCode}) · ${activeServer.endpointIp}"
                            } else {
                                "Нажмите, чтобы выбрать узел"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        val ping = activeServer?.pingMs
                        Surface(
                            color = when {
                                ping == null -> ObsidianSurfaceElevated
                                ping < 70 -> TunnelEmeraldContainer
                                ping < 150 -> WarpAmberContainer
                                else -> AlertCoralContainer
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (ping != null) "${ping} ms" else "— ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    ping == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                    ping < 70 -> TunnelEmerald
                                    ping < 150 -> WarpGold
                                    else -> AlertCoral
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Сменить",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarpAmber
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = WarpAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mode Switcher (Full WARP Tunnel vs 1.1.1.1 DNS Only)
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Режим работы",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WarpTunnelMode.entries.forEach { mode ->
                            val selected = uiState.settings.tunnelMode == mode
                            Surface(
                                onClick = { onSelectTunnelMode(mode) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) WarpAmberContainer else ObsidianSurfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) WarpAmber else Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mode_${mode.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (mode == WarpTunnelMode.FULL_WARP) {
                                            Icons.Rounded.Lock
                                        } else {
                                            Icons.Rounded.Dns
                                        },
                                        contentDescription = null,
                                        tint = if (selected) WarpAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = mode.titleRu,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) WarpGold else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Protocol & Trace Summary Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickInfoPill(
                    icon = Icons.Rounded.VpnKey,
                    title = "Порт UDP",
                    value = ":${uiState.settings.selectedPort}",
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f)
                )
                QuickInfoPill(
                    icon = Icons.Rounded.Public,
                    title = "Внешний IP",
                    value = uiState.traceResult.ip,
                    onClick = onRefreshTrace,
                    modifier = Modifier.weight(1.4f)
                )
            }

            if (uiState.isAutoSelected) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianSurfaceVariant.copy(alpha = 0.7f))
                        .clickable { onOpenServers() }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = WarpGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Автовыбор подключит сервер с минимальной задержкой",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!uiState.registrationError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = AlertCoralContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.registrationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TelemetryTile(
    icon: ImageVector,
    label: String,
    value: String,
    subValue: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickInfoPill(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = ObsidianSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TelemetryCyan,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

private fun formatSpeed(bps: Long): String {
    return when {
        bps >= 1_048_576 -> String.format(Locale.US, "%.1f MB/s", bps / 1_048_576.0)
        bps >= 1024 -> String.format(Locale.US, "%.0f KB/s", bps / 1024.0)
        else -> "$bps B/s"
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824 -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
