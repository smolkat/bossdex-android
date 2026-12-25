package com.smolkat.bossdex.core

/**
 * Pure-Kotlin attack-style classifier, hybrid-loadout splitter, and
 * boss-weakness-aware tiered loadout builder.
 *
 * Ensures every combat boss provides clean, separate Melee, Ranged, and Magic
 * tabs with style-appropriate tiered gear — stripping cross-style items from
 * wiki hybrid blocks and synthesizing complete tiered setups when a wiki page
 * omits a combat style.
 */
object StyleGearClassifier {

    private val DISPLAY_SLOT_ORDER = listOf(
        EquipSlot.HEAD, EquipSlot.CAPE, EquipSlot.NECK, EquipSlot.AMMO,
        EquipSlot.WEAPON, EquipSlot.BODY, EquipSlot.SHIELD, EquipSlot.LEGS,
        EquipSlot.HANDS, EquipSlot.FEET, EquipSlot.RING, EquipSlot.SPECIAL
    )

    private val PLACEHOLDER_NAMES = setOf(
        "warm clothing", "prayer items", "blessing", "arrows",
        "tortugan shield", "blood spells", "helmet"
    )

    // --- Curated OSRS progression tier lists (ordered T1 BiS -> Entry) ---
    // Used when synthesizing a missing combat style or supplementing empty slots.

    private val MELEE_WEAPONS_SLASH = listOf(
        listOf("Scythe of vitur (uncharged)"),
        listOf("Soulreaper axe"),
        listOf("Noxious halberd", "Blade of saeldor (inactive)"),
        listOf("Abyssal tentacle", "Abyssal whip", "Zombie axe"),
        listOf("Dragon scimitar", "Arkan blade", "Sarachnis cudgel"),
        listOf("Rune scimitar", "Barronite mace")
    )

    private val MELEE_WEAPONS_STAB = listOf(
        listOf("Osmumten's fang"),
        listOf("Ghrazi rapier"),
        listOf("Zamorakian hasta", "Abyssal dagger", "Abyssal dagger (p++)"),
        listOf("Belle's folly", "Dragon shortsword"),
        listOf("Leaf-bladed sword", "Dragon scimitar"),
        listOf("Rune scimitar")
    )

    private val MELEE_WEAPONS_CRUSH = listOf(
        listOf("Inquisitor's mace", "Scythe of vitur (uncharged)"),
        listOf("Soulreaper axe", "Elder maul"),
        listOf("Abyssal bludgeon", "Dual macuahuitl"),
        listOf("Zombie axe", "Sarachnis cudgel"),
        listOf("Dragon mace", "Leaf-bladed battleaxe"),
        listOf("Barronite mace", "Rune scimitar")
    )

    private val RANGED_WEAPONS_GENERAL = listOf(
        listOf("Twisted bow"),
        listOf("Bow of faerdhinen (c)", "Zaryte crossbow"),
        listOf("Toxic blowpipe (empty)", "Venator bow", "Ascension crossbows"),
        listOf("Armadyl crossbow", "Dragon crossbow", "Crystal bow"),
        listOf("Hunters' sunlight crossbow", "Eclipse atlatl", "Magic shortbow (i)"),
        listOf("Rune crossbow", "Magic shortbow", "Yew shortbow")
    )

    private val RANGED_WEAPONS_HEAVY = listOf(
        listOf("Zaryte crossbow"),
        listOf("Twisted bow", "Ascension crossbows"),
        listOf("Armadyl crossbow", "Bow of faerdhinen (c)"),
        listOf("Dragon crossbow", "Toxic blowpipe (empty)"),
        listOf("Rune crossbow", "Hunters' sunlight crossbow"),
        listOf("Magic shortbow (i)", "Yew shortbow")
    )

    private val RANGED_WEAPONS_LIGHT = listOf(
        listOf("Twisted bow", "Toxic blowpipe (empty)"),
        listOf("Bow of faerdhinen (c)", "Venator bow"),
        listOf("Zaryte crossbow", "Ascension crossbows"),
        listOf("Hunters' sunlight crossbow", "Rosewood blowpipe", "Armadyl crossbow"),
        listOf("Magic shortbow (i)", "Dragon crossbow"),
        listOf("Rune crossbow", "Magic shortbow")
    )

    private val MAGIC_WEAPONS_GENERAL = listOf(
        listOf("Tumeken's shadow (uncharged)"),
        listOf("Eye of ayak (uncharged)", "Harmonised Nightmare staff"),
        listOf("Sanguinesti staff (uncharged)", "Kodai wand"),
        listOf("Uncharged toxic trident", "Nightmare staff", "Twinflame staff"),
        listOf("Uncharged trident", "Warped sceptre (uncharged)", "Ancient sceptre"),
        listOf("Iban's staff (u)", "Iban's staff", "Air battlestaff")
    )

