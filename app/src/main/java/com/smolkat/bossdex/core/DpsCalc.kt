package com.smolkat.bossdex.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class PrayerTier(val label: String) {
    NONE("Off"),
    MID("Mid"),
    BIS("BiS")
}

enum class PrayerUnlock(
    val label: String,
    val itemName: String,
    val geId: Int,
    val defaultPrice: Long
) {
    PIETY("Piety", "King's Ransom", 0, 0L),
    RIGOUR("Rigour", "Dexterous prayer scroll", 21034, 15_000_000L),
    AUGURY("Augury", "Arcane prayer scroll", 21079, 3_500_000L)
}

data class DpsOptions(
    val onSlayerTask: Boolean = false,
    val usePotions: Boolean = true,
    val prayerTier: PrayerTier = PrayerTier.BIS,
    val ownedPrayers: Set<PrayerUnlock> = setOf(PrayerUnlock.PIETY, PrayerUnlock.RIGOUR, PrayerUnlock.AUGURY)
)

data class DpsResult(
    val dps: Double,
    val maxHit: Int,
    val hitChance: Double,
    val attackSpeedTicks: Int,
    val ttkSeconds: Double,
    val activeStyle: String,
    val activeBonuses: List<String>
)

data class UpgradeRecommendation(
    val slot: EquipSlot?,
    val candidate: SlotCandidate?,
    val prayerUnlock: PrayerUnlock?,
    val title: String,
    val subtitle: String,
    val deltaCost: Long,
    val newDps: Double,
    val dpsGain: Double,
    val dpsGainPct: Double,
    val dpsPctPerMillion: Double,
    val ttkSavedSec: Double,
    val isTrapWarning: Boolean
)

object DpsCalc {

    private enum class CombatMode { MELEE, RANGED, MAGIC }
    private enum class MeleeStyle(val key: String, val label: String) {
        STAB("stab", "Stab"),
        SLASH("slash", "Slash"),
        CRUSH("crush", "Crush")
    }

    private enum class RangedAmmoClass(val key: String, val label: String) {
        LIGHT("light", "Light Ranged"),
        STANDARD("std", "Standard Ranged"),
        HEAVY("heavy", "Heavy Ranged")
    }

    fun calculate(
        boss: BossData,
        styleLabel: String,
        equipped: Map<EquipSlot, GearItem>,
        profile: PlayerProfile,
        options: DpsOptions
    ): DpsResult {
        val weapon = equipped[EquipSlot.WEAPON]
        val mode = detectCombatMode(styleLabel, weapon)
        val cleanEquipped = if (weapon?.twoHanded == true) {
            equipped - EquipSlot.SHIELD
        } else {
            equipped
        }

        return when (mode) {
            CombatMode.MELEE -> calcMelee(boss, styleLabel, cleanEquipped, profile, options)
            CombatMode.RANGED -> calcRanged(boss, cleanEquipped, profile, options)
            CombatMode.MAGIC -> calcMagic(boss, cleanEquipped, profile, options)
        }
    }

