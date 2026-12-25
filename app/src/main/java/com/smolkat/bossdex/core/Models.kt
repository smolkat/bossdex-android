package com.smolkat.bossdex.core

enum class GameMode(val label: String, val shortLabel: String, val hiscorePath: String) {
    NORMAL("Normal", "Main", "hiscore_oldschool"),
    IRONMAN("Ironman", "IM", "hiscore_oldschool_ironman"),
    HARDCORE("Hardcore Ironman", "HCIM", "hiscore_oldschool_hardcore_ironman"),
    ULTIMATE("Ultimate Ironman", "UIM", "hiscore_oldschool_ultimate"),
    GROUP("Group Ironman", "GIM", "hiscore_oldschool_group_ironman");

    fun hiscoreUrl(encodedRsn: String): String =
        "https://secure.runescape.com/m=$hiscorePath/index_lite.json?player=$encodedRsn"
}

enum class ProgressionTier(val label: String, val shortLabel: String, val rank: Int, val colorHex: Long) {
    EARLY("Early Game", "Early", 0, 0xFF34D399),
    MID("Mid Game", "Mid", 1, 0xFF60A5FA),
    LATE("Late Game", "Late", 2, 0xFFF5B841),
    ENDGAME("Endgame", "Endgame", 3, 0xFFFB923C),
    MASTER("Master / Pinnacle", "Master", 4, 0xFFF87171);

    companion object {
        fun fromKey(key: String): ProgressionTier =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: MID
    }
}

enum class CombatStyle(val label: String, val shortLabel: String, val colorHex: Long) {
    MELEE("Melee", "Melee", 0xFFEF4444),
    RANGED("Ranged", "Ranged", 0xFF22C55E),
    MAGIC("Magic", "Magic", 0xFF60A5FA);

    companion object {
        fun fromLabel(label: String): CombatStyle? =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) }
    }
}

enum class EquipSlot(val key: String, val label: String, val upgradeWeight: Double) {
    WEAPON("weapon", "Weapon", 3.6),
    NECK("neck", "Neck", 1.8),
    SHIELD("shield", "Shield", 1.65),
    RING("ring", "Ring", 1.55),
    CAPE("cape", "Cape", 1.5),
    BODY("body", "Body", 1.45),
    LEGS("legs", "Legs", 1.35),
    HEAD("head", "Head", 1.25),
    HANDS("hands", "Hands", 1.25),
    AMMO("ammo", "Ammo", 1.2),
    FEET("feet", "Feet", 1.05),
    SPECIAL("special", "Spec", 1.0);

    companion object {
        fun fromKey(key: String): EquipSlot? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
    }
}

enum class ReadinessStatus(val label: String) {
    READY("Ready"),
    DOABLE("Doable"),
    STRETCH("Stretch"),
    LOCKED("Locked")
}

data class PlayerProfile(
    val rsn: String = "",
    val mode: GameMode = GameMode.NORMAL,
    val levels: Map<String, Int> = emptyMap(),
    val xp: Map<String, Long> = emptyMap(),
    val bossKc: Map<String, Int> = emptyMap(),
    val lastImportedMs: Long = 0L
) {
    val isImported: Boolean get() = rsn.isNotBlank() && levels.isNotEmpty()

    fun levelOf(skill: String): Int = levels[skill] ?: if (skill == "Hitpoints") 10 else 1

    val combatLevel: Int get() = CombatCalc.combatLevel(levels)

    val totalLevel: Int
        get() = levels["Overall"] ?: levels.filterKeys { it != "Overall" }.values.sum()

    fun kcFor(hiscoreName: String): Int {
        if (hiscoreName.isBlank()) return 0
        return bossKc[hiscoreName] ?: bossKc.entries.firstOrNull {
            it.key.equals(hiscoreName, ignoreCase = true)
        }?.value ?: 0
    }

    val totalBossKc: Int get() = bossKc.values.filter { it > 0 }.sum()
}

data class QuestData(
    val name: String,
    val difficulty: String,
    val length: String,
    val qp: Int,
    val skillReqs: Map<String, Int>
) {
    val wikiUrl: String
        get() = "https://oldschool.runescape.wiki/w/" + name.replace(' ', '_')
}

