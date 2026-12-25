package com.smolkat.bossdex.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.smolkat.bossdex.core.BossData
import com.smolkat.bossdex.core.BossDatabase
import com.smolkat.bossdex.core.BossEvaluation
import com.smolkat.bossdex.core.BossRecommender
import com.smolkat.bossdex.core.CombatStyle
import com.smolkat.bossdex.core.DpsCalc
import com.smolkat.bossdex.core.DpsOptions
import com.smolkat.bossdex.core.DpsResult
import com.smolkat.bossdex.core.EquipSlot
import com.smolkat.bossdex.core.GameMode
import com.smolkat.bossdex.core.GeneratedLoadout
import com.smolkat.bossdex.core.LoadoutGenerator
import com.smolkat.bossdex.core.PlayerProfile
import com.smolkat.bossdex.core.PrayerTier
import com.smolkat.bossdex.core.PrayerUnlock
import com.smolkat.bossdex.core.StyleGearClassifier
import com.smolkat.bossdex.core.StyleLoadoutVariant
import com.smolkat.bossdex.core.UpgradeRecommendation
import java.util.concurrent.Executors

class AppController(private val context: Context) {

    interface Listener {
        fun onStateChanged()
        fun onToast(message: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val store = UserStateStore(context)
    private val listeners = mutableListOf<Listener>()

    var isReady: Boolean = false
        private set

    var db: BossDatabase = BossDatabase(1, "", "", emptyMap(), emptyMap(), emptyList())
        private set

    var profile: PlayerProfile = store.loadProfile()
        private set

    var ownedItemIds: MutableSet<Int> = store.loadOwnedItems()
        private set

    var completedQuests: MutableSet<String> = store.loadCompletedQuests()
        private set

    var obtainedPets: MutableSet<String> = store.loadObtainedPets()
        private set

    var loggedDrops: MutableSet<String> = store.loadLoggedDrops()
        private set

    var slotOverrides: MutableMap<String, MutableMap<EquipSlot, Int>> = store.loadSlotOverrides()
        private set

    var budgetGp: Long = store.budgetGp
        private set

    var respectLevels: Boolean = store.respectLevels
        private set

    var selectedBossId: String = store.selectedBossId
        private set

    var selectedCombatStyle: CombatStyle = CombatStyle.MELEE
        private set

    var selectedLoadoutStyleIdx: Int = 0
        private set

    var themeMode: ThemeMode = store.themeMode
        private set

    var accent: AccentPalette = store.accent
        private set

    var lastPriceSyncMs: Long = store.lastPriceSyncMs
        private set

    var lastDatasetSyncMs: Long = store.lastDatasetSyncMs
        private set

    var lastPriceCount: Int = store.lastPriceCount
        private set

    var dpsSlayerTask: Boolean = store.dpsSlayerTask
        private set

    var dpsUsePotions: Boolean = store.dpsUsePotions
        private set

    var dpsPrayerTier: PrayerTier = store.dpsPrayerTier
        private set

    var ownedPrayers: MutableSet<PrayerUnlock> = store.loadOwnedPrayers()
        private set

    var liveGePrices: Map<Int, Long> = emptyMap()
        private set

    var isBusyHiscores: Boolean = false
        private set

    var isBusyPrices: Boolean = false
        private set

    var isBusyDataset: Boolean = false
        private set

    private var cachedEvals: List<BossEvaluation> = emptyList()

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun initialize() {
        executor.execute {
            val loaded = BossDataStore.load(context)
            val prices = BossDataStore.loadPriceOverrides(context)
            val evals = BossRecommender.rankForPlayer(loaded, profile, completedQuests)
            mainHandler.post {
                db = loaded
                liveGePrices = prices
                cachedEvals = evals
                if (db.bossById(selectedBossId) == null && db.bosses.isNotEmpty()) {
                    selectedBossId = db.bosses.firstOrNull { it.id == "vorkath" }?.id ?: db.bosses.first().id
                }
                selectedBoss()?.let { b ->
                    selectedCombatStyle = StyleGearClassifier.recommendedStyle(b, loaded, profile)
                }
                isReady = true
                notifyChanged()
            }
        }
    }

    fun evaluations(): List<BossEvaluation> = cachedEvals

    fun evaluationFor(bossId: String): BossEvaluation? =
        cachedEvals.firstOrNull { it.boss.id == bossId }

    fun selectedBoss(): BossData? =
        db.bossById(selectedBossId) ?: db.bosses.firstOrNull { StyleGearClassifier.isCombatGearBoss(it) }

    fun styleTabsFor(boss: BossData): Map<CombatStyle, List<StyleLoadoutVariant>> =
        StyleGearClassifier.buildStyleTabs(boss, db)

    fun selectBossForLoadout(bossId: String, styleIdx: Int = -1) {
        selectedBossId = bossId
        store.selectedBossId = bossId
        val boss = db.bossById(bossId)
        if (boss != null && StyleGearClassifier.isCombatGearBoss(boss)) {
            selectedCombatStyle = StyleGearClassifier.recommendedStyle(boss, db, profile)
        }
        selectedLoadoutStyleIdx = styleIdx.coerceAtLeast(0)
        notifyChanged()
    }

    fun selectCombatStyle(style: CombatStyle) {
        if (selectedCombatStyle != style) {
            selectedCombatStyle = style
            selectedLoadoutStyleIdx = 0
            notifyChanged()
        }
    }

    fun selectLoadoutStyle(styleIdx: Int) {
        selectedLoadoutStyleIdx = styleIdx.coerceAtLeast(0)
        notifyChanged()
    }

    fun setBudget(amount: Long) {
        budgetGp = amount.coerceAtLeast(0L)
        store.budgetGp = budgetGp
        notifyChanged()
    }

    fun setRespectLevels(respect: Boolean) {
        respectLevels = respect
        store.respectLevels = respect
        notifyChanged()
    }

    fun toggleDpsSlayerTask() {
        dpsSlayerTask = !dpsSlayerTask
        store.dpsSlayerTask = dpsSlayerTask
        notifyChanged()
    }

    fun toggleDpsPotions() {
        dpsUsePotions = !dpsUsePotions
        store.dpsUsePotions = dpsUsePotions
        notifyChanged()
    }

    fun cycleDpsPrayerTier() {
        dpsPrayerTier = when (dpsPrayerTier) {
            PrayerTier.BIS -> PrayerTier.MID
            PrayerTier.MID -> PrayerTier.NONE
            PrayerTier.NONE -> PrayerTier.BIS
        }
        store.dpsPrayerTier = dpsPrayerTier
        notifyChanged()
    }

    fun toggleOwnedPrayer(unlock: PrayerUnlock) {
        if (!ownedPrayers.add(unlock)) {
            ownedPrayers.remove(unlock)
        }
        store.saveOwnedPrayers(ownedPrayers)
        notifyChanged()
    }

    fun currentDpsOptions(): DpsOptions = DpsOptions(
        onSlayerTask = dpsSlayerTask,
        usePotions = dpsUsePotions,
        prayerTier = dpsPrayerTier,
        ownedPrayers = ownedPrayers
    )

    fun currentDps(loadout: GeneratedLoadout? = currentLoadout()): DpsResult? {
        val gen = loadout ?: return null
        val equipped = gen.selections.mapValues { it.value.selected.item }
        return DpsCalc.calculate(gen.boss, gen.combatStyle?.label ?: gen.style, equipped, profile, currentDpsOptions())
    }

    fun currentUpgradeRankings(loadout: GeneratedLoadout? = currentLoadout()): List<UpgradeRecommendation> {
        val gen = loadout ?: return emptyList()
        return DpsCalc.rankUpgrades(gen, db, profile, currentDpsOptions(), respectLevels, liveGePrices)
    }

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        store.themeMode = mode
        notifyChanged()
    }