    /**
     * Ranks all eligible single-slot item upgrades AND prayer scroll unlocks (Rigour/Augury)
     * by % DPS gained per 1M GP spent, flagging low-efficiency "GP trap" upgrades.
     */
    fun rankUpgrades(
        generated: GeneratedLoadout,
        db: BossDatabase,
        profile: PlayerProfile,
        options: DpsOptions,
        respectLevels: Boolean,
        liveGePrices: Map<Int, Long> = emptyMap()
    ): List<UpgradeRecommendation> {
        val baseEquipped = generated.selections.mapValues { it.value.selected.item }
        val baseDps = calculate(generated.boss, generated.style, baseEquipped, profile, options)
        if (baseDps.dps <= 0.0) return emptyList()

        val recs = mutableListOf<UpgradeRecommendation>()
        val curWeapon = baseEquipped[EquipSlot.WEAPON]

        for ((slot, selection) in generated.selections) {
            if (slot == EquipSlot.SPECIAL) continue
            if (selection.locked) continue
            if (slot == EquipSlot.SHIELD && curWeapon?.twoHanded == true) continue

            val curCand = selection.selected
            for (cand in selection.alternatives) {
                if (cand.item.id == curCand.item.id) continue
                if (respectLevels && !cand.meetsReqs) continue

                val testEquipped = baseEquipped.toMutableMap()
                testEquipped[slot] = cand.item
                var shieldRefund = 0L
                if (slot == EquipSlot.WEAPON && cand.item.twoHanded && curWeapon?.twoHanded != true) {
                    val curShield = generated.selections[EquipSlot.SHIELD]?.selected
                    if (curShield != null && !curShield.owned) {
                        shieldRefund = curShield.effectiveCost
                    }
                    testEquipped.remove(EquipSlot.SHIELD)
                }

                val testRes = calculate(generated.boss, generated.style, testEquipped, profile, options)
                val dpsGain = testRes.dps - baseDps.dps
                if (dpsGain <= 0.005) continue

                val deltaCost = (cand.effectiveCost - curCand.effectiveCost - shieldRefund).coerceAtLeast(0L)
                val gainPct = (dpsGain / baseDps.dps) * 100.0
                val pctPerM = if (deltaCost > 0L) {
                    gainPct / (deltaCost.toDouble() / 1_000_000.0)
                } else {
                    gainPct * 1000.0
                }
                val ttkSaved = (baseDps.ttkSeconds - testRes.ttkSeconds).coerceAtLeast(0.0)
                val isTrap = deltaCost >= 8_000_000L && pctPerM < 0.08 && gainPct < 3.5

                recs.add(
                    UpgradeRecommendation(
                        slot = slot,
                        candidate = cand,
                        prayerUnlock = null,
                        title = cand.item.name,
                        subtitle = "${slot.label} • replaces ${curCand.item.name}",
                        deltaCost = deltaCost,
                        newDps = testRes.dps,
                        dpsGain = dpsGain,
                        dpsGainPct = gainPct,
                        dpsPctPerMillion = pctPerM,
                        ttkSavedSec = ttkSaved,
                        isTrapWarning = isTrap
                    )
                )
            }
        }

        // Also evaluate Rigour / Augury prayer scroll unlocks when applicable!
        val mode = detectCombatMode(generated.style, curWeapon)
        val prayerLevel = effectiveBaseSkill(profile, generated.boss, "Prayer", 77)
        if (mode == CombatMode.RANGED && prayerLevel >= 74 && PrayerUnlock.RIGOUR !in options.ownedPrayers) {
            val scrollPrice = liveGePrices[PrayerUnlock.RIGOUR.geId] ?: PrayerUnlock.RIGOUR.defaultPrice
            val withRigour = calculate(
                generated.boss,
                generated.style,
                baseEquipped,
                profile,
                options.copy(prayerTier = PrayerTier.BIS, ownedPrayers = options.ownedPrayers + PrayerUnlock.RIGOUR)
            )
            val gain = withRigour.dps - baseDps.dps
            if (gain > 0.01) {
                val gainPct = (gain / baseDps.dps) * 100.0
                val pctPerM = gainPct / (scrollPrice.toDouble() / 1_000_000.0).coerceAtLeast(0.1)
                recs.add(
                    UpgradeRecommendation(
                        slot = null,
                        candidate = null,
                        prayerUnlock = PrayerUnlock.RIGOUR,
                        title = "Unlock Rigour (Prayer)",
                        subtitle = "Dexterous prayer scroll • Permanent account DPS upgrade",
                        deltaCost = scrollPrice,
                        newDps = withRigour.dps,
                        dpsGain = gain,
                        dpsGainPct = gainPct,
                        dpsPctPerMillion = pctPerM,
                        ttkSavedSec = (baseDps.ttkSeconds - withRigour.ttkSeconds).coerceAtLeast(0.0),
                        isTrapWarning = false
                    )
                )
            }
        } else if (mode == CombatMode.MAGIC && prayerLevel >= 77 && PrayerUnlock.AUGURY !in options.ownedPrayers) {
            val scrollPrice = liveGePrices[PrayerUnlock.AUGURY.geId] ?: PrayerUnlock.AUGURY.defaultPrice
            val withAugury = calculate(
                generated.boss,
                generated.style,
                baseEquipped,
                profile,
                options.copy(prayerTier = PrayerTier.BIS, ownedPrayers = options.ownedPrayers + PrayerUnlock.AUGURY)
            )
            val gain = withAugury.dps - baseDps.dps
            if (gain > 0.01) {
                val gainPct = (gain / baseDps.dps) * 100.0
                val pctPerM = gainPct / (scrollPrice.toDouble() / 1_000_000.0).coerceAtLeast(0.1)
                recs.add(
                    UpgradeRecommendation(
                        slot = null,
                        candidate = null,
                        prayerUnlock = PrayerUnlock.AUGURY,
                        title = "Unlock Augury (Prayer)",
                        subtitle = "Arcane prayer scroll • Permanent account Magic upgrade",
                        deltaCost = scrollPrice,
                        newDps = withAugury.dps,
                        dpsGain = gain,
                        dpsGainPct = gainPct,
                        dpsPctPerMillion = pctPerM,
                        ttkSavedSec = (baseDps.ttkSeconds - withAugury.ttkSeconds).coerceAtLeast(0.0),
                        isTrapWarning = false
                    )
                )
            }
        }

        // Sort free/owned upgrades first, then highest % DPS per 1M GP!
        return recs.sortedWith(
            compareByDescending<UpgradeRecommendation> { it.deltaCost == 0L }
                .thenByDescending { it.dpsPctPerMillion }
                .thenByDescending { it.dpsGain }
        )
    }

