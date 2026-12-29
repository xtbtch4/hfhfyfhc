package com.example.ui.screens

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.service.WarpQuickSettingsTileService
import com.example.ui.WarpUiState
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineSubtle
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TunnelEmerald
import com.example.ui.theme.WarpAmber
import com.example.ui.theme.WarpAmberContainer
import com.example.ui.theme.WarpGold
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: WarpUiState,
    onSelectPort: (Int) -> Unit,
    onSelectDnsMode: (WarpDnsMode) -> Unit,
    onUpdateCustomDnsIp: (String) -> Unit,
    onUpdateMtu: (Int) -> Unit,
    onToggleBypassLan: (Boolean) -> Unit,
    onToggleDpiBypass: (Boolean) -> Unit,
    onReprovisionKeys: () -> Unit,
    onApplyWarpPlusKey: (String) -> Unit,
    onRefreshTrace: () -> Unit,
    onBuildExportConfig: () -> String,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showLicenseDialog by remember { mutableStateOf(false) }
    var customDnsDraft by remember(uiState.settings.customDnsIp) {
        mutableStateOf(uiState.settings.customDnsIp)
    }
    var mtuSlider by remember(uiState.settings.mtu) {
        mutableFloatStateOf(uiState.settings.mtu.toFloat())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Настройки и диагностика",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            // 0. Quick Settings Tile card
            SectionCard(
                icon = Icons.Rounded.Widgets,
                title = "Плитка в шторке Android",
                accent = TelemetryCyan
            ) {
                Text(
                    text = "Добавьте WarpGate в панель быстрых настроек (рядом с Wi-Fi и фонариком), чтобы включать и отключать VPN одним нажатием.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val sbm = context.getSystemService(StatusBarManager::class.java)
                            if (sbm == null) {
                                onShowMessage("Опустите шторку, нажмите ✏️ и добавьте плитку WarpGate вручную.")
                            } else {
                                sbm.requestAddTileService(
                                    ComponentName(context, WarpQuickSettingsTileService::class.java),
                                    context.getString(R.string.qs_tile_label),
                                    Icon.createWithResource(context, R.drawable.ic_qs_warpgate),
                                    ContextCompat.getMainExecutor(context)
                                ) { resultCode ->
                                    when (resultCode) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                            onShowMessage("Плитка WarpGate добавлена в шторку")
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                            onShowMessage("Плитка WarpGate уже есть в шторке")
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                                            onShowMessage("Добавление отменено. Можно добавить вручную через ✏️ в шторке.")
                                        else ->
                                            onShowMessage("Опустите шторку, нажмите ✏️ и перетащите WarpGate.")
                                    }
                                }
                            }
                        } else {
                            onShowMessage("Опустите шторку, нажмите ✏️ и перетащите плитку WarpGate.")
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TelemetryCyan,
                        contentColor = Color(0xFF001A1F)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_qs_tile_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Добавить в шторку",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 1. WARP Account & Keys Card
            SectionCard(
                icon = Icons.Rounded.Key,
                title = "Профиль Cloudflare WARP",
                accent = WarpAmber
            ) {
                InfoRow(
                    label = "Статус аккаунта",
                    value = when {
                        uiState.credentials.isWarpPlus -> "WARP+ Unlimited"
                        uiState.credentials.accountType == "offline_key" -> "Локальный ключ WG"
                        uiState.credentials.isProvisioned -> "WARP Free"
                        else -> "Не создан"
                    },
                    valueColor = if (uiState.credentials.isWarpPlus) WarpGold else TunnelEmerald
                )
                InfoRow(
                    label = "Внутренний IPv4",
                    value = uiState.credentials.addressV4.ifBlank { "—" }
                )
                InfoRow(
                    label = "Public Key",
                    value = uiState.credentials.publicKey.take(22).let {
                        if (it.isNotEmpty()) "$it..." else "—"
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReprovisionKeys,
                        enabled = !uiState.isRegisteringProfile,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reprovision_keys_button")
                    ) {
                        if (uiState.isRegisteringProfile) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Новые ключи", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = { showLicenseDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WarpAmberContainer,
                            contentColor = WarpGold
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("warp_plus_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WorkspacePremium,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ключ WARP+", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val conf = onBuildExportConfig()
                            clipboard.setText(AnnotatedString(conf))
                            onShowMessage("Конфиг WireGuard скопирован")
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Копировать .conf", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = {
                            val conf = onBuildExportConfig()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "WarpGate WireGuard Config")
                                putExtra(Intent.EXTRA_TEXT, conf)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Экспорт .conf"))
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Экспорт", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // 2. WARP UDP Port Selection
            SectionCard(
                icon = Icons.Rounded.Tune,
                title = "Порт подключения WARP (UDP)",
                accent = TelemetryCyan
            ) {
                Text(
                    text = "Если провайдер ограничивает стандартный порт 2408, выберите альтернативный порт WireGuard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WarpSettings.SUPPORTED_WARP_PORTS.forEach { port ->
                        val selected = uiState.settings.selectedPort == port
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectPort(port) },
                            label = {
                                Text(
                                    text = if (port == 2408) "$port (Стандарт)" else "$port",
                                    fontFamily = JetBrainsMonoFamily
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WarpAmberContainer,
                                selectedLabelColor = WarpGold,
                                containerColor = ObsidianSurfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = WarpAmber
                            ),
                            modifier = Modifier.testTag("port_chip_$port")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianOutlineSubtle)
                Spacer(modifier = Modifier.height(12.dp))

                // MTU Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Размер пакета MTU",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${mtuSlider.roundToInt()} байт",
                        style = MaterialTheme.typography.labelSmall,
                        color = TelemetryCyan
                    )
                }
                Slider(
                    value = mtuSlider,
                    onValueChange = { mtuSlider = it },
                    onValueChangeFinished = { onUpdateMtu(mtuSlider.roundToInt()) },
                    valueRange = 1280f..1420f,
                    steps = 13,
                    colors = SliderDefaults.colors(
                        thumbColor = WarpAmber,
                        activeTrackColor = WarpAmber
                    )
                )

                // LAN Bypass Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lan,
                            contentDescription = null,
                            tint = TelemetryCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Обход локальной сети (LAN)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Прямой доступ к роутеру и локальным устройствам",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = uiState.settings.bypassLan,
                        onCheckedChange = onToggleBypassLan,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = TunnelEmerald
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // DPI Bypass Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Маскировка WARP (обход DPI)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Отправляет маскирующие UDP-пакеты и пробует резервные порты при рукопожатии",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.dpiBypass,
                        onCheckedChange = onToggleDpiBypass,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = WarpAmber
                        )
                    )
                }
            }

            // 3. DNS Resolver Selection
            SectionCard(
                icon = Icons.Rounded.Dns,
                title = "DNS-резолвер",
                accent = TunnelEmerald
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WarpDnsMode.entries.forEach { mode ->
                        val selected = uiState.settings.dnsMode == mode
                        Surface(
                            onClick = { onSelectDnsMode(mode) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ObsidianSurfaceElevated else ObsidianSurfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) TunnelEmerald else ObsidianOutlineSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = mode.titleRu,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) TunnelEmerald else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.subtitleRu,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (uiState.settings.dnsMode == WarpDnsMode.CUSTOM) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = customDnsDraft,
                                onValueChange = { customDnsDraft = it },
                                label = { Text("IP-адрес DNS") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onUpdateCustomDnsIp(customDnsDraft)
                                    onShowMessage("DNS обновлён")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = WarpAmber)
                            ) {
                                Text("ОК", color = Color(0xFF1A0900))
                            }
                        }
                    }
                }
            }

            // 4. Live Cloudflare Trace Diagnostics
            SectionCard(
                icon = Icons.Rounded.NetworkCheck,
                title = "Диагностика сети (Cloudflare Trace)",
                accent = TelemetryCyan
            ) {
                val trace = uiState.traceResult
                InfoRow(label = "Внешний IP", value = trace.ip)
                InfoRow(label = "Страна выхода (loc)", value = trace.countryCode)
                InfoRow(label = "Дата-центр (colo)", value = trace.colo)
                InfoRow(
                    label = "Статус WARP",
                    value = trace.warpStatus,
                    valueColor = when (trace.warpStatus) {
                        "on", "plus" -> TunnelEmerald
                        else -> WarpAmber
                    }
                )
                InfoRow(label = "TLS / HTTP", value = "${trace.tls} · ${trace.protocol}")

                if (!trace.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = trace.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCoral
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRefreshTrace,
                    enabled = !trace.isLoading,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (trace.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Проверка...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Проверить маршрут сейчас")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLicenseDialog) {
        var keyDraft by remember { mutableStateOf(uiState.credentials.licenseKey) }
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Активация ключа WARP+") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Введите лицензионный ключ WARP+ для привязки к текущему профилю устройства.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text("Ключ WARP+") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplyWarpPlusKey(keyDraft)
                        showLicenseDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WarpAmber)
                ) {
                    Text("Активировать", color = Color(0xFF1A0900), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun SectionCard(
    icon: ImageVector,
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