    fun setAccent(palette: AccentPalette) {
        accent = palette
        store.accent = palette
        notifyChanged()
    }

    fun toggleOwnedItem(itemId: Int) {
        if (!ownedItemIds.add(itemId)) {
            ownedItemIds.remove(itemId)
        }
        store.saveOwnedItems(ownedItemIds)
        notifyChanged()
    }

    fun setItemOwned(itemId: Int, owned: Boolean) {
        val changed = if (owned) ownedItemIds.add(itemId) else ownedItemIds.remove(itemId)
        if (changed) {
            store.saveOwnedItems(ownedItemIds)
            notifyChanged()
        }
    }

    fun markLoadoutAllOwned(loadout: GeneratedLoadout) {
        var added = 0
        for (sel in loadout.selections.values) {
            if (ownedItemIds.add(sel.selected.item.id)) added++
        }
        if (added > 0) {
            store.saveOwnedItems(ownedItemIds)
            notifyChanged()
        }
        notifyToast(if (added > 0) "Marked $added items as Owned!" else "All equipped items already owned.")
    }

    fun overrideSlot(bossId: String, styleKey: String, slot: EquipSlot, itemId: Int?) {
        val key = "$bossId|$styleKey"
        val map = slotOverrides.getOrPut(key) { mutableMapOf() }
        if (itemId == null) {
            map.remove(slot)
            if (map.isEmpty()) slotOverrides.remove(key)
        } else {
            map[slot] = itemId
        }
        store.saveSlotOverrides(slotOverrides)
        notifyChanged()
    }