    private val SLOT_TIERS_MELEE: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(
            listOf("Torva full helm", "Oathplate helm"),
            listOf("Neitiznot faceguard"),
            listOf("Blood moon helm", "Serpentine helm (uncharged)"),
            listOf("Helm of Neitiznot", "Obsidian helmet"),
            listOf("Berserker helm", "Torag's helm", "Verac's helm"),
            listOf("Rune full helm")
        ),
        EquipSlot.CAPE to listOf(
            listOf("Infernal cape"),
            listOf("Fire cape"),
            listOf("Mythical cape", "Ardougne cloak 4"),
            listOf("Ardougne cloak 3", "Mixed hide cape"),
            listOf("Obsidian cape", "Ardougne cloak 2"),
            listOf("Ardougne cloak 1", "Red cape")
        ),
        EquipSlot.NECK to listOf(
            listOf("Amulet of rancour"),
            listOf("Amulet of torture", "Amulet of blood fury"),
            listOf("Amulet of fury"),
            listOf("Amulet of glory(6)"),
            listOf("Amulet of strength"),
            listOf("Amulet of power")
        ),
        EquipSlot.AMMO to listOf(
            listOf("Rada's blessing 4"),
            listOf("Rada's blessing 3"),
            listOf("Rada's blessing 2"),
            listOf("Holy blessing", "Unholy blessing", "Ancient blessing", "War blessing")
        ),
        EquipSlot.BODY to listOf(
            listOf("Torva platebody", "Oathplate chest"),
            listOf("Bandos chestplate"),
            listOf("Blood moon chestplate", "Fighter torso"),
            listOf("Obsidian platebody", "Torag's platebody", "Dharok's platebody"),
            listOf("Proselyte hauberk", "Mixed hide top"),
            listOf("Rune platebody")
        ),
        EquipSlot.SHIELD to listOf(
            listOf("Avernic defender"),
            listOf("Dragon defender"),
            listOf("Rune defender", "Toktz-ket-xil"),
            listOf("Dragonfire shield", "Crystal shield"),
            listOf("Adamant defender", "Rune kiteshield")
        ),
        EquipSlot.LEGS to listOf(
            listOf("Torva platelegs", "Oathplate legs"),
            listOf("Bandos tassets"),
            listOf("Blood moon tassets", "Obsidian platelegs"),
            listOf("Torag's platelegs", "Dharok's platelegs", "Dragon platelegs"),
            listOf("Proselyte cuisse", "Mixed hide legs"),
            listOf("Rune platelegs")
        ),
        EquipSlot.HANDS to listOf(
            listOf("Ferocious gloves"),
            listOf("Barrows gloves"),
            listOf("Dragon gloves"),
            listOf("Rune gloves", "Regen bracelet"),
            listOf("Combat bracelet", "Adamant gloves"),
            listOf("Mithril gloves")
        ),
        EquipSlot.FEET to listOf(
            listOf("Avernic treads (max)", "Avernic treads"),
            listOf("Primordial boots"),
            listOf("Dragon boots", "Echo boots"),
            listOf("Aranea boots", "Spiked manacles"),
            listOf("Climbing boots", "Rune boots"),
            listOf("Leather boots")
        ),
        EquipSlot.RING to listOf(
            listOf("Ultor ring", "Bellator ring"),
            listOf("Berserker ring (i)"),
            listOf("Lightbearer", "Berserker ring"),
            listOf("Brimstone ring", "Ring of suffering (i)"),
            listOf("Warrior ring (i)", "Ring of wealth (i)")
        ),
        EquipSlot.SPECIAL to listOf(
            listOf("Elder maul", "Dragon claws"),
            listOf("Burning claws", "Voidwaker"),
            listOf("Bandos godsword", "Dragon warhammer"),
            listOf("Crystal halberd", "Saradomin godsword"),
            listOf("Dragon dagger(p++)", "Dragon dagger")
        )
    )

    private val SLOT_TIERS_RANGED: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(
            listOf("Masori mask (f)", "Masori mask"),
            listOf("Crystal helm"),
            listOf("Armadyl helmet"),
            listOf("Ancient coif", "Armadyl coif", "Hueycoatl hide coif"),
            listOf("Archer helm", "Snakeskin bandana"),
            listOf("Coif", "Leather cowl")
        ),
        EquipSlot.CAPE to listOf(
            listOf("Blessed Dizana's quiver", "Dizana's quiver"),
            listOf("Ava's assembler"),
            listOf("Ranging cape(t)", "Ranging cape"),
            listOf("Ava's accumulator"),
            listOf("Ava's attractor"),
            listOf("Mixed hide cape")
        ),
        EquipSlot.NECK to listOf(
            listOf("Necklace of anguish"),
            listOf("Amulet of fury"),
            listOf("Amulet of glory(6)"),
            listOf("Amulet of power"),
            listOf("Amulet of accuracy")
        ),
        EquipSlot.AMMO to listOf(
            listOf("Dragon arrow", "Ruby dragon bolts (e)", "Diamond dragon bolts (e)"),
            listOf("Amethyst arrow", "Ruby bolts (e)", "Diamond bolts (e)"),
            listOf("Rune arrow", "Runite bolts", "Moonlight antler bolts"),
            listOf("Broad arrows", "Broad bolts", "Sunlight antler bolts"),
            listOf("Adamant arrow", "Adamant bolts"),
            listOf("Mithril arrow", "Steel arrow")
        ),
        EquipSlot.BODY to listOf(
            listOf("Masori body (f)", "Masori body"),
            listOf("Crystal body"),
            listOf("Armadyl chestplate"),
            listOf("Karil's leathertop", "Hueycoatl hide body"),
            listOf("Black d'hide body", "Ancient d'hide body", "Armadyl d'hide body"),
            listOf("Red d'hide body", "Green d'hide body")
        ),
        EquipSlot.SHIELD to listOf(
            listOf("Twisted buckler"),
            listOf("Dragonfire ward"),
            listOf("Odium ward"),
            listOf("Book of Law"),
            listOf("Black d'hide shield", "Antler guard"),
            listOf("Green d'hide shield")
        ),
        EquipSlot.LEGS to listOf(
            listOf("Masori chaps (f)", "Masori chaps"),
            listOf("Crystal legs"),
            listOf("Armadyl chainskirt"),
            listOf("Karil's leatherskirt", "Hueycoatl hide chaps"),
            listOf("Black d'hide chaps", "Ancient chaps", "Armadyl chaps"),
            listOf("Red d'hide chaps", "Green d'hide chaps")
        ),
        EquipSlot.HANDS to listOf(
            listOf("Zaryte vambraces"),
            listOf("Barrows gloves"),
            listOf("Hueycoatl hide vambraces", "Ancient bracers", "Armadyl bracers"),
            listOf("Black d'hide vambraces", "Ranger gloves"),
            listOf("Red d'hide vambraces", "Green d'hide vambraces"),
            listOf("Leather vambraces")
        ),
        EquipSlot.FEET to listOf(
            listOf("Avernic treads (max)", "Avernic treads"),
            listOf("Pegasian boots"),
            listOf("Ranger boots", "Ancient d'hide boots", "Armadyl d'hide boots"),
            listOf("Aranea boots", "Boots of Brimstone"),
            listOf("Snakeskin boots", "Mixed hide boots"),
            listOf("Leather boots")
        ),
        EquipSlot.RING to listOf(
            listOf("Venator ring"),
            listOf("Archers ring (i)"),
            listOf("Lightbearer"),
            listOf("Ring of suffering (i)", "Brimstone ring"),
            listOf("Ring of wealth (i)")
        ),
        EquipSlot.SPECIAL to listOf(
            listOf("Zaryte crossbow"),
            listOf("Webweaver bow", "Toxic blowpipe (empty)"),
            listOf("Armadyl crossbow", "Dark bow"),
            listOf("Magic shortbow (i)", "Dragon knife"),
            listOf("Dragon thrownaxe")
        )
    )

    private val SLOT_TIERS_MAGIC: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(
            listOf("Ancestral hat"),
            listOf("Virtus mask"),
            listOf("Ahrim's hood", "Blue moon helm"),
            listOf("Dagon'hai hat", "Bloodbark helm"),
            listOf("Farseer helm", "Mystic hat"),
            listOf("Xerician hat", "Wizard hat")
        ),
        EquipSlot.CAPE to listOf(
            listOf("Imbued Saradomin cape", "Imbued Guthix cape", "Imbued Zamorak cape"),
            listOf("Saradomin cape", "Guthix cape"),
            listOf("Ardougne cloak 4", "Ardougne cloak 3"),
            listOf("Ardougne cloak 2", "Ardougne cloak 1"),
            listOf("Red cape")
        ),
        EquipSlot.NECK to listOf(
            listOf("Occult necklace", "Necklace of rupture"),
            listOf("Amulet of fury"),
            listOf("Amulet of glory(6)"),
            listOf("Amulet of magic"),
            listOf("Amulet of power")
        ),
        EquipSlot.AMMO to listOf(
            listOf("Rada's blessing 4"),
            listOf("Rada's blessing 3"),
            listOf("Rada's blessing 2"),
            listOf("Holy blessing", "Unholy blessing", "Ancient blessing")
        ),
        EquipSlot.BODY to listOf(
            listOf("Ancestral robe top"),
            listOf("Virtus robe top"),
            listOf("Ahrim's robetop", "Blue moon chestplate"),
            listOf("Bloodbark body", "Dagon'hai robe top"),
            listOf("Mystic robe top", "Infinity top"),
            listOf("Xerician top", "Blue wizard robe")
        ),
        EquipSlot.SHIELD to listOf(
            listOf("Elidinis' ward (f)"),
            listOf("Arcane spirit shield", "Elidinis' ward"),
            listOf("Mage's book", "Ancient wyvern shield"),
            listOf("Malediction ward", "Tome of Fire", "Tome of Water", "Tome of Earth"),
            listOf("Book of Darkness"),
            listOf("Broodoo shield", "Anti-dragon shield")
        ),
        EquipSlot.LEGS to listOf(
            listOf("Ancestral robe bottom"),
            listOf("Virtus robe bottom"),
            listOf("Ahrim's robeskirt", "Blue moon tassets"),
            listOf("Bloodbark legs", "Dagon'hai robe bottom"),
            listOf("Mystic robe bottom", "Infinity bottoms"),
            listOf("Xerician robe")
        ),
        EquipSlot.HANDS to listOf(
            listOf("Confliction gauntlets"),
            listOf("Tormented bracelet"),
            listOf("Barrows gloves"),
            listOf("Bloodbark gauntlets", "Infinity gloves"),
            listOf("Chaos gauntlets", "Dragon gloves"),
            listOf("Leather gloves")
        ),
        EquipSlot.FEET to listOf(
            listOf("Avernic treads (max)", "Avernic treads"),
            listOf("Eternal boots"),
            listOf("Infinity boots", "Aranea boots"),
            listOf("Bloodbark boots", "Boots of Brimstone"),
            listOf("Mystic boots", "Wizard boots"),
            listOf("Splitbark boots", "Leather boots")
        ),
        EquipSlot.RING to listOf(
            listOf("Magus ring"),
            listOf("Seers ring (i)"),
            listOf("Brimstone ring", "Lightbearer"),
            listOf("Ring of suffering (i)"),
            listOf("Beacon ring", "Lunar ring")
        ),
        EquipSlot.SPECIAL to listOf(
            listOf("Eye of ayak (uncharged)", "Volatile Nightmare staff"),
            listOf("Eldritch Nightmare staff", "Accursed sceptre"),
            listOf("Purging staff"),
            listOf("Elder maul", "Bandos godsword")
        )
    )

    // F2P fallback lists so F2P bosses never recommend members items on auto tabs.
    private val F2P_MELEE: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(listOf("Rune full helm"), listOf("Adamant full helm"), listOf("Mithril full helm"), listOf("Steel full helm")),
        EquipSlot.CAPE to listOf(listOf("Red cape"), listOf("Team-7 cape")),
        EquipSlot.NECK to listOf(listOf("Amulet of strength"), listOf("Amulet of power")),
        EquipSlot.WEAPON to listOf(listOf("Rune scimitar", "Barronite mace"), listOf("Adamant scimitar"), listOf("Mithril scimitar"), listOf("Steel scimitar")),
        EquipSlot.BODY to listOf(listOf("Rune platebody", "Rune chainbody"), listOf("Adamant chainbody"), listOf("Mithril chainbody"), listOf("Steel chainbody")),
        EquipSlot.SHIELD to listOf(listOf("Rune kiteshield"), listOf("Adamant kiteshield"), listOf("Mithril kiteshield"), listOf("Steel kiteshield")),
        EquipSlot.LEGS to listOf(listOf("Rune platelegs", "Rune plateskirt"), listOf("Adamant platelegs", "Adamant plateskirt"), listOf("Mithril plateskirt"), listOf("Steel plateskirt")),
        EquipSlot.HANDS to listOf(listOf("Leather gloves")),
        EquipSlot.FEET to listOf(listOf("Fancy boots", "Fighting boots"), listOf("Leather boots"))
    )

    private val F2P_RANGED: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(listOf("Coif"), listOf("Leather cowl")),
        EquipSlot.CAPE to listOf(listOf("Red cape"), listOf("Team-7 cape")),
        EquipSlot.NECK to listOf(listOf("Amulet of power"), listOf("Amulet of accuracy")),
        EquipSlot.AMMO to listOf(listOf("Adamant arrow"), listOf("Mithril arrow"), listOf("Steel arrow")),
        EquipSlot.WEAPON to listOf(listOf("Maple shortbow"), listOf("Willow shortbow"), listOf("Oak shortbow")),
        EquipSlot.BODY to listOf(listOf("Green d'hide body"), listOf("Studded body"), listOf("Hardleather body"), listOf("Leather body")),
        EquipSlot.LEGS to listOf(listOf("Green d'hide chaps"), listOf("Studded chaps"), listOf("Leather chaps")),
        EquipSlot.HANDS to listOf(listOf("Green d'hide vambraces"), listOf("Leather vambraces")),
        EquipSlot.FEET to listOf(listOf("Leather boots"))
    )

    private val F2P_MAGIC: Map<EquipSlot, List<List<String>>> = mapOf(
        EquipSlot.HEAD to listOf(listOf("Blue wizard hat", "Wizard hat")),
        EquipSlot.CAPE to listOf(listOf("Red cape"), listOf("Team-7 cape")),
        EquipSlot.NECK to listOf(listOf("Amulet of magic"), listOf("Amulet of power")),
        EquipSlot.WEAPON to listOf(listOf("Staff of earth", "Staff of air")),
        EquipSlot.BODY to listOf(listOf("Blue wizard robe", "Black robe"), listOf("Zamorak monk top")),
        EquipSlot.LEGS to listOf(listOf("Zamorak monk bottom")),
        EquipSlot.HANDS to listOf(listOf("Leather gloves")),
        EquipSlot.FEET to listOf(listOf("Leather boots"))
    )

    // --- Name classification keywords ---

    private val MAGIC_KEYWORDS = listOf(
        "shadow", "trident", "sanguinesti", "ancestral", "virtus", "ahrim's",
        "dagon'hai", "bloodbark", "elder chaos", "xerician", "infinity",
        "mystic", "kodai", "nightmare staff", "eye of ayak", "sceptre",
        "staff", "wand", "mage's book", "elidinis", "arcane spirit shield",
        "malediction", "tome of ", "eternal boots", "tormented bracelet",
        "confliction gauntlets", "occult", "necklace of rupture",
        "imbued saradomin cape", "imbued guthix cape", "imbued zamorak cape",
        "saradomin cape", "guthix cape", "seers ring", "magus ring",
        "void mage", "blue moon", "farseer", "wizard", "black robe",
        "amulet of magic", "wyvern shield", "chaos gauntlets", "splitbark",
        "zorya's tome", "ghostly", "moonclan", "book of darkness",
        "book of the dead", "mitre", "beacon ring", "lunar ring",
        "broodoo shield", "thammaron", "accursed sceptre", "purging staff",
        "twinflame", "slayer's staff", "iban's", "bone staff"
    )

    private val RANGED_KEYWORDS = listOf(
        "twisted bow", "faerdhinen", "blowpipe", "crossbow", "masori",
        "armadyl chest", "armadyl chainskirt", "armadyl helmet", "armadyl coif",
        "crystal bow", "crystal body", "crystal legs", "crystal helm",
        "d'hide", "dragonhide shield", "karil's", "venator bow", "shortbow",
        "longbow", "comp bow", "chinchompa", "atlatl", "zaryte", "anguish",
        "ava's", "quiver", "ranging cape", "pegasian", "ranger boots",
        "ranger gloves", "rangers'", "buckler", "odium ward", "archers ring",
        "archer helm", "venator ring", "void ranger", "hueycoatl",
        "snakeskin", "studded", "hardleather", "leather body", "leather chaps",
        "leather cowl", "leather vambraces", "coif", "robin hood",
        "book of law", "dragonfire ward", "antler guard", "scorching bow",
        "webweaver", "craw's bow", "dark bow", "seercull", "tonalztics",
        "bracers", "spiky vambraces", "arrow", "bolt", "dart", "javelin",
        "thrownaxe", "dragon knife", "aquanite hopper", "frog-leather"
    )

    private val MELEE_KEYWORDS = listOf(
        "scythe", "torva", "bandos chest", "bandos tassets", "bandos boots",
        "oathplate", "inquisitor", "osmumten", "fang", "rapier", "saeldor",
        "whip", "tentacle", "soulreaper", "fighter torso", "justiciar",
        "dharok's", "guthan's", "torag's", "verac's", "barrows plate",
        "barrows helm", "barrows legs", "barrows body", "barrows top",
        "scimitar", "mace", "axe", "halberd", "hasta", "spear", "bludgeon",
        "lance", "defender", "torture", "rancour", "ferocious", "primordial",
        "berserker", "ultor", "bellator", "warrior ring", "tyrannical",
        "treasonous", "fire cape", "infernal cape", "void melee",
        "macuahuitl", "arclight", "emberlight", "voidwaker", "claws",
        "godsword", "warhammer", "elder maul", "maul", "sword", "dagger",
        "blade", "partisan", "bulwark", "cudgel", "flail", "temotli",
        "obsidian", "toktz-", "blood moon", "platebody", "platelegs",
        "plateskirt", "chainbody", "full helm", "kiteshield", "granite",
        "neitiznot", "dragonfire shield", "dragon boots", "echo boots",
        "guardian boots", "climbing boots", "spiked manacles", "mythical cape",
        "ardougne cloak", "book of war", "amulet of strength",
        "dragon sq shield", "rock-shell", "dwarven helmet", "zombie helmet",
        "obligator", "rondache", "crimson kisten", "steel ring",
        "sunfire fanatic", "proselyte", "initiate", "elite black"
    )

    private val UNIVERSAL_KEYWORDS = listOf(
        "slayer helmet", "black mask", "salve amulet", "amulet of fury",
        "amulet of blood fury", "amulet of glory", "amulet of power",
        "amulet of the damned", "bonecrusher necklace", "dragonbone necklace",
        "barrows gloves", "dragon gloves", "rune gloves", "adamant gloves",
        "mithril gloves", "regen bracelet", "combat bracelet",
        "void knight top", "void knight robe", "void knight gloves",
        "elite void top", "elite void robe", "lightbearer", "brimstone ring",
        "ring of suffering", "ring of the gods", "ring of wealth", "ring of recoil",
        "ring of life", "ring of shadows", "ring of endurance",
        "explorer's ring", "devout boots", "holy sandals", "aranea boots",
        "boots of brimstone", "avernic treads", "mixed hide", "anti-dragon shield",
        "elysian spirit shield", "spectral spirit shield", "blessed spirit shield",
        "spirit shield", "falador shield", "ghommal's hilt", "blessing",
        "max cape", "prayer cape", "defence cape", "hitpoints cape",
        "cape of legends", "obsidian cape", "red cape", "team-7 cape",
        "stole", "holy symbol", "unholy symbol", "leather boots", "leather gloves",
        "zealot's", "monk's robe", "zamorak monk", "graceful", "shayzien",
        "soul cape", "amulet of accuracy", "holy wraps", "fremennik kilt",
        "decorative boots", "fancy boots", "fighting boots", "fancier boots"
    )

    private val AMMO_RANGED_KEYWORDS = listOf(
        "arrow", "bolt", "dart", "javelin", "grapple", "rack"
    )

    private val AMMO_BLESSING_KEYWORDS = listOf("blessing")

    // --- Public API ---

    fun isCombatGearBoss(boss: BossData): Boolean {
        if (boss.category.equals("Skilling", ignoreCase = true)) return false
        if (boss.id == "gauntlet" || boss.id == "corrupted_gauntlet") return false
        return true
    }

    fun bossMeleeSubStyle(boss: BossData): String? {
        val w = boss.weaknesses.map { it.lowercase() }
        return when {
            w.any { "stab" in it } && w.none { "slash" in it || "crush" in it } -> "Stab"
            w.any { "crush" in it } && w.none { "stab" in it || "slash" in it } -> "Crush"
            w.any { "slash" in it } && w.none { "stab" in it || "crush" in it } -> "Slash"
            w.any { "stab" in it } -> "Stab"
            w.any { "crush" in it } -> "Crush"
            w.any { "slash" in it } -> "Slash"
            else -> null
        }
    }

    fun bossRangedSubStyle(boss: BossData): String? {
        val w = boss.weaknesses.map { it.lowercase() }
        return when {
            w.any { "heavy ranged" in it } -> "Heavy"
            w.any { "light ranged" in it } -> "Light"
            w.any { "standard ranged" in it } -> "Standard"
            else -> null
        }
    }

    fun bossWeaknessNote(boss: BossData, style: CombatStyle): String {
        val parts = mutableListOf<String>()
        when (style) {
            CombatStyle.MELEE -> {
                val sub = bossMeleeSubStyle(boss)
                if (sub != null) parts.add("$sub weak")
            }
            CombatStyle.RANGED -> {
                val sub = bossRangedSubStyle(boss)
                if (sub != null) parts.add("$sub Ranged")
            }
            CombatStyle.MAGIC -> {
                val ew = boss.elemWeakness.trim()
                if (ew.isNotEmpty() && !ew.startsWith("none", ignoreCase = true) && !ew.startsWith("|")) {
                    parts.add(ew)
                } else if (boss.weaknesses.any { it.equals("Magic", ignoreCase = true) }) {
                    parts.add("Magic weak")
                }
            }
        }
        val attrs = boss.attributes.map { it.lowercase() }
        if ("dragon" in attrs && (style == CombatStyle.MELEE || style == CombatStyle.RANGED)) parts.add("Dragon")
        if ("demon" in attrs) parts.add("Demon")
        if ("undead" in attrs) parts.add("Undead")
        return parts.joinToString(" • ")
    }

    fun isPlaceholder(item: GearItem): Boolean =
        item.name.trim().lowercase() in PLACEHOLDER_NAMES

    /**
     * Returns the set of combat styles an item legitimately supports in the given slot.
     * Strict for weapons, ammo, and single-style armor; allows true hybrid/universal items.
     */
    fun itemStyles(item: GearItem, slot: EquipSlot? = null): Set<CombatStyle> {
        val nm = item.name.trim().lowercase()
        if (nm in PLACEHOLDER_NAMES) return emptySet()

        // Ammo slot: blessings work for every style; arrows/bolts/darts are strictly Ranged.
        if (slot == EquipSlot.AMMO) {
            if (AMMO_BLESSING_KEYWORDS.any { it in nm }) return CombatStyle.entries.toSet()
            if (AMMO_RANGED_KEYWORDS.any { it in nm }) return setOf(CombatStyle.RANGED)
        }

        // Special-case dual-style sets before generic keywords.
        if ("blue moon" in nm) return setOf(CombatStyle.MAGIC, CombatStyle.MELEE)
        if ("eclipse moon" in nm) return setOf(CombatStyle.RANGED, CombatStyle.MELEE)
        if ("mixed hide" in nm) return setOf(CombatStyle.MELEE, CombatStyle.RANGED)
        if ("eclipse atlatl" in nm) return setOf(CombatStyle.RANGED)
        if ("atlatl dart" in nm) return setOf(CombatStyle.RANGED)
        if ("dragonfire shield" in nm) return setOf(CombatStyle.MELEE)
        if ("dragonfire ward" in nm) return setOf(CombatStyle.RANGED)
        if ("ancient wyvern shield" in nm) return setOf(CombatStyle.MAGIC)
        if ("anti-dragon shield" in nm) return CombatStyle.entries.toSet()
        if ("barrows gloves" in nm || "dragon gloves" in nm || "rune gloves" in nm ||
            "adamant gloves" in nm || "mithril gloves" in nm || "void knight" in nm ||
            "elite void" in nm || "avernic treads" in nm || "aranea boots" in nm ||
            "boots of brimstone" in nm || "devout boots" in nm || "holy sandals" in nm
        ) return CombatStyle.entries.toSet()

        // Special slot allows universal defence-reduction specs alongside style specs.
        if (slot == EquipSlot.SPECIAL) {
            if (nm in setOf("elder maul", "bandos godsword", "dragon warhammer", "sgs", "saradomin godsword")) {
                return CombatStyle.entries.toSet()
            }
        }

        val isMagicKw = MAGIC_KEYWORDS.any { it in nm }
        val isRangedKw = RANGED_KEYWORDS.any { it in nm }
        val isMeleeKw = MELEE_KEYWORDS.any { it in nm }
        val isUnivKw = UNIVERSAL_KEYWORDS.any { it in nm }

        // Weapon slot must be strictly single-style.
        if (slot == EquipSlot.WEAPON) {
            return when {
                isRangedKw && !isMagicKw -> setOf(CombatStyle.RANGED)
                isMagicKw -> setOf(CombatStyle.MAGIC)
                isMeleeKw -> setOf(CombatStyle.MELEE)
                else -> inferFromStats(item, strictWeapon = true)
            }
        }

        val kwMatches = mutableSetOf<CombatStyle>()
        if (isMeleeKw) kwMatches.add(CombatStyle.MELEE)
        if (isRangedKw) kwMatches.add(CombatStyle.RANGED)
        if (isMagicKw) kwMatches.add(CombatStyle.MAGIC)

        if (kwMatches.size == 1) {
            // Single explicit style keyword (e.g. "Masori body", "Torva platebody", "Ancestral robe top").
            return kwMatches
        }
        if (kwMatches.size >= 2) {
            return kwMatches
        }
        if (isUnivKw) {
            return CombatStyle.entries.toSet()
        }

        return inferFromStats(item, strictWeapon = false)
    }

    private fun inferFromStats(item: GearItem, strictWeapon: Boolean): Set<CombatStyle> {
        val s = item.stats
        if (s.isEmpty()) return if (strictWeapon) setOf(CombatStyle.MELEE) else CombatStyle.entries.toSet()

        val meleeOff = maxOf(s["stab"] ?: 0, s["slash"] ?: 0, s["crush"] ?: 0) + (s["str"] ?: 0)
        val rangedOff = (s["rng"] ?: 0) + (s["rstr"] ?: 0)
        val magicOff = (s["mag"] ?: 0) + (s["mdmg"] ?: 0) * 3

        val out = mutableSetOf<CombatStyle>()
        if (meleeOff > 0) out.add(CombatStyle.MELEE)
        if (rangedOff > 0) out.add(CombatStyle.RANGED)
        if (magicOff > 0) out.add(CombatStyle.MAGIC)

        if (strictWeapon && out.size > 1) {
            // Pick dominant style for weapons
            val best = listOf(
                CombatStyle.MELEE to meleeOff,
                CombatStyle.RANGED to rangedOff,
                CombatStyle.MAGIC to magicOff
            ).maxByOrNull { it.second }?.first ?: CombatStyle.MELEE
            return setOf(best)
        }
        if (out.isEmpty()) {
            // Neutral prayer/defence item: exclude styles strongly penalized
            val allowed = CombatStyle.entries.toMutableSet()
            if ((s["rng"] ?: 0) <= -8) allowed.remove(CombatStyle.RANGED)
            if ((s["mag"] ?: 0) <= -8) allowed.remove(CombatStyle.MAGIC)
            return allowed.ifEmpty { CombatStyle.entries.toSet() }
        }
        return out
    }

    /**
     * Classifies a GearLoadout into its dominant CombatStyle by checking style
     * label keywords first, then voting across actual equipped items in the loadout.
     */
    fun classifyLoadoutStyle(loadout: GearLoadout, db: BossDatabase): CombatStyle? {
        val l = loadout.style.lowercase()
        val labelMatch = when {
            "tribrid" in l || "hybrid" in l -> null
            "range" in l || "crossbow" in l || "bow" in l || "blowpipe" in l -> CombatStyle.RANGED
            "mag" in l || "shadow" in l || "trident" in l || "barrage" in l -> CombatStyle.MAGIC
            "melee" in l || "crush" in l || "slash" in l || "stab" in l ||
                "scythe" in l || "lance" in l || "dharok" in l -> CombatStyle.MELEE
            else -> null
        }
        if (labelMatch != null) return labelMatch

        // Vote using actual items inside the loadout (handles "Setup 1", "Best-in-slot", etc.)
        val scores = mutableMapOf(
            CombatStyle.MELEE to 0,
            CombatStyle.RANGED to 0,
            CombatStyle.MAGIC to 0
        )
        for ((slot, tiers) in loadout.slots) {
            val weight = when (slot) {
                EquipSlot.WEAPON -> 6
                EquipSlot.BODY, EquipSlot.LEGS -> 3
                EquipSlot.HEAD, EquipSlot.SHIELD, EquipSlot.AMMO -> 2
                EquipSlot.CAPE, EquipSlot.NECK, EquipSlot.HANDS, EquipSlot.FEET, EquipSlot.RING -> 1
                EquipSlot.SPECIAL -> 0
            }
            if (weight == 0) continue
            // Look primarily at top 2 tiers for strongest signal
            for (tier in tiers.take(2)) {
                for (id in tier) {
                    val item = db.items[id] ?: continue
                    val st = itemStyles(item, slot)
                    if (st.size == 1) {
                        val only = st.first()
                        scores[only] = (scores[only] ?: 0) + weight
                    }
                }
            }
        }
        val best = scores.maxByOrNull { it.value } ?: return null
        return if (best.value > 0) best.key else null
    }

    /**
     * Returns true if a loadout mixes items from 2+ distinct combat styles in weapon/body/legs.
     */
    fun isHybridLoadout(loadout: GearLoadout, db: BossDatabase): Boolean {
        val seen = mutableSetOf<CombatStyle>()
        for (slot in listOf(EquipSlot.WEAPON, EquipSlot.BODY, EquipSlot.LEGS)) {
            val tiers = loadout.slots[slot] ?: continue
            for (tier in tiers) {
                for (id in tier) {
                    val item = db.items[id] ?: continue
                    val st = itemStyles(item, slot)
                    if (st.size == 1) seen.add(st.first())
                }
            }
        }
        return seen.size >= 2
    }

    /**
     * Scores an item for tie-breaking / ranking within a specific CombatStyle and BossData.
     */
    fun styleItemScore(item: GearItem, slot: EquipSlot, style: CombatStyle, boss: BossData): Double {
        val s = item.stats
        val nm = item.name.lowercase()
        val attrs = boss.attributes.map { it.lowercase() }
        var score = when (style) {
            CombatStyle.MELEE -> {
                val sub = bossMeleeSubStyle(boss)?.lowercase()
                val acc = when (sub) {
                    "stab" -> (s["stab"] ?: 0) * 1.4 + (s["slash"] ?: 0) * 0.2
                    "crush" -> (s["crush"] ?: 0) * 1.4 + (s["slash"] ?: 0) * 0.2
                    "slash" -> (s["slash"] ?: 0) * 1.4 + (s["stab"] ?: 0) * 0.2
                    else -> maxOf(s["stab"] ?: 0, s["slash"] ?: 0, s["crush"] ?: 0).toDouble()
                }
                acc + (s["str"] ?: 0) * 2.5 + (s["pry"] ?: 0) * 1.2
            }
            CombatStyle.RANGED -> {
                (s["rng"] ?: 0) * 1.4 + (s["rstr"] ?: 0) * 2.4 + (s["pry"] ?: 0) * 1.2
            }
            CombatStyle.MAGIC -> {
                (s["mag"] ?: 0) * 1.5 + (s["mdmg"] ?: 0) * 12.0 + (s["pry"] ?: 0) * 1.2
            }
        }

        // Known iconic monster-bane & megarare bonuses
        if ("dragon" in attrs) {
            if ("dragon hunter lance" in nm && style == CombatStyle.MELEE) score += 260.0
            if ("dragon hunter crossbow" in nm && style == CombatStyle.RANGED) score += 260.0
            if ("dragon hunter wand" in nm && style == CombatStyle.MAGIC) score += 160.0
        }
        if ("demon" in attrs) {
            if ("emberlight" in nm && style == CombatStyle.MELEE) score += 280.0
            if ("arclight" in nm && style == CombatStyle.MELEE) score += 200.0
            if ("scorching bow" in nm && style == CombatStyle.RANGED) score += 260.0
            if ("purging staff" in nm && style == CombatStyle.MAGIC) score += 260.0
        }
        if ("undead" in attrs && slot == EquipSlot.NECK && "salve amulet(ei)" in nm) {
            score += 300.0
        }
        if (slot == EquipSlot.WEAPON) {
            when {
                style == CombatStyle.MELEE && "scythe of vitur" in nm -> score += 350.0
                style == CombatStyle.RANGED && "twisted bow" in nm -> score += 350.0
                style == CombatStyle.MAGIC && "tumeken's shadow" in nm -> score += 380.0
                style == CombatStyle.RANGED && "bow of faerdhinen" in nm -> score += 220.0
                style == CombatStyle.RANGED && "toxic blowpipe" in nm -> score += 200.0
                style == CombatStyle.MAGIC && "sanguinesti" in nm -> score += 170.0
                style == CombatStyle.MAGIC && "eye of ayak" in nm -> score += 200.0
                style == CombatStyle.MELEE && "osmumten's fang" in nm && bossMeleeSubStyle(boss) != "Crush" -> score += 190.0
                style == CombatStyle.MELEE && "soulreaper axe" in nm -> score += 220.0
            }
        }
        // Slight preference for style-exclusive items over generic neutral ones
        val compat = itemStyles(item, slot)
        if (compat.size == 1 && style in compat) score += 12.0
        return score
    }

    /**
     * Builds clean, separate Melee, Ranged, and Magic loadout tabs for any combat boss.
     * Each style tab has 1+ variants, with the best standard tiered setup first.
     */
    fun buildStyleTabs(boss: BossData, db: BossDatabase): Map<CombatStyle, List<StyleLoadoutVariant>> {
        val result = linkedMapOf<CombatStyle, List<StyleLoadoutVariant>>()
        if (!isCombatGearBoss(boss)) return result

        val classified = boss.loadouts.map { lo -> lo to classifyLoadoutStyle(lo, db) }
        val nameToId = buildNameToIdMap(db)

        for (style in CombatStyle.entries) {
            val weakNote = bossWeaknessNote(boss, style)
            val direct = classified.filter { it.second == style }.map { it.first }
            val variants = mutableListOf<StyleLoadoutVariant>()

            if (direct.isNotEmpty()) {
                for (lo in direct) {
                    val cleaned = filterLoadoutForStyle(lo, style, boss, db, nameToId, supplementEmpty = true)
                    if (cleaned.slots.isNotEmpty()) {
                        variants.add(
                            StyleLoadoutVariant(
                                style = style,
                                label = cleanVariantLabel(lo.style, style, cleaned, db),
                                loadout = cleaned,
                                isCurated = true,
                                weaknessNote = weakNote
                            )
                        )
                    }
                }
            } else {
                // Check hybrid/tribrid wiki blocks to pull matching-style curated gear first
                val hybrids = boss.loadouts.filter { isHybridLoadout(it, db) }
                for (h in hybrids) {
                    val extracted = filterLoadoutForStyle(h, style, boss, db, nameToId, supplementEmpty = false)
                    val hasWeapon = extracted.slots[EquipSlot.WEAPON]?.isNotEmpty() == true
                    if (hasWeapon && extracted.slots.size >= 3) {
                        val filled = filterLoadoutForStyle(h, style, boss, db, nameToId, supplementEmpty = true)
                        variants.add(
                            StyleLoadoutVariant(
                                style = style,
                                label = cleanVariantLabel(h.style, style, filled, db),
                                loadout = filled,
                                isCurated = true,
                                weaknessNote = weakNote
                            )
                        )
                        break
                    }
                }
            }

            // If no wiki loadout existed for this style at all, synthesize a full best-tiered setup.
            if (variants.isEmpty()) {
                val synthesized = synthesizeLoadout(boss, style, db, nameToId)
                variants.add(
                    StyleLoadoutVariant(
                        style = style,
                        label = if (!boss.members) "F2P Tiered" else "Best Tiered",
                        loadout = synthesized,
                        isCurated = false,
                        weaknessNote = weakNote
                    )
                )
            }

            // Order so the best / standard highest-tier variant is always selected first.
            variants.sortWith(compareByDescending<StyleLoadoutVariant> { variantPriority(it) })
            result[style] = deduplicateVariantLabels(variants)
        }
        return result
    }

    /**
     * Picks the best default style tab for a boss, honoring boss-curated setups
     * and the player's highest combat stats.
     */
    fun recommendedStyle(boss: BossData, db: BossDatabase, profile: PlayerProfile): CombatStyle {
        val tabs = buildStyleTabs(boss, db)
        if (tabs.isEmpty()) return CombatStyle.MELEE
        val curatedStyles = tabs.filter { (_, v) -> v.any { it.isCurated } }.keys.toList()
        val pool = if (curatedStyles.isNotEmpty()) curatedStyles else CombatStyle.entries

        if (!profile.isImported) {
            // Prefer explicit weakness match if multiple curated styles exist
            if (bossMeleeSubStyle(boss) != null && CombatStyle.MELEE in pool && pool.size > 1 &&
                boss.weaknesses.size == 1
            ) return CombatStyle.MELEE
            return pool.first()
        }

        val score = mapOf(
            CombatStyle.MELEE to (profile.levelOf("Attack") + profile.levelOf("Strength")) / 2.0,
            CombatStyle.RANGED to profile.levelOf("Ranged").toDouble(),
            CombatStyle.MAGIC to profile.levelOf("Magic").toDouble()
        )
        return pool.maxByOrNull { score[it] ?: 0.0 } ?: pool.first()
    }

    /**
     * Filters a loadout so every slot tier strictly contains items compatible with [style].
     * Preserves wiki tier order within each slot, and supplements completely empty core slots
     * using the curated style tier lists when [supplementEmpty] is true.
     */
    fun filterLoadoutForStyle(
        loadout: GearLoadout,
        style: CombatStyle,
        boss: BossData,
        db: BossDatabase,
        nameToId: Map<String, Int> = buildNameToIdMap(db),
        supplementEmpty: Boolean = true
    ): GearLoadout {
        val cleanedSlots = linkedMapOf<EquipSlot, List<List<Int>>>()
        val isSpecialized = isSpecializedVariantName(loadout.style)

        for (slot in DISPLAY_SLOT_ORDER) {
            val rawTiers = loadout.slots[slot] ?: continue
            val newTiers = mutableListOf<List<Int>>()
            for (tier in rawTiers) {
                val filtered = tier.mapNotNull { id ->
                    val item = db.items[id] ?: return@mapNotNull null
                    if (isPlaceholder(item)) return@mapNotNull null
                    if (style in itemStyles(item, slot)) id else null
                }
                if (filtered.isNotEmpty()) {
                    // Within the same tier, sort by boss weakness & style fit (stable for ties)
                    val ordered = filtered.sortedByDescending { id ->
                        val it = db.items[id]!!
                        styleItemScore(it, slot, style, boss)
                    }
                    newTiers.add(ordered)
                }
            }
            if (newTiers.isNotEmpty()) {
                cleanedSlots[slot] = newTiers
            }
        }

        if (supplementEmpty && !isSpecialized) {
            val fallback = fallbackSlotTiers(boss, style, nameToId)
            val isF2pStyle = !boss.members || "free-to-play" in loadout.style.lowercase() || "f2p" in loadout.style.lowercase()
            for (slot in DISPLAY_SLOT_ORDER) {
                if (slot in cleanedSlots) continue
                // Skip ammo for non-ranged if boss omitted it? Actually blessings are nice, so keep them.
                val tiers = fallback[slot] ?: continue
                if (tiers.isNotEmpty() && !(isF2pStyle && slot == EquipSlot.SPECIAL)) {
                    cleanedSlots[slot] = tiers
                }
            }
        }

        return GearLoadout(style = loadout.style, slots = cleanedSlots)
    }

    /**
     * Builds a complete, authentic tiered loadout for a boss + combat style from the item catalog.
     */
    fun synthesizeLoadout(
        boss: BossData,
        style: CombatStyle,
        db: BossDatabase,
        nameToId: Map<String, Int> = buildNameToIdMap(db)
    ): GearLoadout {
        val tiersBySlot = fallbackSlotTiers(boss, style, nameToId)
        val slots = linkedMapOf<EquipSlot, List<List<Int>>>()
        for (slot in DISPLAY_SLOT_ORDER) {
            val tiers = tiersBySlot[slot] ?: continue
            if (tiers.isNotEmpty()) {
                // Inject iconic dragon/demon/undead items into T1 when applicable
                val boosted = applyBossBaneBoosts(slot, style, boss, tiers, nameToId)
                slots[slot] = boosted
            }
        }
        return GearLoadout(style = style.label, slots = slots)
    }

    private fun applyBossBaneBoosts(
        slot: EquipSlot,
        style: CombatStyle,
        boss: BossData,
        tiers: List<List<Int>>,
        nameToId: Map<String, Int>
    ): List<List<Int>> {
        val attrs = boss.attributes.map { it.lowercase() }
        val extraTop = mutableListOf<Int>()
        if (slot == EquipSlot.WEAPON) {
            if ("dragon" in attrs && style == CombatStyle.MELEE) nameToId["dragon hunter lance"]?.let(extraTop::add)
            if ("dragon" in attrs && style == CombatStyle.RANGED) nameToId["dragon hunter crossbow"]?.let(extraTop::add)
            if ("dragon" in attrs && style == CombatStyle.MAGIC) nameToId["dragon hunter wand"]?.let(extraTop::add)
            if ("demon" in attrs && style == CombatStyle.MELEE) nameToId["emberlight"]?.let(extraTop::add)
            if ("demon" in attrs && style == CombatStyle.RANGED) nameToId["scorching bow"]?.let(extraTop::add)
            if ("demon" in attrs && style == CombatStyle.MAGIC) nameToId["purging staff"]?.let(extraTop::add)
        }
        if (slot == EquipSlot.NECK && "undead" in attrs && boss.members) {
            nameToId["salve amulet(ei)"]?.let(extraTop::add)
        }
        if (extraTop.isEmpty()) return tiers
        val dedup = tiers.map { t -> t.filter { it !in extraTop } }.filter { it.isNotEmpty() }
        return listOf(extraTop.distinct()) + dedup
    }

    private fun fallbackSlotTiers(
        boss: BossData,
        style: CombatStyle,
        nameToId: Map<String, Int>
    ): Map<EquipSlot, List<List<Int>>> {
        val rawMap: Map<EquipSlot, List<List<String>>> = if (!boss.members) {
            when (style) {
                CombatStyle.MELEE -> F2P_MELEE
                CombatStyle.RANGED -> F2P_RANGED
                CombatStyle.MAGIC -> F2P_MAGIC
            }
        } else {
            val base = when (style) {
                CombatStyle.MELEE -> SLOT_TIERS_MELEE
                CombatStyle.RANGED -> SLOT_TIERS_RANGED
                CombatStyle.MAGIC -> SLOT_TIERS_MAGIC
            }
            val weaponTiers = when (style) {
                CombatStyle.MELEE -> when (bossMeleeSubStyle(boss)) {
                    "Stab" -> MELEE_WEAPONS_STAB
                    "Crush" -> MELEE_WEAPONS_CRUSH
                    else -> MELEE_WEAPONS_SLASH
                }
                CombatStyle.RANGED -> when (bossRangedSubStyle(boss)) {
                    "Heavy" -> RANGED_WEAPONS_HEAVY
                    "Light" -> RANGED_WEAPONS_LIGHT
                    else -> RANGED_WEAPONS_GENERAL
                }
                CombatStyle.MAGIC -> MAGIC_WEAPONS_GENERAL
            }
            base + (EquipSlot.WEAPON to weaponTiers)
        }

        val out = linkedMapOf<EquipSlot, List<List<Int>>>()
        for ((slot, tierNames) in rawMap) {
            val resolved = tierNames.map { names ->
                names.mapNotNull { nm -> nameToId[nm.lowercase()] }.distinct()
            }.filter { it.isNotEmpty() }
            if (resolved.isNotEmpty()) out[slot] = resolved
        }
        return out
    }

    private fun buildNameToIdMap(db: BossDatabase): Map<String, Int> {
        val map = HashMap<String, Int>(db.items.size * 2)
        for ((id, item) in db.items) {
            val key = item.name.trim().lowercase()
            if (key.isNotEmpty()) map[key] = id
        }
        return map
    }

    private fun isSpecializedVariantName(raw: String): Boolean {
        val l = raw.lowercase()
        return "dharok" in l || "1 defence" in l || "pure" in l || "4-item" in l ||
            "free-to-play" in l || "f2p" in l || "flinch" in l || "smuggle" in l
    }

    private fun cleanVariantLabel(
        raw: String,
        style: CombatStyle,
        loadout: GearLoadout,
        db: BossDatabase
    ): String {
        val trimmed = raw.trim()
        val l = trimmed.lowercase()
        val topWeapon = loadout.slots[EquipSlot.WEAPON]?.firstOrNull()?.firstOrNull()?.let { db.items[it]?.name?.lowercase() } ?: ""
        return when {
            l.startsWith("setup ") -> when {
                "chinchompa" in topWeapon -> "Chinchompa"
                "crossbow" in topWeapon -> "Crossbow"
                "blowpipe" in topWeapon -> "Blowpipe"
                "shadow" in topWeapon -> "Shadow"
                "faerdhinen" in topWeapon -> "Bowfa"
                "twisted bow" in topWeapon -> "Tbow"
                "scythe" in topWeapon -> "Scythe"
                else -> "Standard"
            }
            l == style.label.lowercase() || l == "mage" || l == "magic equipment" -> "Standard"
            l == "best-in-slot" -> "Best in Slot"
            l.startsWith("${style.label.lowercase()} (") && l.endsWith(")") ->
                trimmed.substringAfter('(').substringBeforeLast(')').replaceFirstChar { it.uppercase() }
            l.startsWith("high level ") -> "High level"
            l.startsWith("low level ") -> "Low level"
            else -> trimmed
        }
    }

    private fun deduplicateVariantLabels(variants: List<StyleLoadoutVariant>): List<StyleLoadoutVariant> {
        val counts = mutableMapOf<String, Int>()
        return variants.map { v ->
            val n = (counts[v.label] ?: 0) + 1
            counts[v.label] = n
            if (n == 1) v else v.copy(label = "${v.label} $n")
        }
    }

    private fun variantPriority(v: StyleLoadoutVariant): Int {
        val l = v.label.lowercase()
        var p = if (v.isCurated) 100 else 0
        when {
            "best in slot" in l || "high level" in l -> p += 40
            "standard" in l || l == "solo" || "crossbow" in l -> p += 35
            "mid level" in l -> p += 20
            "entry" in l || "low level" in l || "budget" in l || "learner" in l -> p += 5
            "free-to-play" in l || "f2p" in l || "pure" in l || "1 defence" in l || "flinch" in l -> p -= 20
            "tank" in l -> p += 10
            "dharok" in l -> p += 15
            else -> p += 25
        }
        p += v.loadout.slots.size
        return p
    }
}
