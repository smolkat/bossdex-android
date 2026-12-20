package com.smolkat.bossdex.data

import com.smolkat.bossdex.core.GameMode
import com.smolkat.bossdex.core.PlayerProfile
import org.json.JSONObject

object HiscoreParser {

    /**
     * Parses official OSRS Hiscores index_lite.json payload into a PlayerProfile.
     */
    fun parse(
        rsn: String,
        mode: GameMode,
        jsonText: String,
        nowMs: Long
    ): PlayerProfile {
        val root = JSONObject(jsonText)
        val skillsArr = root.optJSONArray("skills")
        val levels = linkedMapOf<String, Int>()
        val xp = linkedMapOf<String, Long>()
        if (skillsArr != null) {
            for (i in 0 until skillsArr.length()) {
                val obj = skillsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val rawLvl = obj.optInt("level", -1)
                val rawXp = obj.optLong("xp", -1L)
                levels[name] = if (rawLvl > 0) rawLvl.coerceAtMost(99) else if (name == "Hitpoints") 10 else 1
                if (rawXp >= 0L) xp[name] = rawXp
            }
        }
        if ((levels["Overall"] ?: 0) <= 0 && levels.isNotEmpty()) {
            levels["Overall"] = levels.filterKeys { it != "Overall" }.values.sum()
        }

        val actArr = root.optJSONArray("activities")
        val bossKc = linkedMapOf<String, Int>()
        if (actArr != null) {
            for (i in 0 until actArr.length()) {
                val obj = actArr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                val score = obj.optInt("score", -1)
                if (name.isNotEmpty() && score > 0) {
                    bossKc[name] = score
                }
            }
        }

        return PlayerProfile(
            rsn = rsn.trim(),
            mode = mode,
            levels = levels,
            xp = xp,
            bossKc = bossKc,
            lastImportedMs = nowMs
        )
    }
}

object PriceParser {

    /**
     * Parses https://prices.runescape.wiki/api/v1/osrs/latest response into GE item ID -> mid GP price.
     */
    fun parseLatest(jsonText: String): Map<Int, Long> {
        val root = JSONObject(jsonText)
        val data = root.optJSONObject("data") ?: return emptyMap()
        val out = HashMap<Int, Long>(data.length())
        val keys = data.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val geId = k.toIntOrNull() ?: continue
            val row = data.optJSONObject(k) ?: continue
            val high = row.optLong("high", 0L).coerceAtLeast(0L)
            val low = row.optLong("low", 0L).coerceAtLeast(0L)
            val price = when {
                high > 0L && low > 0L -> (high + low) / 2L
                high > 0L -> high
                low > 0L -> low
                else -> 0L
            }
            if (price > 0L) out[geId] = price
        }
        return out
    }
}
