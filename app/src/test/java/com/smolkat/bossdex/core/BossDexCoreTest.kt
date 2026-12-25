package com.smolkat.bossdex.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BossDexCoreTest {

    @Test
    fun combatLevelMatchesExactOsrsFormula() {
        // Fresh account
        assertEquals(3, CombatCalc.combatLevel(emptyMap()))
        // Maxed combat account
        val maxed = mapOf(
            "Attack" to 99, "Strength" to 99, "Defence" to 99,
            "Hitpoints" to 99, "Ranged" to 99, "Prayer" to 99, "Magic" to 99
        )
        assertEquals(126, CombatCalc.combatLevel(maxed))
        // Mid-level melee account: 70/70/70, 75 HP, 43 Pray -> 0.25*(145+21) + 0.325*140 = 41.5 + 45.5 = 87
        val mid = mapOf(
            "Attack" to 70, "Strength" to 70, "Defence" to 70,
            "Hitpoints" to 75, "Ranged" to 60, "Prayer" to 43, "Magic" to 60
        )
        assertEquals(87, CombatCalc.combatLevel(mid))
    }

    @Test
    fun gpFormattingAndParsing() {
        assertEquals("850 gp", CombatCalc.formatGp(850L))
        assertEquals("12.5K", CombatCalc.formatGp(12_500L))
        assertEquals("450K", CombatCalc.formatGp(450_000L))
        assertEquals("25.4M", CombatCalc.formatGp(25_400_000L))
        assertEquals("1.25B", CombatCalc.formatGp(1_250_000_000L))

        assertEquals(500_000L, CombatCalc.parseGp("500k"))
        assertEquals(15_000_000L, CombatCalc.parseGp("15M"))
        assertEquals(1_200_000_000L, CombatCalc.parseGp("1.2b"))
        assertEquals(2_500_000L, CombatCalc.parseGp("2,500,000 gp"))
        assertNull(CombatCalc.parseGp("notgp"))
    }

    private fun sampleDb(): BossDatabase {
        val items = mapOf(
            1 to GearItem(1, "Twisted bow", 20997, 1_500_000_000L, true, mapOf("Ranged" to 85), emptyMap()),
            2 to GearItem(2, "Dragon hunter crossbow", 21012, 60_000_000L, true, mapOf("Ranged" to 70), emptyMap()),
            3 to GearItem(3, "Dragon crossbow", 21902, 1_200_000L, true, mapOf("Ranged" to 64), emptyMap()),
            4 to GearItem(4, "Rune crossbow", 9185, 10_000L, true, mapOf("Ranged" to 61), emptyMap()),
            5 to GearItem(5, "Masori body (f)", 27238, 150_000_000L, true, mapOf("Ranged" to 80, "Defence" to 80), emptyMap()),
            6 to GearItem(6, "Black d'hide body", 2503, 12_000L, true, mapOf("Ranged" to 70, "Defence" to 40), emptyMap()),
            7 to GearItem(7, "Fire cape", 6570, 0L, false, emptyMap(), emptyMap())
        )
        val lo = GearLoadout(
            style = "Ranged",
            slots = mapOf(
                EquipSlot.WEAPON to listOf(listOf(1), listOf(2), listOf(3), listOf(4)),
                EquipSlot.BODY to listOf(listOf(5), listOf(6)),
                EquipSlot.CAPE to listOf(listOf(7))
            )
        )
        val ds2 = QuestData(
            name = "Dragon Slayer II",
            difficulty = "Grandmaster",
            length = "Very Long",
            qp = 200,
            skillReqs = mapOf("Magic" to 75, "Smithing" to 70)
        )
        val vorkath = BossData(
            id = "vorkath", name = "Vorkath", wikiTitle = "Vorkath", strategyTitle = "Vorkath/Strategies",
            hiscoreName = "Vorkath", category = "Instanced", tier = ProgressionTier.LATE, order = 35,
            location = "Ungael", members = true, soloable = true, groupRec = false, caCount = 10,
            combatLevel = 732, hp = 750, defLevel = 214, maxHit = 120, maxHitText = "",
            attackStyle = "Magic, Ranged", attackSpeed = 5, poison = "venom", slayerTask = true,
            attributes = listOf("dragon", "undead"), weaknesses = listOf("Stab"), elemWeakness = "",
            quests = listOf("Dragon Slayer II"), hardReqSkills = emptyMap(), reqNotes = emptyList(),
            suggestedSkills = mapOf("Ranged" to 85, "Defence" to 75), recCombat = 100,
            prayers = emptyList(), mechanics = emptyList(), supplies = emptyList(), summary = "",
            loadouts = listOf(lo)
        )
        val hydra = vorkath.copy(
            id = "alchemical_hydra", name = "Alchemical Hydra", hiscoreName = "Alchemical Hydra",
            category = "Slayer", tier = ProgressionTier.ENDGAME, order = 52,
            quests = emptyList(), hardReqSkills = mapOf("Slayer" to 95), suggestedSkills = emptyMap()
        )
        val scurrius = vorkath.copy(
            id = "scurrius", name = "Scurrius", hiscoreName = "Scurrius",
            category = "World", tier = ProgressionTier.EARLY, order = 4,
            quests = emptyList(), hardReqSkills = emptyMap(),
            suggestedSkills = mapOf("Attack" to 50, "Strength" to 50)
        )
        return BossDatabase(1, "2026-12-20T00:00:00Z", "test", mapOf("Dragon Slayer II" to ds2), items, listOf(scurrius, vorkath, hydra))
    }

    @Test
    fun recommenderLocksUnmetQuestsAndSlayerAndChecksQuestSkills() {
        val db = sampleDb()
        val profile = PlayerProfile(
            rsn = "TestPlayer",
            levels = mapOf(
                "Attack" to 80, "Strength" to 80, "Defence" to 75, "Hitpoints" to 85,
                "Ranged" to 88, "Magic" to 76, "Prayer" to 74, "Smithing" to 62, "Slayer" to 80
            ),
            bossKc = mapOf("Scurrius" to 25)
        )

        val hydraEval = BossRecommender.evaluate(db.bossById("alchemical_hydra")!!, db, profile, emptySet())
        assertEquals(ReadinessStatus.LOCKED, hydraEval.status)
        assertEquals(1, hydraEval.missingHardSkills.size)
        assertEquals("Slayer", hydraEval.missingHardSkills.first().skill)

        val vorkLocked = BossRecommender.evaluate(db.bossById("vorkath")!!, db, profile, emptySet())
        assertEquals(ReadinessStatus.LOCKED, vorkLocked.status)
        assertTrue(vorkLocked.questChecks.first().missingSkills.any { it.first == "Smithing" && it.second == 70 })
        assertFalse(vorkLocked.questChecks.first().missingSkills.any { it.first == "Magic" })

        val vorkUnlocked = BossRecommender.evaluate(db.bossById("vorkath")!!, db, profile, setOf("Dragon Slayer II"))
        assertEquals(ReadinessStatus.READY, vorkUnlocked.status)

        val ranked = BossRecommender.rankForPlayer(db, profile, setOf("Dragon Slayer II"))
        assertEquals("vorkath", ranked.first().boss.id) // sweet spot LATE tier unkilled!
        assertEquals("alchemical_hydra", ranked.last().boss.id) // locked!
    }

    @Test
    fun loadoutGeneratorRespectsBudgetOwnedAndOverrides() {
        val db = sampleDb()
        val vorkath = db.bossById("vorkath")!!
        val lo = vorkath.loadouts.first()
        val highPlayer = PlayerProfile(
            rsn = "High",
            levels = mapOf("Ranged" to 90, "Defence" to 85, "Hitpoints" to 90)
        )

        // With 2M budget and nothing owned -> picks Dragon crossbow (1.2M) + Black d'hide (12K)
        val lowBudget = LoadoutGenerator.generate(vorkath, lo, db, highPlayer, 2_000_000L, emptySet())
        assertEquals("Dragon crossbow", lowBudget.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertEquals("Black d'hide body", lowBudget.selections[EquipSlot.BODY]?.selected?.item?.name)
        assertEquals(1_212_000L, lowBudget.toBuyGp)
        assertNotNull(lowBudget.nextUpgrade)

        // Mark Twisted bow (id=1) as OWNED -> costs 0 gp, so remaining 2M stays untouched!
        val withOwned = LoadoutGenerator.generate(vorkath, lo, db, highPlayer, 2_000_000L, setOf(1, 7))
        assertEquals("Twisted bow", withOwned.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertTrue(withOwned.selections[EquipSlot.WEAPON]!!.selected.owned)
        assertEquals(12_000L, withOwned.toBuyGp)
        assertEquals(2, withOwned.ownedCount)

        // Low Ranged player (65 Ranged) with 1B budget cannot equip Tbow (85) or DHCB (70) -> picks DCB (64)
        val lowLvlPlayer = PlayerProfile(rsn = "Low", levels = mapOf("Ranged" to 65, "Defence" to 60))
        val levelGated = LoadoutGenerator.generate(vorkath, lo, db, lowLvlPlayer, 1_000_000_000L, emptySet(), respectLevels = true)
        assertEquals("Dragon crossbow", levelGated.selections[EquipSlot.WEAPON]?.selected?.item?.name)

        // Manual override locks Rune crossbow (id=4) even with huge budget
        val overridden = LoadoutGenerator.generate(
            vorkath, lo, db, highPlayer, 100_000_000L, emptySet(),
            slotOverrides = mapOf(EquipSlot.WEAPON to 4)
        )
        assertEquals("Rune crossbow", overridden.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertTrue(overridden.selections[EquipSlot.WEAPON]!!.locked)
    }

    @Test
    fun dropsEvAndLivePriceOverridesPropagateToBossDrops() {
        val db = sampleDb()
        val skeletal = BossDrop(
            name = "Skeletal visage",
            kind = DropKind.UNIQUE,
            rarity = "1/5,000",
            qty = "1",
            geId = 22006,
            price = 20_000_000L,
            tradeable = true,
            evMultiplier = 1.0 / 5000.0
        )
        val bones = BossDrop(
            name = "Superior dragon bones",
            kind = DropKind.VALUABLE,
            rarity = "Always",
            qty = "2",
            geId = 22124,
            price = 10_000L,
            tradeable = true,
            evMultiplier = 2.0
        )
        val jar = BossDrop(
            name = "Jar of decay",
            kind = DropKind.RELATED,
            rarity = "1/3,000",
            qty = "1",
            geId = 22106,
            price = 50_000L,
            tradeable = true,
            evMultiplier = 1.0 / 3000.0
        )
        val vork = db.bossById("vorkath")!!.copy(
            moneyMaking = MoneyMakingInfo("DHCB", "Money making guide/Killing Vorkath", 3_600_000L, 30.0, 120_000L, 145_000L, 25_000L),
            pet = BossPet("Vorki", "1/3,000"),
            drops = listOf(skeletal, bones, jar)
        )
        val enrichedDb = db.copy(bosses = listOf(vork))

        assertEquals(3_600_000L, vork.gpPerHour)
        assertEquals(1, vork.uniqueDrops.size)
        assertEquals(1, vork.valuableDrops.size)
        assertEquals(1, vork.relatedDrops.size)
        assertEquals(4_000L, skeletal.evPerKill)
        assertEquals(20_000L, bones.evPerKill)

        // Live GE price update changes both item price AND drop EV/kill!
        val liveDb = enrichedDb.withPriceOverrides(mapOf(22006 to 25_000_000L, 22124 to 12_000L))
        val updatedVork = liveDb.bossById("vorkath")!!
        assertEquals(5_000L, updatedVork.uniqueDrops.first().evPerKill)
        assertEquals(24_000L, updatedVork.valuableDrops.first().evPerKill)
    }

    @Test
    fun multiFacetFilterAndSortEngineWorksCleanly() {
        val db = sampleDb()
        val vork = db.bossById("vorkath")!!.copy(
            moneyMaking = MoneyMakingInfo("DHCB", "mmg/vork", 3_900_000L, 30.0, 130_000L, 150_000L, 20_000L),
            pet = BossPet("Vorki", "1/3,000"),
            elemWeakness = "Fire 40%",
            drops = listOf(BossDrop("Skeletal visage", DropKind.UNIQUE, "1/5,000", geId = 22006, price = 25_000_000L))
        )
        val hydra = db.bossById("alchemical_hydra")!!.copy(
            moneyMaking = MoneyMakingInfo("DHL", "mmg/hydra", 5_100_000L, 32.0, 159_000L, 180_000L, 21_000L),
            pet = BossPet("Ikkle hydra", "1/3,000"),
            drops = listOf(BossDrop("Hydra's claw", DropKind.UNIQUE, "1/1,001", geId = 22966, price = 50_000_000L))
        )
        val scurrius = db.bossById("scurrius")!!.copy(
            combatLevel = 200,
            moneyMaking = MoneyMakingInfo("Solo", "mmg/scurrius", 210_000L, 45.0, 4_600L, 6_000L, 1_400L),
            pet = BossPet("Scurry", "1/3,000"),
            members = true
        )
        val richDb = db.copy(bosses = listOf(scurrius, vork, hydra))
        val profile = PlayerProfile(
            rsn = "FilterTester",
            levels = mapOf("Attack" to 90, "Strength" to 90, "Defence" to 85, "Hitpoints" to 90, "Ranged" to 90, "Prayer" to 77, "Magic" to 85, "Slayer" to 96),
            bossKc = mapOf("Vorkath" to 120)
        )
        val evals = BossRecommender.rankForPlayer(richDb, profile, setOf("Dragon Slayer II"))

        // Profit sort descending -> Hydra (5.1M), Vorkath (3.9M), Scurrius (210K)
        val byProfit = BossFilterEngine.apply(evals, BossFilterState(sort = BossSort.PROFIT_DESC))
        assertEquals(listOf("alchemical_hydra", "vorkath", "scurrius"), byProfit.map { it.boss.id })

        // Combinable: MinProfit 3M+ AND MissingPet (excluding vorkath whose pet is owned) -> only Hydra
        val petAndProfit = BossFilterEngine.apply(
            evals,
            BossFilterState(minProfit = MinProfit.M3, missingPetOnly = true),
            obtainedPets = setOf("vorkath")
        )
        assertEquals(listOf("alchemical_hydra"), petAndProfit.map { it.boss.id })

        // NoQuest + Unkilled -> Scurrius & Hydra (Vorkath has DS2 quest & 120 KC)
        val noQuestUnkilled = BossFilterEngine.apply(evals, BossFilterState(noQuestOnly = true, unkilledOnly = true))
        assertEquals(setOf("scurrius", "alchemical_hydra"), noQuestUnkilled.map { it.boss.id }.toSet())

        // Multi-word AND search matches drop + attribute ("skeletal dragon")
        val searchHit = BossFilterEngine.apply(evals, BossFilterState(query = "skeletal dragon"))
        assertEquals(listOf("vorkath"), searchHit.map { it.boss.id })

        // Style filter Elemental -> only Vorkath
        val elemOnly = BossFilterEngine.apply(evals, BossFilterState(styles = setOf("Elemental")))
        assertEquals(listOf("vorkath"), elemOnly.map { it.boss.id })

        // Highest drop sort -> Hydra (50M) before Vorkath (25M)
        val byDrop = BossFilterEngine.apply(evals, BossFilterState(sort = BossSort.HIGHEST_DROP))
        assertEquals("alchemical_hydra", byDrop.first().boss.id)
    }

    @Test
    fun gearDexDpsAndUpgradeRankerPrioritizesHighValueUpgrades() {
        val items = mapOf(
            1 to GearItem(1, "Twisted bow", 20997, 1_400_000_000L, true, mapOf("Ranged" to 85), mapOf("rng" to 70, "rstr" to 20), attackSpeed = 6, twoHanded = true),
            2 to GearItem(2, "Dragon hunter crossbow", 21012, 60_000_000L, true, mapOf("Ranged" to 70), mapOf("rng" to 95), attackSpeed = 6, twoHanded = false),
            3 to GearItem(3, "Rune crossbow", 9185, 10_000L, true, mapOf("Ranged" to 61), mapOf("rng" to 90), attackSpeed = 6, twoHanded = false),
            4 to GearItem(4, "Pegasian boots", 13237, 35_000_000L, true, mapOf("Ranged" to 75, "Defence" to 75), mapOf("rng" to 12), attackSpeed = 0, twoHanded = false),
            5 to GearItem(5, "Ancient d'hide boots", 19927, 400_000L, true, mapOf("Ranged" to 70, "Defence" to 40), mapOf("rng" to 7, "pry" to 1), attackSpeed = 0, twoHanded = false),
            6 to GearItem(6, "Necklace of anguish", 19547, 15_000_000L, true, mapOf("Hitpoints" to 75), mapOf("rng" to 15, "rstr" to 5), attackSpeed = 0, twoHanded = false),
            7 to GearItem(7, "Amulet of fury", 6585, 2_000_000L, true, emptyMap(), mapOf("rng" to 10), attackSpeed = 0, twoHanded = false),
            8 to GearItem(8, "Dragonfire ward", 22002, 20_000_000L, true, mapOf("Ranged" to 75, "Defence" to 70), mapOf("rng" to 15, "rstr" to 8), attackSpeed = 0, twoHanded = false)
        )
        val lo = GearLoadout(
            style = "Ranged",
            slots = mapOf(
                EquipSlot.WEAPON to listOf(listOf(1), listOf(2), listOf(3)),
                EquipSlot.FEET to listOf(listOf(4), listOf(5)),
                EquipSlot.NECK to listOf(listOf(6), listOf(7)),
                EquipSlot.SHIELD to listOf(listOf(8))
            )
        )
        val vorkath = BossData(
            id = "vorkath", name = "Vorkath", wikiTitle = "Vorkath", strategyTitle = "Vorkath/Strategies",
            hiscoreName = "Vorkath", category = "Instanced", tier = ProgressionTier.LATE, order = 35,
            location = "Ungael", members = true, soloable = true, groupRec = false, caCount = 10,
            combatLevel = 732, hp = 750, defLevel = 214, maxHit = 120, maxHitText = "",
            attackStyle = "Magic, Ranged", attackSpeed = 5, poison = "venom", slayerTask = true,
            attributes = listOf("dragon", "undead"), weaknesses = listOf("Stab"), elemWeakness = "",
            quests = listOf("Dragon Slayer II"), hardReqSkills = emptyMap(), reqNotes = emptyList(),
            suggestedSkills = mapOf("Ranged" to 85, "Defence" to 75), recCombat = 100,
            prayers = emptyList(), mechanics = emptyList(), supplies = emptyList(), summary = "",
            loadouts = listOf(lo), size = 7, mageLevel = 150,
            defBonuses = mapOf("stab" to 26, "slash" to 108, "crush" to 108, "mag" to 240, "light" to 26, "std" to 26, "heavy" to 26)
        )
        val db = BossDatabase(2, "2026-12-24", "test", emptyMap(), items, listOf(vorkath))
        val player = PlayerProfile(
            rsn = "Ranger",
            levels = mapOf("Ranged" to 92, "Defence" to 80, "Hitpoints" to 90, "Prayer" to 77)
        )

        // 1. With 1B budget, 2H Tbow drops shield automatically; with 5M budget, picks RCB + Fury + D'hide boots
        val budget5m = LoadoutGenerator.generate(vorkath, lo, db, player, 5_000_000L, emptySet())
        assertEquals("Rune crossbow", budget5m.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertEquals("Ancient d'hide boots", budget5m.selections[EquipSlot.FEET]?.selected?.item?.name)

        // 2. Rank upgrades without Rigour owned -> Rigour (15M) and DHCB (60M) should outrank Pegasians (35M GP trap!)
        val ranked = DpsCalc.rankUpgrades(
            budget5m, db, player,
            DpsOptions(onSlayerTask = false, usePotions = true, prayerTier = PrayerTier.BIS, ownedPrayers = emptySet()),
            respectLevels = true
        )
        assertTrue(ranked.isNotEmpty())
        val rigourRec = ranked.firstOrNull { it.prayerUnlock == PrayerUnlock.RIGOUR }
        val pegRec = ranked.firstOrNull { it.candidate?.item?.name == "Pegasian boots" }
        assertNotNull(rigourRec)
        assertNotNull(pegRec)
        assertTrue(rigourRec!!.dpsPctPerMillion > pegRec!!.dpsPctPerMillion)
        assertTrue(pegRec.isTrapWarning)

        // 3. 2H weapon equips cleanly & removes shield slot
        val tbowGen = LoadoutGenerator.generate(vorkath, lo, db, player, 2_000_000_000L, emptySet())
        assertEquals("Twisted bow", tbowGen.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertNull(tbowGen.selections[EquipSlot.SHIELD])
    }

    @Test
    fun styleClassifierSeparatesMeleeRangedMagicAndFiltersHybridTiers() {
        val items = mapOf(
            1 to GearItem(1, "Scythe of vitur (uncharged)", 22486, 1_200_000_000L, true, mapOf("Attack" to 80, "Strength" to 80), emptyMap(), attackSpeed = 5, twoHanded = true),
            2 to GearItem(2, "Tumeken's shadow (uncharged)", 27277, 800_000_000L, true, mapOf("Magic" to 85), mapOf("mag" to 35), attackSpeed = 5, twoHanded = true),
            3 to GearItem(3, "Twisted bow", 20997, 1_500_000_000L, true, mapOf("Ranged" to 85), emptyMap(), attackSpeed = 5, twoHanded = true),
            4 to GearItem(4, "Torva platebody", 26384, 300_000_000L, true, mapOf("Defence" to 80), mapOf("str" to 6)),
            5 to GearItem(5, "Masori body (f)", 27238, 150_000_000L, true, mapOf("Ranged" to 80, "Defence" to 80), mapOf("rng" to 43, "rstr" to 4)),
            6 to GearItem(6, "Ancestral robe top", 21021, 90_000_000L, true, mapOf("Magic" to 75, "Defence" to 65), mapOf("mag" to 35, "mdmg" to 3)),
            7 to GearItem(7, "Bandos chestplate", 11832, 30_000_000L, true, mapOf("Defence" to 65), mapOf("str" to 4)),
            8 to GearItem(8, "Dragon hunter lance", 22978, 42_000_000L, true, mapOf("Attack" to 78), mapOf("stab" to 85, "str" to 70), attackSpeed = 4),
            9 to GearItem(9, "Dragon hunter crossbow", 21012, 30_000_000L, true, mapOf("Ranged" to 70), mapOf("rng" to 95), attackSpeed = 5),
            10 to GearItem(10, "Salve amulet(ei)", 12018, 0L, false, emptyMap(), emptyMap()),
            11 to GearItem(11, "Osmumten's fang", 26219, 12_000_000L, true, mapOf("Attack" to 82), mapOf("stab" to 105, "str" to 103), attackSpeed = 5),
            12 to GearItem(12, "Rune scimitar", 1333, 15_000L, true, mapOf("Attack" to 40), mapOf("slash" to 45, "str" to 44), attackSpeed = 4),
            13 to GearItem(13, "Maple shortbow", 853, 200L, true, mapOf("Ranged" to 30), emptyMap(), attackSpeed = 3, twoHanded = true),
            14 to GearItem(14, "Staff of earth", 1385, 1_500L, true, emptyMap(), mapOf("mag" to 10), attackSpeed = 4),
            15 to GearItem(15, "Barrows gloves", 7462, 0L, false, emptyMap(), mapOf("stab" to 12, "slash" to 12, "crush" to 12, "rng" to 12, "mag" to 6, "str" to 12)),
            16 to GearItem(16, "Dragon arrow", 11212, 1_800L, true, emptyMap(), mapOf("rstr" to 60)),
            17 to GearItem(17, "Rada's blessing 4", 22947, 0L, false, emptyMap(), mapOf("pry" to 2)),
            18 to GearItem(18, "Abyssal whip", 4151, 700_000L, true, mapOf("Attack" to 70), mapOf("slash" to 82, "str" to 82), attackSpeed = 4),
            19 to GearItem(19, "Sanguinesti staff (uncharged)", 22481, 40_000_000L, true, mapOf("Magic" to 75), mapOf("mag" to 25), attackSpeed = 4)
        )

        val setup1 = GearLoadout(
            style = "Setup 1",
            slots = mapOf(
                EquipSlot.WEAPON to listOf(listOf(2), listOf(19)),
                EquipSlot.BODY to listOf(listOf(6)),
                EquipSlot.HANDS to listOf(listOf(15))
            )
        )
        val mixedRanged = GearLoadout(
            style = "Ranged",
            slots = mapOf(
                EquipSlot.WEAPON to listOf(listOf(1, 2, 3)),
                EquipSlot.BODY to listOf(listOf(4, 5, 6)),
                EquipSlot.AMMO to listOf(listOf(16, 17)),
                EquipSlot.HANDS to listOf(listOf(15))
            )
        )
        val colosseum = BossData(
            id = "colosseum", name = "Fortis Colosseum", wikiTitle = "Fortis Colosseum",
            strategyTitle = "Fortis Colosseum/Strategies", hiscoreName = "Sol Heredit",
            category = "Minigame", tier = ProgressionTier.MASTER, order = 69, location = "Varlamore",
            members = true, soloable = true, groupRec = false, caCount = 12, combatLevel = 0, hp = 0,
            defLevel = 0, maxHit = 0, maxHitText = "", attackStyle = "All", attackSpeed = 0,
            poison = "none", slayerTask = false, attributes = emptyList(), weaknesses = listOf("Slash"),
            elemWeakness = "", quests = emptyList(), hardReqSkills = emptyMap(), reqNotes = emptyList(),
            suggestedSkills = emptyMap(), recCombat = 120, prayers = emptyList(), mechanics = emptyList(),
            supplies = emptyList(), summary = "", loadouts = listOf(mixedRanged, setup1)
        )
        val db = BossDatabase(2, "2026-12-26T00:00:00Z", "test", emptyMap(), items, listOf(colosseum))

        assertEquals(CombatStyle.MAGIC, StyleGearClassifier.classifyLoadoutStyle(setup1, db))
        assertTrue(StyleGearClassifier.isHybridLoadout(mixedRanged, db))

        val highPlayer = PlayerProfile(
            rsn = "Maxed",
            levels = mapOf("Attack" to 99, "Strength" to 99, "Defence" to 99, "Ranged" to 99, "Magic" to 99, "Hitpoints" to 99)
        )

        val genRanged = LoadoutGenerator.generate(
            boss = colosseum,
            loadout = mixedRanged,
            db = db,
            profile = highPlayer,
            budgetGp = 10_000_000_000L,
            ownedItemIds = emptySet(),
            combatStyle = CombatStyle.RANGED
        )
        assertEquals("Twisted bow", genRanged.selections[EquipSlot.WEAPON]?.selected?.item?.name)
        assertEquals("Masori body (f)", genRanged.selections[EquipSlot.BODY]?.selected?.item?.name)
        assertEquals("Dragon arrow", genRanged.selections[EquipSlot.AMMO]?.selected?.item?.name)
        assertEquals("Barrows gloves", genRanged.selections[EquipSlot.HANDS]?.selected?.item?.name)

        val tabs = StyleGearClassifier.buildStyleTabs(colosseum, db)
        assertEquals(setOf(CombatStyle.MELEE, CombatStyle.RANGED, CombatStyle.MAGIC), tabs.keys)
        val meleeWeps = tabs[CombatStyle.MELEE]!!.first().loadout.slots[EquipSlot.WEAPON]!!.flatten().map { items[it]!!.name }
        assertTrue(meleeWeps.contains("Scythe of vitur (uncharged)"))
        assertFalse(meleeWeps.contains("Twisted bow"))
        assertFalse(meleeWeps.contains("Tumeken's shadow (uncharged)"))
        val magicWeps = tabs[CombatStyle.MAGIC]!!.first().loadout.slots[EquipSlot.WEAPON]!!.flatten().map { items[it]!!.name }
        assertTrue(magicWeps.contains("Tumeken's shadow (uncharged)"))
        assertFalse(magicWeps.contains("Scythe of vitur (uncharged)"))
        assertFalse(magicWeps.contains("Twisted bow"))

        val obor = colosseum.copy(id = "obor", name = "Obor", members = false, loadouts = emptyList())
        val oborTabs = StyleGearClassifier.buildStyleTabs(obor, db.copy(bosses = listOf(obor)))
        assertEquals(setOf(CombatStyle.MELEE, CombatStyle.RANGED, CombatStyle.MAGIC), oborTabs.keys)
        assertEquals("Rune scimitar", oborTabs[CombatStyle.MELEE]!!.first().loadout.slots[EquipSlot.WEAPON]!!.first().first().let { items[it]!!.name })
        assertEquals("Maple shortbow", oborTabs[CombatStyle.RANGED]!!.first().loadout.slots[EquipSlot.WEAPON]!!.first().first().let { items[it]!!.name })
        assertEquals("Staff of earth", oborTabs[CombatStyle.MAGIC]!!.first().loadout.slots[EquipSlot.WEAPON]!!.first().first().let { items[it]!!.name })

        val dragonBoss = colosseum.copy(
            id = "test_dragon", name = "Test Dragon", attributes = listOf("dragon", "undead"),
            weaknesses = listOf("Stab"), loadouts = emptyList()
        )
        val dragonTabs = StyleGearClassifier.buildStyleTabs(dragonBoss, db.copy(bosses = listOf(dragonBoss)))
        val meleeT1 = dragonTabs[CombatStyle.MELEE]!!.first().loadout.slots[EquipSlot.WEAPON]!!.first().map { items[it]!!.name }
        val rangedT1 = dragonTabs[CombatStyle.RANGED]!!.first().loadout.slots[EquipSlot.WEAPON]!!.first().map { items[it]!!.name }
        val neckT1 = dragonTabs[CombatStyle.RANGED]!!.first().loadout.slots[EquipSlot.NECK]!!.first().map { items[it]!!.name }
        assertTrue(meleeT1.contains("Dragon hunter lance"))
        assertTrue(rangedT1.contains("Dragon hunter crossbow"))
        assertTrue(neckT1.contains("Salve amulet(ei)"))
    }
}
