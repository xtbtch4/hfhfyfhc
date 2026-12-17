package com.example.data.servers

import com.example.model.CountryServer
import com.example.model.ServerRegion

object ServerCatalog {

    fun builtInServers(): List<CountryServer> = listOf(
        CountryServer(
            id = "de_fra",
            countryCode = "DE",
            flagEmoji = "🇩🇪",
            countryNameRu = "Германия",
            cityNameRu = "Франкфурт",
            iataCode = "FRA",
            region = ServerRegion.EUROPE,
            endpointIp = "162.159.192.1",
            defaultPort = 2408,
            alternateIps = listOf("162.159.192.10", "188.114.96.1"),
            loadPercent = 28
        ),
        CountryServer(
            id = "nl_ams",
            countryCode = "NL",
            flagEmoji = "🇳🇱",
            countryNameRu = "Нидерланды",
            cityNameRu = "Амстердам",
            iataCode = "AMS",
            region = ServerRegion.EUROPE,
            endpointIp = "162.159.193.1",
            defaultPort = 2408,
            alternateIps = listOf("162.159.193.10", "188.114.97.1"),
            loadPercent = 34
        ),
        CountryServer(
            id = "fi_hel",
            countryCode = "FI",
            flagEmoji = "🇫🇮",
            countryNameRu = "Финляндия",
            cityNameRu = "Хельсинки",
            iataCode = "HEL",
            region = ServerRegion.EUROPE,
            endpointIp = "188.114.96.2",
            defaultPort = 2408,
            alternateIps = listOf("188.114.96.12", "162.159.192.18"),
            loadPercent = 21
        ),
        CountryServer(
            id = "gb_lhr",
            countryCode = "GB",
            flagEmoji = "🇬🇧",
            countryNameRu = "Великобритания",
            cityNameRu = "Лондон",
            iataCode = "LHR",
            region = ServerRegion.EUROPE,
            endpointIp = "162.159.195.1",
            defaultPort = 2408,
            alternateIps = listOf("162.159.195.15", "188.114.98.1"),
            loadPercent = 41
        ),
        CountryServer(
            id = "pl_waw",
            countryCode = "PL",
            flagEmoji = "🇵🇱",
            countryNameRu = "Польша",
            cityNameRu = "Варшава",
            iataCode = "WAW",
            region = ServerRegion.EUROPE,
            endpointIp = "188.114.97.3",
            defaultPort = 2408,
            alternateIps = listOf("188.114.97.18", "162.159.192.34"),
            loadPercent = 25
        ),
        CountryServer(
            id = "se_arn",
            countryCode = "SE",
            flagEmoji = "🇸🇪",
            countryNameRu = "Швеция",
            cityNameRu = "Стокгольм",
            iataCode = "ARN",
            region = ServerRegion.EUROPE,
            endpointIp = "188.114.98.5",
            defaultPort = 2408,
            alternateIps = listOf("188.114.98.24"),
            loadPercent = 19
        ),
        CountryServer(
            id = "fr_cdg",
            countryCode = "FR",
            flagEmoji = "🇫🇷",
            countryNameRu = "Франция",
            cityNameRu = "Париж",
            iataCode = "CDG",
            region = ServerRegion.EUROPE,
            endpointIp = "162.159.193.24",
            defaultPort = 2408,
            alternateIps = listOf("188.114.99.3"),
            loadPercent = 39
        ),
        CountryServer(
            id = "ch_zrh",
            countryCode = "CH",
            flagEmoji = "🇨🇭",
            countryNameRu = "Швейцария",
            cityNameRu = "Цюрих",
            iataCode = "ZRH",
            region = ServerRegion.EUROPE,
            endpointIp = "188.114.99.7",
            defaultPort = 2408,
            alternateIps = listOf("162.159.192.55"),
            loadPercent = 23
        ),
        CountryServer(
            id = "tr_ist",
            countryCode = "TR",
            flagEmoji = "🇹🇷",
            countryNameRu = "Турция",
            cityNameRu = "Стамбул",
            iataCode = "IST",
            region = ServerRegion.EUROPE,
            endpointIp = "162.159.195.44",
            defaultPort = 2408,
            alternateIps = listOf("188.114.96.44"),
            loadPercent = 47
        ),
        CountryServer(
            id = "us_iad",
            countryCode = "US",
            flagEmoji = "🇺🇸",
            countryNameRu = "США (Восток)",
            cityNameRu = "Эшберн",
            iataCode = "IAD",
            region = ServerRegion.AMERICAS,
            endpointIp = "162.159.192.8",
            defaultPort = 2408,
            alternateIps = listOf("162.159.193.8"),
            loadPercent = 52
        ),
        CountryServer(
            id = "us_lax",
            countryCode = "US",
            flagEmoji = "🇺🇸",
            countryNameRu = "США (Запад)",
            cityNameRu = "Лос-Анджелес",
            iataCode = "LAX",
            region = ServerRegion.AMERICAS,
            endpointIp = "162.159.193.19",
            defaultPort = 2408,
            alternateIps = listOf("162.159.195.19"),
            loadPercent = 45
        ),
        CountryServer(
            id = "ca_yyz",
            countryCode = "CA",
            flagEmoji = "🇨🇦",
            countryNameRu = "Канада",
            cityNameRu = "Торонто",
            iataCode = "YYZ",
            region = ServerRegion.AMERICAS,
            endpointIp = "188.114.96.9",
            defaultPort = 2408,
            alternateIps = listOf("188.114.97.9"),
            loadPercent = 31
        ),
        CountryServer(
            id = "sg_sin",
            countryCode = "SG",
            flagEmoji = "🇸🇬",
            countryNameRu = "Сингапур",
            cityNameRu = "Сингапур",
            iataCode = "SIN",
            region = ServerRegion.ASIA,
            endpointIp = "188.114.97.14",
            defaultPort = 2408,
            alternateIps = listOf("162.159.192.72"),
            loadPercent = 36
        ),
        CountryServer(
            id = "jp_nrt",
            countryCode = "JP",
            flagEmoji = "🇯🇵",
            countryNameRu = "Япония",
            cityNameRu = "Токио",
            iataCode = "NRT",
            region = ServerRegion.ASIA,
            endpointIp = "188.114.98.14",
            defaultPort = 2408,
            alternateIps = listOf("162.159.193.72"),
            loadPercent = 44
        ),
        CountryServer(
            id = "kr_icn",
            countryCode = "KR",
            flagEmoji = "🇰🇷",
            countryNameRu = "Южная Корея",
            cityNameRu = "Сеул",
            iataCode = "ICN",
            region = ServerRegion.ASIA,
            endpointIp = "188.114.99.14",
            defaultPort = 2408,
            alternateIps = listOf("162.159.195.72"),
            loadPercent = 33
        ),
        CountryServer(
            id = "ae_dxb",
            countryCode = "AE",
            flagEmoji = "🇦🇪",
            countryNameRu = "ОАЭ",
            cityNameRu = "Дубай",
            iataCode = "DXB",
            region = ServerRegion.ASIA,
            endpointIp = "162.159.195.88",
            defaultPort = 2408,
            alternateIps = listOf("188.114.96.88"),
            loadPercent = 29
        )
    )
}