    private fun detectCombatMode(styleLabel: String, weapon: GearItem?): CombatMode {
        val wName = weapon?.name?.lowercase() ?: ""
        if (weapon != null) {
            val rng = weapon.stat("rng")
            val mag = weapon.stat("mag")
            val meleeMax = maxOf(weapon.stat("stab"), weapon.stat("slash"), weapon.stat("crush"))
            if ("bow" in wName || "crossbow" in wName || "blowpipe" in wName || "atlatl" in wName || "ballista" in wName || "chinchompa" in wName || "dart" in wName || "knife" in wName || "thrownaxe" in wName) {
                return CombatMode.RANGED
            }
            if ("shadow" in wName || "trident" in wName || "sanguinesti" in wName || "staff" in wName || "wand" in wName || "sceptre" in wName || "ayak" in wName || "zorya" in wName) {
                return CombatMode.MAGIC
            }
            if (rng > meleeMax && rng > mag) return CombatMode.RANGED
            if (mag > meleeMax && mag > rng) return CombatMode.MAGIC
            if (meleeMax > 0) return CombatMode.MELEE
        }
        val s = styleLabel.lowercase()
        return when {
            "range" in s || "tbow" in s || "bowfa" in s || "crossbow" in s || "atlatl" in s -> CombatMode.RANGED
            "mag" in s || "mage" in s || "shadow" in s || "trident" in s -> CombatMode.MAGIC
            else -> CombatMode.MELEE
        }
    }

