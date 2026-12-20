package com.smolkat.bossdex.data

import android.content.Context
import com.smolkat.bossdex.core.BossData
import com.smolkat.bossdex.core.BossDatabase
import com.smolkat.bossdex.core.EquipSlot
import com.smolkat.bossdex.core.GearItem
import com.smolkat.bossdex.core.GearLoadout
import com.smolkat.bossdex.core.ProgressionTier
import com.smolkat.bossdex.core.QuestData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BossDataStore {

    private const val ASSET_FILE = "boss_data.json"
    private const val OVERRIDE_FILE = "boss_data_override.json"
    private const val PRICES_FILE = "prices_override.json"

    fun load(context: Context): BossDatabase {
        val overrideFile = File(context.filesDir, OVERRIDE_FILE)
        val rawJson = if (overrideFile.exists() && overrideFile.length() > 10_000L) {
            try {
                overrideFile.readText(Charsets.UTF_8)
            } catch (_: Exception) {
                readAsset(context)
            }
        } else {
            readAsset(context)
        }
        val db = parseDatabase(rawJson)
        val priceOverrides = loadPriceOverrides(context)
        return if (priceOverrides.isNotEmpty()) db.withPriceOverrides(priceOverrides) else db
    }

    fun saveDatasetOverride(context: Context, jsonText: String): BossDatabase {
        val parsed = parseDatabase(jsonText)
        require(parsed.bosses.size >= 40) { "Downloaded dataset appears incomplete (${parsed.bosses.size} bosses)." }
        val tmp = File(context.filesDir, "$OVERRIDE_FILE.tmp")
        val target = File(context.filesDir, OVERRIDE_FILE)
        tmp.writeText(jsonText, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(jsonText, Charsets.UTF_8)
            tmp.delete()
        }
        val prices = loadPriceOverrides(context)
        return if (prices.isNotEmpty()) parsed.withPriceOverrides(prices) else parsed
    }

    fun savePriceOverrides(context: Context, prices: Map<Int, Long>) {
        val obj = JSONObject()
        for ((geId, price) in prices) {
            obj.put(geId.toString(), price)
        }
        File(context.filesDir, PRICES_FILE).writeText(obj.toString(), Charsets.UTF_8)
    }

    fun loadPriceOverrides(context: Context): Map<Int, Long> {
        val f = File(context.filesDir, PRICES_FILE)
        if (!f.exists()) return emptyMap()
        return try {
            val obj = JSONObject(f.readText(Charsets.UTF_8))
            val out = HashMap<Int, Long>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toIntOrNull() ?: continue
                val p = obj.optLong(k, 0L)
                if (p > 0L) out[id] = p
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun readAsset(context: Context): String =
        context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun parseDatabase(jsonText: String): BossDatabase {
        val root = JSONObject(jsonText)
        val schemaVersion = root.optInt("schemaVersion", 1)
        val generatedAt = root.optString("generatedAt", "unknown")
        val source = root.optString("source", "oldschool.runescape.wiki")

        // Quests
        val questsMap = linkedMapOf<String, QuestData>()
        val qObj = root.optJSONObject("quests")
        if (qObj != null) {
            val keys = qObj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val q = qObj.optJSONObject(name) ?: continue
                questsMap[name] = QuestData(
                    name = name,
                    difficulty = q.optString("difficulty", ""),
                    length = q.optString("length", ""),
                    qp = q.optInt("qp", 0),
                    skillReqs = parseIntMap(q.optJSONObject("skills"))
                )
            }
        }

        // Items
        val itemsMap = linkedMapOf<Int, GearItem>()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            val id = o.optInt("id", i)
            itemsMap[id] = GearItem(
                id = id,
                name = o.optString("n", ""),
                geId = o.optInt("g", 0),
                price = o.optLong("p", 0L),
                tradeable = o.optBoolean("t", true),
                reqs = parseIntMap(o.optJSONObject("r")),
                stats = parseIntMap(o.optJSONObject("s"))
            )
        }

        // Bosses
        val bosses = mutableListOf<BossData>()
        val bossArr = root.optJSONArray("bosses") ?: JSONArray()
        for (i in 0 until bossArr.length()) {
            val o = bossArr.optJSONObject(i) ?: continue
            val loArr = o.optJSONArray("lo") ?: JSONArray()
            val loadouts = mutableListOf<GearLoadout>()
            for (j in 0 until loArr.length()) {
                val lo = loArr.optJSONObject(j) ?: continue
                val slotsObj = lo.optJSONObject("slots") ?: continue
                val slotMap = linkedMapOf<EquipSlot, List<List<Int>>>()
                val sKeys = slotsObj.keys()
                while (sKeys.hasNext()) {
                    val sKey = sKeys.next()
                    val slot = EquipSlot.fromKey(sKey) ?: continue
                    val tiersArr = slotsObj.optJSONArray(sKey) ?: continue
                    val tiers = mutableListOf<List<Int>>()
                    for (t in 0 until tiersArr.length()) {
                        val idsArr = tiersArr.optJSONArray(t) ?: continue
                        val ids = mutableListOf<Int>()
                        for (k in 0 until idsArr.length()) {
                            ids.add(idsArr.optInt(k))
                        }
                        if (ids.isNotEmpty()) tiers.add(ids)
                    }
                    if (tiers.isNotEmpty()) slotMap[slot] = tiers
                }
                if (slotMap.isNotEmpty()) {
                    loadouts.add(GearLoadout(lo.optString("style", "Setup"), slotMap))
                }
            }

            bosses.add(
                BossData(
                    id = o.optString("id", ""),
                    name = o.optString("n", ""),
                    wikiTitle = o.optString("wt", o.optString("n", "")),
                    strategyTitle = o.optString("st", ""),
                    hiscoreName = o.optString("hs", ""),
                    category = o.optString("c", "World"),
                    tier = ProgressionTier.fromKey(o.optString("t", "MID")),
                    order = o.optInt("o", i),
                    location = o.optString("loc", ""),
                    members = o.optBoolean("m", true),
                    soloable = o.optBoolean("solo", true),
                    groupRec = o.optBoolean("grp", false),
                    caCount = o.optInt("ca", 0),
                    combatLevel = o.optInt("cb", 0),
                    hp = o.optInt("hp", 0),
                    defLevel = o.optInt("def", 0),
                    maxHit = o.optInt("mh", 0),
                    maxHitText = o.optString("mht", ""),
                    attackStyle = o.optString("as", ""),
                    attackSpeed = o.optInt("spd", 0),
                    poison = o.optString("psn", "none"),
                    slayerTask = o.optBoolean("stask", false),
                    attributes = parseStringList(o.optJSONArray("attr")),
                    weaknesses = parseStringList(o.optJSONArray("wk")),
                    elemWeakness = o.optString("ew", ""),
                    quests = parseStringList(o.optJSONArray("q")),
                    hardReqSkills = parseIntMap(o.optJSONObject("rq")),
                    reqNotes = parseStringList(o.optJSONArray("rn")),
                    suggestedSkills = parseIntMap(o.optJSONObject("sq")),
                    recCombat = o.optInt("rcb", 0),
                    prayers = parseStringList(o.optJSONArray("pr")),
                    mechanics = parseStringList(o.optJSONArray("mc")),
                    supplies = parseStringList(o.optJSONArray("sup")),
                    summary = o.optString("sum", ""),
                    loadouts = loadouts
                )
            )
        }

        return BossDatabase(schemaVersion, generatedAt, source, questsMap, itemsMap, bosses)
    }

    private fun parseIntMap(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val out = linkedMapOf<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optInt(k, 0)
        }
        return out
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}