data class GearItem(
    val id: Int,
    val name: String,
    val geId: Int,
    val price: Long,
    val tradeable: Boolean,
    val reqs: Map<String, Int>,
    val stats: Map<String, Int>,
    val attackSpeed: Int = 0,
    val twoHanded: Boolean = false
) {
    fun stat(key: String): Int = stats[key] ?: 0

    fun magicDamagePct(): Double =
        stats["mdmg10"]?.let { it / 10.0 } ?: (stats["mdmg"]?.toDouble() ?: 0.0)

    fun meetsLevelReqs(profile: PlayerProfile): Boolean {
        if (!profile.isImported || reqs.isEmpty()) return true
        return reqs.all { (skill, needed) -> profile.levelOf(skill) >= needed }
    }

    fun missingReqs(profile: PlayerProfile): List<Pair<String, Int>> {
        if (!profile.isImported) return emptyList()
        return reqs.entries
            .filter { (skill, needed) -> profile.levelOf(skill) < needed }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
    }
}

data class GearLoadout(
    val style: String,
    val slots: Map<EquipSlot, List<List<Int>>>
) {
    val primaryStyle: String
        get() {
            val l = style.lowercase()
            return when {
                "range" in l || "crossbow" in l || "bow" in l || "blowpipe" in l -> "Ranged"
                "mag" in l || "shadow" in l || "trident" in l || "barrage" in l -> "Magic"
                "melee" in l || "crush" in l || "slash" in l || "stab" in l || "scythe" in l || "lance" in l -> "Melee"
                else -> "Hybrid"
            }
        }
}

enum class DropKind(val key: String, val label: String) {
    UNIQUE("u", "Uniques"),
    VALUABLE("v", "Valuable"),
    RELATED("r", "Related"),
    PET("p", "Pet");

    companion object {
        fun fromKey(key: String): DropKind =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: VALUABLE
    }
}

data class BossPet(
    val name: String,
    val rate: String
)

data class BossDrop(
    val name: String,
    val kind: DropKind,
    val rarity: String,
    val qty: String = "1",
    val geId: Int = 0,
    val price: Long = 0L,
    val tradeable: Boolean = true,
    val evMultiplier: Double = 0.0
) {
    /** Expected GP value per kill using current live price. */
    val evPerKill: Long
        get() = if (evMultiplier > 0.0 && price > 0L) (evMultiplier * price.toDouble()).toLong() else 0L
}

data class MoneyMethod(
    val method: String,
    val gpHr: Long,
    val kph: Double,
    val gpKill: Long,
    val page: String
) {
    val wikiUrl: String
        get() = "https://oldschool.runescape.wiki/w/" + page.replace(' ', '_')
}

data class MoneyMakingInfo(
    val method: String,
    val page: String,
    val gpHr: Long,
    val kph: Double,
    val gpKill: Long,
    val outKill: Long,
    val inKill: Long,
    val alts: List<MoneyMethod> = emptyList()
) {
    val wikiUrl: String
        get() = "https://oldschool.runescape.wiki/w/" + page.replace(' ', '_')
}

data class BossData(
    val id: String,
    val name: String,
    val wikiTitle: String,
    val strategyTitle: String,
    val hiscoreName: String,
    val category: String,
    val tier: ProgressionTier,
    val order: Int,
    val location: String,
    val members: Boolean,
    val soloable: Boolean,
    val groupRec: Boolean,
    val caCount: Int,
    val combatLevel: Int,
    val hp: Int,
    val defLevel: Int,
    val maxHit: Int,
    val maxHitText: String,
    val attackStyle: String,
    val attackSpeed: Int,
    val poison: String,
    val slayerTask: Boolean,
    val attributes: List<String>,
    val weaknesses: List<String>,
    val elemWeakness: String,
    val quests: List<String>,
    val hardReqSkills: Map<String, Int>,
    val reqNotes: List<String>,
    val suggestedSkills: Map<String, Int>,
    val recCombat: Int,
    val prayers: List<String>,
    val mechanics: List<String>,
    val supplies: List<String>,
    val summary: String,
    val loadouts: List<GearLoadout>,
    val moneyMaking: MoneyMakingInfo? = null,
    val pet: BossPet? = null,
    val drops: List<BossDrop> = emptyList(),
    val size: Int = 1,
    val mageLevel: Int = 0,
    val defBonuses: Map<String, Int> = emptyMap()
) {
    val wikiUrl: String
        get() = "https://oldschool.runescape.wiki/w/" + wikiTitle.replace(' ', '_')

    val strategyUrl: String
        get() = "https://oldschool.runescape.wiki/w/" + strategyTitle.replace(' ', '_')

    val slayerReq: Int get() = hardReqSkills["Slayer"] ?: 0
    val gpPerHour: Long get() = moneyMaking?.gpHr ?: 0L
    val uniqueDrops: List<BossDrop> get() = drops.filter { it.kind == DropKind.UNIQUE }
    val valuableDrops: List<BossDrop> get() = drops.filter { it.kind == DropKind.VALUABLE }
    val relatedDrops: List<BossDrop> get() = drops.filter { it.kind == DropKind.RELATED }
}

