package com.example.data.servers

import com.example.model.CountryServer
import com.example.model.ServerRegion

object ServerCatalog {

    fun builtInServers(): List<CountryServer> = listOf(
        CountryServer(
            id = "warp_192_1",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "Cloudflare WARP #1",
            cityNameRu = "Anycast · 162.159.192.1",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "162.159.192.1",
            defaultPort = 2408,
            alternateIps = listOf("162.159.192.10", "188.114.96.1"),
            loadPercent = 24
        ),
        CountryServer(
            id = "warp_192_8",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "Cloudflare WARP #2",
            cityNameRu = "Anycast · 162.159.192.8",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "162.159.192.8",
            defaultPort = 2408,
            alternateIps = listOf("162.159.192.18", "162.159.192.2"),
            loadPercent = 28
        ),
        CountryServer(
            id = "warp_96_2",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 188.114.96",
            cityNameRu = "Anycast · 188.114.96.2",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "188.114.96.2",
            defaultPort = 2408,
            alternateIps = listOf("188.114.96.1", "188.114.96.12"),
            loadPercent = 21
        ),
        CountryServer(
            id = "warp_97_1",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 188.114.97",
            cityNameRu = "Anycast · 188.114.97.1",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "188.114.97.1",
            defaultPort = 2408,
            alternateIps = listOf("188.114.97.3", "188.114.97.14"),
            loadPercent = 30
        ),
        CountryServer(
            id = "warp_97_3",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 188.114.97-B",
            cityNameRu = "Anycast · 188.114.97.3",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "188.114.97.3",
            defaultPort = 2408,
            alternateIps = listOf("188.114.97.18", "162.159.192.34"),
            loadPercent = 25
        ),
        CountryServer(
            id = "warp_98_5",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 188.114.98",
            cityNameRu = "Anycast · 188.114.98.5",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "188.114.98.5",
            defaultPort = 2408,
            alternateIps = listOf("188.114.98.1", "188.114.98.24"),
            loadPercent = 19
        ),
        CountryServer(
            id = "warp_99_3",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 188.114.99",
            cityNameRu = "Anycast · 188.114.99.3",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "188.114.99.3",
            defaultPort = 2408,
            alternateIps = listOf("188.114.99.1", "188.114.99.7"),
            loadPercent = 27
        ),
        CountryServer(
            id = "warp_195_15",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 162.159.195",
            cityNameRu = "Anycast · 162.159.195.15",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "162.159.195.15",
            defaultPort = 2408,
            alternateIps = listOf("162.159.195.19", "162.159.195.44"),
            loadPercent = 32
        ),
        CountryServer(
            id = "warp_195_44",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 162.159.195-B",
            cityNameRu = "Anycast · 162.159.195.44",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "162.159.195.44",
            defaultPort = 2408,
            alternateIps = listOf("162.159.195.88", "188.114.96.44"),
            loadPercent = 36
        ),
        CountryServer(
            id = "warp_195_88",
            countryCode = "CF",
            flagEmoji = "☁️",
            countryNameRu = "WARP Edge 162.159.195-C",
            cityNameRu = "Anycast · 162.159.195.88",
            iataCode = "ANY",
            region = ServerRegion.WARP_ANYCAST,
            endpointIp = "162.159.195.88",
            defaultPort = 2408,
            alternateIps = listOf("188.114.96.88", "162.159.192.72"),
            loadPercent = 29
        )
    )
}