    private fun calcMelee(
        boss: BossData,
        styleLabel: String,
        equipped: Map<EquipSlot, GearItem>,
        profile: PlayerProfile,
        options: DpsOptions
    ): DpsResult {
        val weapon = equipped[EquipSlot.WEAPON]
        val wName = weapon?.name?.lowercase() ?: ""
        val speed = (weapon?.attackSpeed ?: 0).takeIf { it in 2..9 } ?: 4

        val attBase = effectiveBaseSkill(profile, boss, "Attack", 85)
        val strBase = effectiveBaseSkill(profile, boss, "Strength", 85)
        val prayBase = effectiveBaseSkill(profile, boss, "Prayer", 77)

        val potAtt = if (options.usePotions) floor(5.0 + attBase * 0.15).toInt() else 0
        val potStr = if (options.usePotions) floor(5.0 + strBase * 0.15).toInt() else 0

        val (prayAtkMult, prayStrMult) = when (options.prayerTier) {
            PrayerTier.NONE -> 1.0 to 1.0
            PrayerTier.MID -> if (prayBase >= 60) 1.15 to 1.18 else 1.10 to 1.10
            PrayerTier.BIS -> when {
                prayBase >= 70 && PrayerUnlock.PIETY in options.ownedPrayers -> 1.20 to 1.23
                prayBase >= 60 -> 1.15 to 1.18
                prayBase >= 31 -> 1.10 to 1.10
                else -> 1.0 to 1.0
            }
        }

        // Aggressive stance (+3 str) vs Accurate (+3 atk) — Aggressive is standard DPS stance
        val effAtt = floor((attBase + potAtt) * prayAtkMult).toInt() + 8
        val effStr = floor((strBase + potStr) * prayStrMult).toInt() + 3 + 8

        val totalStrBonus = equipped.values.sumOf { it.stat("str") }
        val baseMaxHit = floor((effStr * (totalStrBonus + 64.0)) / 640.0 + 0.5).toInt()

        // Choose best melee style (Stab/Slash/Crush) for this weapon vs boss defBonuses
        val candidates = if ("fang" in wName || "rapier" in wName || "lance" in wName) {
            listOf(MeleeStyle.STAB, MeleeStyle.SLASH)
        } else if ("scythe" in wName) {
            listOf(MeleeStyle.SLASH, MeleeStyle.CRUSH)
        } else if ("mace" in wName || "bludgeon" in wName || "maul" in wName || "macuahuitl" in wName || "obligator" in wName || "kisten" in wName) {
            listOf(MeleeStyle.CRUSH, MeleeStyle.STAB)
        } else {
            val sLower = styleLabel.lowercase()
            when {
                "stab" in sLower -> listOf(MeleeStyle.STAB)
                "crush" in sLower -> listOf(MeleeStyle.CRUSH)
                "slash" in sLower -> listOf(MeleeStyle.SLASH)
                else -> MeleeStyle.entries
            }
        }

        val bonuses = mutableListOf<String>()
        val isUndead = boss.attributes.any { it.equals("undead", ignoreCase = true) }
        val isDragon = boss.attributes.any { it.equals("dragon", ignoreCase = true) }
        val isDemon = boss.attributes.any { it.equals("demon", ignoreCase = true) }
        val isKalphite = boss.attributes.any { it.equals("kalphite", ignoreCase = true) }

        val headName = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val neckName = equipped[EquipSlot.NECK]?.name?.lowercase() ?: ""

        var accGearMult = 1.0
        var dmgGearMult = 1.0

        val hasSalveE = isUndead && ("salve amulet(e)" in neckName || "salve amulet(ei)" in neckName)
        val hasSlayerHelm = options.onSlayerTask && boss.slayerTask && ("slayer helmet" in headName || "black mask" in headName)
        if (hasSalveE) {
            accGearMult *= 1.20
            dmgGearMult *= 1.20
            bonuses.add("Salve +20%")
        } else if (hasSlayerHelm) {
            accGearMult *= 7.0 / 6.0
            dmgGearMult *= 7.0 / 6.0
            bonuses.add("Slayer +16.7%")
        }

        if (isDragon && "dragon hunter lance" in wName) {
            accGearMult *= 1.20
            dmgGearMult *= 1.20
            bonuses.add("Dragonbane +20%")
        }
        if (isDemon && ("arclight" in wName || "emberlight" in wName)) {
            accGearMult *= 1.70
            dmgGearMult *= 1.70
            bonuses.add("Demonbane +70%")
        }
        if (isKalphite && "keris" in wName) {
            val kAcc = if ("breaching" in wName) 1.33 else 1.0
            accGearMult *= kAcc
            dmgGearMult *= 1.333
            bonuses.add("Keris +33%")
        }
        if (isVoidMelee(equipped)) {
            accGearMult *= 1.10
            dmgGearMult *= 1.10
            bonuses.add("Void +10%")
        }

        val isFang = "osmumten's fang" in wName
        val isScythe = "scythe of vitur" in wName
        val isMacuahuitl = "macuahuitl" in wName

        var bestDps = -1.0
        var bestMax = baseMaxHit
        var bestHit = 0.0
        var bestStyleName = "Melee"

        val bossDefLvl = if (boss.defLevel > 0) boss.defLevel else 150
        val bossHp = if (boss.hp > 0) boss.hp else 250

        for (ms in candidates) {
            val eqAtk = equipped.values.sumOf { it.stat(ms.key) }
            if (weapon != null && weapon.stat(ms.key) <= 0 && eqAtk <= 0 && candidates.size > 1) continue

            var styleAccMult = accGearMult
            var styleDmgMult = dmgGearMult
            if (ms == MeleeStyle.CRUSH) {
                val inqPieces = listOf(EquipSlot.HEAD, EquipSlot.BODY, EquipSlot.LEGS)
                    .count { "inquisitor" in (equipped[it]?.name?.lowercase() ?: "") }
                if (inqPieces > 0) {
                    val m = if (inqPieces == 3) 1.025 else 1.0 + inqPieces * 0.005
                    styleAccMult *= m
                    styleDmgMult *= m
                }
            }

            val atkRoll = floor(effAtt * (eqAtk + 64.0) * styleAccMult).toLong()
            val bossDefBonus = boss.defBonuses[ms.key] ?: 60
            val defRoll = (bossDefLvl + 9L) * (bossDefBonus + 64L)
            val baseAcc = hitChance(atkRoll, defRoll)
            val acc = if (isFang) 1.0 - (1.0 - baseAcc) * (1.0 - baseAcc) else baseAcc
            val maxHit = floor(baseMaxHit * styleDmgMult).toInt().coerceAtLeast(1)

            val avgHit = when {
                isFang -> {
                    val minD = floor(maxHit * 0.15)
                    val maxD = maxHit - floor(maxHit * 0.15)
                    acc * ((minD + maxD) / 2.0)
                }
                isScythe -> {
                    val hits = boss.size.coerceIn(1, 3)
                    val h1 = maxHit.toDouble()
                    val h2 = if (hits >= 2) floor(maxHit * 0.5) else 0.0
                    val h3 = if (hits >= 3) floor(maxHit * 0.25) else 0.0
                    acc * ((h1 + h2 + h3) / 2.0)
                }
                isMacuahuitl -> {
                    val h1 = floor(maxHit * 0.5)
                    val h2 = maxHit - h1
                    acc * ((h1 + acc * h2) / 2.0)
                }
                else -> acc * (maxHit / 2.0)
            }

            val dps = avgHit / (speed * 0.6)
            if (dps > bestDps) {
                bestDps = dps
                bestMax = if (isScythe && boss.size >= 3) (maxHit + floor(maxHit * 0.5) + floor(maxHit * 0.25)).toInt() else maxHit
                bestHit = acc
                bestStyleName = "Melee (${ms.label})"
            }
        }

        if (isFang) bonuses.add("Fang 2x Roll")
        if (isScythe && boss.size >= 3) bonuses.add("Scythe 3x Hit")
        if (bossDefBonusMissing(boss)) bonuses.add("Est. Def")

        val finalDps = bestDps.coerceAtLeast(0.0)
        val ttk = if (finalDps > 0.0) bossHp / finalDps else 0.0
        return DpsResult(finalDps, bestMax, bestHit, speed, ttk, bestStyleName, bonuses.distinct())
    }

