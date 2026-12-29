package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.vpnbook.VpnBookServerInfo
import com.example.data.vpnbook.VpnBookUiState
import com.example.data.warp.WireGuardConfigBuilder
import com.example.model.CountryServer
import com.example.model.ServerRegion
import com.example.ui.WarpUiState
import com.example.ui.components.VpnBookBrowserImportDialog
import com.example.ui.components.VpnBookCatalogDialog
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.AlertCoralContainer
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

@Composable
fun ServersScreen(
    uiState: WarpUiState,
    vpnBookState: VpnBookUiState,
    onSelectServer: (String) -> Unit,
    onSelectAuto: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRegionFilterChange: (ServerRegion) -> Unit,
    onScanAll: () -> Unit,
    onRefreshVpnBook: () -> Unit,
    onSelectVpnBookPort: (Int) -> Unit,
    onToggleAutoRefreshVpnBook: (Boolean) -> Unit,
    onImportVpnBookConf: (confText: String, target: VpnBookServerInfo?) -> Boolean,
    onAddCustomManual: (country: String, city: String, flag: String, code: String, ip: String, port: Int, pubKey: String?) -> Unit,
    onImportCustomConf: (confText: String, country: String, city: String, flag: String, code: String) -> Boolean,
    onDeleteCustomServer: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showVpnBookCatalog by remember { mutableStateOf(false) }
    var activeVpnBookTarget by remember { mutableStateOf<VpnBookServerInfo?>(null) }
    var pickForVpnBook by remember { mutableStateOf(false) }

    val confFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val confText = readBoundedConfFromUri(context, uri)
        if (confText == null) {
            onShowMessage("Не удалось прочитать файл .conf (слишком большой или недоступен)")
            return@rememberLauncherForActivityResult
        }
        val ok = if (pickForVpnBook) {
            onImportVpnBookConf(confText, null)
        } else {
            onImportCustomConf(confText, "", "", "", "")
        }
        if (ok) {
            showVpnBookCatalog = false
            showAddDialog = false
        }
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
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // Header + Scan All Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Узлы WARP и страны",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${uiState.servers.size} узлов (WARP Anycast + свои .conf)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onScanAll,
                    enabled = !uiState.isScanningPings,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.testTag("scan_all_button")
                ) {
                    if (uiState.isScanningPings) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = WarpAmber
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Пинг...", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = WarpAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Проверить пинг", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search Field
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск узла, страны или IP...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Очистить поиск"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ObsidianSurface,
                    unfocusedContainerColor = ObsidianSurface,
                    focusedBorderColor = WarpAmber,
                    unfocusedBorderColor = ObsidianOutline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("server_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Region Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(ServerRegion.entries) { region ->
                    val selected = uiState.selectedRegion == region
                    FilterChip(
                        selected = selected,
                        onClick = { onRegionFilterChange(region) },
                        label = { Text(region.labelRu) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WarpAmberContainer,
                            selectedLabelColor = WarpGold,
                            containerColor = ObsidianSurface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianOutline,
                            selectedBorderColor = WarpAmber
                        ),
                        modifier = Modifier.testTag("region_chip_${region.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Server List
            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Smart Auto Selection Card
                if (uiState.searchQuery.isBlank() && uiState.selectedRegion == ServerRegion.ALL) {
                    item(key = "auto_smart_card") {
                        val isAuto = uiState.isAutoSelected
                        Surface(
                            onClick = onSelectAuto,
                            shape = RoundedCornerShape(18.dp),
                            color = if (isAuto) WarpAmberContainer.copy(alpha = 0.7f) else ObsidianSurface,
                            border = BorderStroke(
                                width = if (isAuto) 1.5.dp else 1.dp,
                                color = if (isAuto) WarpAmber else ObsidianOutline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auto_server_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ObsidianSurfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = WarpGold,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Быстрый выбор (Авто)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = uiState.effectiveServer?.let {
                                            "Оптимальный: ${it.flagEmoji} ${it.countryNameRu} (${it.pingMs ?: "—"} ms)"
                                        } ?: "Подберёт узел с минимальной задержкой",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isAuto) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Выбрано",
                                        tint = WarpAmber
                                    )
                                }
                            }
                        }
                    }

                    // Transparent note about WARP Anycast & Custom WireGuard exits
                    item(key = "anycast_info_note") {
                        Surface(
                            color = ObsidianSurfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = TelemetryCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Cloudflare WARP использует Anycast: все встроенные узлы всегда выходят через ближайший к вам дата-центр Cloudflare (сам WARP не меняет страну). Для выхода через нужную страну возьмите бесплатный .conf из VPNBook или добавьте свой кнопкой «+».",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // VPNBook free WireGuard configs card (shown on ALL and CUSTOM tabs)
                if (
                    uiState.searchQuery.isBlank() &&
                    (uiState.selectedRegion == ServerRegion.ALL || uiState.selectedRegion == ServerRegion.CUSTOM)
                ) {
                    item(key = "vpnbook_card") {
                        VpnBookEntryCard(
                            vpnBookState = vpnBookState,
                            onOpenCatalog = {
                                showVpnBookCatalog = true
                                if (vpnBookState.catalog == null && !vpnBookState.isLoading) {
                                    onRefreshVpnBook()
                                }
                            },
                            onRefresh = onRefreshVpnBook
                        )
                    }
                }

                if (uiState.filteredServers.isEmpty()) {
                    item(key = "empty_servers") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Ничего не найдено",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Измените поисковый запрос или добавьте свой сервер",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(
                        items = uiState.filteredServers,
                        key = { it.id }
                    ) { server ->
                        val isSelected = !uiState.isAutoSelected && uiState.settings.selectedServerId == server.id
                        val isFavorite = server.id in uiState.settings.favoriteServerIds
                        ServerRowCard(
                            server = server,
                            isSelected = isSelected,
                            isFavorite = isFavorite,
                            onSelect = { onSelectServer(server.id) },
                            onToggleFavorite = { onToggleFavorite(server.id) },
                            onDelete = if (server.isCustom) {
                                { onDeleteCustomServer(server.id) }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }

        // Floating Action Button to add custom country WireGuard / WARP node
        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = WarpAmber,
            contentColor = Color(0xFF1A0900),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 16.dp)
                .testTag("add_custom_server_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Добавить свой сервер"
            )
        }
    }

    if (showAddDialog) {
        AddCustomServerDialog(
            onDismiss = { showAddDialog = false },
            onAddManual = { country, city, flag, code, ip, port, pubKey ->
                onAddCustomManual(country, city, flag, code, ip, port, pubKey)
                showAddDialog = false
            },
            onImportConf = { conf, country, city, flag, code ->
                val ok = onImportCustomConf(conf, country, city, flag, code)
                if (ok) showAddDialog = false
            },
            onPickConfFile = {
                pickForVpnBook = false
                confFileLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
            },
            onShowMessage = onShowMessage
        )
    }

    if (showVpnBookCatalog) {
        VpnBookCatalogDialog(
            state = vpnBookState,
            autoRefreshEnabled = uiState.settings.autoRefreshVpnBook,
            onToggleAutoRefresh = onToggleAutoRefreshVpnBook,
            onRefresh = onRefreshVpnBook,
            onSelectPort = onSelectVpnBookPort,
            onOpenServerInWebView = { srv ->
                showVpnBookCatalog = false
                activeVpnBookTarget = srv
            },
            onImportFromClipboard = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.text?.toString()?.trim()
                if (text.isNullOrBlank() || !WireGuardConfigBuilder.looksLikeWireGuardConf(text)) {
                    onShowMessage("В буфере обмена нет корректного WireGuard .conf")
                } else if (onImportVpnBookConf(text, null)) {
                    showVpnBookCatalog = false
                }
            },
            onPickConfFile = {
                pickForVpnBook = true
                confFileLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
            },
            onDismiss = { showVpnBookCatalog = false }
        )
    }

    activeVpnBookTarget?.let { target ->
        VpnBookBrowserImportDialog(
            targetServer = target,
            targetPort = vpnBookState.selectedPort,
            onConfigCaptured = { confText, serverInfo ->
                val ok = onImportVpnBookConf(confText, serverInfo)
                if (ok) {
                    activeVpnBookTarget = null
                }
                ok
            },
            onDismiss = { activeVpnBookTarget = null }
        )
    }
}

@Composable
private fun VpnBookEntryCard(
    vpnBookState: VpnBookUiState,
    onOpenCatalog: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        onClick = onOpenCatalog,
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, TelemetryCyan.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vpnbook_entry_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    tint = TelemetryCyan,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "VPNBook WireGuard",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = ObsidianSurfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "7 дн.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                val subtitle = when {
                    vpnBookState.isLoading && vpnBookState.catalog == null -> "Загрузка списка серверов..."
                    vpnBookState.catalog != null -> {
                        val countries = vpnBookState.catalog.servers.map { it.flagEmoji }.distinct().joinToString(" ")
                        "${vpnBookState.catalog.servers.size} серверов · $countries"
                    }
                    !vpnBookState.errorMessage.isNullOrBlank() -> "Нажмите, чтобы повторить загрузку с vpnbook.com"
                    else -> "Бесплатные конфиги США, Канады, ЕС и UK"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !vpnBookState.isLoading,
                modifier = Modifier.testTag("vpnbook_card_refresh")
            ) {
                if (vpnBookState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = TelemetryCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Обновить список VPNBook",
                        tint = TelemetryCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerRowCard(
    server: CountryServer,
    isSelected: Boolean,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) ObsidianSurfaceElevated else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) TunnelEmerald else ObsidianOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("server_item_${server.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(text = server.flagEmoji, fontSize = 24.sp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = server.countryNameRu,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = if (server.isCustom) WarpAmberContainer else ObsidianSurfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = when {
                                server.sourceTag == WireGuardConfigBuilder.SOURCE_VPNBOOK -> "VPNBook"
                                server.isCustom -> "WG"
                                else -> server.iataCode
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (server.isCustom) WarpGold else TelemetryCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    server.expiresAtMillis?.let { expiresAt ->
                        val remainingMs = expiresAt - System.currentTimeMillis()
                        val expired = remainingMs <= 0L
                        val daysLeft = ((remainingMs + 86_400_000L - 1L) / 86_400_000L).coerceAtLeast(1L)
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = if (expired) AlertCoralContainer else ObsidianSurfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (expired) "Истёк" else "${daysLeft} дн.",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (expired) AlertCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${server.cityNameRu} · ${server.endpointIp}:${server.defaultPort}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Ping Badge
            if (server.isProbing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = WarpAmber
                )
            } else {
                val ping = server.pingMs
                Surface(
                    color = when {
                        ping == null -> ObsidianSurfaceVariant
                        ping < 70 -> TunnelEmeraldContainer
                        ping < 150 -> WarpAmberContainer
                        else -> AlertCoralContainer
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (ping != null) "${ping} ms" else "—",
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
            }

            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Удалить пользовательский сервер",
                        tint = AlertCoral,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Favorite IconButton keeps full 48dp minimum touch target
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("fav_button_${server.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isFavorite) "Убрать из избранного" else "В избранное",
                    tint = if (isFavorite) WarpGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun AddCustomServerDialog(
    onDismiss: () -> Unit,
    onAddManual: (country: String, city: String, flag: String, code: String, ip: String, port: Int, pubKey: String?) -> Unit,
    onImportConf: (confText: String, country: String, city: String, flag: String, code: String) -> Unit,
    onPickConfFile: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var countryName by remember { mutableStateOf("") }
    var cityName by remember { mutableStateOf("") }
    var flagEmoji by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("") }

    // Manual fields
    var endpointIp by remember { mutableStateOf("") }
    var endpointPort by remember { mutableStateOf("2408") }
    var peerPubKey by remember { mutableStateOf("") }

    // Conf text
    var confText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        title = {
            Text(
                text = "Добавить сервер страны",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TabRow(
                    selectedTabIndex = tabIndex,
                    containerColor = ObsidianSurfaceVariant,
                    contentColor = WarpAmber
                ) {
                    Tab(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        text = { Text("Вручную") }
                    )
                    Tab(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        text = { Text("Импорт .conf") }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = flagEmoji,
                        onValueChange = { flagEmoji = it },
                        label = { Text("Флаг (авто)") },
                        singleLine = true,
                        modifier = Modifier.weight(0.5f)
                    )
                    OutlinedTextField(
                        value = countryCode,
                        onValueChange = { countryCode = it.take(2).uppercase() },
                        label = { Text("Код (авто)") },
                        singleLine = true,
                        modifier = Modifier.weight(0.5f)
                    )
                }

                OutlinedTextField(
                    value = countryName,
                    onValueChange = { countryName = it },
                    label = { Text("Страна (авто для VPNBook)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cityName,
                    onValueChange = { cityName = it },
                    label = { Text("Город / метка (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (tabIndex == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = endpointIp,
                            onValueChange = { endpointIp = it },
                            label = { Text("IP / хост Endpoint") },
                            singleLine = true,
                            modifier = Modifier.weight(0.65f)
                        )
                        OutlinedTextField(
                            value = endpointPort,
                            onValueChange = { endpointPort = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Порт") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.35f)
                        )
                    }
                    OutlinedTextField(
                        value = peerPubKey,
                        onValueChange = { peerPubKey = it },
                        label = { Text("PublicKey пира (необязательно для WARP)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPickConfFile,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileOpen,
                                contentDescription = null,
                                tint = TelemetryCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Файл", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)?.text?.toString()?.trim()
                                if (!text.isNullOrBlank()) {
                                    confText = text
                                } else {
                                    onShowMessage("Буфер обмена пуст")
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPasteGo,
                                contentDescription = null,
                                tint = WarpAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Буфер", maxLines = 1)
                        }
                    }
                    OutlinedTextField(
                        value = confText,
                        onValueChange = { confText = it },
                        label = { Text("Вставьте содержимое WireGuard .conf") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (tabIndex == 0) {
                        onAddManual(
                            countryName,
                            cityName,
                            flagEmoji,
                            countryCode,
                            endpointIp,
                            endpointPort.toIntOrNull() ?: 2408,
                            peerPubKey
                        )
                    } else {
                        onImportConf(confText, countryName, cityName, flagEmoji, countryCode)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = WarpAmber)
            ) {
                Text("Сохранить", color = Color(0xFF1A0900), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

private fun readBoundedConfFromUri(context: Context, uri: Uri, maxBytes: Int = 32_768): String? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            out.toString(Charsets.UTF_8.name()).trim().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()
}
