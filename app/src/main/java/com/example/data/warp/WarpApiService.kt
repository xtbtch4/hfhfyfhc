package com.example.data.warp

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class WarpRegisterRequest(
    val key: String,
    @Json(name = "install_id") val installId: String = "",
    @Json(name = "fcm_token") val fcmToken: String = "",
    val tos: String,
    val model: String = "Android",
    val type: String = "Android",
    val locale: String = "ru_RU"
)

@JsonClass(generateAdapter = true)
data class WarpLicenseRequest(
    val license: String
)

@JsonClass(generateAdapter = true)
data class WarpRegResponse(
    val id: String? = null,
    val token: String? = null,
    val account: WarpAccountDto? = null,
    val config: WarpConfigDto? = null
)

@JsonClass(generateAdapter = true)
data class WarpAccountDto(
    val id: String? = null,
    @Json(name = "account_type") val accountType: String? = null,
    @Json(name = "warp_plus") val warpPlus: Boolean? = null,
    val license: String? = null
)

@JsonClass(generateAdapter = true)
data class WarpConfigDto(
    @Json(name = "client_id") val clientId: String? = null,
    val peers: List<WarpPeerDto>? = null,
    @Json(name = "interface") val iface: WarpInterfaceDto? = null
)

@JsonClass(generateAdapter = true)
data class WarpPeerDto(
    @Json(name = "public_key") val publicKey: String? = null,
    val endpoint: WarpEndpointDto? = null
)

@JsonClass(generateAdapter = true)
data class WarpEndpointDto(
    val v4: String? = null,
    val v6: String? = null,
    val host: String? = null
)

@JsonClass(generateAdapter = true)
data class WarpInterfaceDto(
    val addresses: WarpAddressesDto? = null
)

@JsonClass(generateAdapter = true)
data class WarpAddressesDto(
    val v4: String? = null,
    val v6: String? = null
)

interface WarpApiService {

    @Headers(
        "User-Agent: okhttp/3.12.1",
        "CF-Client-Version: a-6.11-2223",
        "Content-Type: application/json; charset=UTF-8"
    )
    @POST("v0a2158/reg")
    suspend fun registerDevice(@Body body: WarpRegisterRequest): WarpRegResponse

    @Headers(
        "User-Agent: okhttp/3.12.1",
        "CF-Client-Version: a-6.11-2223",
        "Content-Type: application/json; charset=UTF-8"
    )
    @PUT("v0a2158/reg/{id}/account")
    suspend fun applyLicense(
        @Path("id") id: String,
        @Header("Authorization") authorization: String,
        @Body body: WarpLicenseRequest
    ): WarpAccountDto

    @Headers(
        "User-Agent: okhttp/3.12.1",
        "CF-Client-Version: a-6.11-2223"
    )
    @GET("v0a2158/reg/{id}")
    suspend fun getDeviceInfo(
        @Path("id") id: String,
        @Header("Authorization") authorization: String
    ): WarpRegResponse

    @GET
    suspend fun fetchTrace(@Url url: String = "https://www.cloudflare.com/cdn-cgi/trace"): ResponseBody

    companion object {
        fun create(moshi: com.squareup.moshi.Moshi): WarpApiService {
            val fallbackDns = object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> {
                    val resolved = try {
                        okhttp3.Dns.SYSTEM.lookup(hostname)
                    } catch (e: Exception) {
                        when (hostname.lowercase()) {
                            "api.cloudflareclient.com" -> listOf(
                                java.net.InetAddress.getByName("162.159.137.105"),
                                java.net.InetAddress.getByName("162.159.138.105")
                            )
                            "www.cloudflare.com", "cloudflare.com" -> listOf(
                                java.net.InetAddress.getByName("104.16.132.229"),
                                java.net.InetAddress.getByName("104.16.133.229")
                            )
                            else -> throw e
                        }
                    }
                    return resolved.sortedBy { it is java.net.Inet6Address }
                }
            }

            val client = OkHttpClient.Builder()
                .dns(fallbackDns)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl("https://api.cloudflareclient.com/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(WarpApiService::class.java)
        }
    }
}