    private fun calcRanged(
        boss: BossData,
        equipped: Map<EquipSlot, GearItem>,
        profile: PlayerProfile,
        options: DpsOptions
    ): DpsResult {
        val weapon = equipped[EquipSlot.WEAPON]
        val wName = weapon?.name?.lowercase() ?: ""
        val ammo = equipped[EquipSlot.AMMO]
        val ammoName = ammo?.name?.lowercase() ?: ""

        val baseSpeed = (weapon?.attackSpeed ?: 0).takeIf { it in 2..9 } ?: 5
        // Rapid reduces attack interval by 1 tick (blowpipe base 3 -> 2 on Rapid!)
        val speed = (baseSpeed - 1).coerceAtLeast(2)

        val rngBase = effectiveBaseSkill(profile, boss, "Ranged", 85)
        val prayBase = effectiveBaseSkill(profile, boss, "Prayer", 77)
        val potRng = if (options.usePotions) floor(4.0 + rngBase * 0.10).toInt() else 0

        val (prayAtkMult, prayStrMult) = when (options.prayerTier) {
            PrayerTier.NONE -> 1.0 to 1.0
            PrayerTier.MID -> if (prayBase >= 44) 1.15 to 1.15 else 1.10 to 1.10
            PrayerTier.BIS -> when {
                prayBase >= 74 && PrayerUnlock.RIGOUR in options.ownedPrayers -> 1.20 to 1.23
                prayBase >= 44 -> 1.15 to 1.15
                prayBase >= 26 -> 1.10 to 1.10
                else -> 1.0 to 1.0
            }
        }

        val isAtlatl = "atlatl" in wName
        val isBlowpipe = "blowpipe" in wName
        val isTbow = "twisted bow" in wName
        val isBowfa = "faerdhinen" in wName

        val effRngAtk = floor((rngBase + potRng) * prayAtkMult).toInt() + 8 // Rapid (+0 stance)
        val effRngStr = if (isAtlatl) {
            val strBase = effectiveBaseSkill(profile, boss, "Strength", 85)
            val potStr = if (options.usePotions) floor(5.0 + strBase * 0.15).toInt() else 0
            floor((strBase + potStr) * prayStrMult).toInt() + 8
        } else {
            floor((rngBase + potRng) * prayStrMult).toInt() + 8
        }

        var rstrBonus = if (isAtlatl) {
            equipped.values.sumOf { it.stat("str") } + (ammo?.stat("rstr") ?: 23)
        } else {
            equipped.values.sumOf { it.stat("rstr") }
        }
        // Toxic/Rosewood blowpipe doesn't always have darts mapped into ammo slot; default to Amethyst dart (+28) if none
        if (isBlowpipe && (ammo == null || "dart" !in ammoName)) {
            rstrBonus += 28
        }
        // Crossbows / bows missing ammo in template fallback
        if (!isBlowpipe && !isBowfa && !isAtlatl && (ammo == null || ammo.stat("rstr") == 0)) {
            if ("bow" in wName && "crossbow" !in wName) rstrBonus += 55 // Amethyst/Dragon arrow estimate
            else if ("crossbow" in wName) rstrBonus += 100 // Ruby/Diamond bolts estimate
        }

        val bonuses = mutableListOf<String>()
        var accGearMult = 1.0
        var dmgGearMult = 1.0

        val isUndead = boss.attributes.any { it.equals("undead", ignoreCase = true) }
        val isDragon = boss.attributes.any { it.equals("dragon", ignoreCase = true) }
        val isDemon = boss.attributes.any { it.equals("demon", ignoreCase = true) }
        val headName = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val neckName = equipped[EquipSlot.NECK]?.name?.lowercase() ?: ""

        if (isUndead && "salve amulet(ei)" in neckName) {
            accGearMult *= 1.20
            dmgGearMult *= 1.20
            bonuses.add("Salve(ei) +20%")
        } else if (options.onSlayerTask && boss.slayerTask && ("slayer helmet (i)" in headName || "black mask (i)" in headName)) {
            accGearMult *= 1.15
            dmgGearMult *= 1.15
            bonuses.add("Slayer +15%")
        }

        if (isDragon && "dragon hunter crossbow" in wName) {
            accGearMult *= 1.30
            dmgGearMult *= 1.25
            bonuses.add("DHCB +30%/+25%")
        }
        if (isDemon && "scorching bow" in wName) {
            accGearMult *= 1.30
            dmgGearMult *= 1.30
            bonuses.add("Demonbane +30%")
        }

        if (isBowfa || "crystal bow" in wName) {
            val cryHelm = "crystal helm" in headName
            val cryBody = "crystal body" in (equipped[EquipSlot.BODY]?.name?.lowercase() ?: "")
            val cryLegs = "crystal legs" in (equipped[EquipSlot.LEGS]?.name?.lowercase() ?: "")
            var cAcc = 1.0
            var cDmg = 1.0
            if (cryHelm) { cAcc += 0.05; cDmg += 0.025 }
            if (cryBody) { cAcc += 0.15; cDmg += 0.075 }
            if (cryLegs) { cAcc += 0.10; cDmg += 0.05 }
            if (cAcc > 1.0) {
                accGearMult *= cAcc
                dmgGearMult *= cDmg
                bonuses.add("Crystal +${((cDmg - 1.0) * 100).toInt()}%")
            }
        }

        val voidTier = voidRangedTier(equipped)
        if (voidTier > 0) {
            accGearMult *= 1.10
            val vd = if (voidTier == 2) 1.125 else 1.10
            dmgGearMult *= vd
            bonuses.add(if (voidTier == 2) "Elite Void +12.5%" else "Void +10%")
        }

        if (isTbow) {
            val cap = if (boss.id == "cox") 350.0 else 250.0
            val magic = min(cap, max(boss.mageLevel.toDouble(), 1.0))
            val tAcc = (140.0 + ((3.0 * magic - 10.0) / 100.0) - ((3.0 * magic / 10.0 - 100.0).let { it * it } / 100.0)) / 100.0
            val tDmg = (250.0 + ((3.0 * magic - 14.0) / 100.0) - ((3.0 * magic / 10.0 - 140.0).let { it * it } / 100.0)) / 100.0
            accGearMult *= tAcc.coerceIn(0.4, 1.40)
            dmgGearMult *= tDmg.coerceIn(1.0, 2.50)
            bonuses.add("Tbow Magic Scaling")
        }

        val baseMaxHit = floor((effRngStr * (rstrBonus + 64.0)) / 640.0 + 0.5).toInt()
        val maxHit = floor(baseMaxHit * dmgGearMult).toInt().coerceAtLeast(1)

        val rngAtkBonus = equipped.values.sumOf { it.stat("rng") }
        val atkRoll = floor(effRngAtk * (rngAtkBonus + 64.0) * accGearMult).toLong()

        val ammoClass = when {
            isBlowpipe || "dart" in wName || "knife" in wName || "thrownaxe" in wName -> RangedAmmoClass.LIGHT
            "crossbow" in wName || "ballista" in wName -> RangedAmmoClass.HEAVY
            else -> RangedAmmoClass.STANDARD
        }
        val bossDefLvl = if (boss.defLevel > 0) boss.defLevel else 150
        val bossDefBonus = boss.defBonuses[ammoClass.key] ?: boss.defBonuses["std"] ?: 60
        val defRoll = (bossDefLvl + 9L) * (bossDefBonus + 64L)
        val acc = hitChance(atkRoll, defRoll)

        val avgHit = acc * (maxHit / 2.0)
        val dps = avgHit / (speed * 0.6)
        val bossHp = if (boss.hp > 0) boss.hp else 250
        val ttk = if (dps > 0.0) bossHp / dps else 0.0
        return DpsResult(dps, maxHit, acc, speed, ttk, ammoClass.label, bonuses.distinct())
    }

