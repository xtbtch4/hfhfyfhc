package com.example.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.R
import com.example.WarpApplication
import com.example.data.servers.ServerCatalog
import com.example.model.CountryServer
import com.example.model.TunnelConnectionState
import com.example.model.WarpSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WarpQuickSettingsTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null

    @Volatile
    private var cachedSettings: WarpSettings? = null

    override fun onTileAdded() {
        super.onTileAdded()
        refreshSnapshotAndTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        val app = application as? WarpApplication ?: return
        stateCollectorJob?.cancel()
        stateCollectorJob = tileScope.launch {
            cachedSettings = runCatching { app.preferencesStore.settingsFlow.first() }.getOrNull()
            app.tunnelManager.state.collect { state ->
                updateTileUi(state, cachedSettings)
            }
        }
    }

    override fun onStopListening() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        stateCollectorJob?.cancel()
        tileScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? WarpApplication ?: return
        val currentState = app.tunnelManager.state.value

        if (currentState is TunnelConnectionState.Connected || currentState is TunnelConnectionState.Connecting) {
            app.tunnelManager.disconnect()
            updateTileUi(TunnelConnectionState.Disconnected, cachedSettings)
            return
        }

        if (app.tunnelManager.needsVpnConsent()) {
            if (isLocked) {
                unlockAndRun { openAppForVpnConsent() }
            } else {
                openAppForVpnConsent()
            }
            return
        }

        if (isLocked) {
            unlockAndRun { startTunnelFromTile(app) }
        } else {
            startTunnelFromTile(app)
        }
    }

    private fun startTunnelFromTile(app: WarpApplication) {
        tileScope.launch {
            try {
                val settings = withContext(Dispatchers.IO) { app.preferencesStore.settingsFlow.first() }
                cachedSettings = settings
                val server = resolveTargetServer(settings)
                updateTileUi(TunnelConnectionState.Connecting(server), settings)

                var creds = withContext(Dispatchers.IO) { app.preferencesStore.credentialsFlow.first() }
                if (!server.isCustom && !creds.isRegisteredWithCloudflare) {
                    val regResult = app.warpRepository.ensureProvisioned()
                    val provisioned = regResult.getOrNull()
                    if (provisioned == null) {
                        updateTileUi(
                            TunnelConnectionState.Error(
                                regResult.exceptionOrNull()?.message ?: getString(R.string.qs_tile_error)
                            ),
                            settings
                        )
                        return@launch
                    }
                    creds = provisioned
                }

                val connectResult = app.tunnelManager.connect(server, creds, settings)
                if (connectResult.isFailure) {
                    updateTileUi(app.tunnelManager.state.value, settings)
                }
            } catch (_: Exception) {
                updateTileUi(TunnelConnectionState.Error(getString(R.string.qs_tile_error)), cachedSettings)
            }
        }
    }

    private fun openAppForVpnConsent() {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_TOGGLE_FROM_TILE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN_APP,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshSnapshotAndTile() {
        val app = application as? WarpApplication ?: return
        tileScope.launch {
            val settings = withContext(Dispatchers.IO) {
                runCatching { app.preferencesStore.settingsFlow.first() }.getOrNull()
            }
            cachedSettings = settings
            updateTileUi(app.tunnelManager.state.value, settings)
        }
    }

    private fun updateTileUi(state: TunnelConnectionState, settings: WarpSettings?) {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_warpgate)
        tile.label = getString(R.string.qs_tile_label)

        when (state) {
            is TunnelConnectionState.Connected -> {
                tile.state = Tile.STATE_ACTIVE
                val subtitle = state.server.countryNameRu.ifBlank { getString(R.string.qs_tile_on) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = subtitle
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.contentDescription = "${getString(R.string.qs_tile_label)}: $subtitle"
                }
            }
            is TunnelConnectionState.Connecting -> {
                tile.state = Tile.STATE_ACTIVE
                val subtitle = getString(R.string.qs_tile_connecting)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = subtitle
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.contentDescription = "${getString(R.string.qs_tile_label)}: $subtitle"
                }
            }
            is TunnelConnectionState.Error -> {
                tile.state = Tile.STATE_INACTIVE
                val subtitle = getString(R.string.qs_tile_error)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = subtitle
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.contentDescription = "${getString(R.string.qs_tile_label)}: $subtitle"
                }
            }
            TunnelConnectionState.Disconnected -> {
                tile.state = Tile.STATE_INACTIVE
                val app = application as? WarpApplication
                val subtitle = if (app != null && app.tunnelManager.needsVpnConsent()) {
                    getString(R.string.qs_tile_need_permission)
                } else {
                    settings?.let { resolveTargetServer(it).countryNameRu }
                        ?.takeIf { it.isNotBlank() }
                        ?: getString(R.string.qs_tile_off)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = subtitle
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.contentDescription = "${getString(R.string.qs_tile_label)}: $subtitle"
                }
            }
        }
        runCatching { tile.updateTile() }
    }

    private fun resolveTargetServer(settings: WarpSettings): CountryServer {
        val all = ServerCatalog.builtInServers() + settings.customServers
        return if (settings.selectedServerId == WarpSettings.AUTO_SERVER_ID) {
            all.first()
        } else {
            all.find { it.id == settings.selectedServerId } ?: all.first()
        }
    }

    companion object {
        private const val REQUEST_CODE_OPEN_APP = 7102

        fun requestTileUpdate(context: Context) {
            runCatching {
                TileService.requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, WarpQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
