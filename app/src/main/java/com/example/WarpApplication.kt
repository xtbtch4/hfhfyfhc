package com.example

import android.app.Application
import com.example.data.prefs.WarpPreferencesStore
import com.example.data.servers.EndpointProber
import com.example.data.vpnbook.VpnBookService
import com.example.data.warp.WarpApiService
import com.example.data.warp.WarpRepository
import com.example.data.warp.WarpTunnelManager
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

class WarpApplication : Application() {

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val preferencesStore: WarpPreferencesStore by lazy {
        WarpPreferencesStore(this, moshi)
    }

    val warpApiService: WarpApiService by lazy {
        WarpApiService.create(moshi)
    }

    val vpnBookService: VpnBookService by lazy {
        VpnBookService(moshi)
    }

    val endpointProber: EndpointProber by lazy {
        EndpointProber()
    }

    val warpRepository: WarpRepository by lazy {
        WarpRepository(warpApiService, preferencesStore, endpointProber)
    }

    val tunnelManager: WarpTunnelManager by lazy {
        WarpTunnelManager(this)
    }
}
