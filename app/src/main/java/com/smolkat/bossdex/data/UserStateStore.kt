package com.smolkat.bossdex.data

import android.content.Context
import android.content.SharedPreferences
import com.smolkat.bossdex.core.EquipSlot
import com.smolkat.bossdex.core.GameMode
import com.smolkat.bossdex.core.PlayerProfile
import com.smolkat.bossdex.core.PrayerTier
import com.smolkat.bossdex.core.PrayerUnlock
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode(val label: String) {
    SYSTEM("System"), DARK("Dark"), AMOLED("AMOLED"), LIGHT("Light")
}

enum class AccentPalette(val label: String, val hex: Long) {
    GOLD("Gold", 0xFFF5B841),
    EMERALD("Emerald", 0xFF34D399),
    ARCANE("Arcane", 0xFF60A5FA),
    EMBER("Ember", 0xFFFB923C),
    ZAMORAK("Zamorak", 0xFFF87171)
}

class UserStateStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("bossdex_state", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", "DARK") } ?: ThemeMode.DARK
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var accent: AccentPalette
        get() = AccentPalette.entries.firstOrNull { it.name == prefs.getString("accent", "GOLD") } ?: AccentPalette.GOLD
        set(value) = prefs.edit().putString("accent", value.name).apply()

    var budgetGp: Long
        get() = prefs.getLong("budget_gp", 25_000_000L)
        set(value) = prefs.edit().putLong("budget_gp", value.coerceAtLeast(0L)).apply()

    var respectLevels: Boolean
        get() = prefs.getBoolean("respect_levels", true)
        set(value) = prefs.edit().putBoolean("respect_levels", value).apply()

    var selectedBossId: String
        get() = prefs.getString("selected_boss", "vorkath") ?: "vorkath"
        set(value) = prefs.edit().putString("selected_boss", value).apply()

    var lastPriceSyncMs: Long
        get() = prefs.getLong("last_price_sync", 0L)
        set(value) = prefs.edit().putLong("last_price_sync", value).apply()

    var lastDatasetSyncMs: Long
        get() = prefs.getLong("last_dataset_sync", 0L)
        set(value) = prefs.edit().putLong("last_dataset_sync", value).apply()

    var lastPriceCount: Int
        get() = prefs.getInt("last_price_count", 0)
        set(value) = prefs.edit().putInt("last_price_count", value).apply()

    var dpsSlayerTask: Boolean
        get() = prefs.getBoolean("dps_slayer_task", false)
        set(value) = prefs.edit().putBoolean("dps_slayer_task", value).apply()

    var dpsUsePotions: Boolean
        get() = prefs.getBoolean("dps_use_potions", true)
        set(value) = prefs.edit().putBoolean("dps_use_potions", value).apply()

    var dpsPrayerTier: PrayerTier
        get() = PrayerTier.entries.firstOrNull { it.name == prefs.getString("dps_prayer_tier", "BIS") } ?: PrayerTier.BIS
        set(value) = prefs.edit().putString("dps_prayer_tier", value.name).apply()

    fun loadOwnedPrayers(): MutableSet<PrayerUnlock> {
        val raw = prefs.getString("owned_prayers", null) ?: return mutableSetOf(PrayerUnlock.PIETY)
        return try {
            val arr = JSONArray(raw)
            val out = mutableSetOf<PrayerUnlock>()
            for (i in 0 until arr.length()) {
                val p = PrayerUnlock.entries.firstOrNull { it.name == arr.optString(i) }
                if (p != null) out.add(p)
            }
            out
        } catch (_: Exception) {
            mutableSetOf(PrayerUnlock.PIETY)
        }
    }

    fun saveOwnedPrayers(prayers: Set<PrayerUnlock>) {
        val arr = JSONArray()
        for (p in prayers) arr.put(p.name)
        prefs.edit().putString("owned_prayers", arr.toString()).apply()
    }

    fun loadProfile(): PlayerProfile {
        val raw = prefs.getString("profile_json", null) ?: return PlayerProfile()
        return try {
            val o = JSONObject(raw)
            val mode = GameMode.entries.firstOrNull { it.name == o.optString("mode") } ?: GameMode.NORMAL
            val levels = linkedMapOf<String, Int>()
            o.optJSONObject("levels")?.let { lo ->
                val it = lo.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    levels[k] = lo.optInt(k, 1)
                }
            }
            val kc = linkedMapOf<String, Int>()
            o.optJSONObject("kc")?.let { ko ->
                val it = ko.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    kc[k] = ko.optInt(k, 0)
                }
            }
            PlayerProfile(
                rsn = o.optString("rsn", ""),
                mode = mode,
                levels = levels,
                bossKc = kc,
                lastImportedMs = o.optLong("ts", 0L)
            )
        } catch (_: Exception) {
            PlayerProfile()
        }
    }

    fun saveProfile(profile: PlayerProfile) {
        val o = JSONObject()
        o.put("rsn", profile.rsn)
        o.put("mode", profile.mode.name)
        o.put("ts", profile.lastImportedMs)
        val lo = JSONObject()
        for ((k, v) in profile.levels) lo.put(k, v)
        o.put("levels", lo)
        val ko = JSONObject()
        for ((k, v) in profile.bossKc) ko.put(k, v)
        o.put("kc", ko)
        prefs.edit().putString("profile_json", o.toString()).apply()
    }

    fun loadOwnedItems(): MutableSet<Int> {
        val raw = prefs.getString("owned_items", null) ?: return mutableSetOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableSetOf<Int>()
            for (i in 0 until arr.length()) out.add(arr.optInt(i))
            out
        } catch (_: Exception) {
            mutableSetOf()
        }
    }

    fun saveOwnedItems(ids: Set<Int>) {
        val arr = JSONArray()
        for (id in ids) arr.put(id)
        prefs.edit().putString("owned_items", arr.toString()).apply()
    }

    fun loadCompletedQuests(): MutableSet<String> {
        val raw = prefs.getString("completed_quests", null) ?: return mutableSetOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val q = arr.optString(i, "")
                if (q.isNotEmpty()) out.add(q)
            }
            out
        } catch (_: Exception) {
            mutableSetOf()
        }
    }

    fun saveCompletedQuests(quests: Set<String>) {
        val arr = JSONArray()
        for (q in quests) arr.put(q)
        prefs.edit().putString("completed_quests", arr.toString()).apply()
    }

    fun loadObtainedPets(): MutableSet<String> = loadStringSet("obtained_pets")

    fun saveObtainedPets(pets: Set<String>) = saveStringSet("obtained_pets", pets)

    fun loadLoggedDrops(): MutableSet<String> = loadStringSet("logged_drops")

    fun saveLoggedDrops(drops: Set<String>) = saveStringSet("logged_drops", drops)

    private fun loadStringSet(key: String): MutableSet<String> {
        val raw = prefs.getString(key, null) ?: return mutableSetOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "")
                if (s.isNotEmpty()) out.add(s)
            }
            out
        } catch (_: Exception) {
            mutableSetOf()
        }
    }

    private fun saveStringSet(key: String, values: Set<String>) {
        val arr = JSONArray()
        for (v in values) arr.put(v)
        prefs.edit().putString(key, arr.toString()).apply()
    }

    fun loadSlotOverrides(): MutableMap<String, MutableMap<EquipSlot, Int>> {
        val raw = prefs.getString("slot_overrides", null) ?: return mutableMapOf()
        return try {
            val root = JSONObject(raw)
            val out = mutableMapOf<String, MutableMap<EquipSlot, Int>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val slotObj = root.optJSONObject(k) ?: continue
                val sm = mutableMapOf<EquipSlot, Int>()
                val sk = slotObj.keys()
                while (sk.hasNext()) {
                    val sName = sk.next()
                    val slot = EquipSlot.fromKey(sName) ?: continue
                    sm[slot] = slotObj.optInt(sName)
                }
                if (sm.isNotEmpty()) out[k] = sm
            }
            out
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    fun saveSlotOverrides(overrides: Map<String, Map<EquipSlot, Int>>) {
        val root = JSONObject()
        for ((k, sm) in overrides) {
            if (sm.isEmpty()) continue
            val slotObj = JSONObject()
            for ((slot, id) in sm) slotObj.put(slot.key, id)
            root.put(k, slotObj)
        }
        prefs.edit().putString("slot_overrides", root.toString()).apply()
    }
}