    private fun calcMagic(
        boss: BossData,
        equipped: Map<EquipSlot, GearItem>,
        profile: PlayerProfile,
        options: DpsOptions
    ): DpsResult {
        val weapon = equipped[EquipSlot.WEAPON]
        val wName = weapon?.name?.lowercase() ?: ""
        val speed = (weapon?.attackSpeed ?: 0).takeIf { it in 2..9 } ?: 5

        val magBase = effectiveBaseSkill(profile, boss, "Magic", 85)
        val prayBase = effectiveBaseSkill(profile, boss, "Prayer", 77)
        // Saturated heart boost (+4 + 10%)
        val potMag = if (options.usePotions) 4 + floor(magBase * 0.10).toInt() else 0
        val effLevel = magBase + potMag

        val (prayAtkMult, prayDmgPct) = when (options.prayerTier) {
            PrayerTier.NONE -> 1.0 to 0.0
            PrayerTier.MID -> if (prayBase >= 45) 1.15 to 0.0 else 1.10 to 0.0
            PrayerTier.BIS -> when {
                prayBase >= 77 && PrayerUnlock.AUGURY in options.ownedPrayers -> 1.25 to 4.0
                prayBase >= 45 -> 1.15 to 0.0
                else -> 1.0 to 0.0
            }
        }

        val effMag = floor(effLevel * prayAtkMult).toInt() + 9
        val isShadow = "tumeken's shadow" in wName
        val isPowered = isShadow || "trident" in wName || "sanguinesti" in wName || "ayak" in wName || "warped sceptre" in wName || "accursed" in wName || "thammaron" in wName

        var magAtkBonus = equipped.values.sumOf { it.stat("mag") }
        var magDmgPct = equipped.values.sumOf { it.magicDamagePct() } + prayDmgPct

        val bonuses = mutableListOf<String>()
        if (isShadow) {
            val mult = if (boss.id == "toa") 4.0 else 3.0
            magAtkBonus = (magAtkBonus * mult).toInt()
            magDmgPct = min(100.0, magDmgPct * mult)
            bonuses.add("Shadow ${mult.toInt()}x")
        }

        // Base max hit from powered staff or standard/ancient spell
        var baseMax = when {
            isShadow -> floor(effLevel / 3.0 + 1.0).toInt()
            "eye of ayak" in wName -> floor(effLevel / 3.0 - 4.0).toInt().coerceAtLeast(1)
            "sanguinesti" in wName -> floor(effLevel / 3.0 - 1.0).toInt().coerceAtLeast(1)
            "toxic trident" in wName || "trident of the swamp" in wName -> floor(effLevel / 3.0 - 2.0).toInt().coerceAtLeast(1)
            "trident" in wName -> floor(effLevel / 3.0 - 5.0).toInt().coerceAtLeast(1)
            "warped sceptre" in wName -> floor((8.0 * effLevel + 96.0) / 37.0).toInt().coerceAtLeast(1)
            "iban" in wName -> 25
            "zorya" in wName -> 30
            "harmonised" in wName || "twinflame" in wName -> 24
            else -> 28 // Surge / Ice Barrage baseline
        }

        val isUndead = boss.attributes.any { it.equals("undead", ignoreCase = true) }
        val headName = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val neckName = equipped[EquipSlot.NECK]?.name?.lowercase() ?: ""
        var accGearMult = 1.0
        var dmgGearMult = 1.0

        if (isUndead && "salve amulet(ei)" in neckName) {
            accGearMult *= 1.20
            dmgGearMult *= 1.20
            bonuses.add("Salve(ei) +20%")
        } else if (options.onSlayerTask && boss.slayerTask && ("slayer helmet (i)" in headName || "black mask (i)" in headName)) {
            accGearMult *= 1.15
            dmgGearMult *= 1.15
            bonuses.add("Slayer +15%")
        }

        val voidTier = voidMagicTier(equipped)
        if (voidTier > 0) {
            accGearMult *= 1.45
            if (voidTier == 2) magDmgPct += 5.0
            bonuses.add(if (voidTier == 2) "Elite Void +5%" else "Void +45% Acc")
        }

        // Elemental weakness when not using a powered staff
        val elemPct = parseElemWeaknessPct(boss.elemWeakness)
        if (!isPowered && elemPct > 0) {
            val eMult = 1.0 + elemPct / 100.0
            accGearMult *= eMult
            dmgGearMult *= eMult
            bonuses.add("Elem +$elemPct%")
        }

        val maxHit = floor(floor(baseMax * (1.0 + magDmgPct / 100.0)) * dmgGearMult).toInt().coerceAtLeast(1)
        val atkRoll = floor(effMag * (magAtkBonus + 64.0) * accGearMult).toLong()
        val bossMage = if (boss.mageLevel > 0) boss.mageLevel else (if (boss.defLevel > 0) boss.defLevel else 120)
        val bossDefMag = boss.defBonuses["mag"] ?: 40
        val defRoll = (bossMage + 9L) * (bossDefMag + 64L)
        val acc = hitChance(atkRoll, defRoll)

        val avgHit = acc * (maxHit / 2.0)
        val dps = avgHit / (speed * 0.6)
        val bossHp = if (boss.hp > 0) boss.hp else 250
        val ttk = if (dps > 0.0) bossHp / dps else 0.0
        return DpsResult(dps, maxHit, acc, speed, ttk, if (isPowered) "Powered Magic" else "Spell Magic", bonuses.distinct())
    }