    fun clearOverrides(bossId: String, styleKey: String) {
        slotOverrides.remove("$bossId|$styleKey")
        store.saveSlotOverrides(slotOverrides)
        notifyChanged()
        notifyToast("Reset slot locks to Auto.")
    }

    fun currentStyleKey(gen: GeneratedLoadout): String =
        gen.combatStyle?.let { "${it.label}:${gen.style}" } ?: gen.style

    fun currentLoadout(): GeneratedLoadout? {
        val boss = selectedBoss() ?: return null
        if (StyleGearClassifier.isCombatGearBoss(boss)) {
            val tabs = StyleGearClassifier.buildStyleTabs(boss, db)
            val variants = tabs[selectedCombatStyle] ?: tabs.values.firstOrNull() ?: return null
            if (variants.isEmpty()) return null
            val safeIdx = selectedLoadoutStyleIdx.coerceIn(0, variants.lastIndex)
            val variant = variants[safeIdx]
            val styleKey = "${variant.style.label}:${variant.loadout.style}"
            val overrides = slotOverrides["${boss.id}|$styleKey"] ?: emptyMap()
            return LoadoutGenerator.generate(
                boss = boss,
                loadout = variant.loadout,
                db = db,
                profile = profile,
                budgetGp = budgetGp,
                ownedItemIds = ownedItemIds,
                slotOverrides = overrides,
                respectLevels = respectLevels,
                combatStyle = variant.style,
                isCurated = variant.isCurated,
                weaknessNote = variant.weaknessNote
            )
        }
        if (boss.loadouts.isEmpty()) return null
        val safeIdx = selectedLoadoutStyleIdx.coerceIn(0, boss.loadouts.lastIndex)
        val lo = boss.loadouts[safeIdx]
        val overrides = slotOverrides["${boss.id}|${lo.style}"] ?: emptyMap()
        return LoadoutGenerator.generate(
            boss = boss,
            loadout = lo,
            db = db,
            profile = profile,
            budgetGp = budgetGp,
            ownedItemIds = ownedItemIds,
            slotOverrides = overrides,
            respectLevels = respectLevels
        )
    }

    fun toggleQuestCompleted(questName: String) {
        val existing = completedQuests.firstOrNull { it.equals(questName, ignoreCase = true) }
        if (existing != null) {
            completedQuests.remove(existing)
        } else {
            completedQuests.add(questName)
        }
        store.saveCompletedQuests(completedQuests)
        recomputeEvaluations()
        notifyChanged()
    }

    fun isQuestCompleted(questName: String): Boolean =
        completedQuests.any { it.equals(questName, ignoreCase = true) }

    fun togglePetObtained(bossId: String) {
        if (!obtainedPets.add(bossId)) {
            obtainedPets.remove(bossId)
        }
        store.saveObtainedPets(obtainedPets)
        notifyChanged()
    }

    fun isPetObtained(bossId: String): Boolean = bossId in obtainedPets

