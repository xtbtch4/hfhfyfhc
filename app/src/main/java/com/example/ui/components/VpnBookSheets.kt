package com.example.ui.components

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.vpnbook.VpnBookServerInfo
import com.example.data.vpnbook.VpnBookUiState
import com.example.data.vpnbook.VpnBookUrlPolicy
import com.example.data.warp.WireGuardConfigBuilder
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
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VpnBookCatalogDialog(
    state: VpnBookUiState,
    autoRefreshEnabled: Boolean,
    onToggleAutoRefresh: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSelectPort: (Int) -> Unit,
    onOpenServerInWebView: (VpnBookServerInfo) -> Unit,
    onImportFromClipboard: () -> Unit,
    onPickConfFile: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ObsidianBg,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxSize(0.88f)
                .testTag("vpnbook_catalog_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(WarpAmberContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = WarpGold,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VPNBook WireGuard",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val updatedLabel = state.catalog?.fetchedAtMillis?.let { ts ->
                            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                            "Обновлено в ${fmt.format(Date(ts))} · ${state.catalog.servers.size} серв."
                        } ?: if (state.isLoading) "Загрузка списка..." else "vpnbook.com/ru/freevpn/wireguard-vpn"
                        Text(
                            text = updatedLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier.testTag("vpnbook_refresh_button")
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = WarpAmber
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Обновить список VPNBook",
                                tint = WarpAmber
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("vpnbook_catalog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть"
                        )
                    }
                }

                HorizontalDivider(color = ObsidianOutline)

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    // Honest note about Turnstile captcha & 7-day TTL
                    item(key = "vpnbook_info") {
                        Surface(
                            color = ObsidianSurfaceVariant.copy(alpha = 0.65f),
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
                                    text = "Список серверов загружается с vpnbook.com напрямую. Для выдачи самого .conf сайт требует пройти капчу Cloudflare Turnstile (ключ действует 7 дней). После нажатия «Скопировать конфигурацию» приложение импортирует её автоматически.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Auto-refresh toggle
                    item(key = "vpnbook_autorefresh") {
                        Surface(
                            color = ObsidianSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Автообновлять список",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Подтягивать актуальные серверы при запуске",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = autoRefreshEnabled,
                                    onCheckedChange = onToggleAutoRefresh,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color(0xFF1A0900),
                                        checkedTrackColor = WarpAmber
                                    ),
                                    modifier = Modifier.testTag("vpnbook_autorefresh_switch")
                                )
                            }
                        }
                    }

                    // Port selector chips
                    item(key = "vpnbook_ports") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Рекомендуемый UDP-порт",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.supportedPorts) { port ->
                                    val selected = state.selectedPort == port
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectPort(port) },
                                        label = { Text("UDP :$port") },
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
                                        modifier = Modifier.testTag("vpnbook_port_$port")
                                    )
                                }
                            }
                        }
                    }

                    // Quick import actions (clipboard / .conf file)
                    item(key = "vpnbook_quick_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onImportFromClipboard,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vpnbook_paste_conf_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPasteGo,
                                    contentDescription = null,
                                    tint = WarpAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Из буфера", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onPickConfFile,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vpnbook_pick_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileOpen,
                                    contentDescription = null,
                                    tint = TelemetryCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Файл .conf", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (!state.errorMessage.isNullOrBlank()) {
                        item(key = "vpnbook_error") {
                            Surface(
                                color = AlertCoralContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = state.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AlertCoral
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = onRefresh) {
                                        Text("Повторить загрузку", color = WarpGold)
                                    }
                                }
                            }
                        }
                    }

                    val servers = state.catalog?.servers.orEmpty()
                    if (state.isLoading && servers.isEmpty()) {
                        item(key = "vpnbook_loading") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = WarpAmber)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Загружаем актуальные серверы VPNBook...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (servers.isNotEmpty()) {
                        item(key = "vpnbook_servers_header") {
                            Text(
                                text = "Доступные серверы (${servers.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(servers, key = { it.id }) { srv ->
                            Surface(
                                onClick = { onOpenServerInWebView(srv) },
                                shape = RoundedCornerShape(16.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vpnbook_server_${srv.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianSurfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = srv.flagEmoji, fontSize = 22.sp)
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${srv.countryNameRu} · ${srv.name}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${srv.hostname} · UDP :${state.selectedPort}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = WarpAmberContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "Получить",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WarpGold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = ObsidianOutline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val context = LocalContext.current
                    OutlinedButton(
                        onClick = { openSafeExternalBrowser(context, VpnBookUrlPolicy.WIREGUARD_PAGE_URL) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Браузер")
                    }
                    Button(
                        onClick = {
                            val fallback = state.catalog?.servers?.firstOrNull()
                                ?: VpnBookServerInfo(
                                    id = "vpnbook",
                                    name = "WireGuard",
                                    hostname = "vpnbook.com",
                                    countryCode = "WG",
                                    countryNameEn = "VPNBook",
                                    countryNameRu = "VPNBook",
                                    flagEmoji = "🌐"
                                )
                            onOpenServerInWebView(fallback)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WarpAmber),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("vpnbook_open_generator_button")
                    ) {
                        Text(
                            text = "Открыть генератор",
                            color = Color(0xFF1A0900),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VpnBookBrowserImportDialog(
    targetServer: VpnBookServerInfo,
    targetPort: Int,
    onConfigCaptured: (confText: String, server: VpnBookServerInfo) -> Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var loadProgress by remember { mutableIntStateOf(0) }
    var statusBanner by remember {
        mutableStateOf(
            "Выберите ${targetServer.name} (${targetServer.hostname}), порт $targetPort, пройдите капчу и нажмите «Скопировать конфигурацию» — импорт сработает сам."
        )
    }
    var bannerIsSuccess by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Automatically detect when user copies a valid WireGuard config on the VPNBook page
    // WITHOUT attaching any JavaScriptInterface to the WebView.
    DisposableEffect(context, targetServer) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        var lastImportedHash: Int? = null
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            val clipText = readPrimaryClipboardText(clipboard) ?: return@OnPrimaryClipChangedListener
            val hash = clipText.hashCode()
            if (hash == lastImportedHash) return@OnPrimaryClipChangedListener
            if (WireGuardConfigBuilder.looksLikeWireGuardConf(clipText)) {
                val imported = onConfigCaptured(clipText, targetServer)
                if (imported) {
                    lastImportedHash = hash
                    bannerIsSuccess = true
                    statusBanner = "Конфигурация VPNBook автоматически импортирована!"
                }
            }
        }
        clipboard?.addPrimaryClipChangedListener(listener)
        onDispose {
            clipboard?.removePrimaryClipChangedListener(listener)
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ObsidianBg,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier
                .fillMaxSize(0.96f)
                .testTag("vpnbook_webview_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = targetServer.flagEmoji, fontSize = 22.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${targetServer.countryNameRu} · ${targetServer.name}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${targetServer.hostname} · UDP :$targetPort",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelemetryCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = readPrimaryClipboardText(clipboard)
                            if (text != null && WireGuardConfigBuilder.looksLikeWireGuardConf(text)) {
                                onConfigCaptured(text, targetServer)
                            } else {
                                bannerIsSuccess = false
                                statusBanner = "В буфере пока нет WireGuard .conf. Нажмите на странице «Скопировать конфигурацию»."
                            }
                        },
                        modifier = Modifier.testTag("vpnbook_webview_paste")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPasteGo,
                            contentDescription = "Импортировать из буфера",
                            tint = WarpAmber
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.reload() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Обновить страницу"
                        )
                    }
                    IconButton(
                        onClick = { openSafeExternalBrowser(context, VpnBookUrlPolicy.WIREGUARD_PAGE_URL) }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Открыть в браузере"
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("vpnbook_webview_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть"
                        )
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = WarpAmber,
                        trackColor = ObsidianSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Instruction / Status Banner
                Surface(
                    color = if (bannerIsSuccess) {
                        TunnelEmeraldContainer.copy(alpha = 0.85f)
                    } else {
                        ObsidianSurfaceElevated
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (bannerIsSuccess) TunnelEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                HorizontalDivider(color = ObsidianOutline)

                // Hardened WebView without any JS bridge
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                @Suppress("DEPRECATION")
                                allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                allowUniversalAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                databaseEnabled = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = WebSettings.LOAD_DEFAULT
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    safeBrowsingEnabled = true
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString()
                                    if (request?.isForMainFrame == true) {
                                        val allowed = VpnBookUrlPolicy.isAllowedTopLevelUrl(url)
                                        if (!allowed) {
                                            bannerIsSuccess = false
                                            statusBanner = "Переход на внешний адрес заблокирован для безопасности."
                                        }
                                        return !allowed
                                    }
                                    return !VpnBookUrlPolicy.isAllowedSubresourceUrl(url)
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val scheme = request?.url?.scheme?.lowercase(Locale.ROOT)
                                    // Block non-HTTPS network subresources (http:, file:, content:)
                                    if (scheme != null && scheme != "https" && scheme != "data" && scheme != "blob" && scheme != "about") {
                                        return WebResourceResponse(
                                            "text/plain",
                                            "UTF-8",
                                            403,
                                            "Blocked",
                                            emptyMap(),
                                            ByteArrayInputStream(ByteArray(0))
                                        )
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }
                            setDownloadListener { _, _, _, _, _ ->
                                bannerIsSuccess = false
                                statusBanner = "Нажмите кнопку «Скопировать конфигурацию» рядом со скачиванием — WarpGate импортирует её автоматически."
                            }
                            loadUrl(VpnBookUrlPolicy.WIREGUARD_PAGE_URL)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

private fun readPrimaryClipboardText(clipboard: ClipboardManager?): String? {
    val clip = clipboard?.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

private fun openSafeExternalBrowser(context: Context, url: String) {
    if (!VpnBookUrlPolicy.isAllowedTopLevelUrl(url)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
