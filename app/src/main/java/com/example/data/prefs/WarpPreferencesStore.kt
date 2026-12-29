package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CountryServer
import com.example.model.WarpAccountCredentials
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.model.WarpTunnelMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.warpDataStore: DataStore<Preferences> by preferencesDataStore(name = "warpgate_prefs")

class WarpPreferencesStore(
    private val context: Context,
    private val moshi: Moshi
) {
    private val customServerListType = Types.newParameterizedType(List::class.java, CountryServer::class.java)
    private val customServerAdapter = moshi.adapter<List<CountryServer>>(customServerListType)

    private object Keys {
        val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        val SELECTED_PORT = intPreferencesKey("selected_port")
        val TUNNEL_MODE = stringPreferencesKey("tunnel_mode")
        val DNS_MODE = stringPreferencesKey("dns_mode")
        val CUSTOM_DNS_IP = stringPreferencesKey("custom_dns_ip")
        val MTU = intPreferencesKey("mtu")
        val BYPASS_LAN = booleanPreferencesKey("bypass_lan")
        val DPI_BYPASS = booleanPreferencesKey("dpi_bypass")
        val AUTO_REFRESH_VPNBOOK = booleanPreferencesKey("auto_refresh_vpnbook")
        val FAVORITE_IDS = stringSetPreferencesKey("favorite_server_ids")
        val CUSTOM_SERVERS_JSON = stringPreferencesKey("custom_servers_json")

        val ACC_ID = stringPreferencesKey("warp_acc_id")
        val ACC_TOKEN = stringPreferencesKey("warp_acc_token")
        val PRIVATE_KEY = stringPreferencesKey("warp_private_key")
        val PUBLIC_KEY = stringPreferencesKey("warp_public_key")
        val PEER_PUBLIC_KEY = stringPreferencesKey("warp_peer_public_key")
        val ADDR_V4 = stringPreferencesKey("warp_addr_v4")
        val ADDR_V6 = stringPreferencesKey("warp_addr_v6")
        val CLIENT_ID_B64 = stringPreferencesKey("warp_client_id_b64")
        val ACC_TYPE = stringPreferencesKey("warp_acc_type")
        val IS_WARP_PLUS = booleanPreferencesKey("warp_is_plus")
        val LICENSE_KEY = stringPreferencesKey("warp_license_key")
        val REGISTERED_AT = longPreferencesKey("warp_registered_at")
    }

    val settingsFlow: Flow<WarpSettings> = context.warpDataStore.data.map { prefs ->
        val customServersJson = prefs[Keys.CUSTOM_SERVERS_JSON]
        val customServers = if (!customServersJson.isNullOrBlank()) {
            runCatching { customServerAdapter.fromJson(customServersJson) }.getOrNull().orEmpty()
        } else {
            emptyList()
        }
        WarpSettings(
            selectedServerId = prefs[Keys.SELECTED_SERVER_ID] ?: WarpSettings.AUTO_SERVER_ID,
            selectedPort = prefs[Keys.SELECTED_PORT] ?: 2408,
            tunnelMode = WarpTunnelMode.entries.find { it.id == prefs[Keys.TUNNEL_MODE] }
                ?: WarpTunnelMode.FULL_WARP,
            dnsMode = WarpDnsMode.entries.find { it.id == prefs[Keys.DNS_MODE] }
                ?: WarpDnsMode.STANDARD,
            customDnsIp = prefs[Keys.CUSTOM_DNS_IP] ?: "9.9.9.9",
            mtu = prefs[Keys.MTU] ?: 1280,
            bypassLan = prefs[Keys.BYPASS_LAN] ?: true,
            dpiBypass = prefs[Keys.DPI_BYPASS] ?: false,
            autoRefreshVpnBook = prefs[Keys.AUTO_REFRESH_VPNBOOK] ?: true,
            favoriteServerIds = prefs[Keys.FAVORITE_IDS] ?: emptySet(),
            customServers = customServers
        )
    }

    val credentialsFlow: Flow<WarpAccountCredentials> = context.warpDataStore.data.map { prefs ->
        WarpAccountCredentials(
            accountId = prefs[Keys.ACC_ID] ?: "",
            accessToken = prefs[Keys.ACC_TOKEN] ?: "",
            privateKey = prefs[Keys.PRIVATE_KEY] ?: "",
            publicKey = prefs[Keys.PUBLIC_KEY] ?: "",
            peerPublicKey = prefs[Keys.PEER_PUBLIC_KEY]
                ?: WarpAccountCredentials.CLOUDFLARE_WARP_PUBLIC_KEY,
            addressV4 = prefs[Keys.ADDR_V4] ?: "172.16.0.2/32",
            addressV6 = prefs[Keys.ADDR_V6] ?: "",
            clientIdBase64 = prefs[Keys.CLIENT_ID_B64] ?: "",
            accountType = prefs[Keys.ACC_TYPE] ?: "free",
            isWarpPlus = prefs[Keys.IS_WARP_PLUS] ?: false,
            licenseKey = prefs[Keys.LICENSE_KEY] ?: "",
            registeredAtMillis = prefs[Keys.REGISTERED_AT] ?: 0L
        )
    }

    suspend fun setSelectedServer(serverId: String) {
        context.warpDataStore.edit { it[Keys.SELECTED_SERVER_ID] = serverId }
    }

    suspend fun setSelectedPort(port: Int) {
        context.warpDataStore.edit { it[Keys.SELECTED_PORT] = port }
    }

    suspend fun setTunnelMode(mode: WarpTunnelMode) {
        context.warpDataStore.edit { it[Keys.TUNNEL_MODE] = mode.id }
    }

    suspend fun setDnsMode(mode: WarpDnsMode) {
        context.warpDataStore.edit { it[Keys.DNS_MODE] = mode.id }
    }

    suspend fun setCustomDnsIp(ip: String) {
        context.warpDataStore.edit { it[Keys.CUSTOM_DNS_IP] = ip.trim() }
    }

    suspend fun setMtu(mtu: Int) {
        context.warpDataStore.edit { it[Keys.MTU] = mtu.coerceIn(1280, 1420) }
    }

    suspend fun setBypassLan(enabled: Boolean) {
        context.warpDataStore.edit { it[Keys.BYPASS_LAN] = enabled }
    }

    suspend fun setDpiBypass(enabled: Boolean) {
        context.warpDataStore.edit { it[Keys.DPI_BYPASS] = enabled }
    }

    suspend fun setAutoRefreshVpnBook(enabled: Boolean) {
        context.warpDataStore.edit { it[Keys.AUTO_REFRESH_VPNBOOK] = enabled }
    }

    suspend fun toggleFavorite(serverId: String) {
        context.warpDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_IDS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(serverId)) {
                current.remove(serverId)
            }
            prefs[Keys.FAVORITE_IDS] = current
        }
    }

    suspend fun saveCustomServers(servers: List<CountryServer>) {
        val json = customServerAdapter.toJson(servers)
        context.warpDataStore.edit { it[Keys.CUSTOM_SERVERS_JSON] = json }
    }

    suspend fun saveCredentials(creds: WarpAccountCredentials) {
        context.warpDataStore.edit { prefs ->
            prefs[Keys.ACC_ID] = creds.accountId
            prefs[Keys.ACC_TOKEN] = creds.accessToken
            prefs[Keys.PRIVATE_KEY] = creds.privateKey
            prefs[Keys.PUBLIC_KEY] = creds.publicKey
            prefs[Keys.PEER_PUBLIC_KEY] = creds.peerPublicKey
            prefs[Keys.ADDR_V4] = creds.addressV4
            prefs[Keys.ADDR_V6] = creds.addressV6
            prefs[Keys.CLIENT_ID_B64] = creds.clientIdBase64
            prefs[Keys.ACC_TYPE] = creds.accountType
            prefs[Keys.IS_WARP_PLUS] = creds.isWarpPlus
            prefs[Keys.LICENSE_KEY] = creds.licenseKey
            prefs[Keys.REGISTERED_AT] = creds.registeredAtMillis
        }
    }
}