data class BossDatabase(
    val schemaVersion: Int,
    val generatedAt: String,
    val source: String,
    val quests: Map<String, QuestData>,
    val items: Map<Int, GearItem>,
    val bosses: List<BossData>
) {
    fun withPriceOverrides(gePrices: Map<Int, Long>): BossDatabase {
        if (gePrices.isEmpty()) return this
        val updatedItems = items.mapValues { (_, item) ->
            val live = gePrices[item.geId]
            if (live != null && live > 0L && item.geId > 0) item.copy(price = live) else item
        }
        val updatedBosses = bosses.map { boss ->
            if (boss.drops.isEmpty()) boss
            else boss.copy(
                drops = boss.drops.map { d ->
                    val live = gePrices[d.geId]
                    if (live != null && live > 0L && d.geId > 0) d.copy(price = live) else d
                }
            )
        }
        return copy(items = updatedItems, bosses = updatedBosses)
    }

    fun bossById(id: String): BossData? = bosses.firstOrNull { it.id == id }
}

data class QuestRequirementCheck(
    val questName: String,
    val completed: Boolean,
    val questData: QuestData?,
    val missingSkills: List<Pair<String, Int>>
)

data class BossEvaluation(
    val boss: BossData,
    val score: Int,
    val status: ReadinessStatus,
    val kc: Int,
    val bestStyle: String,
    val missingHardSkills: List<SkillGap>,
    val suggestedGaps: List<SkillGap>,
    val questChecks: List<QuestRequirementCheck>,
    val reasonLine: String
) {
    val hasUnmetQuests: Boolean get() = questChecks.any { !it.completed }
    val hasHardLock: Boolean get() = missingHardSkills.isNotEmpty() || hasUnmetQuests
}

data class SkillGap(
    val skill: String,
    val current: Int,
    val target: Int
) {
    val delta: Int get() = (target - current).coerceAtLeast(0)
    val met: Boolean get() = current >= target
}

data class SlotCandidate(
    val item: GearItem,
    val tier: Int,
    val owned: Boolean,
    val meetsReqs: Boolean,
    val effectiveCost: Long
)

data class SlotSelection(
    val slot: EquipSlot,
    val selected: SlotCandidate,
    val locked: Boolean,
    val alternatives: List<SlotCandidate>
)

data class StyleLoadoutVariant(
    val style: CombatStyle,
    val label: String,
    val loadout: GearLoadout,
    val isCurated: Boolean,
    val weaknessNote: String = ""
)

data class GeneratedLoadout(
    val boss: BossData,
    val style: String,
    val combatStyle: CombatStyle?,
    val isCurated: Boolean,
    val weaknessNote: String,
    val selections: Map<EquipSlot, SlotSelection>,
    val totalValueGp: Long,
    val toBuyGp: Long,
    val budgetGp: Long,
    val ownedCount: Int,
    val nextUpgrade: Pair<EquipSlot, SlotCandidate>?,
    val warnings: List<String>
) {
    val remainingGp: Long get() = (budgetGp - toBuyGp).coerceAtLeast(0L)
    val overBudgetGp: Long get() = (toBuyGp - budgetGp).coerceAtLeast(0L)
    val isOverBudget: Boolean get() = toBuyGp > budgetGp
    val totalSlots: Int get() = selections.size
}