    private fun hitChance(atkRoll: Long, defRoll: Long): Double {
        if (atkRoll <= 0L) return 0.0
        if (defRoll <= 0L) return 0.99
        return if (atkRoll > defRoll) {
            1.0 - (defRoll + 2.0) / (2.0 * (atkRoll + 1.0))
        } else {
            atkRoll.toDouble() / (2.0 * (defRoll + 1.0))
        }.coerceIn(0.0, 1.0)
    }

    private fun effectiveBaseSkill(profile: PlayerProfile, boss: BossData, skill: String, fallback: Int): Int {
        if (profile.isImported) return profile.levelOf(skill)
        return boss.suggestedSkills[skill] ?: fallback
    }

    private fun bossDefBonusMissing(boss: BossData): Boolean = boss.defBonuses.isEmpty()

    private fun parseElemWeaknessPct(ew: String): Int {
        val m = Regex("(\\d{1,3})%").find(ew) ?: return 0
        return m.groupValues[1].toIntOrNull() ?: 0
    }

    private fun isVoidMelee(equipped: Map<EquipSlot, GearItem>): Boolean {
        val h = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val b = equipped[EquipSlot.BODY]?.name?.lowercase() ?: ""
        val l = equipped[EquipSlot.LEGS]?.name?.lowercase() ?: ""
        val g = equipped[EquipSlot.HANDS]?.name?.lowercase() ?: ""
        return "void melee" in h && "void" in b && "void" in l && "void" in g
    }

    private fun voidRangedTier(equipped: Map<EquipSlot, GearItem>): Int {
        val h = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val b = equipped[EquipSlot.BODY]?.name?.lowercase() ?: ""
        val l = equipped[EquipSlot.LEGS]?.name?.lowercase() ?: ""
        val g = equipped[EquipSlot.HANDS]?.name?.lowercase() ?: ""
        if ("void ranger" !in h || "void" !in b || "void" !in l || "void" !in g) return 0
        return if ("elite void" in b && "elite void" in l) 2 else 1
    }

    private fun voidMagicTier(equipped: Map<EquipSlot, GearItem>): Int {
        val h = equipped[EquipSlot.HEAD]?.name?.lowercase() ?: ""
        val b = equipped[EquipSlot.BODY]?.name?.lowercase() ?: ""
        val l = equipped[EquipSlot.LEGS]?.name?.lowercase() ?: ""
        val g = equipped[EquipSlot.HANDS]?.name?.lowercase() ?: ""
        if ("void mage" !in h || "void" !in b || "void" !in l || "void" !in g) return 0
        return if ("elite void" in b && "elite void" in l) 2 else 1
    }
}