    fun toggleDropLogged(bossId: String, itemName: String) {
        val key = "$bossId|${itemName.lowercase()}"
        if (!loggedDrops.add(key)) {
            loggedDrops.remove(key)
        }
        store.saveLoggedDrops(loggedDrops)
        notifyChanged()
    }

    fun isDropLogged(bossId: String, itemName: String): Boolean =
        "$bossId|${itemName.lowercase()}" in loggedDrops

    fun importHiscores(rsn: String, mode: GameMode) {
        if (isBusyHiscores) return
        isBusyHiscores = true
        notifyChanged()
        executor.execute {
            try {
                val imported = NetworkClient.fetchHiscores(rsn, mode)
                store.saveProfile(imported)
                val evals = BossRecommender.rankForPlayer(db, imported, completedQuests)
                mainHandler.post {
                    profile = imported
                    cachedEvals = evals
                    isBusyHiscores = false
                    notifyChanged()
                    notifyToast("Imported ${imported.rsn} (CB ${imported.combatLevel}, ${imported.totalBossKc} boss KC)!")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isBusyHiscores = false
                    notifyChanged()
                    notifyToast("Import failed: ${e.message ?: "Network error"}")
                }
            }
        }
    }

    fun clearProfile() {
        profile = PlayerProfile()
        store.saveProfile(profile)
        recomputeEvaluations()
        notifyChanged()
        notifyToast("Cleared imported Hiscores profile.")
    }

    fun refreshLivePrices() {
        if (isBusyPrices) return
        isBusyPrices = true
        notifyChanged()
        executor.execute {
            try {
                val prices = NetworkClient.fetchLatestPrices()
                BossDataStore.savePriceOverrides(context, prices)
                val updated = db.withPriceOverrides(prices)
                val now = System.currentTimeMillis()
                store.lastPriceSyncMs = now
                store.lastPriceCount = prices.size
                mainHandler.post {
                    db = updated
                    liveGePrices = prices
                    lastPriceSyncMs = now
                    lastPriceCount = prices.size
                    isBusyPrices = false
                    notifyChanged()
                    notifyToast("Updated ${prices.size} live GE prices from OSRS Wiki!")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isBusyPrices = false
                    notifyChanged()
                    notifyToast("Price sync failed: ${e.message ?: "Network error"}")
                }
            }
        }
    }

    fun refreshBossDataset() {
        if (isBusyDataset) return
        isBusyDataset = true
        notifyChanged()
        executor.execute {
            try {
                val json = NetworkClient.fetchLatestDatasetJson()
                val updated = BossDataStore.saveDatasetOverride(context, json)
                val evals = BossRecommender.rankForPlayer(updated, profile, completedQuests)
                val now = System.currentTimeMillis()
                store.lastDatasetSyncMs = now
                mainHandler.post {
                    db = updated
                    cachedEvals = evals
                    lastDatasetSyncMs = now
                    isBusyDataset = false
                    notifyChanged()
                    notifyToast("Dataset updated: ${updated.bosses.size} bosses, ${updated.items.size} items!")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isBusyDataset = false
                    notifyChanged()
                    notifyToast("Dataset update failed: ${e.message ?: "Network error"}")
                }
            }
        }
    }

    fun commonUntradeableNames(): List<String> = listOf(
        "Fire cape", "Infernal cape", "Dizana's quiver",
        "Barrows gloves", "Fighter torso", "Dragon defender",
        "Avernic defender", "Ava's assembler", "Ava's accumulator",
        "Imbued Saradomin cape", "Salve amulet(ei)", "Slayer helmet (i)",
        "Rada's blessing 4", "Void melee helm", "Void ranger helm",
        "Void mage helm", "Elite void top", "Elite void robe",
        "Crystal helm", "Crystal body", "Crystal legs",
        "Arclight", "Emberlight", "Iban's staff (u)"
    )

    private fun recomputeEvaluations() {
        cachedEvals = BossRecommender.rankForPlayer(db, profile, completedQuests)
    }

    private fun notifyChanged() {
        listeners.toList().forEach { it.onStateChanged() }
    }

    private fun notifyToast(msg: String) {
        listeners.toList().forEach { it.onToast(msg) }
    }
}
