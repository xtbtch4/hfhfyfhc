package com.example.data.warp

import android.content.Context
import android.net.VpnService
import com.example.model.CountryServer
import com.example.model.TunnelConnectionState
import com.example.model.WarpAccountCredentials
import com.example.model.WarpSettings
import com.example.service.WarpQuickSettingsTileService
import com.example.service.WarpVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class WarpTunnelManager(
    private val context: Context
) {
    data class StartParams(
        val server: CountryServer,
        val credentials: WarpAccountCredentials,
        val settings: WarpSettings
    )

    private val _state = MutableStateFlow<TunnelConnectionState>(TunnelConnectionState.Disconnected)
    val state: StateFlow<TunnelConnectionState> = _state.asStateFlow()

    @Volatile
    var pendingStartParams: StartParams? = null
        private set

    fun needsVpnConsent(): Boolean = VpnService.prepare(context) != null

    fun connect(
        server: CountryServer,
        credentials: WarpAccountCredentials,
        settings: WarpSettings
    ): Result<Unit> {
        if (!server.isCustom && !credentials.isRegisteredWithCloudflare) {
            val err = "Профиль WARP ещё не зарегистрирован в Cloudflare API. Нажмите «Новые ключи» или проверьте доступ в интернет."
            publishState(TunnelConnectionState.Error(err))
            return Result.failure(IllegalStateException(err))
        }
        if (VpnService.prepare(context) != null) {
            val err = "Требуется системное разрешение Android на создание VPN-подключения."
            publishState(TunnelConnectionState.Error(err))
            return Result.failure(SecurityException(err))
        }

        pendingStartParams = StartParams(server, credentials, settings)
        publishState(TunnelConnectionState.Connecting(server))
        return runCatching {
            WarpVpnService.startTunnel(context)
        }.onFailure { e ->
            publishState(
                TunnelConnectionState.Error(
                    "Не удалось запустить VPN-сервис: ${e.localizedMessage ?: e.javaClass.simpleName}"
                )
            )
        }
    }

    fun disconnect() {
        runCatching {
            WarpVpnService.stopTunnel(context)
        }
        publishState(TunnelConnectionState.Disconnected)
    }

    fun clearError() {
        if (_state.value is TunnelConnectionState.Error) {
            publishState(TunnelConnectionState.Disconnected)
        }
    }

    internal fun publishState(newState: TunnelConnectionState) {
        val prev = _state.value
        _state.value = newState
        val statusChanged = prev::class != newState::class ||
            (prev is TunnelConnectionState.Connected && newState is TunnelConnectionState.Connected && prev.server.id != newState.server.id)
        if (statusChanged) {
            WarpQuickSettingsTileService.requestTileUpdate(context)
        }
    }
}
