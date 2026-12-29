package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WarpApplication
import com.example.data.vpnbook.VpnBookServerInfo
import com.example.data.vpnbook.VpnBookUiState
import com.example.data.warp.WireGuardConfigBuilder
import com.example.model.CloudflareTraceResult
import com.example.model.CountryServer
import com.example.model.ServerRegion
import com.example.model.TunnelConnectionState
import com.example.model.WarpAccountCredentials
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.model.WarpTunnelMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class WarpUiState(
    val settings: WarpSettings = WarpSettings(),
    val credentials: WarpAccountCredentials = WarpAccountCredentials(),
    val connectionState: TunnelConnectionState = TunnelConnectionState.Disconnected,
    val servers: List<CountryServer> = emptyList(),
    val effectiveServer: CountryServer? = null,
    val searchQuery: String = "",
    val selectedRegion: ServerRegion = ServerRegion.ALL,
    val isScanningPings: Boolean = false,
    val traceResult: CloudflareTraceResult = CloudflareTraceResult(),
    val isRegisteringProfile: Boolean = false,
    val registrationError: String? = null
) {
    val isAutoSelected: Boolean
        get() = settings.selectedServerId == WarpSettings.AUTO_SERVER_ID

    val filteredServers: List<CountryServer>
        get() {
            val q = searchQuery.trim().lowercase()
            return servers.filter { server ->
                val regionMatch = when (selectedRegion) {
                    ServerRegion.ALL -> true
                    ServerRegion.FAVORITES -> server.id in settings.favoriteServerIds
                    ServerRegion.CUSTOM -> server.isCustom
                    else -> server.region == selectedRegion
                }
                val queryMatch = q.isBlank() ||
                    server.countryNameRu.lowercase().contains(q) ||
                    server.cityNameRu.lowercase().contains(q) ||
                    server.iataCode.lowercase().contains(q) ||
                    server.countryCode.lowercase().contains(q) ||
                    server.endpointIp.contains(q)
                regionMatch && queryMatch
            }
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WarpApplication
    private val prefsStore = app.preferencesStore
    private val repository = app.warpRepository
    private val tunnelManager = app.tunnelManager
    private val vpnBookService = app.vpnBookService

    private val searchQuery = MutableStateFlow("")
    private val selectedRegion = MutableStateFlow(ServerRegion.ALL)

    private val _vpnBookState = MutableStateFlow(VpnBookUiState())
    val vpnBookState: StateFlow<VpnBookUiState> = _vpnBookState

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val builtInServers = repository.getBuiltInServers()

    private val baseDataFlow = combine(
        prefsStore.settingsFlow,
        prefsStore.credentialsFlow,
        repository.pings,
        repository.probingIds,
        tunnelManager.state
    ) { settings, creds, pings, probing, connState ->
        BaseSnapshot(settings, creds, pings, probing, connState)
    }

    private val metaDataFlow = combine(
        searchQuery,
        selectedRegion,
        repository.traceResult,
        repository.isRegistering,
        repository.registrationError
    ) { query, region, trace, registering, regErr ->
        MetaSnapshot(query, region, trace, registering, regErr)
    }

    val uiState: StateFlow<WarpUiState> = combine(baseDataFlow, metaDataFlow) { base, meta ->
        val enrichedServers = (builtInServers + base.settings.customServers).map { server ->
            server.copy(
                pingMs = base.pings[server.id],
                isProbing = server.id in base.probing
            )
        }

        val effectiveServer = if (base.settings.selectedServerId == WarpSettings.AUTO_SERVER_ID) {
            enrichedServers
                .filter { it.pingMs != null }
                .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
                ?: enrichedServers.firstOrNull()
        } else {
            enrichedServers.find { it.id == base.settings.selectedServerId }
                ?: enrichedServers.firstOrNull()
        }

        WarpUiState(
            settings = base.settings,
            credentials = base.creds,
            connectionState = base.connState,
            servers = enrichedServers,
            effectiveServer = effectiveServer,
            searchQuery = meta.query,
            selectedRegion = meta.region,
            isScanningPings = base.probing.isNotEmpty(),
            traceResult = meta.trace,
            isRegisteringProfile = meta.registering,
            registrationError = meta.regErr
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WarpUiState(servers = builtInServers, effectiveServer = builtInServers.firstOrNull())
    )

    init {
        viewModelScope.launch {
            repository.ensureProvisioned()
        }
        viewModelScope.launch {
            repository.scanAllServers(builtInServers)
        }
        viewModelScope.launch {
            repository.refreshCloudflareTrace()
        }
        viewModelScope.launch {
            val shouldAutoRefresh = runCatching {
                prefsStore.settingsFlow.first().autoRefreshVpnBook
            }.getOrDefault(true)
            if (shouldAutoRefresh) {
                refreshVpnBookCatalogInternal(silent = true)
            }
        }
        viewModelScope.launch {
            var wasConnected = false
            tunnelManager.state.collect { state ->
                when (state) {
                    is TunnelConnectionState.Connected -> {
                        if (!wasConnected) {
                            wasConnected = true
                            delay(700)
                            val first = repository.refreshCloudflareTrace()
                            if (first.errorMessage != null) {
                                delay(1500)
                                repository.refreshCloudflareTrace()
                            }
                        }
                    }
                    TunnelConnectionState.Disconnected -> {
                        if (wasConnected) {
                            wasConnected = false
                            delay(400)
                            repository.refreshCloudflareTrace()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun onToggleConnection(requestVpnConsent: () -> Unit) {
        val current = uiState.value.connectionState
        if (current is TunnelConnectionState.Connected || current is TunnelConnectionState.Connecting) {
            tunnelManager.disconnect()
            return
        }

        tunnelManager.clearError()
        if (tunnelManager.needsVpnConsent()) {
            requestVpnConsent()
        } else {
            connectNow()
        }
    }

    fun onVpnConsentGranted() {
        connectNow()
    }

    fun onVpnConsentDenied() {
        _snackbarEvents.tryEmit("Разрешение VPN не выдано. Туннель не может быть запущен.")
    }

    private fun connectNow() {
        viewModelScope.launch {
            val state = uiState.value
            val server = state.effectiveServer ?: run {
                _snackbarEvents.tryEmit("Выберите сервер подключения")
                return@launch
            }
            var effectiveCreds = state.credentials
            if (!server.isCustom && !effectiveCreds.isRegisteredWithCloudflare) {
                val reg = repository.ensureProvisioned()
                val provisioned = reg.getOrNull()
                if (provisioned == null) {
                    _snackbarEvents.tryEmit(
                        reg.exceptionOrNull()?.message
                            ?: "Не удалось зарегистрировать профиль WARP"
                    )
                    return@launch
                }
                effectiveCreds = provisioned
            }
            val latestSettings = uiState.value.settings
            tunnelManager.connect(server, effectiveCreds, latestSettings)
        }
    }

    fun selectServer(serverId: String) {
        viewModelScope.launch {
            prefsStore.setSelectedServer(serverId)
            val wasConnected = uiState.value.connectionState is TunnelConnectionState.Connected
            if (wasConnected) {
                delay(150)
                connectNow()
            }
        }
    }

    fun selectAutoServer() {
        selectServer(WarpSettings.AUTO_SERVER_ID)
    }

    fun toggleFavorite(serverId: String) {
        viewModelScope.launch {
            prefsStore.toggleFavorite(serverId)
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setRegionFilter(region: ServerRegion) {
        selectedRegion.value = region
    }

    fun scanAllServers() {
        viewModelScope.launch {
            val list = uiState.value.servers
            repository.scanAllServers(list)
        }
    }

    fun scanSingleServer(server: CountryServer) {
        viewModelScope.launch {
            repository.scanSingleServer(server)
        }
    }

    fun selectPort(port: Int) {
        viewModelScope.launch {
            prefsStore.setSelectedPort(port)
            if (uiState.value.connectionState is TunnelConnectionState.Connected) {
                delay(150)
                connectNow()
            }
        }
    }

    fun selectTunnelMode(mode: WarpTunnelMode) {
        viewModelScope.launch {
            prefsStore.setTunnelMode(mode)
            if (uiState.value.connectionState is TunnelConnectionState.Connected) {
                delay(150)
                connectNow()
            }
        }
    }

    fun selectDnsMode(mode: WarpDnsMode) {
        viewModelScope.launch {
            prefsStore.setDnsMode(mode)
            if (uiState.value.connectionState is TunnelConnectionState.Connected) {
                delay(150)
                connectNow()
            }
        }
    }

    fun updateCustomDnsIp(ip: String) {
        viewModelScope.launch {
            prefsStore.setCustomDnsIp(ip)
        }
    }

    fun updateMtu(mtu: Int) {
        viewModelScope.launch {
            prefsStore.setMtu(mtu)
        }
    }

    fun toggleBypassLan(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setBypassLan(enabled)
        }
    }

    fun toggleDpiBypass(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setDpiBypass(enabled)
        }
    }

    fun reprovisionWarpKeys() {
        viewModelScope.launch {
            val result = repository.registerNewWarpProfile()
            if (result.isSuccess) {
                _snackbarEvents.tryEmit("Ключи WARP успешно перевыпущены")
            } else {
                _snackbarEvents.tryEmit(
                    result.exceptionOrNull()?.message
                        ?: "Не удалось перевыпустить ключи WARP"
                )
            }
        }
    }

    fun applyWarpPlusKey(licenseKey: String) {
        viewModelScope.launch {
            val result = repository.applyWarpPlusLicense(licenseKey)
            result.fold(
                onSuccess = {
                    _snackbarEvents.tryEmit("Ключ WARP+ успешно активирован")
                },
                onFailure = { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Не удалось активировать ключ WARP+")
                }
            )
        }
    }

    fun refreshTrace() {
        viewModelScope.launch {
            repository.refreshCloudflareTrace()
        }
    }

    fun addCustomServerManual(
        countryNameRu: String,
        cityNameRu: String,
        flagEmoji: String,
        countryCode: String,
        endpointIp: String,
        port: Int,
        peerPublicKey: String?
    ) {
        val cleanIp = endpointIp.trim()
        if (cleanIp.isBlank()) {
            _snackbarEvents.tryEmit("Укажите IP или домен сервера")
            return
        }
        val code = countryCode.trim().uppercase().ifBlank { "WG" }.take(2)
        val server = CountryServer(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            countryCode = code,
            flagEmoji = flagEmoji.ifBlank { "🌐" },
            countryNameRu = countryNameRu.trim().ifBlank { "Свой сервер" },
            cityNameRu = cityNameRu.trim().ifBlank { cleanIp },
            iataCode = code,
            region = ServerRegion.CUSTOM,
            endpointIp = cleanIp,
            defaultPort = port.coerceIn(1, 65535),
            isCustom = true,
            customPublicKey = peerPublicKey?.trim()?.takeIf { it.isNotBlank() },
            loadPercent = 10
        )
        viewModelScope.launch {
            val updated = uiState.value.settings.customServers + server
            prefsStore.saveCustomServers(updated)
            prefsStore.setSelectedServer(server.id)
            _snackbarEvents.tryEmit("Сервер ${server.countryNameRu} добавлен")
            repository.scanSingleServer(server)
        }
    }

    fun toggleAutoRefreshVpnBook(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setAutoRefreshVpnBook(enabled)
            if (enabled && _vpnBookState.value.catalog == null) {
                refreshVpnBookCatalogInternal(silent = true)
            }
        }
    }

    fun selectVpnBookPort(port: Int) {
        _vpnBookState.update { it.copy(selectedPort = port) }
    }

    fun refreshVpnBookCatalog() {
        viewModelScope.launch {
            refreshVpnBookCatalogInternal(silent = false)
        }
    }

    private suspend fun refreshVpnBookCatalogInternal(silent: Boolean) {
        if (_vpnBookState.value.isLoading) return
        _vpnBookState.update { it.copy(isLoading = true, errorMessage = null) }
        val result = vpnBookService.fetchCatalog()
        result.fold(
            onSuccess = { catalog ->
                _vpnBookState.update {
                    it.copy(
                        catalog = catalog,
                        isLoading = false,
                        errorMessage = null
                    )
                }
                if (!silent) {
                    _snackbarEvents.tryEmit("Загружено серверов VPNBook: ${catalog.servers.size}")
                }
            },
            onFailure = { err ->
                val message = err.message ?: "Не удалось загрузить список VPNBook"
                _vpnBookState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = message
                    )
                }
                if (!silent) {
                    _snackbarEvents.tryEmit(message)
                }
            }
        )
    }

    fun importVpnBookConf(confText: String, target: VpnBookServerInfo? = null): Boolean {
        val parsed = WireGuardConfigBuilder.parseCustomConfToServer(
            confText = confText,
            sourceTag = WireGuardConfigBuilder.SOURCE_VPNBOOK
        )
        return parsed.fold(
            onSuccess = { server ->
                val finalServer = if (server.countryCode == "WG" && target != null) {
                    server.copy(
                        countryCode = target.countryCode,
                        countryNameRu = target.countryNameRu,
                        flagEmoji = target.flagEmoji,
                        iataCode = target.countryCode
                    )
                } else {
                    server
                }
                viewModelScope.launch {
                    val existing = uiState.value.settings.customServers
                    val deduplicated = existing.filterNot {
                        it.sourceTag == WireGuardConfigBuilder.SOURCE_VPNBOOK &&
                            it.endpointIp.equals(finalServer.endpointIp, ignoreCase = true) &&
                            it.defaultPort == finalServer.defaultPort
                    }
                    prefsStore.saveCustomServers(deduplicated + finalServer)
                    prefsStore.setSelectedServer(finalServer.id)
                    _snackbarEvents.tryEmit("Конфиг импортирован: ${finalServer.countryNameRu} (VPNBook)")
                    repository.scanSingleServer(finalServer)
                }
                true
            },
            onFailure = { err ->
                _snackbarEvents.tryEmit(err.message ?: "Ошибка разбора .conf VPNBook")
                false
            }
        )
    }

    fun importCustomServerFromConf(
        confText: String,
        countryNameRu: String = "",
        cityNameRu: String = "",
        flagEmoji: String = "",
        countryCode: String = "",
        sourceTag: String? = null
    ): Boolean {
        val result = WireGuardConfigBuilder.parseCustomConfToServer(
            confText = confText,
            countryNameRu = countryNameRu,
            cityNameRu = cityNameRu,
            flagEmoji = flagEmoji,
            countryCode = countryCode,
            sourceTag = sourceTag
        )
        return result.fold(
            onSuccess = { server ->
                viewModelScope.launch {
                    val existing = uiState.value.settings.customServers
                    val deduplicated = if (server.sourceTag == WireGuardConfigBuilder.SOURCE_VPNBOOK) {
                        existing.filterNot {
                            it.sourceTag == WireGuardConfigBuilder.SOURCE_VPNBOOK &&
                                it.endpointIp.equals(server.endpointIp, ignoreCase = true) &&
                                it.defaultPort == server.defaultPort
                        }
                    } else {
                        existing
                    }
                    val updated = deduplicated + server
                    prefsStore.saveCustomServers(updated)
                    prefsStore.setSelectedServer(server.id)
                    val tagSuffix = if (server.sourceTag != null) " (${server.sourceTag})" else ""
                    _snackbarEvents.tryEmit("Конфиг импортирован: ${server.countryNameRu}$tagSuffix")
                    repository.scanSingleServer(server)
                }
                true
            },
            onFailure = { err ->
                _snackbarEvents.tryEmit(err.message ?: "Ошибка разбора .conf")
                false
            }
        )
    }

    fun deleteCustomServer(serverId: String) {
        viewModelScope.launch {
            val updated = uiState.value.settings.customServers.filterNot { it.id == serverId }
            prefsStore.saveCustomServers(updated)
            if (uiState.value.settings.selectedServerId == serverId) {
                prefsStore.setSelectedServer(WarpSettings.AUTO_SERVER_ID)
            }
            _snackbarEvents.tryEmit("Пользовательский сервер удалён")
        }
    }

    fun buildConfigExportText(): String {
        val state = uiState.value
        val server = state.effectiveServer ?: builtInServers.first()
        return WireGuardConfigBuilder.buildConfigText(state.credentials, server, state.settings)
    }

    private data class BaseSnapshot(
        val settings: WarpSettings,
        val creds: WarpAccountCredentials,
        val pings: Map<String, Int?>,
        val probing: Set<String>,
        val connState: TunnelConnectionState
    )

    private data class MetaSnapshot(
        val query: String,
        val region: ServerRegion,
        val trace: CloudflareTraceResult,
        val registering: Boolean,
        val regErr: String?
    )
}
