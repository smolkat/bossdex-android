package com.smolkat.bossdex.data

import com.smolkat.bossdex.core.GameMode
import com.smolkat.bossdex.core.PlayerProfile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object NetworkClient {

    private const val USER_AGENT = "BossDex-OSRS-Companion/1.0 (https://github.com/smolkat/bossdex-android)"
    const val PRICES_LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest"
    const val DATASET_UPDATE_URL = "https://raw.githubusercontent.com/smolkat/bossdex-android/main/app/src/main/assets/boss_data.json"

    private fun httpGet(urlStr: String, timeoutMs: Int = 15_000): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code == 404) {
                throw IllegalStateException("Player not found on Hiscores (404).")
            }
            if (code !in 200..299) {
                throw IllegalStateException("Server returned HTTP $code")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun fetchHiscores(rsn: String, mode: GameMode): PlayerProfile {
        val clean = rsn.trim()
        require(clean.isNotEmpty() && clean.length <= 12) { "Enter a valid RuneScape Name (1–12 characters)." }
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val json = httpGet(mode.hiscoreUrl(encoded))
        return HiscoreParser.parse(clean, mode, json, System.currentTimeMillis())
    }

    fun fetchLatestPrices(): Map<Int, Long> {
        val json = httpGet(PRICES_LATEST_URL, timeoutMs = 20_000)
        val parsed = PriceParser.parseLatest(json)
        require(parsed.size > 1000) { "Received unexpected price data (${parsed.size} items)." }
        return parsed
    }

    fun fetchLatestDatasetJson(): String =
        httpGet(DATASET_UPDATE_URL, timeoutMs = 25_000)
}
