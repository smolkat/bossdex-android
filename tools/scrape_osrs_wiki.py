#!/usr/bin/env python3
"""
OSRS Wiki Boss & Gear Data Scraper for BossDex.

Scrapes oldschool.runescape.wiki (main boss pages, /Strategies pages, quest
pages, and equipment pages) plus live Grand Exchange prices from
prices.runescape.wiki to build app/src/main/assets/boss_data.json.

Uses only the Python 3 standard library.
"""

from __future__ import annotations

import datetime as dt
import html
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from typing import Any

USER_AGENT = "BossDex-OSRS-Companion/1.0 (https://github.com/smolkat/bossdex-android)"
WIKI_API = "https://oldschool.runescape.wiki/api.php"
PRICES_MAPPING_URL = "https://prices.runescape.wiki/api/v1/osrs/mapping"
PRICES_LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest"
OUT_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "assets", "boss_data.json",
)

SKILLS = [
    "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic",
    "Cooking", "Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting",
    "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
    "Runecraft", "Hunter", "Construction", "Sailing",
]
SKILL_SET = set(SKILLS)
COMBAT_SKILLS = {"Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic"}

SLOT_ORDER = [
    "weapon", "shield", "head", "neck", "cape",
    "body", "legs", "hands", "feet", "ring", "ammo", "special",
]

# Canonical list of playable OSRS bosses covering every Hiscores boss table plus
# major multi-boss encounters (Barrows, Moons of Peril, Dagannoth Kings, Raids).
# Tuple fields:
#   (id, name, wiki_title, strategy_title, hiscore_name, category, tier,
#    location, members, soloable, group_rec, fallback_slayer_lvl, prog_order)
BOSS_CATALOG: list[dict[str, Any]] = [
    # --- Early / Entry ---
    {"id": "brutus", "name": "Brutus", "wiki": "Brutus", "strat": "Brutus/Strategies", "hs": "Brutus", "cat": "Instanced", "tier": "EARLY", "loc": "Lumbridge cow field", "members": False, "solo": True, "group": False, "slayer": 0, "order": 1},
    {"id": "obor", "name": "Obor", "wiki": "Obor", "strat": "Obor", "hs": "Obor", "cat": "Instanced", "tier": "EARLY", "loc": "Edgeville Dungeon", "members": False, "solo": True, "group": False, "slayer": 0, "order": 2},
    {"id": "bryophyta", "name": "Bryophyta", "wiki": "Bryophyta", "strat": "Bryophyta", "hs": "Bryophyta", "cat": "Instanced", "tier": "EARLY", "loc": "Varrock Sewers", "members": False, "solo": True, "group": False, "slayer": 0, "order": 3},
    {"id": "scurrius", "name": "Scurrius", "wiki": "Scurrius", "strat": "Scurrius/Strategies", "hs": "Scurrius", "cat": "World", "tier": "EARLY", "loc": "Varrock Sewers", "members": True, "solo": True, "group": True, "slayer": 0, "order": 4},
    {"id": "wintertodt", "name": "Wintertodt", "wiki": "Wintertodt", "strat": "Wintertodt/Strategies", "hs": "Wintertodt", "cat": "Skilling", "tier": "EARLY", "loc": "Wintertodt Camp", "members": True, "solo": True, "group": True, "slayer": 0, "order": 5},
    {"id": "tempoross", "name": "Tempoross", "wiki": "Tempoross", "strat": "Tempoross/Strategies", "hs": "Tempoross", "cat": "Skilling", "tier": "EARLY", "loc": "Ruins of Unkah", "members": True, "solo": True, "group": True, "slayer": 0, "order": 6},
    {"id": "gemstone_crab", "name": "Gemstone Crab", "wiki": "Gemstone Crab", "strat": "Gemstone Crab/Strategies", "hs": None, "cat": "World", "tier": "EARLY", "loc": "Tlati Rainforest", "members": True, "solo": True, "group": True, "slayer": 0, "order": 7, "extra_quests": ["Children of the Sun"]},
    {"id": "giant_mole", "name": "Giant Mole", "wiki": "Giant Mole", "strat": "Giant Mole/Strategies", "hs": "Giant Mole", "cat": "World", "tier": "EARLY", "loc": "Falador Park", "members": True, "solo": True, "group": False, "slayer": 0, "order": 8},
    {"id": "barrows", "name": "Barrows", "wiki": "Dharok the Wretched", "strat": "Barrows/Strategies", "hs": "Barrows Chests", "cat": "World", "tier": "EARLY", "loc": "Barrows, Morytania", "members": True, "solo": True, "group": False, "slayer": 0, "order": 9, "extra_quests": ["Priest in Peril"]},
    {"id": "deranged_arch", "name": "Deranged Archaeologist", "wiki": "Deranged archaeologist", "strat": "Deranged archaeologist/Strategies", "hs": "Deranged Archaeologist", "cat": "World", "tier": "EARLY", "loc": "Fossil Island", "members": True, "solo": True, "group": False, "slayer": 0, "order": 10, "extra_quests": ["Bone Voyage"]},
    {"id": "crazy_arch", "name": "Crazy Archaeologist", "wiki": "Crazy archaeologist", "strat": "Crazy archaeologist/Strategies", "hs": "Crazy Archaeologist", "cat": "Wilderness", "tier": "EARLY", "loc": "Wilderness (Lv 23)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 11},
    {"id": "chaos_fanatic", "name": "Chaos Fanatic", "wiki": "Chaos Fanatic", "strat": "Chaos Fanatic/Strategies", "hs": "Chaos Fanatic", "cat": "Wilderness", "tier": "EARLY", "loc": "Wilderness (Lv 41)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 12},
    {"id": "hespori", "name": "Hespori", "wiki": "Hespori", "strat": "Hespori/Strategies", "hs": "Hespori", "cat": "Sporadic", "tier": "EARLY", "loc": "Farming Guild", "members": True, "solo": True, "group": False, "slayer": 0, "order": 13},
    {"id": "amoxliatl", "name": "Amoxliatl", "wiki": "Amoxliatl", "strat": "Amoxliatl/Strategies", "hs": "Amoxliatl", "cat": "Instanced", "tier": "EARLY", "loc": "Ruins of Tapoyauik", "members": True, "solo": True, "group": False, "slayer": 0, "order": 14, "extra_quests": ["The Heart of Darkness"]},

    # --- Mid Game ---
    {"id": "sarachnis", "name": "Sarachnis", "wiki": "Sarachnis", "strat": "Sarachnis/Strategies", "hs": "Sarachnis", "cat": "World", "tier": "MID", "loc": "Forthos Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 15},
    {"id": "moons_of_peril", "name": "Moons of Peril", "wiki": "Blood Moon", "strat": "Moons of Peril/Strategies", "hs": "Lunar Chests", "cat": "World", "tier": "MID", "loc": "Neypotzli, Varlamore", "members": True, "solo": True, "group": False, "slayer": 0, "order": 16, "extra_quests": ["Perilous Moons"]},
    {"id": "royal_titans", "name": "The Royal Titans", "wiki": "Branda the Fire Queen", "strat": "Royal Titans/Strategies", "hs": "The Royal Titans", "cat": "Instanced", "tier": "MID", "loc": "Asgarnian Ice Dungeon", "members": True, "solo": True, "group": True, "slayer": 0, "order": 17},
    {"id": "kbd", "name": "King Black Dragon", "wiki": "King Black Dragon", "strat": "King Black Dragon/Strategies", "hs": "King Black Dragon", "cat": "Wilderness", "tier": "MID", "loc": "KBD Lair (Wilderness Lv 42)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 18},
    {"id": "calvarion", "name": "Calvar'ion", "wiki": "Calvar'ion", "strat": "Calvar'ion/Strategies", "hs": "Calvar'ion", "cat": "Wilderness", "tier": "MID", "loc": "Skeletal Tomb (Wilderness Lv 21)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 19},
    {"id": "spindel", "name": "Spindel", "wiki": "Spindel", "strat": "Spindel/Strategies", "hs": "Spindel", "cat": "Wilderness", "tier": "MID", "loc": "Web Chasm (Wilderness Lv 29)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 20},
    {"id": "artio", "name": "Artio", "wiki": "Artio", "strat": "Artio/Strategies", "hs": "Artio", "cat": "Wilderness", "tier": "MID", "loc": "Hunter's End (Wilderness Lv 21)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 21},
    {"id": "scorpia", "name": "Scorpia", "wiki": "Scorpia", "strat": "Scorpia/Strategies", "hs": "Scorpia", "cat": "Wilderness", "tier": "MID", "loc": "Scorpion Pit (Wilderness Lv 54)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 22},
    {"id": "chaos_elemental", "name": "Chaos Elemental", "wiki": "Chaos Elemental", "strat": "Chaos Elemental/Strategies", "hs": "Chaos Elemental", "cat": "Wilderness", "tier": "MID", "loc": "Rogues' Castle (Wilderness Lv 50+)", "members": True, "solo": True, "group": False, "slayer": 0, "order": 23},
    {"id": "skotizo", "name": "Skotizo", "wiki": "Skotizo", "strat": "Skotizo/Strategies", "hs": "Skotizo", "cat": "Sporadic", "tier": "MID", "loc": "Catacombs of Kourend", "members": True, "solo": True, "group": False, "slayer": 0, "order": 24},
    {"id": "dagannoth_rex", "name": "Dagannoth Rex", "wiki": "Dagannoth Rex", "strat": "Dagannoth Kings/Strategies", "hs": "Dagannoth Rex", "cat": "World", "tier": "MID", "loc": "Waterbirth Island Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 25},
    {"id": "dagannoth_prime", "name": "Dagannoth Prime", "wiki": "Dagannoth Prime", "strat": "Dagannoth Kings/Strategies", "hs": "Dagannoth Prime", "cat": "World", "tier": "MID", "loc": "Waterbirth Island Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 26},
    {"id": "dagannoth_supreme", "name": "Dagannoth Supreme", "wiki": "Dagannoth Supreme", "strat": "Dagannoth Kings/Strategies", "hs": "Dagannoth Supreme", "cat": "World", "tier": "MID", "loc": "Waterbirth Island Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 27},
    {"id": "tztok_jad", "name": "TzTok-Jad", "wiki": "TzTok-Jad", "strat": "TzHaar Fight Cave/Strategies", "hs": "TzTok-Jad", "cat": "Minigame", "tier": "MID", "loc": "TzHaar Fight Cave", "members": True, "solo": True, "group": False, "slayer": 0, "order": 28},
    {"id": "zalcano", "name": "Zalcano", "wiki": "Zalcano", "strat": "Zalcano/Strategies", "hs": "Zalcano", "cat": "Skilling", "tier": "MID", "loc": "Prifddinas", "members": True, "solo": False, "group": True, "slayer": 0, "order": 29, "extra_quests": ["Song of the Elves"]},
    {"id": "hueycoatl", "name": "The Hueycoatl", "wiki": "The Hueycoatl", "strat": "The Hueycoatl/Strategies", "hs": "The Hueycoatl", "cat": "World", "tier": "MID", "loc": "Darkfrost, Varlamore", "members": True, "solo": True, "group": True, "slayer": 0, "order": 30, "extra_quests": ["Children of the Sun"]},
    {"id": "shellbane_gryphon", "name": "Shellbane Gryphon", "wiki": "Shellbane gryphon", "strat": "Shellbane gryphon/Strategies", "hs": "Shellbane Gryphon", "cat": "Slayer", "tier": "MID", "loc": "The Great Conch", "members": True, "solo": True, "group": False, "slayer": 51, "order": 31, "extra_quests": ["Troubled Tortugans"]},
    {"id": "grotesque_guardians", "name": "Grotesque Guardians", "wiki": "Dusk", "strat": "Grotesque Guardians/Strategies", "hs": "Grotesque Guardians", "cat": "Slayer", "tier": "MID", "loc": "Slayer Tower Roof", "members": True, "solo": True, "group": False, "slayer": 75, "order": 32, "extra_quests": ["Priest in Peril"]},
    {"id": "mimic", "name": "The Mimic", "wiki": "The Mimic", "strat": "The Mimic/Strategies", "hs": "Mimic", "cat": "Sporadic", "tier": "MID", "loc": "Watson's House, Hosidius", "members": True, "solo": True, "group": False, "slayer": 0, "order": 33},

    # --- Late Game ---
    {"id": "zulrah", "name": "Zulrah", "wiki": "Zulrah", "strat": "Zulrah/Strategies", "hs": "Zulrah", "cat": "Instanced", "tier": "LATE", "loc": "Zul-Andra", "members": True, "solo": True, "group": False, "slayer": 0, "order": 34, "extra_quests": ["Regicide"]},
    {"id": "vorkath", "name": "Vorkath", "wiki": "Vorkath", "strat": "Vorkath/Strategies", "hs": "Vorkath", "cat": "Instanced", "tier": "LATE", "loc": "Ungael", "members": True, "solo": True, "group": False, "slayer": 0, "order": 35, "extra_quests": ["Dragon Slayer II"]},
    {"id": "phantom_muspah", "name": "Phantom Muspah", "wiki": "Phantom Muspah", "strat": "Phantom Muspah/Strategies", "hs": "Phantom Muspah", "cat": "Instanced", "tier": "LATE", "loc": "Ghorrock Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 36, "extra_quests": ["Secrets of the North"]},
    {"id": "kq", "name": "Kalphite Queen", "wiki": "Kalphite Queen", "strat": "Kalphite Queen/Strategies", "hs": "Kalphite Queen", "cat": "World", "tier": "LATE", "loc": "Kalphite Lair", "members": True, "solo": True, "group": False, "slayer": 0, "order": 37},
    {"id": "graardor", "name": "General Graardor", "wiki": "General Graardor", "strat": "General Graardor/Strategies", "hs": "General Graardor", "cat": "World", "tier": "LATE", "loc": "God Wars Dungeon", "members": True, "solo": True, "group": True, "slayer": 0, "order": 38, "extra_quests": ["Troll Stronghold"]},
    {"id": "kril", "name": "K'ril Tsutsaroth", "wiki": "K'ril Tsutsaroth", "strat": "K'ril Tsutsaroth/Strategies", "hs": "K'ril Tsutsaroth", "cat": "World", "tier": "LATE", "loc": "God Wars Dungeon", "members": True, "solo": True, "group": True, "slayer": 0, "order": 39, "extra_quests": ["Troll Stronghold"]},
    {"id": "zilyana", "name": "Commander Zilyana", "wiki": "Commander Zilyana", "strat": "Commander Zilyana/Strategies", "hs": "Commander Zilyana", "cat": "World", "tier": "LATE", "loc": "God Wars Dungeon", "members": True, "solo": True, "group": True, "slayer": 0, "order": 40, "extra_quests": ["Troll Stronghold"]},
    {"id": "kreearra", "name": "Kree'arra", "wiki": "Kree'arra", "strat": "Kree'arra/Strategies", "hs": "Kree'Arra", "cat": "World", "tier": "LATE", "loc": "God Wars Dungeon", "members": True, "solo": True, "group": True, "slayer": 0, "order": 41, "extra_quests": ["Troll Stronghold"]},
    {"id": "vetion", "name": "Vet'ion", "wiki": "Vet'ion", "strat": "Vet'ion/Strategies", "hs": "Vet'ion", "cat": "Wilderness", "tier": "LATE", "loc": "Vet'ion's Rest (Wilderness Lv 35)", "members": True, "solo": True, "group": True, "slayer": 0, "order": 42},
    {"id": "venenatis", "name": "Venenatis", "wiki": "Venenatis", "strat": "Venenatis/Strategies", "hs": "Venenatis", "cat": "Wilderness", "tier": "LATE", "loc": "Silk Chasm (Wilderness Lv 30)", "members": True, "solo": True, "group": True, "slayer": 0, "order": 43},
    {"id": "callisto", "name": "Callisto", "wiki": "Callisto", "strat": "Callisto/Strategies", "hs": "Callisto", "cat": "Wilderness", "tier": "LATE", "loc": "Callisto's Den (Wilderness Lv 40)", "members": True, "solo": True, "group": True, "slayer": 0, "order": 44},
    {"id": "kraken", "name": "Kraken", "wiki": "Kraken", "strat": "Kraken/Strategies", "hs": "Kraken", "cat": "Slayer", "tier": "LATE", "loc": "Kraken Cove", "members": True, "solo": True, "group": False, "slayer": 87, "order": 45},
    {"id": "abyssal_sire", "name": "Abyssal Sire", "wiki": "Abyssal Sire", "strat": "Abyssal Sire/Strategies", "hs": "Abyssal Sire", "cat": "Slayer", "tier": "LATE", "loc": "Abyssal Nexus", "members": True, "solo": True, "group": False, "slayer": 85, "order": 46},
    {"id": "cerberus", "name": "Cerberus", "wiki": "Cerberus", "strat": "Cerberus/Strategies", "hs": "Cerberus", "cat": "Slayer", "tier": "LATE", "loc": "Cerberus' Lair", "members": True, "solo": True, "group": False, "slayer": 91, "order": 47},
    {"id": "thermy", "name": "Thermonuclear Smoke Devil", "wiki": "Thermonuclear smoke devil", "strat": "Thermonuclear smoke devil/Strategies", "hs": "Thermonuclear Smoke Devil", "cat": "Slayer", "tier": "LATE", "loc": "Smoke Devil Dungeon", "members": True, "solo": True, "group": False, "slayer": 93, "order": 48},
    {"id": "gauntlet", "name": "The Gauntlet", "wiki": "Crystalline Hunllef", "strat": "The Gauntlet/Strategies", "hs": "The Gauntlet", "cat": "Minigame", "tier": "LATE", "loc": "Prifddinas", "members": True, "solo": True, "group": False, "slayer": 0, "order": 49, "extra_quests": ["Song of the Elves"]},
    {"id": "mad_angel", "name": "Mad Angel", "wiki": "Mad Angel", "strat": "Mad Angel/Strategies", "hs": "Mad Angel", "cat": "Instanced", "tier": "LATE", "loc": "Ardeaglais", "members": True, "solo": True, "group": False, "slayer": 0, "order": 50, "extra_quests": ["Fallen From Grace"]},
    {"id": "maggot_king", "name": "Maggot King", "wiki": "Maggot King", "strat": "Maggot King/Strategies", "hs": "Maggot King", "cat": "Instanced", "tier": "LATE", "loc": "Vampyrium", "members": True, "solo": True, "group": False, "slayer": 0, "order": 51, "extra_quests": ["The Blood Moon Rises"]},

    # --- Endgame ---
    {"id": "alchemical_hydra", "name": "Alchemical Hydra", "wiki": "Alchemical Hydra", "strat": "Alchemical Hydra/Strategies", "hs": "Alchemical Hydra", "cat": "Slayer", "tier": "ENDGAME", "loc": "Karuulm Slayer Dungeon", "members": True, "solo": True, "group": False, "slayer": 95, "order": 52},
    {"id": "araxxor", "name": "Araxxor", "wiki": "Araxxor", "strat": "Araxxor/Strategies", "hs": "Araxxor", "cat": "Slayer", "tier": "ENDGAME", "loc": "Morytania Spider Cave", "members": True, "solo": True, "group": False, "slayer": 92, "order": 53, "extra_quests": ["Priest in Peril"]},
    {"id": "corrupted_gauntlet", "name": "Corrupted Gauntlet", "wiki": "Corrupted Hunllef", "strat": "Corrupted Gauntlet/Strategies", "hs": "The Corrupted Gauntlet", "cat": "Minigame", "tier": "ENDGAME", "loc": "Prifddinas", "members": True, "solo": True, "group": False, "slayer": 0, "order": 54, "extra_quests": ["Song of the Elves"]},
    {"id": "duke_sucellus", "name": "Duke Sucellus", "wiki": "Duke Sucellus", "strat": "Duke Sucellus/Strategies", "hs": "Duke Sucellus", "cat": "Forgotten Four", "tier": "ENDGAME", "loc": "Ghorrock Dungeon", "members": True, "solo": True, "group": False, "slayer": 0, "order": 55, "extra_quests": ["Desert Treasure II - The Fallen Empire"]},
    {"id": "vardorvis", "name": "Vardorvis", "wiki": "Vardorvis", "strat": "Vardorvis/Strategies", "hs": "Vardorvis", "cat": "Forgotten Four", "tier": "ENDGAME", "loc": "The Stranglewood", "members": True, "solo": True, "group": False, "slayer": 0, "order": 56, "extra_quests": ["Desert Treasure II - The Fallen Empire"]},
    {"id": "leviathan", "name": "The Leviathan", "wiki": "The Leviathan", "strat": "The Leviathan/Strategies", "hs": "The Leviathan", "cat": "Forgotten Four", "tier": "ENDGAME", "loc": "The Scar", "members": True, "solo": True, "group": False, "slayer": 0, "order": 57, "extra_quests": ["Desert Treasure II - The Fallen Empire"]},
    {"id": "whisperer", "name": "The Whisperer", "wiki": "The Whisperer", "strat": "The Whisperer/Strategies", "hs": "The Whisperer", "cat": "Forgotten Four", "tier": "ENDGAME", "loc": "Lassar Undercity", "members": True, "solo": True, "group": False, "slayer": 0, "order": 58, "extra_quests": ["Desert Treasure II - The Fallen Empire"]},
    {"id": "toa", "name": "Tombs of Amascut", "wiki": "Tumeken's Warden", "strat": "Tombs of Amascut/Strategies", "hs": "Tombs of Amascut", "cat": "Raid", "tier": "ENDGAME", "loc": "Necropolis, Kharidian Desert", "members": True, "solo": True, "group": True, "slayer": 0, "order": 59, "extra_quests": ["Beneath Cursed Sands"]},
    {"id": "cox", "name": "Chambers of Xeric", "wiki": "Great Olm", "strat": "Chambers of Xeric/Strategies", "hs": "Chambers of Xeric", "cat": "Raid", "tier": "ENDGAME", "loc": "Mount Quidamortem", "members": True, "solo": True, "group": True, "slayer": 0, "order": 60},
    {"id": "corp", "name": "Corporeal Beast", "wiki": "Corporeal Beast", "strat": "Corporeal Beast/Strategies", "hs": "Corporeal Beast", "cat": "World", "tier": "ENDGAME", "loc": "Corporeal Beast Lair", "members": True, "solo": True, "group": True, "slayer": 0, "order": 61},
    {"id": "nightmare", "name": "The Nightmare", "wiki": "The Nightmare", "strat": "The Nightmare/Strategies", "hs": "Nightmare", "cat": "Instanced", "tier": "ENDGAME", "loc": "Sisterhood Sanctuary", "members": True, "solo": True, "group": True, "slayer": 0, "order": 62, "extra_quests": ["Priest in Peril"]},
    {"id": "nex", "name": "Nex", "wiki": "Nex", "strat": "Nex/Strategies", "hs": "Nex", "cat": "World", "tier": "ENDGAME", "loc": "Ancient Prison (GWD)", "members": True, "solo": False, "group": True, "slayer": 0, "order": 63, "extra_quests": ["Desert Treasure I", "Troll Stronghold"]},
    {"id": "doom_of_mokhaiotl", "name": "Doom of Mokhaiotl", "wiki": "Doom of Mokhaiotl", "strat": "Doom of Mokhaiotl/Strategies", "hs": "Doom of Mokhaiotl", "cat": "Instanced", "tier": "ENDGAME", "loc": "Ruins of Mokhaiotl", "members": True, "solo": True, "group": False, "slayer": 0, "order": 64, "extra_quests": ["The Final Dawn"]},
    {"id": "fractured_archive", "name": "The Fractured Archive", "wiki": "Archive Guardian", "strat": "The Fractured Archive/Strategies", "hs": "The Fractured Archive", "cat": "Raid", "tier": "ENDGAME", "loc": "Fractured Archive", "members": True, "solo": True, "group": True, "slayer": 0, "order": 65},

    # --- Master / Pinnacle ---
    {"id": "tob", "name": "Theatre of Blood", "wiki": "Verzik Vitur", "strat": "Theatre of Blood/Strategies", "hs": "Theatre of Blood", "cat": "Raid", "tier": "MASTER", "loc": "Ver Sinhaza, Morytania", "members": True, "solo": False, "group": True, "slayer": 0, "order": 66, "extra_quests": ["Priest in Peril"]},
    {"id": "phosani", "name": "Phosani's Nightmare", "wiki": "Phosani's Nightmare", "strat": "Phosani's Nightmare/Strategies", "hs": "Phosani's Nightmare", "cat": "Instanced", "tier": "MASTER", "loc": "Sisterhood Sanctuary", "members": True, "solo": True, "group": False, "slayer": 0, "order": 67, "extra_quests": ["Priest in Peril"]},
    {"id": "yama", "name": "Yama", "wiki": "Yama", "strat": "Yama/Strategies", "hs": "Yama", "cat": "Instanced", "tier": "MASTER", "loc": "Chasm of Fire", "members": True, "solo": True, "group": True, "slayer": 0, "order": 68, "extra_quests": ["A Kingdom Divided"]},
    {"id": "colosseum", "name": "Sol Heredit (Colosseum)", "wiki": "Sol Heredit", "strat": "Fortis Colosseum/Strategies", "hs": "Sol Heredit", "cat": "Minigame", "tier": "MASTER", "loc": "Fortis Colosseum", "members": True, "solo": True, "group": False, "slayer": 0, "order": 69, "extra_quests": ["Children of the Sun"]},
    {"id": "inferno", "name": "TzKal-Zuk (Inferno)", "wiki": "TzKal-Zuk", "strat": "Inferno/Strategies", "hs": "TzKal-Zuk", "cat": "Minigame", "tier": "MASTER", "loc": "Mor Ul Rek", "members": True, "solo": True, "group": False, "slayer": 0, "order": 70},
]

# Known untradeable/special aliases -> canonical item name + GE lookup hint
ITEM_ALIASES: dict[str, str] = {
    "blessed coif": "Ancient coif",
    "blessed body": "Ancient d'hide body",
    "blessed d'hide body": "Ancient d'hide body",
    "blessed chaps": "Ancient chaps",
    "blessed d'hide chaps": "Ancient chaps",
    "blessed boots": "Ancient d'hide boots",
    "blessed d'hide boots": "Ancient d'hide boots",
    "blessed vambraces": "Ancient bracers",
    "blessed d'hide vambraces": "Ancient bracers",
    "barrows tank top": "Torag's platebody",
    "barrows tank legs": "Verac's plateskirt",
    "barrows melee body": "Torag's platebody",
    "barrows melee legs": "Verac's plateskirt",
    "barrows gloves": "Barrows gloves",
    "barrows body": "Torag's platebody",
    "barrows legs": "Verac's plateskirt",
    "barrows helm": "Verac's helm",
    "barrows chestplate": "Torag's platebody",
    "barrows platebody": "Torag's platebody",
    "barrows platelegs": "Verac's plateskirt",
    "barrows top": "Torag's platebody",
    "barrows": "Torag's platebody",
    "barrows equipment": "Torag's platebody",
    "god vestment cloaks": "Saradomin cloak",
    "vestment cloak": "Saradomin cloak",
    "god cloak": "Saradomin cloak",
    "god blessing": "Unholy blessing",
    "blessing": "Holy blessing",
    "holy blessing": "Holy blessing",
    "arrows": "Amethyst arrow",
    "ardougne cloak": "Ardougne cloak 4",
    "explorer's ring": "Explorer's ring 4",
    "dragonhide shield": "Black d'hide shield",
    "cape of legends": "Cape of legends",
    "goblin paint cannon": "Ham joint",
    "god d'hide body": "Ancient d'hide body",
    "god d'hide chaps": "Ancient chaps",
    "god d'hide boots": "Ancient d'hide boots",
    "god d'hide coif": "Ancient coif",
    "god d'hide shield": "Ancient d'hide shield",
    "imbued god cape": "Imbued Saradomin cape",
    "god cape": "Saradomin cape",
    "mixed hide": "Mixed hide top",
    "mystic robe": "Mystic robe top",
    "team cape": "Team-7 cape",
    "cape of accomplishment": "Strength cape(t)",
    "salve amulet(ei)": "Salve amulet(ei)",
    "salve amulet (ei)": "Salve amulet(ei)",
    "salve amulet(e)": "Salve amulet(e)",
    "slayer helmet (i)": "Slayer helmet (i)",
    "slayer helmet": "Slayer helmet",
    "black mask (i)": "Black mask (i)",
    "dragon defender": "Dragon defender",
    "avernic defender": "Avernic defender",
    "crystal bow": "Crystal bow",
    "bow of faerdhinen": "Bow of faerdhinen (c)",
    "crystal helm": "Crystal helm",
    "crystal body": "Crystal body",
    "crystal legs": "Crystal legs",
    "void melee helm": "Void melee helm",
    "void ranger helm": "Void ranger helm",
    "void mage helm": "Void mage helm",
    "elite void top": "Elite void top",
    "elite void robe": "Elite void robe",
    "void knight top": "Void knight top",
    "void knight robe": "Void knight robe",
    "void knight gloves": "Void knight gloves",
    "fire cape": "Fire cape",
    "infernal cape": "Infernal cape",
    "dizana's quiver": "Dizana's quiver",
    "ava's assembler": "Ava's assembler",
    "ava's accumulator": "Ava's accumulator",
    "ava's attractor": "Ava's attractor",
    "fighter torso": "Fighter torso",
    "rada's blessing 4": "Rada's blessing 4",
    "rada's blessing 3": "Rada's blessing 3",
    "rada's blessing 2": "Rada's blessing 2",
    "rada's blessing": "Rada's blessing 4",
    "dragon boots": "Dragon boots",
    "abyssal tentacle": "Abyssal tentacle",
    "arclight": "Arclight",
    "emberlight": "Emberlight",
    "scorching bow": "Scorching bow",
    "purging staff": "Purging staff",
    "tumeken's shadow": "Tumeken's shadow (uncharged)",
    "twisted bow": "Twisted bow",
    "scythe of vitur": "Scythe of vitur (uncharged)",
    "sanguinesti staff": "Sanguinesti staff (uncharged)",
    "toxic blowpipe": "Toxic blowpipe (empty)",
    "trident of the swamp": "Uncharged toxic trident",
    "trident of the seas": "Uncharged trident",
    "ghrazi rapier": "Ghrazi rapier",
    "blade of saeldor": "Blade of saeldor (inactive)",
    "osmumten's fang": "Osmumten's fang",
    "warped sceptre": "Warped sceptre (uncharged)",
    "bloodbark": "Bloodbark body",
    "rune armour": "Rune platebody",
    "adamant dart": "Adamant dart",
    "amethyst dart": "Amethyst dart",
    "dragon dart": "Dragon dart",
    "ruby bolts (e)": "Ruby bolts (e)",
    "ruby dragon bolts (e)": "Ruby dragon bolts (e)",
    "diamond bolts (e)": "Diamond bolts (e)",
    "diamond dragon bolts (e)": "Diamond dragon bolts (e)",
    "berserker ring (i)": "Berserker ring (i)",
    "archers ring (i)": "Archers ring (i)",
    "seers ring (i)": "Seers ring (i)",
    "suffering (i)": "Ring of suffering (i)",
    "ring of suffering (i)": "Ring of suffering (i)",
    "ring of suffering (ri)": "Ring of suffering (i)",
    "venator ring": "Venator ring",
    "ultor ring": "Ultor ring",
    "magus ring": "Magus ring",
    "bellator ring": "Bellator ring",
    "lightbearer": "Lightbearer",
    "neitiznot faceguard": "Neitiznot faceguard",
    "helm of neitiznot": "Helm of Neitiznot",
    "ferocious gloves": "Ferocious gloves",
    "tormented bracelet": "Tormented bracelet",
    "zaryte vambraces": "Zaryte vambraces",
    "dragonfire ward": "Dragonfire ward",
    "dragonfire shield": "Dragonfire shield",
    "anti-dragon shield": "Anti-dragon shield",
    "arcane spirit shield": "Arcane spirit shield",
    "elidinis' ward (f)": "Elidinis' ward (f)",
    "elidinis' ward": "Elidinis' ward",
    "spectral spirit shield": "Spectral spirit shield",
    "elysian spirit shield": "Elysian spirit shield",
    "bandos chestplate": "Bandos chestplate",
    "bandos tassets": "Bandos tassets",
    "torva full helm": "Torva full helm",
    "torva platebody": "Torva platebody",
    "torva platelegs": "Torva platelegs",
    "masori mask (f)": "Masori mask (f)",
    "masori body (f)": "Masori body (f)",
    "masori chaps (f)": "Masori chaps (f)",
    "masori mask": "Masori mask",
    "masori body": "Masori body",
    "masori chaps": "Masori chaps",
    "ancestral hat": "Ancestral hat",
    "ancestral robe top": "Ancestral robe top",
    "ancestral robe bottom": "Ancestral robe bottom",
    "virtus mask": "Virtus mask",
    "virtus robe top": "Virtus robe top",
    "virtus robe bottom": "Virtus robe bottom",
    "inquisitor's great helm": "Inquisitor's great helm",
    "inquisitor's hauberk": "Inquisitor's hauberk",
    "inquisitor's plateskirt": "Inquisitor's plateskirt",
    "inquisitor's mace": "Inquisitor's mace",
    "justiciar faceguard": "Justiciar faceguard",
    "justiciar chestguard": "Justiciar chestguard",
    "justiciar legguards": "Justiciar legguards",
    "armadyl helmet": "Armadyl helmet",
    "armadyl chestplate": "Armadyl chestplate",
    "armadyl chainskirt": "Armadyl chainskirt",
    "blood moon helm": "Blood moon helm",
    "blood moon chestplate": "Blood moon chestplate",
    "blood moon tassets": "Blood moon tassets",
    "eclipse moon helm": "Eclipse moon helm",
    "eclipse moon chestplate": "Eclipse moon chestplate",
    "eclipse moon tassets": "Eclipse moon tassets",
    "blue moon helm": "Blue moon helm",
    "blue moon chestplate": "Blue moon chestplate",
    "blue moon tassets": "Blue moon tassets",
    "oathplate helm": "Oathplate helm",
    "oathplate chest": "Oathplate chest",
    "oathplate legs": "Oathplate legs",
    "amulet of rancour": "Amulet of rancour",
    "amulet of torture": "Amulet of torture",
    "amulet of anguish": "Necklace of anguish",
    "necklace of anguish": "Necklace of anguish",
    "occult necklace": "Occult necklace",
    "amulet of blood fury": "Amulet of blood fury",
    "amulet of fury": "Amulet of fury",
    "amulet of glory": "Amulet of glory(6)",
    "primordial boots": "Primordial boots",
    "pegasian boots": "Pegasian boots",
    "eternal boots": "Eternal boots",
    "avernic treads": "Avernic treads",
    "dragon claws": "Dragon claws",
    "burning claws": "Burning claws",
    "voidwaker": "Voidwaker",
    "bandos godsword": "Bandos godsword",
    "dragon warhammer": "Dragon warhammer",
    "elder maul": "Elder maul",
    "saradomin godsword": "Saradomin godsword",
    "zaryte crossbow": "Zaryte crossbow",
    "dragon hunter crossbow": "Dragon hunter crossbow",
    "dragon hunter lance": "Dragon hunter lance",
    "soulreaper axe": "Soulreaper axe",
    "noxious halberd": "Noxious halberd",
    "zombie axe": "Zombie axe",
    "bone mace": "Bone mace",
    "bone shortbow": "Bone shortbow",
    "bone staff": "Bone staff",
    "dragon scimitar": "Dragon scimitar",
    "rune scimitar": "Rune scimitar",
    "iban's staff": "Iban's staff",
    "iban's staff (u)": "Iban's staff (u)",
    "slayer's staff": "Slayer's staff",
    "ring of shadows": "Ring of shadows",
    "berserker ring": "Berserker ring",
    "ring of the gods (i)": "Ring of the gods (i)",
    "ring of recoil": "Ring of recoil",
    "serpentine helm": "Serpentine helm (uncharged)",
    "twinflame staff": "Twinflame staff",
    "eye of ayak": "Eye of ayak (uncharged)",
    "zorya's tome": "Zorya's tome",
    "avernic treads (max)": "Avernic treads (max)",
    "avernic treads": "Avernic treads",
    "confliction gauntlets": "Confliction gauntlets",
    "necklace of rupture": "Necklace of rupture",
    "necklace of fangs": "Necklace of fangs",
    "elemental amulet": "Elemental amulet",
    "ring of suffering (ri)": "Ring of suffering (i)",
    "harm": "Harmonised nightmare staff",
    "harmonised nightmare staff": "Harmonised nightmare staff",
    "ascension crossbows": "Ascension crossbows",
    "rosewood blowpipe": "Rosewood blowpipe",
    "seeking dragon arrow": "Seeking dragon arrow",
    "seeking amethyst arrow": "Seeking amethyst arrow",
    "diamond ascension bolts (e)": "Diamond ascension bolts (e)",
    "blade of saeldor (c)": "Blade of saeldor (inactive)",
    "belle's folly": "Belle's folly",
    "arkan blade": "Arkan blade",
    "crimson kisten": "Crimson kisten",
    "obligator": "Obligator",
    "hallowfell": "Hallowfell",
    "colossal blade": "Colossal blade",
    "dual macuahuitl": "Dual macuahuitl",
    "glacial temotli": "Glacial temotli",
    "earthbound tecpatl": "Earthbound tecpatl",
    "sulphur blades": "Sulphur blades",
    "twinflame staff": "Twinflame staff",
    "sunfire fanatic helm": "Sunfire fanatic helm",
    "sunfire fanatic cuirass": "Sunfire fanatic cuirass",
    "sunfire fanatic chausses": "Sunfire fanatic chausses",
    "keris partisan of breaching": "Keris partisan of breaching",
    "keris partisan of the sun": "Keris partisan of the sun",
    "keris partisan": "Keris partisan",
}

# Imbued / upgraded / untradeable items whose base GE price should be mapped cleanly
PRICE_FALLBACK_MAP: dict[str, str] = {
    "berserker ring (i)": "Berserker ring",
    "archers ring (i)": "Archers ring",
    "seers ring (i)": "Seers ring",
    "warrior ring (i)": "Warrior ring",
    "tyrannical ring (i)": "Tyrannical ring",
    "treasonous ring (i)": "Treasonous ring",
    "ring of the gods (i)": "Ring of the gods",
    "ring of suffering (i)": "Ring of suffering",
    "ring of suffering (ri)": "Ring of suffering",
    "black mask (i)": "Black mask (10)",
    "black mask": "Black mask (10)",
    "avernic defender": "Avernic defender hilt",
    "amulet of glory": "Amulet of glory(6)",
    "serpentine helm": "Serpentine helm (uncharged)",
    "toxic blowpipe": "Toxic blowpipe (empty)",
    "tumeken's shadow": "Tumeken's shadow (uncharged)",
    "scythe of vitur": "Scythe of vitur (uncharged)",
    "sanguinesti staff": "Sanguinesti staff (uncharged)",
    "trident of the swamp": "Uncharged toxic trident",
    "trident of the seas": "Uncharged trident",
    "warped sceptre": "Warped sceptre (uncharged)",
    "blade of saeldor": "Blade of saeldor (inactive)",
    "bow of faerdhinen": "Enhanced crystal weapon seed",
    "bow of faerdhinen (c)": "Enhanced crystal weapon seed",
    "crystal helm": "Crystal armour seed",
    "crystal body": "Crystal armour seed",
    "crystal legs": "Crystal armour seed",
    "neitiznot faceguard": "Basilisk jaw",
    "dragon hunter wand": "Dragon hunter wand",
    "emberlight": "Tormented synapse",
    "scorching bow": "Tormented synapse",
    "purging staff": "Tormented synapse",
    "arclight": "Arclight",
    "elidinis' ward (f)": "Elidinis' ward",
    "blessed spirit shield": "Blessed spirit shield",
    "tome of fire": "Tome of fire (empty)",
    "tome of water": "Tome of water (empty)",
    "tome of earth": "Tome of earth (empty)",
    "eye of ayak": "Eye of ayak (uncharged)",
    "amulet of blood fury": "Blood shard",
    "avernic treads (max)": "Avernic treads",
    "harmonised nightmare staff": "Harmonised orb",
    "eldritch nightmare staff": "Eldritch orb",
    "volatile nightmare staff": "Volatile orb",
    "noxious halberd": "Noxious halberd",
    "soulreaper axe": "Soulreaper axe",
    "tumeken's shadow (uncharged)": "Tumeken's shadow (uncharged)",
    "scythe of vitur (uncharged)": "Scythe of vitur (uncharged)",
    "sanguinesti staff (uncharged)": "Sanguinesti staff (uncharged)",
    "toxic blowpipe (empty)": "Toxic blowpipe (empty)",
    "uncharged toxic trident": "Uncharged toxic trident",
    "uncharged trident": "Uncharged trident",
    "warped sceptre (uncharged)": "Warped sceptre (uncharged)",
    "blade of saeldor (inactive)": "Blade of saeldor (inactive)",
    "venator bow": "Venator bow (uncharged)",
    "webweaver bow": "Webweaver bow (uncharged)",
    "ursine chainmace": "Ursine chainmace (uncharged)",
    "accursed sceptre": "Accursed sceptre (uncharged)",
    "craw's bow": "Craw's bow (u)",
    "viggora's chainmace": "Viggora's chainmace (u)",
    "thammaron's sceptre": "Thammaron's sceptre (u)",
    "bryophyta's staff": "Bryophyta's staff (uncharged)",
    "book of the dead": "Book of the dead",
}

UNTRADEABLE_HINTS = {
    "fire cape", "infernal cape", "dizana's quiver", "ava's assembler",
    "ava's accumulator", "ava's attractor", "imbued saradomin cape",
    "imbued zamorak cape", "imbued guthix cape", "imbued god cape",
    "saradomin cape", "zamorak cape", "guthix cape", "max cape",
    "salve amulet(ei)", "salve amulet (ei)", "salve amulet(e)", "salve amulet",
    "slayer helmet (i)", "slayer helmet", "barrows gloves", "rune gloves",
    "adamant gloves", "mithril gloves", "fighter torso", "dragon defender",
    "rune defender", "avernic defender", "rada's blessing", "rada's blessing 2",
    "rada's blessing 3", "rada's blessing 4", "void melee helm",
    "void ranger helm", "void mage helm", "void knight top", "void knight robe",
    "void knight gloves", "elite void top", "elite void robe",
    "crystal bow", "crystal shield", "arclight", "emberlight",
    "iban's staff", "iban's staff (u)", "book of the dead", "god book",
    "book of law", "book of darkness", "unholy book", "bone mace",
    "bone shortbow", "bone staff", "ring of shadows", "holy wrench",
    "mage's book", "guthix blessing", "ranging cape", "defence cape",
    "strength cape", "attack cape", "magic cape", "hitpoints cape",
    "prayer cape", "quest point cape", "mythical cape", "ardougne cloak 4",
    "ardougne cloak 3", "ardougne cloak 2", "ardougne cloak 1",
    "explorer's ring 4", "kandarin headgear 4", "fremennik sea boots 4",
    "varrock armour 4", "western banner 4", "ghommal's hilt 4",
    "ghommal's hilt 5", "ghommal's hilt 6", "keris partisan of breaching",
    "keris partisan of the sun", "keris partisan", "darklight", "silverlight",
}

# Known iconic gear level requirements fallback (used ONLY if wiki parser finds nothing)
KNOWN_ITEM_REQS: dict[str, dict[str, int]] = {
    "torva full helm": {"Defence": 80}, "torva platebody": {"Defence": 80}, "torva platelegs": {"Defence": 80},
    "oathplate helm": {"Defence": 78}, "oathplate chest": {"Defence": 78}, "oathplate legs": {"Defence": 78},
    "justiciar faceguard": {"Defence": 75}, "justiciar chestguard": {"Defence": 75}, "justiciar legguards": {"Defence": 75},
    "bandos chestplate": {"Defence": 65}, "bandos tassets": {"Defence": 65},
    "masori mask (f)": {"Defence": 80, "Ranged": 80}, "masori body (f)": {"Defence": 80, "Ranged": 80}, "masori chaps (f)": {"Defence": 80, "Ranged": 80},
    "masori mask": {"Defence": 30, "Ranged": 80}, "masori body": {"Defence": 30, "Ranged": 80}, "masori chaps": {"Defence": 30, "Ranged": 80},
    "armadyl helmet": {"Defence": 70, "Ranged": 70}, "armadyl chestplate": {"Defence": 70, "Ranged": 70}, "armadyl chainskirt": {"Defence": 70, "Ranged": 70},
    "ancestral hat": {"Magic": 75, "Defence": 65}, "ancestral robe top": {"Magic": 75, "Defence": 65}, "ancestral robe bottom": {"Magic": 75, "Defence": 65},
    "virtus mask": {"Magic": 78, "Defence": 75}, "virtus robe top": {"Magic": 78, "Defence": 75}, "virtus robe bottom": {"Magic": 78, "Defence": 75},
    "crystal helm": {"Defence": 70, "Agility": 50}, "crystal body": {"Defence": 70, "Agility": 50}, "crystal legs": {"Defence": 70, "Agility": 50},
    "bow of faerdhinen": {"Ranged": 80}, "bow of faerdhinen (c)": {"Ranged": 80},
    "blade of saeldor": {"Attack": 80}, "blade of saeldor (inactive)": {"Attack": 80},
    "twisted bow": {"Ranged": 85},
    "tumeken's shadow": {"Magic": 85}, "tumeken's shadow (uncharged)": {"Magic": 85},
    "scythe of vitur": {"Attack": 80, "Strength": 90}, "scythe of vitur (uncharged)": {"Attack": 80, "Strength": 90},
    "osmumten's fang": {"Attack": 82},
    "ghrazi rapier": {"Attack": 80},
    "inquisitor's mace": {"Attack": 80},
    "inquisitor's great helm": {"Defence": 30, "Strength": 70}, "inquisitor's hauberk": {"Defence": 30, "Strength": 70}, "inquisitor's plateskirt": {"Defence": 30, "Strength": 70},
    "soulreaper axe": {"Attack": 80, "Strength": 80},
    "noxious halberd": {"Attack": 80},
    "emberlight": {"Attack": 75}, "arclight": {"Attack": 75},
    "scorching bow": {"Ranged": 77},
    "purging staff": {"Magic": 77},
    "dragon hunter lance": {"Attack": 78},
    "dragon hunter crossbow": {"Ranged": 70},
    "zaryte crossbow": {"Ranged": 80},
    "armadyl crossbow": {"Ranged": 70},
    "dragon crossbow": {"Ranged": 64},
    "rune crossbow": {"Ranged": 61},
    "toxic blowpipe": {"Ranged": 75}, "toxic blowpipe (empty)": {"Ranged": 75},
    "trident of the swamp": {"Magic": 78}, "uncharged toxic trident": {"Magic": 78},
    "trident of the seas": {"Magic": 75}, "uncharged trident": {"Magic": 75},
    "sanguinesti staff": {"Magic": 82}, "sanguinesti staff (uncharged)": {"Magic": 82},
    "warped sceptre": {"Magic": 62},
    "eye of ayak": {"Magic": 80},
    "abyssal tentacle": {"Attack": 75},
    "abyssal whip": {"Attack": 70},
    "zombie axe": {"Attack": 65},
    "sarachnis cudgel": {"Attack": 65},
    "dragon scimitar": {"Attack": 60},
    "dragon dagger(p++)": {"Attack": 60},
    "dragon claws": {"Attack": 60},
    "burning claws": {"Attack": 60},
    "voidwaker": {"Attack": 75},
    "bandos godsword": {"Attack": 75},
    "saradomin godsword": {"Attack": 75},
    "armadyl godsword": {"Attack": 75},
    "dragon warhammer": {"Attack": 60},
    "elder maul": {"Attack": 75, "Strength": 75},
    "avernic defender": {"Attack": 70, "Defence": 70},
    "dragon defender": {"Attack": 60, "Defence": 60},
    "rune defender": {"Attack": 40, "Defence": 40},
    "dragonfire shield": {"Defence": 75},
    "dragonfire ward": {"Defence": 70, "Ranged": 75},
    "elidinis' ward (f)": {"Magic": 80, "Defence": 80, "Prayer": 80},
    "elidinis' ward": {"Magic": 80, "Defence": 80},
    "arcane spirit shield": {"Defence": 75, "Magic": 65, "Prayer": 70},
    "spectral spirit shield": {"Defence": 75, "Magic": 65, "Prayer": 70},
    "elysian spirit shield": {"Defence": 75, "Prayer": 75},
    "serpentine helm": {"Defence": 75}, "serpentine helm (uncharged)": {"Defence": 75},
    "neitiznot faceguard": {"Defence": 70},
    "helm of neitiznot": {"Defence": 55},
    "berserker helm": {"Defence": 45},
    "archer helm": {"Defence": 45},
    "fighter torso": {"Defence": 40},
    "barrows gloves": {"Defence": 41},
    "ferocious gloves": {"Attack": 80, "Defence": 80},
    "tormented bracelet": {"Hitpoints": 75},
    "zaryte vambraces": {"Ranged": 80, "Defence": 45},
    "amulet of rancour": {"Hitpoints": 75},
    "amulet of torture": {"Hitpoints": 75},
    "necklace of anguish": {"Hitpoints": 75},
    "occult necklace": {"Magic": 70},
    "amulet of blood fury": {"Hitpoints": 75},
    "primordial boots": {"Strength": 75, "Defence": 75},
    "pegasian boots": {"Ranged": 75, "Defence": 75},
    "eternal boots": {"Magic": 75, "Defence": 75},
    "avernic treads": {"Defence": 75, "Ranged": 75, "Magic": 75, "Strength": 75},
    "dragon boots": {"Defence": 60},
    "blood moon helm": {"Defence": 50, "Strength": 75}, "blood moon chestplate": {"Defence": 50, "Strength": 75}, "blood moon tassets": {"Defence": 50, "Strength": 75},
    "eclipse moon helm": {"Defence": 50, "Ranged": 75}, "eclipse moon chestplate": {"Defence": 50, "Ranged": 75}, "eclipse moon tassets": {"Defence": 50, "Ranged": 75},
    "blue moon helm": {"Defence": 50, "Magic": 75}, "blue moon chestplate": {"Defence": 50, "Magic": 75}, "blue moon tassets": {"Defence": 50, "Magic": 75},
    "ahrim's hood": {"Defence": 70, "Magic": 70}, "ahrim's robetop": {"Defence": 70, "Magic": 70}, "ahrim's robeskirt": {"Defence": 70, "Magic": 70},
    "karil's coif": {"Defence": 70, "Ranged": 70}, "karil's leathertop": {"Defence": 70, "Ranged": 70}, "karil's leatherskirt": {"Defence": 70, "Ranged": 70},
    "torag's platebody": {"Defence": 70}, "verac's plateskirt": {"Defence": 70}, "verac's helm": {"Defence": 70}, "guthan's helm": {"Defence": 70},
    "void melee helm": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "void ranger helm": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "void mage helm": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "elite void top": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "elite void robe": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "void knight top": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "void knight robe": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "void knight gloves": {"Attack": 42, "Strength": 42, "Defence": 42, "Hitpoints": 42, "Ranged": 42, "Magic": 42, "Prayer": 22},
    "ancient coif": {"Defence": 40, "Ranged": 70}, "ancient d'hide body": {"Defence": 40, "Ranged": 70}, "ancient chaps": {"Ranged": 70}, "ancient d'hide boots": {"Defence": 40, "Ranged": 70}, "ancient bracers": {"Ranged": 70},
    "black d'hide body": {"Defence": 40, "Ranged": 70}, "black d'hide chaps": {"Ranged": 70},
    "mystic hat": {"Defence": 20, "Magic": 40}, "mystic robe top": {"Defence": 20, "Magic": 40}, "mystic robe bottom": {"Defence": 20, "Magic": 40},
    "rune platebody": {"Defence": 40}, "rune plateskirt": {"Defence": 40}, "rune platelegs": {"Defence": 40}, "rune full helm": {"Defence": 40}, "rune scimitar": {"Attack": 40}, "rune boots": {"Defence": 40},
    "proselyte hauberk": {"Defence": 30, "Prayer": 20}, "proselyte cuisse": {"Defence": 30, "Prayer": 20},
    "dragon platelegs": {"Defence": 60}, "dragon plateskirt": {"Defence": 60},
    "imbued saradomin cape": {"Magic": 75}, "saradomin cape": {"Magic": 60},
    "slayer helmet (i)": {"Defence": 10, "Slayer": 1}, "slayer helmet": {"Defence": 10, "Slayer": 1},
    "ghostly robes": {"Magic": 1},
    "bone mace": {"Attack": 50}, "bone shortbow": {"Ranged": 50}, "bone staff": {"Magic": 50},
    "avernic treads": {"Defence": 75, "Ranged": 75, "Magic": 75, "Strength": 75},
    "avernic treads (max)": {"Defence": 75, "Ranged": 75, "Magic": 75, "Strength": 75},
    "confliction gauntlets": {"Magic": 75, "Hitpoints": 75},
    "necklace of rupture": {"Hitpoints": 75},
    "necklace of fangs": {"Hitpoints": 75},
    "zorya's tome": {"Magic": 75},
    "eye of ayak (uncharged)": {"Magic": 80},
    "ascension crossbows": {"Ranged": 80},
    "rosewood blowpipe": {"Ranged": 70},
    "harmonised nightmare staff": {"Magic": 75, "Hitpoints": 50},
    "nightmare staff": {"Magic": 65, "Hitpoints": 50},
    "dual macuahuitl": {"Attack": 70, "Strength": 75},
    "glacial temotli": {"Attack": 55, "Strength": 55},
    "sulphur blades": {"Attack": 55},
    "colossal blade": {"Attack": 60},
    "arkan blade": {"Attack": 55},
    "twinflame staff": {"Magic": 60},
    "sunfire fanatic helm": {"Defence": 60, "Prayer": 70},
    "sunfire fanatic cuirass": {"Defence": 60, "Prayer": 70},
    "sunfire fanatic chausses": {"Defence": 60, "Prayer": 70},
    "dagon'hai robe top": {"Magic": 70, "Defence": 40},
    "dagon'hai robe bottom": {"Magic": 70, "Defence": 40},
    "eclipse atlatl": {"Ranged": 75},
    "hunter's sunlight crossbow": {"Ranged": 66},
    "venator bow": {"Ranged": 80}, "venator bow (uncharged)": {"Ranged": 80},
    "webweaver bow": {"Ranged": 70}, "webweaver bow (uncharged)": {"Ranged": 70},
    "ursine chainmace": {"Attack": 70}, "ursine chainmace (uncharged)": {"Attack": 70},
    "accursed sceptre": {"Magic": 70}, "accursed sceptre (uncharged)": {"Magic": 70},
}

# Ignore non-quest wikilinks inside == Requirements ==
NON_QUEST_LINKS = {
    "quest", "quests", "quest point", "quest points", "slayer", "attack",
    "strength", "defence", "hitpoints", "ranged", "magic", "prayer",
    "agility", "herblore", "thieving", "crafting", "fletching", "mining",
    "smithing", "fishing", "cooking", "firemaking", "woodcutting", "farming",
    "runecraft", "hunter", "construction", "sailing", "combat", "combat level",
    "members", "member", "fairy ring", "fairy rings", "ironman", "ultimate ironman",
    "hardcore ironman", "high level alchemy", "coins", "gp", "food", "stamina potion",
    "prayer potion", "super restore", "antifire", "anti-venom", "anti-poison",
    "crumble undead", "standard spellbook", "ancient magicks", "lunar spellbook",
    "arceuus spellbook", "piety", "rigour", "augury", "overhead prayer",
    "protection prayer", "protection prayers", "dwarf multicannon", "slayer task",
    "black mask", "slayer helmet", "salve amulet", "dragonfire", "light source",
    "axe", "pickaxe", "hammer", "spade", "tinderbox", "rope", "chisel", "knife",
    "dramen staff", "lunar staff", "ghostspeak amulet", "ring of charos",
    "morytania", "ungael", "rellekka", "prifddinas", "kourend", "varlamore",
    "wilderness", "god wars dungeon", "fossil island", "slayer tower",
    "karuulm slayer dungeon", "catacombs of kourend", "fortis colosseum",
    "tzhaar fight cave", "inferno", "gauntlet", "corrupted gauntlet",
    "chambers of xeric", "theatre of blood", "tombs of amascut",
    "desert diary", "wilderness diary", "wilderness medium diary",
    "wilderness hard diary", "wilderness elite diary", "morytania hard diary",
    "morytania elite diary", "fremennik elite diary", "kourend & kebos diary",
    "western provinces diary", "kandarin diary", "lumbridge & draynor diary",
    "ardougne diary", "falador diary", "varrock diary", "karamja diary",
    "barrows", "zul-andra", "abyssal nexus", "kraken cove", "cerberus' lair",
    "smoke devil dungeon", "waterbirth island dungeon", "forthos dungeon",
    "kalphite lair", "corporeal beast lair", "ghorrock dungeon", "neypotzli",
    "darkfrost", "edgeville dungeon", "varrock sewers", "tar swamp",
    "asgarnian ice dungeon", "chasm of fire", "sisterhood sanctuary",
    "giant key", "mossy key", "dark totem", "brittle key", "ectophial",
    "boots of stone", "insulated boots", "nose peg", "facemask", "earmuffs",
    "mirror shield", "anti-dragon shield", "ice gloves", "magic secateurs",
    "fire cape", "infernal cape", "lava scale", "looting bag",
    "hitpoints level", "slayer level", "defence level", "ranged level",
    "magic level", "attack level", "strength level", "prayer level",
    "combat achievements", "collection log", "hiscores", "group ironman",
}


def http_get_json(url: str, retries: int = 4) -> Any:
    last_err: Exception | None = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except (urllib.error.HTTPError, urllib.error.URLError, TimeoutError) as e:
            last_err = e
            wait = 1.5 * (attempt + 1)
            if isinstance(e, urllib.error.HTTPError) and e.code == 429:
                wait = 4.0 * (attempt + 1)
            time.sleep(wait)
    raise RuntimeError(f"Failed GET {url}: {last_err}")


def fetch_wikitext_batch(titles: list[str], batch_size: int = 35) -> dict[str, str]:
    """Batch-fetch wikitext from MediaWiki API, preserving redirects."""
    results: dict[str, str] = {}
    unique = list(dict.fromkeys(t for t in titles if t))
    for i in range(0, len(unique), batch_size):
        chunk = unique[i : i + batch_size]
        params = urllib.parse.urlencode({
            "action": "query",
            "titles": "|".join(chunk),
            "prop": "revisions",
            "rvprop": "content",
            "rvslots": "main",
            "redirects": "1",
            "format": "json",
            "formatversion": "2",
        })
        data = http_get_json(f"{WIKI_API}?{params}")
        query = data.get("query", {})
        # Track redirect & normalization chains back to requested titles
        norm_map = {n["from"]: n["to"] for n in query.get("normalized", [])}
        redir_map = {r["from"]: r["to"] for r in query.get("redirects", [])}
        page_content: dict[str, str] = {}
        for p in query.get("pages", []):
            if p.get("missing") or "revisions" not in p:
                continue
            slots = p["revisions"][0].get("slots", {})
            main = slots.get("main", {})
            if "content" in main:
                page_content[p["title"]] = main["content"]
        for req_t in chunk:
            cur = req_t
            seen = set()
            while cur not in page_content and cur not in seen:
                seen.add(cur)
                if cur in norm_map:
                    cur = norm_map[cur]
                elif cur in redir_map:
                    cur = redir_map[cur]
                else:
                    break
            if cur in page_content:
                results[req_t] = page_content[cur]
        time.sleep(0.25)
    return results


def fetch_combat_achievements_count() -> dict[str, int]:
    """Fetch Combat Achievement task counts per monster from Wiki Bucket API."""
    counts: dict[str, int] = {}
    try:
        offset = 0
        while True:
            q = (
                'bucket("combat_achievement")'
                '.select("monster")'
                f'.limit(500).offset({offset}).run()'
            )
            params = urllib.parse.urlencode({"action": "bucket", "query": q, "format": "json"})
            data = http_get_json(f"{WIKI_API}?{params}")
            rows = data.get("bucket", [])
            if not rows:
                break
            for r in rows:
                m = r.get("monster")
                if isinstance(m, list):
                    for item in m:
                        counts[str(item).lower()] = counts.get(str(item).lower(), 0) + 1
                elif m:
                    counts[str(m).lower()] = counts.get(str(m).lower(), 0) + 1
            if len(rows) < 500:
                break
            offset += 500
            time.sleep(0.2)
    except Exception as e:
        print(f"  [warn] Could not fetch combat achievement counts: {e}", file=sys.stderr)
    return counts


def parse_infobox_monster(wt: str) -> dict[str, Any]:
    """Parse first {{Infobox Monster ...}} block from a boss main page."""
    idx = wt.lower().find("{{infobox monster")
    if idx == -1:
        return {}
    # Balanced brace scan
    depth = 0
    end = len(wt)
    for i in range(idx, len(wt) - 1):
        two = wt[i : i + 2]
        if two == "{{":
            depth += 1
        elif two == "}}":
            depth -= 1
            if depth == 0:
                end = i + 2
                break
    block = wt[idx:end]
    fields: dict[str, str] = {}
    for m in re.finditer(r"^\|\s*([a-zA-Z0-9_ ]+?)\s*=\s*(.*)$", block, re.M):
        key = m.group(1).strip().lower()
        val = m.group(2).strip()
        if key not in fields:
            fields[key] = val

    def pick_int(*keys: str) -> int:
        for k in keys:
            for fk in (k, k + "1", k + "2"):
                raw = fields.get(fk, "")
                nm = re.search(r"-?\d[\d,]*", raw)
                if nm:
                    return int(nm.group(0).replace(",", ""))
        return 0

    def pick_str(*keys: str) -> str:
        for k in keys:
            for fk in (k, k + "1"):
                raw = fields.get(fk, "").strip()
                if raw:
                    return clean_wiki_text(raw)
        return ""

    def pick_def_int(*keys: str) -> int | None:
        for k in keys:
            for fk in (k, k + "1"):
                raw = fields.get(fk, "").strip()
                if raw:
                    nm = re.search(r"-?\d+", raw)
                    if nm:
                        return int(nm.group(0))
        return None

    combat = pick_int("combat")
    hp = pick_int("hitpoints", "hp")
    size = pick_int("size")
    def_lvl = pick_int("def")
    att_lvl = pick_int("att")
    str_lvl = pick_int("str")
    mage_lvl = pick_int("mage")
    range_lvl = pick_int("range")
    slayer_lvl = pick_int("slaylvl", "slayer")
    attack_speed = pick_int("attack speed")

    defs: dict[str, int] = {}
    defs_short: dict[str, int] = {}
    for label, short_k, key in [
        ("Stab", "stab", "dstab"), ("Slash", "slash", "dslash"), ("Crush", "crush", "dcrush"),
        ("Magic", "mag", "dmagic"), ("Light Ranged", "light", "dlight"),
        ("Standard Ranged", "std", "dstandard"), ("Heavy Ranged", "heavy", "dheavy"),
    ]:
        v = pick_def_int(key)
        if v is not None:
            defs[label] = v
            defs_short[short_k] = v

    elem_type = pick_str("elementalweaknesstype")
    elem_pct = pick_int("elementalweaknesspercent")
    attrs_raw = pick_str("attributes")
    attrs = [a.strip().lower() for a in attrs_raw.split(",") if a.strip() and a.strip().lower() != "none"]
    poison = pick_str("poisonous")
    is_venom = "venom" in poison.lower()
    is_poison = is_venom or ("yes" in poison.lower())
    assigned = bool(fields.get("assignedby", "").strip())
    max_hit_raw = pick_str("max hit")
    atk_style = pick_str("attack style")

    # Compute top weaknesses from defensive bonuses
    weaknesses: list[str] = []
    if defs:
        min_melee = min((defs.get(k, 999) for k in ("Stab", "Slash", "Crush")), default=999)
        for style in ("Stab", "Slash", "Crush"):
            if style in defs and defs[style] <= min_melee + 15 and defs[style] <= 120:
                weaknesses.append(style)
        # Check ranged subtype weakness
        r_vals = {k: defs[k] for k in ("Light Ranged", "Standard Ranged", "Heavy Ranged") if k in defs}
        if r_vals:
            best_r = min(r_vals, key=r_vals.get)
            if r_vals[best_r] <= min_melee + 25:
                weaknesses.append(best_r)
        if "Magic" in defs and defs["Magic"] <= min_melee + 20:
            weaknesses.append("Magic")
    if elem_type and elem_pct > 0:
        weaknesses.insert(0, f"{elem_type} ({elem_pct}%)")

    # Extract highest single max hit number cleanly
    max_hit_nums = [int(x) for x in re.findall(r"\b(\d{1,3})\b", max_hit_raw) if int(x) <= 250]
    max_hit_peak = max(max_hit_nums) if max_hit_nums else 0

    return {
        "combatLevel": combat,
        "hp": hp,
        "size": size if size > 0 else 1,
        "att": att_lvl,
        "str": str_lvl,
        "def": def_lvl,
        "mage": mage_lvl,
        "range": range_lvl,
        "attackSpeed": attack_speed,
        "attackStyle": atk_style[:120],
        "maxHit": max_hit_raw[:160],
        "maxHitPeak": max_hit_peak,
        "slayerLevel": slayer_lvl,
        "slayerTask": assigned,
        "poison": "venom" if is_venom else ("poison" if is_poison else "none"),
        "attributes": attrs[:6],
        "defBonuses": defs,
        "defBonusesShort": defs_short,
        "elemWeakness": f"{elem_type} {elem_pct}%" if (elem_type and elem_pct > 0) else "",
        "weaknesses": list(dict.fromkeys(weaknesses))[:4],
        "members": pick_str("members").lower() != "no",
        "release": pick_str("release")[:40],
    }


def clean_wiki_text(text: str) -> str:
    """Strip common MediaWiki markup into clean human-readable plain text."""
    text = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    text = re.sub(r"<ref[^>]*>.*?</ref>", "", text, flags=re.S | re.I)
    text = re.sub(r"<ref[^/>]*/>", "", text, flags=re.I)
    text = re.sub(r"\{\{(?:efn|note|cn|sic|cite)[^}]*\}\}", "", text, flags=re.I)
    text = re.sub(r"\{\{SCP\|([^|}]+)\|([^|}]+)[^}]*\}\}", lambda m: f"{m.group(2)} {m.group(1)}", text, flags=re.I)
    text = re.sub(r"\{\{plink\|([^|}]+)(?:\|txt=([^|}]+))?[^}]*\}\}", lambda m: (m.group(2) or m.group(1)), text, flags=re.I)
    text = re.sub(r"\{\{Coins\|([^|}]+)[^}]*\}\}", r"\1 gp", text, flags=re.I)
    text = re.sub(r"\{\{[^}]*\}\}", "", text)
    text = re.sub(r"\[\[File:[^\]]*\]\]", "", text, flags=re.I)
    text = re.sub(r"\[\[Image:[^\]]*\]\]", "", text, flags=re.I)
    text = re.sub(r"\[\[[^\]|]+\|([^\]]+)\]\]", r"\1", text)
    text = re.sub(r"\[\[([^\]]+)\]\]", r"\1", text)
    text = re.sub(r"<br\s*/?>", " ", text, flags=re.I)
    text = re.sub(r"<[^>]+>", "", text)
    text = text.replace("'''", "").replace("''", "")
    text = html.unescape(text)
    text = re.sub(r"\s+", " ", text).strip()
    return text


def extract_section(wt: str, pattern: str) -> str:
    """Return text inside the first matching == Heading == section."""
    m = re.search(r"^(={2,3})\s*(?:" + pattern + r")\s*\1\s*$", wt, re.M | re.I)
    if not m:
        return ""
    level = len(m.group(1))
    start = m.end()
    nxt_pat = r"^={2," + str(level) + r"}\s*[^=].*?={2," + str(level) + r"}\s*$"
    nxt = re.search(nxt_pat, wt[start:], re.M)
    return wt[start : start + nxt.start()] if nxt else wt[start:]


def extract_skill_reqs(text: str) -> dict[str, int]:
    """Extract {Skill: Level} requirements from wikitext using SCP templates and prose."""
    reqs: dict[str, int] = {}
    # 1. {{SCP|Skill|75+}}
    for m in re.finditer(r"\{\{SCP\|([A-Za-z]+)\|(\d{1,3})\+?", text, re.I):
        skill = m.group(1).strip().title()
        lvl = int(m.group(2))
        if skill in SKILL_SET and 1 <= lvl <= 99:
            reqs[skill] = max(reqs.get(skill, 0), lvl)
    # 2. {{boostable|...}} won't interfere; check "75+ Ranged" or "75 Ranged"
    plain = re.sub(r"\[\[([^\]|]+)(?:\|[^\]]+)?\]\]", r"\1", text)
    for skill in SKILLS:
        for m in re.finditer(rf"\b(\d{{1,2}})\+?\s+{skill}\b", plain, re.I):
            lvl = int(m.group(1))
            if 2 <= lvl <= 99:
                reqs[skill] = max(reqs.get(skill, 0), lvl)
        for m in re.finditer(rf"\b{skill}\s+(?:level\s+(?:of\s+)?)?(\d{{1,2}})\+?", plain, re.I):
            lvl = int(m.group(1))
            if 2 <= lvl <= 99:
                reqs[skill] = max(reqs.get(skill, 0), lvl)
    return reqs


def is_likely_quest_name(name: str, known_quests: set[str]) -> bool:
    low = name.strip().lower()
    if not low or len(low) < 3 or len(low) > 60:
        return False
    if low in NON_QUEST_LINKS:
        return False
    if low.startswith(("file:", "image:", "category:", "template:", "money making")):
        return False
    if "(" in low and "recipe for disaster" not in low:
        return False
    if known_quests and low in known_quests:
        return True
    return False


def parse_strategy_page(wt: str, boss: dict[str, Any], known_quests: set[str]) -> dict[str, Any]:
    """Parse Requirements, Suggested skills, Equipment loadouts, Inventory, and Overview."""
    req_sec = extract_section(wt, r"Requirements|Hard requirements|Quest requirements")
    sug_sec = extract_section(wt, r"Suggested skills|Recommended skills|Skill requirements|Recommended levels|Suggested stats")
    inv_sec = extract_section(wt, r"Inventory(?: setups?)?|Equipment and Inventory|Gear and Inventory")
    overview_sec = extract_section(wt, r"Fight [Oo]verview|Strategy|Fight [Pp]reparation|General [Ss]trategy|Boss mechanics")

    # 1. Quest requirements from Requirements section (strict: avoid soft optional recommendations like WGS/Arceuss)
    quests: list[str] = list(boss.get("extra_quests", []))
    req_notes: list[str] = []
    req_skills: dict[str, int] = {}
    sug_from_req: dict[str, int] = {}
    if req_sec:
        # Check if Requirements contains a Recommended/Suggested subsection
        sub_split = re.split(r"^(====?\s*(?:Recommended|Suggested|Optional).*?====?)\s*$", req_sec, maxsplit=1, flags=re.M | re.I)
        hard_part = sub_split[0]
        soft_part = sub_split[2] if len(sub_split) > 2 else ""
        if soft_part:
            sug_from_req.update(extract_skill_reqs(soft_part))

        for line in hard_part.splitlines():
            ls = line.strip()
            low_ls = ls.lower()
            is_hard_quest_line = any(k in low_ls for k in ("completion of", "complete ", "access", "unlock", "required to", "partial completion", "start ", "started"))
            if is_hard_quest_line and "recommended" not in low_ls and "optional" not in low_ls:
                for link in re.findall(r"\[\[([^\]|#]+)(?:\|[^\]]+)?\]\]", ls):
                    clean = link.strip()
                    if is_likely_quest_name(clean, known_quests) and clean not in quests:
                        quests.append(clean)

        # Direct hard skill reqs: keep Slayer, Firemaking (Wintertodt), Fishing (Tempoross),
        # GWD door/chamber reqs (Strength/Agility/Hitpoints/Ranged == 70), move combat recs to suggested!
        extracted_hard = extract_skill_reqs(hard_part)
        for sk, lv in extracted_hard.items():
            if sk == "Slayer":
                req_skills[sk] = max(req_skills.get(sk, 0), lv)
            elif sk == "Firemaking" and boss["id"] == "wintertodt":
                req_skills[sk] = max(req_skills.get(sk, 0), min(lv, 50))
            elif sk == "Fishing" and boss["id"] == "tempoross":
                req_skills[sk] = max(req_skills.get(sk, 0), min(lv, 35))
            elif boss["id"] in ("graardor", "kril", "zilyana", "kreearra", "nex") and lv == 70 and sk in ("Strength", "Agility", "Hitpoints", "Ranged"):
                req_skills[sk] = max(req_skills.get(sk, 0), lv)
            else:
                sug_from_req[sk] = max(sug_from_req.get(sk, 0), lv)

        # Short bullet notes
        for line in req_sec.splitlines():
            line = line.strip()
            if line.startswith("*"):
                t = clean_wiki_text(line[1:])
                if t and len(t) <= 180 and len(req_notes) < 6 and t not in req_notes:
                    req_notes.append(t[:180])

    # 2. Suggested skills (merge explicit Suggested skills section + soft reqs from Requirements)
    suggested_skills: dict[str, int] = dict(sug_from_req)
    if sug_sec:
        for sk, lv in extract_skill_reqs(sug_sec).items():
            suggested_skills[sk] = max(suggested_skills.get(sk, 0), lv)
    # If slayer req known, ensure it's in req_skills too
    if boss.get("slayer", 0) > 0:
        req_skills["Slayer"] = max(req_skills.get("Slayer", 0), int(boss["slayer"]))

    # Also check combat level mention in suggested skills
    rec_combat = 0
    if sug_sec:
        cm = re.search(r"combat(?:\s+level)?\s*(?:of\s*)?(\d{2,3})\+?", clean_wiki_text(sug_sec), re.I)
        if cm:
            rec_combat = min(126, max(15, int(cm.group(1))))

    # 3. Parse ALL {{Recommended equipment ...}} blocks (with boss-specific strategy fixes)
    loadouts = parse_recommended_equipment_blocks(wt, boss["id"])

    # 4. Parse first {{Inventory ...}} block for key supplies
    supplies: list[str] = []
    inv_m = re.search(r"\{\{Inventory\b(.+?)\n\}\}", inv_sec or wt, re.S | re.I)
    if inv_m:
        seen_s = set()
        for km in re.finditer(r"^\|\s*\d{1,2}\s*=\s*([^\n]+)$", inv_m.group(1), re.M):
            raw = km.group(1).strip()
            if not raw:
                continue
            item = clean_wiki_text(raw).split("/")[0].strip()
            item = re.sub(r"\(\d\)$", "(4)", item) if "potion" in item.lower() or "brew" in item.lower() or "restore" in item.lower() else item
            if item and item.lower() not in seen_s and len(item) <= 45:
                seen_s.add(item.lower())
                supplies.append(item)
            if len(supplies) >= 12:
                break

    # 5. Extract concise Fight Overview & Prayer tip
    prayers: list[str] = []
    for p_name in ("Protect from Magic", "Protect from Missiles", "Protect from Melee", "Smite", "Redemption", "Piety", "Rigour", "Augury"):
        if re.search(re.escape(p_name), wt, re.I):
            prayers.append(p_name)

    # Pick 2-3 clean prose sentences from overview/preparation
    overview_lines: list[str] = []
    source_for_summary = overview_sec if overview_sec else wt[:4000]
    for para in re.split(r"\n\s*\n", source_for_summary):
        p = para.strip()
        if not p or p.startswith(("=", "{", "|", "[[File:", "[[Category:", "<", "*", "#")):
            continue
        txt = clean_wiki_text(p)
        # Drop any leftover bullet lines inline
        txt = re.split(r"\s+\*\s+", txt)[0].strip()
        if len(txt) >= 55 and "recommended equipment" not in txt.lower():
            overview_lines.append(txt[:280])
        if len(overview_lines) >= 2:
            break
    summary = " ".join(overview_lines).strip()
    if len(summary) > 460:
        cut = summary[:460].rfind(". ")
        summary = summary[: cut + 1] if cut > 120 else summary[:457] + "..."

    # Spellbook / key mechanics tags
    mech_tags: list[str] = []
    low_wt = wt.lower()
    if "anti-venom" in low_wt or "antivenom" in low_wt:
        mech_tags.append("Venom")
    elif "antipoison" in low_wt or "anti-poison" in low_wt:
        mech_tags.append("Poison")
    if "super antifire" in low_wt or "antifire" in low_wt or "dragonfire" in low_wt:
        mech_tags.append("Dragonfire")
    if "crumble undead" in low_wt:
        mech_tags.append("Crumble Undead")
    if "prayer flick" in low_wt or "prayer switch" in low_wt:
        mech_tags.append("Prayer Switching")
    if "gear switch" in low_wt or "brid" in low_wt or "style switch" in low_wt:
        mech_tags.append("Gear Switching")
    if "salve amulet" in low_wt:
        mech_tags.append("Salve Boost")
    if "freeze" in low_wt or "ice barrage" in low_wt or "entangle" in low_wt:
        mech_tags.append("Freezing")
    if "arclight" in low_wt or "emberlight" in low_wt or "demonbane" in low_wt:
        mech_tags.append("Demonbane")
    if "dragon hunter" in low_wt or "dragonbane" in low_wt:
        mech_tags.append("Dragonbane")
    if "thrall" in low_wt:
        mech_tags.append("Thralls")
    if "defence reduction" in low_wt or "dragon warhammer" in low_wt or "bandos godsword" in low_wt or "elder maul" in low_wt:
        mech_tags.append("Def Reduction")

    return {
        "quests": quests,
        "reqSkills": req_skills,
        "reqNotes": req_notes,
        "suggestedSkills": suggested_skills,
        "recCombat": rec_combat,
        "loadouts": loadouts,
        "supplies": supplies,
        "prayers": prayers[:5],
        "mechanics": mech_tags[:6],
        "summary": summary,
    }


def extract_templates(wt: str, template_name: str) -> list[str]:
    """Extract all balanced {{template_name ...}} blocks."""
    out: list[str] = []
    needle = "{{" + template_name.lower()
    low = wt.lower()
    pos = 0
    while True:
        idx = low.find(needle, pos)
        if idx == -1:
            break
        # Check boundary after template name
        after = idx + len(needle)
        if after < len(wt) and wt[after] not in ("|", "\n", "\r", " ", "\t", "}"):
            pos = after
            continue
        depth = 0
        end = len(wt)
        i = idx
        while i < len(wt) - 1:
            two = wt[i : i + 2]
            if two == "{{":
                depth += 1
                i += 2
                continue
            elif two == "}}":
                depth -= 1
                i += 2
                if depth == 0:
                    end = i
                    break
                continue
            i += 1
        out.append(wt[idx:end])
        pos = end
    return out


def parse_item_cell(raw: str) -> list[str]:
    """Parse a single slot tier cell like '{{plink|Torva full helm}} / {{plink|Masori}}' -> list of names."""
    # Remove footnotes / refs / comments first
    raw = re.sub(r"<!--.*?-->", "", raw, flags=re.S)
    raw = re.sub(r"\{\{efn\|(?:[^{}]|\{\{[^{}]*\}\})*\}\}", "", raw, flags=re.I)
    raw = re.sub(r"<ref[^>]*>.*?</ref>", "", raw, flags=re.S | re.I)
    raw = re.sub(r"<ref[^/>]*/>", "", raw, flags=re.I)
    items: list[str] = []
    # Find {{plink|Target|...}} and {{plinkp|Target|...}}
    for m in re.finditer(r"\{\{plinkp?\|([^|}]+)(?:\|([^}]*))?\}\}", raw, re.I):
        target = m.group(1).strip()
        extra = m.group(2) or ""
        pic_m = re.search(r"pic\s*=\s*([^|}]+)", extra, re.I)
        txt_m = re.search(r"txt\s*=\s*([^|}]+)", extra, re.I)
        name = target
        if pic_m and any(k in target.lower() for k in (
            "blessed", "god ", "vestment", "barrows equipment", "team cape",
            "cape of accomplishment", "imbued god cape", "godsword", "dragonhide",
            "ardougne cloak", "explorer's ring", "rada's blessing", "karamja gloves",
        )):
            name = pic_m.group(1).strip()
        elif target.lower() == "barrows equipment" and pic_m:
            name = pic_m.group(1).strip()
        elif txt_m and any(k in target.lower() for k in ("god capes", "barrows equipment")):
            # e.g. {{Plink|Barrows equipment|txt=Barrows helm}} without pic
            name = txt_m.group(1).strip()
        name = normalize_item_name(name)
        if name and name not in items:
            items.append(name)
    # Fallback: plain [[Item]] links if no plink found
    if not items:
        for m in re.finditer(r"\[\[([^\]|#]+)(?:\|([^\]]+))?\]\]", raw):
            target = m.group(1).strip()
            if target.lower().startswith(("file:", "image:", "category:")):
                continue
            name = normalize_item_name(target)
            if name and name not in items:
                items.append(name)
    return items[:4]


def normalize_item_name(name: str) -> str:
    n = html.unescape(name).replace("_", " ").strip()
    n = re.sub(r"\s+", " ", n)
    if not n or len(n) < 2 or len(n) > 48:
        return ""
    if n.lower() in ("none", "n/a", "any", "optional", "empty"):
        return ""
    # Drop trailing wiki disambig fragments
    n = re.sub(r"#.*$", "", n).strip()
    alias = ITEM_ALIASES.get(n.lower())
    return alias if alias else n


CURATED_BOSS_LOADOUTS: dict[str, list[dict[str, Any]]] = {
    "obor": [
        {
            "style": "Magic (Snare F2P)",
            "slots": {
                "head": [{"tier": 1, "items": ["Wizard hat"]}],
                "neck": [{"tier": 1, "items": ["Amulet of magic"]}, {"tier": 2, "items": ["Amulet of power"]}],
                "cape": [{"tier": 1, "items": ["Team-7 cape"]}],
                "body": [{"tier": 1, "items": ["Wizard robe"]}],
                "legs": [{"tier": 1, "items": ["Zamorak monk bottom"]}],
                "weapon": [{"tier": 1, "items": ["Bryophyta's staff (uncharged)"]}, {"tier": 2, "items": ["Staff of fire"]}, {"tier": 3, "items": ["Staff of air"]}],
                "shield": [{"tier": 1, "items": ["Rune kiteshield"]}, {"tier": 2, "items": ["Anti-dragon shield"]}],
                "hands": [{"tier": 1, "items": ["Leather gloves"]}],
                "feet": [{"tier": 1, "items": ["Leather boots"]}],
            },
        },
        {
            "style": "Melee (F2P)",
            "slots": {
                "head": [{"tier": 1, "items": ["Rune full helm"]}],
                "neck": [{"tier": 1, "items": ["Amulet of strength"]}, {"tier": 2, "items": ["Amulet of power"]}],
                "cape": [{"tier": 1, "items": ["Team-7 cape"]}],
                "body": [{"tier": 1, "items": ["Rune platebody"]}],
                "legs": [{"tier": 1, "items": ["Rune platelegs"]}, {"tier": 2, "items": ["Rune plateskirt"]}],
                "weapon": [{"tier": 1, "items": ["Rune scimitar"]}, {"tier": 2, "items": ["Barronite mace"]}],
                "shield": [{"tier": 1, "items": ["Rune kiteshield"]}],
                "hands": [{"tier": 1, "items": ["Leather gloves"]}],
                "feet": [{"tier": 1, "items": ["Fancy boots"]}],
            },
        },
    ],
    "bryophyta": [
        {
            "style": "Melee (F2P / P2P)",
            "slots": {
                "head": [{"tier": 1, "items": ["Helm of Neitiznot"]}, {"tier": 2, "items": ["Rune full helm"]}],
                "neck": [{"tier": 1, "items": ["Amulet of fury"]}, {"tier": 2, "items": ["Amulet of strength"]}, {"tier": 3, "items": ["Amulet of power"]}],
                "cape": [{"tier": 1, "items": ["Fire cape"]}, {"tier": 2, "items": ["Team-7 cape"]}],
                "body": [{"tier": 1, "items": ["Fighter torso"]}, {"tier": 2, "items": ["Rune platebody"]}],
                "legs": [{"tier": 1, "items": ["Obsidian platelegs"]}, {"tier": 2, "items": ["Rune platelegs"]}],
                "weapon": [{"tier": 1, "items": ["Abyssal whip"]}, {"tier": 2, "items": ["Dragon scimitar"]}, {"tier": 3, "items": ["Rune scimitar"]}],
                "shield": [{"tier": 1, "items": ["Dragon defender"]}, {"tier": 2, "items": ["Rune kiteshield"]}],
                "hands": [{"tier": 1, "items": ["Barrows gloves"]}, {"tier": 2, "items": ["Leather gloves"]}],
                "feet": [{"tier": 1, "items": ["Dragon boots"]}, {"tier": 2, "items": ["Rune boots"]}],
                "ring": [{"tier": 1, "items": ["Berserker ring (i)"]}],
            },
        },
        {
            "style": "Ranged (F2P)",
            "slots": {
                "head": [{"tier": 1, "items": ["Green d'hide coif"]}],
                "neck": [{"tier": 1, "items": ["Amulet of power"]}],
                "cape": [{"tier": 1, "items": ["Team-7 cape"]}],
                "body": [{"tier": 1, "items": ["Green d'hide body"]}],
                "legs": [{"tier": 1, "items": ["Green d'hide chaps"]}],
                "weapon": [{"tier": 1, "items": ["Maple shortbow"]}],
                "ammo": [{"tier": 1, "items": ["Adamant arrow"]}],
                "hands": [{"tier": 1, "items": ["Green d'hide vambraces"]}],
                "feet": [{"tier": 1, "items": ["Leather boots"]}],
            },
        },
    ],
}

SLOT_ALIAS_MAP: dict[str, str] = {
    "head": "head",
    "neck": "neck",
    "cape": "cape",
    "body": "body",
    "torso": "body",
    "legs": "legs",
    "weapon": "weapon",
    "2h": "weapon",
    "shield": "shield",
    "ammo": "ammo",
    "hands": "hands",
    "gloves": "hands",
    "feet": "feet",
    "boots": "feet",
    "ring": "ring",
    "special": "special",
}


def parse_recommended_equipment_blocks(wt: str, boss_id: str = "") -> list[dict[str, Any]]:
    """Parse all valid {{Recommended equipment}} loadouts from a strategy page accurately."""
    if boss_id in CURATED_BOSS_LOADOUTS:
        return CURATED_BOSS_LOADOUTS[boss_id]

    blocks = extract_templates(wt, "Recommended equipment")
    raw_parsed: list[dict[str, Any]] = []
    param_pat = re.compile(
        r"^\|\s*(head|neck|cape|body|torso|legs|weapon|2h|shield|ammo|hands|gloves|feet|boots|ring|special)(\d?)\s*=",
        re.M | re.I,
    )

    for block in blocks:
        inner = block[2:-2]
        style_m = re.search(r"^\|\s*style\s*=\s*([^\n|]+)", inner, re.M | re.I)
        style_raw = style_m.group(1) if style_m else ""
        # Skip HTML/CSS styling attribute false positives like style="clear:both;"
        if any(tok in style_raw.lower() for tok in ("clear:", "background:", "width:", "border", "px;", "\"")):
            continue
        style_name = clean_wiki_text(style_raw) if style_raw else f"Setup {len(raw_parsed) + 1}"
        if not style_name:
            style_name = f"Setup {len(raw_parsed) + 1}"

        slots: dict[str, list[dict[str, Any]]] = {}
        matches = list(param_pat.finditer(inner))
        for pm in matches:
            raw_slot = pm.group(1).lower()
            slot = SLOT_ALIAS_MAP.get(raw_slot, raw_slot)
            tier = int(pm.group(2)) if pm.group(2) else 1
            if tier < 1 or tier > 6:
                continue
            val_start = pm.end()
            nxt_pipe = re.search(r"\n\s*\|", inner[val_start:])
            val_raw = inner[val_start : val_start + nxt_pipe.start()] if nxt_pipe else inner[val_start:]
            names = parse_item_cell(val_raw)
            if names:
                slots.setdefault(slot, []).append({"tier": tier, "items": names})

        total_items = 0
        for s in list(slots.keys()):
            # Merge items sharing same tier if both 2h and weapon existed
            by_tier: dict[int, list[str]] = {}
            for entry in slots[s]:
                lst = by_tier.setdefault(entry["tier"], [])
                for nm in entry["items"]:
                    if nm not in lst:
                        lst.append(nm)
            slots[s] = [{"tier": t, "items": items} for t, items in sorted(by_tier.items())]
            total_items += sum(len(t["items"]) for t in slots[s])

        if total_items > 0:
            raw_parsed.append({"style": style_name[:38], "slots": slots, "slot_count": len(slots)})

    # Special handling for Moons of Peril: merge shared 'Moons of Peril armour' into each Moon's weapons
    if boss_id == "moons_of_peril":
        shared_armour = next((b["slots"] for b in raw_parsed if "armour" in b["style"].lower()), None)
        if shared_armour:
            merged_moons: list[dict[str, Any]] = []
            for b in raw_parsed:
                sl = b["style"].lower()
                if "armour" in sl:
                    continue
                if "clone" in sl:
                    continue
                combined = {k: [dict(t) for t in v] for k, v in shared_armour.items()}
                for k, v in b["slots"].items():
                    combined[k] = [dict(t) for t in v]
                label = b["style"]
                if "blood" in sl:
                    label = "Blood Moon (Slash)"
                elif "blue" in sl:
                    label = "Blue Moon (Crush)"
                elif "eclipse" in sl:
                    label = "Eclipse Moon (Stab)"
                merged_moons.append({"style": label, "slots": combined, "slot_count": len(combined)})
            if merged_moons:
                raw_parsed = merged_moons

    # Merge partial special-attack blocks (e.g. Doom of Mokhaiotl 'Melee punish') into primary setup if needed
    full_blocks = [b for b in raw_parsed if b["slot_count"] >= 5]
    partial_blocks = [b for b in raw_parsed if b["slot_count"] < 5]
    if full_blocks and partial_blocks:
        for pb in partial_blocks:
            sl_low = pb["style"].lower()
            if "punish" in sl_low and "special" in pb["slots"]:
                target = full_blocks[0]
                if "special" not in target["slots"]:
                    target["slots"]["special"] = pb["slots"]["special"]
            elif "araxyte" in sl_low and "weapon" in pb["slots"]:
                for fb in full_blocks:
                    if "melee" in fb["style"].lower() and "weapon" in fb["slots"]:
                        # Prepend Araxyte weapon note if not already present
                        break

    # Deduplicate / disambiguate identical style names (e.g. Thermy has 2 Magic & 2 Melee blocks!)
    loadouts: list[dict[str, Any]] = []
    style_counts: dict[str, int] = {}
    for b in full_blocks:
        base_style = b["style"]
        key = base_style.lower()
        cnt = style_counts.get(key, 0) + 1
        style_counts[key] = cnt
        final_style = base_style if cnt == 1 else f"{base_style} ({cnt})"
        loadouts.append({"style": final_style[:38], "slots": b["slots"]})
        if len(loadouts) >= 8:
            break

    # Order Dagannoth Kings primary style first per boss
    if boss_id == "dagannoth_rex":
        loadouts.sort(key=lambda x: 0 if "rex" in x["style"].lower() or "magic" in x["style"].lower() else 1)
    elif boss_id == "dagannoth_prime":
        loadouts.sort(key=lambda x: 0 if "ranged" in x["style"].lower() else 1)
    elif boss_id == "dagannoth_supreme":
        loadouts.sort(key=lambda x: 0 if "tribrid" in x["style"].lower() or "melee" in x["style"].lower() else 1)

    return loadouts


def fetch_all_quest_titles() -> set[str]:
    """Fetch canonical list of all OSRS quest titles from Category:Quests."""
    titles: set[str] = set()
    params_base = {
        "action": "query",
        "list": "categorymembers",
        "cmtitle": "Category:Quests",
        "cmlimit": "500",
        "cmtype": "page",
        "format": "json",
    }
    cont: str | None = None
    while True:
        p = dict(params_base)
        if cont:
            p["cmcontinue"] = cont
        d = http_get_json(f"{WIKI_API}?{urllib.parse.urlencode(p)}")
        for m in d.get("query", {}).get("categorymembers", []):
            t = m["title"]
            if not t.startswith(("List of ", "Category:")):
                titles.add(t.lower())
        if "continue" in d and "cmcontinue" in d["continue"]:
            cont = d["continue"]["cmcontinue"]
            time.sleep(0.2)
        else:
            break
    return titles


def parse_quest_details(wt: str) -> dict[str, Any]:
    """Parse {{Quest details}} for difficulty, length, QP req, skill reqs, and prereq quests."""
    blocks = extract_templates(wt, "Quest details")
    if not blocks:
        return {"difficulty": "", "length": "", "qp": 0, "skills": {}, "quests": []}
    b = blocks[0]
    diff_m = re.search(r"^\|\s*difficulty\s*=\s*([^\n]+)", b, re.M | re.I)
    len_m = re.search(r"^\|\s*length\s*=\s*([^\n]+)", b, re.M | re.I)
    req_m = re.search(r"^\|\s*requirements\s*=(.+?)(?=\n\|\s*[a-z_]+\s*=|\n\}\})", b, re.M | re.S | re.I)
    req_text = req_m.group(1) if req_m else ""
    qp = 0
    qp_m = re.search(r"\{\{SCP\|Quest\|(\d+)", req_text, re.I)
    if qp_m:
        qp = int(qp_m.group(1))
    else:
        qp_m2 = re.search(r"(\d{1,3})\s+quest\s+points?", req_text, re.I)
        if qp_m2:
            qp = int(qp_m2.group(1))
    # Prefer exact {{SCP|Skill|Level}} tokens for quests to avoid prose false positives (e.g. "99 Attack")
    skills: dict[str, int] = {}
    for m in re.finditer(r"\{\{SCP\|([A-Za-z]+)\|(\d{1,2})\+?", req_text, re.I):
        skill = m.group(1).strip().title()
        lvl = int(m.group(2))
        if skill in SKILL_SET and 1 <= lvl <= 95:
            skills[skill] = max(skills.get(skill, 0), lvl)
    if not skills:
        skills = {k: v for k, v in extract_skill_reqs(req_text).items() if v <= 95}
    # Remove any false match on "Quest"
    skills.pop("Quest", None)
    return {
        "difficulty": clean_wiki_text(diff_m.group(1)) if diff_m else "",
        "length": clean_wiki_text(len_m.group(1)) if len_m else "",
        "qp": qp,
        "skills": skills,
    }


def parse_item_reqs_and_stats(wt: str, item_name: str) -> tuple[dict[str, int], dict[str, int], int, bool]:
    """Extract equipment level reqs, offensive/prayer stats (preferring charged/active version), speed, and 2H flag."""
    reqs: dict[str, int] = {}
    stats: dict[str, int] = {}
    atk_speed = 0
    two_handed = False

    lead = wt[:4000]
    lead_clean = re.sub(r"\[\[([^\]|]+)(?:\|[^\]]+)?\]\]", r"\1", lead)
    lead_clean = re.sub(r"<!--.*?-->", "", lead_clean, flags=re.S)
    for sm in re.finditer(r"[^.\n]*(?:requir(?:es|ing))[^.\n]{0,200}", lead_clean, re.I):
        sent = sm.group(0)
        if not any(w in sent.lower() for w in ("wield", "wear", "equip", "part of", "armour", "weapon", "shield", "helm", "boots", "gloves", "ring", "amulet", "cape", "staff", "bow", "crossbow", "sword", "axe", "mace", "spear", "halberd", "body", "legs", "chaps", "top", "bottom", "robe", "coif", "mask", "hat", "hood", "skirt")):
            continue
        if any(w in sent.lower() for w in ("to create", "to smith", "to make", "to attach", "to charge", "to upgrade", "to enchant", "to craft", "to construct", "to unlock")):
            continue
        for skill in ("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Magic", "Prayer", "Slayer", "Agility"):
            for m in re.finditer(rf"(?:level\s+)?(\d{{1,2}})\s+{skill}\b", sent, re.I):
                lvl = int(m.group(1))
                if 10 <= lvl <= 99:
                    reqs[skill] = max(reqs.get(skill, 0), lvl)
            for m in re.finditer(rf"\b{skill}\s+level\s+(?:of\s+)?(\d{{1,2}})\b", sent, re.I):
                lvl = int(m.group(1))
                if 10 <= lvl <= 99:
                    reqs[skill] = max(reqs.get(skill, 0), lvl)

    fb = KNOWN_ITEM_REQS.get(item_name.lower())
    if fb:
        for sk, lv in fb.items():
            reqs[sk] = max(reqs.get(sk, 0), lv)

    bonuses = extract_templates(wt, "Infobox Bonuses")
    if bonuses:
        bb = bonuses[0]
        # Detect active/charged version suffix (1..4) so we don't read Uncharged=0 stats!
        versions: dict[int, str] = {}
        for vm in re.finditer(r"^\|\s*version(\d)\s*=\s*(.+)$", bb, re.M | re.I):
            versions[int(vm.group(1))] = clean_wiki_text(vm.group(2)).lower()
        pref_suffix = ""
        if versions:
            # Prefer Charged / Active / Corrupted / Imbued / (c) / Attuned; avoid Uncharged / Empty / Inactive / Broken
            best_v = 1
            best_rank = -99
            for vi, vname in versions.items():
                rank = 0
                if any(w in vname for w in ("charged", "active", "corrupted", "imbued", "full")):
                    rank += 10
                if any(w in vname for w in ("uncharged", "empty", "inactive", "broken", "damaged", "degraded")):
                    rank -= 10
                if rank > best_rank:
                    best_rank = rank
                    best_v = vi
            if best_v > 1 or any(w in versions.get(1, "") for w in ("uncharged", "empty", "inactive")):
                pref_suffix = str(best_v)

        def read_bonus(key: str) -> float | None:
            keys_to_try = ([f"{key}{pref_suffix}", key, f"{key}1", f"{key}2"] if pref_suffix else [key, f"{key}1", f"{key}2"])
            for fk in keys_to_try:
                m = re.search(rf"^\|\s*{fk}\s*=\s*([+-]?\d+(?:\.\d+)?)", bb, re.M | re.I)
                if m:
                    return float(m.group(1))
            return None

        for k, short in [
            ("astab", "stab"), ("aslash", "slash"), ("acrush", "crush"),
            ("arange", "rng"), ("amagic", "mag"), ("str", "str"),
            ("rstr", "rstr"), ("mdmg", "mdmg"), ("prayer", "pry"),
        ]:
            val = read_bonus(k)
            if val is not None:
                ival = int(round(val))
                if ival != 0:
                    stats[short] = ival
                # Preserve exact tenths for mdmg when fractional (e.g. 0.5%, 1.5%, 2.5%)
                if short == "mdmg" and val != 0.0 and abs(val - round(val)) > 0.05:
                    stats["mdmg10"] = int(round(val * 10))

        spd_val = read_bonus("speed")
        if spd_val is not None and 1 <= int(round(spd_val)) <= 12:
            atk_speed = int(round(spd_val))

        slot_m = re.search(r"^\|\s*slot\s*=\s*([^\n|]+)", bb, re.M | re.I)
        if slot_m and "2h" in slot_m.group(1).lower():
            two_handed = True

    return reqs, stats, atk_speed, two_handed


def main() -> int:
    print("1/6 Fetching OSRS Wiki canonical quest list...")
    known_quests = fetch_all_quest_titles()
    print(f"    Loaded {len(known_quests)} quest titles.")

    print("2/6 Fetching live GE item mapping & latest prices...")
    mapping = http_get_json(PRICES_MAPPING_URL)
    latest = http_get_json(PRICES_LATEST_URL).get("data", {})
    ge_by_name: dict[str, dict[str, Any]] = {}
    for row in mapping:
        nm = row.get("name", "")
        if not nm:
            continue
        item_id = int(row["id"])
        p_info = latest.get(str(item_id), {})
        high = p_info.get("high") or 0
        low = p_info.get("low") or 0
        if high and low:
            price = int(round((high + low) / 2))
        else:
            price = int(high or low or row.get("value") or 0)
        ge_by_name[nm.lower()] = {
            "gid": item_id,
            "name": nm,
            "price": price,
            "members": bool(row.get("members", True)),
        }
    print(f"    Loaded {len(ge_by_name)} GE-tradeable items with live prices.")

    print("3/6 Batch-fetching boss main pages & /Strategies pages...")
    main_titles = [b["wiki"] for b in BOSS_CATALOG]
    strat_titles = [b["strat"] for b in BOSS_CATALOG]
    main_wt = fetch_wikitext_batch(main_titles, batch_size=30)
    strat_wt = fetch_wikitext_batch(strat_titles, batch_size=20)
    print(f"    Main pages fetched: {len(main_wt)}/{len(BOSS_CATALOG)}")
    print(f"    Strategy pages fetched: {len(strat_wt)}/{len(BOSS_CATALOG)}")

    ca_counts = fetch_combat_achievements_count()
    print(f"    Combat achievement monster entries: {len(ca_counts)}")

    print("4/6 Parsing boss pages & collecting referenced quests and items...")
    all_quest_names: set[str] = set()
    all_item_names: dict[str, str] = {}  # lower -> display name
    parsed_bosses: list[dict[str, Any]] = []
    # Also fetch real boss money making guide? Let's keep optional quick pass.
    for b in BOSS_CATALOG:
        mwt = main_wt.get(b["wiki"], "")
        swt = strat_wt.get(b["strat"], "") or mwt
        info = parse_infobox_monster(mwt) if mwt else {}
        strat = parse_strategy_page(swt, b, known_quests)

        # Ensure slayer level comes from either catalog or infobox
        slay_lvl = max(int(b.get("slayer", 0)), int(info.get("slayerLevel", 0)), int(strat["reqSkills"].get("Slayer", 0)))
        if slay_lvl > 0:
            strat["reqSkills"]["Slayer"] = slay_lvl

        for q in strat["quests"]:
            all_quest_names.add(q)

        # Deduplicate items used in loadouts
        for lo in strat["loadouts"]:
            for slot, tiers in lo["slots"].items():
                for tier_obj in tiers:
                    for it_name in tier_obj["items"]:
                        all_item_names.setdefault(it_name.lower(), it_name)

        # Lookup CA count by boss name or wiki title
        ca_c = ca_counts.get(b["name"].lower(), 0) or ca_counts.get(b["wiki"].lower(), 0)

        parsed_bosses.append({
            "id": b["id"],
            "name": b["name"],
            "wikiTitle": b["wiki"],
            "strategyTitle": b["strat"],
            "hiscoreName": b["hs"] or "",
            "category": b["cat"],
            "tier": b["tier"],
            "order": b["order"],
            "location": b["loc"],
            "members": b["members"],
            "soloable": b["solo"],
            "groupRec": b["group"],
            "caCount": ca_c,
            "info": info,
            "strat": strat,
        })

    print(f"    Collected {len(all_quest_names)} unique required quests and {len(all_item_names)} unique gear items.")

    print("5/6 Batch-fetching quest details & equipment requirements...")
    quest_list = sorted(all_quest_names)
    quest_wt = fetch_wikitext_batch(quest_list, batch_size=35)
    quests_out: dict[str, dict[str, Any]] = {}
    for qname in quest_list:
        qwt = quest_wt.get(qname, "")
        qd = parse_quest_details(qwt) if qwt else {"difficulty": "", "length": "", "qp": 0, "skills": {}}
        quests_out[qname] = qd

    # Batch-fetch item pages for level reqs & offensive/prayer bonuses
    # Strip GE suffixes like (uncharged), (empty), (inactive), (10), (6) when querying Wiki if needed
    item_display_list = list(all_item_names.values())
    wiki_item_lookup: dict[str, str] = {}
    for nm in item_display_list:
        clean_wiki_nm = re.sub(r"\s*\((?:uncharged|empty|inactive|10|6)\)$", "", nm, flags=re.I).strip()
        wiki_item_lookup[nm] = clean_wiki_nm
    item_wt_raw = fetch_wikitext_batch(list(set(item_display_list) | set(wiki_item_lookup.values())), batch_size=35)

    # Build compact integer-indexed items catalog
    item_id_map: dict[str, int] = {}
    items_out: list[dict[str, Any]] = []
    priced_count = 0
    reqs_count = 0
    for idx, it_name in enumerate(sorted(item_display_list, key=lambda x: x.lower())):
        low = it_name.lower()
        item_id_map[low] = idx

        # Resolve GE entry (direct or fallback)
        ge = ge_by_name.get(low)
        fb_name = PRICE_FALLBACK_MAP.get(low)
        if not ge and fb_name:
            ge = ge_by_name.get(fb_name.lower())
        is_untradeable = (ge is None) or (low in UNTRADEABLE_HINTS)
        if ge and not is_untradeable:
            priced_count += 1
        gid = ge["gid"] if ge else 0
        price = 0 if (low in UNTRADEABLE_HINTS and low not in PRICE_FALLBACK_MAP) else (ge["price"] if ge else 0)
        # Keep component cost for imbued rings/avernic/crystal/bowfa so budget generator knows their cost!
        if low in PRICE_FALLBACK_MAP and ge:
            price = ge["price"]
            is_untradeable = low in ("avernic defender", "imbued saradomin cape", "crystal bow", "arclight", "emberlight", "scorching bow", "purging staff")

        wt_item = item_wt_raw.get(it_name) or item_wt_raw.get(wiki_item_lookup[it_name], "")
        reqs, stats, atk_speed, two_handed = parse_item_reqs_and_stats(wt_item, it_name)
        if reqs:
            reqs_count += 1

        entry: dict[str, Any] = {
            "id": idx,
            "n": it_name,
            "p": price,
            "t": not is_untradeable,
        }
        if gid:
            entry["g"] = gid
        if reqs:
            entry["r"] = reqs
        if stats:
            entry["s"] = stats
        if atk_speed > 0:
            entry["spd"] = atk_speed
        if two_handed:
            entry["twoH"] = True
        items_out.append(entry)

    print(f"    Items: {len(items_out)} total, {priced_count} live GE priced, {reqs_count} with level reqs.")

    # Replace item names in boss loadouts with compact integer IDs
    final_bosses: list[dict[str, Any]] = []
    missing_strat = []
    for pb in parsed_bosses:
        s = pb["strat"]
        info = pb["info"]
        if not s["loadouts"]:
            missing_strat.append(pb["name"])
        compact_loadouts = []
        for lo in s["loadouts"]:
            compact_slots: dict[str, list[list[int]]] = {}
            for slot, tiers in lo["slots"].items():
                tier_lists: list[list[int]] = []
                for t_obj in tiers:
                    ids = [item_id_map[nm.lower()] for nm in t_obj["items"] if nm.lower() in item_id_map]
                    if ids:
                        tier_lists.append(ids)
                if tier_lists:
                    compact_slots[slot] = tier_lists
            if compact_slots:
                compact_loadouts.append({"style": lo["style"], "slots": compact_slots})

        final_bosses.append({
            "id": pb["id"],
            "n": pb["name"],
            "wt": pb["wikiTitle"],
            "st": pb["strategyTitle"],
            "hs": pb["hiscoreName"],
            "c": pb["category"],
            "t": pb["tier"],
            "o": pb["order"],
            "loc": pb["location"],
            "m": pb["members"],
            "solo": pb["soloable"],
            "grp": pb["groupRec"],
            "ca": pb["caCount"],
            "cb": info.get("combatLevel", 0),
            "hp": info.get("hp", 0),
            "sz": info.get("size", 1),
            "def": info.get("def", 0),
            "mg": info.get("mage", 0),
            "ds": info.get("defBonusesShort", {}),
            "mh": info.get("maxHitPeak", 0),
            "mht": info.get("maxHit", ""),
            "as": info.get("attackStyle", ""),
            "spd": info.get("attackSpeed", 0),
            "psn": info.get("poison", "none"),
            "stask": info.get("slayerTask", False),
            "attr": info.get("attributes", []),
            "wk": info.get("weaknesses", []),
            "ew": info.get("elemWeakness", ""),
            "q": s["quests"],
            "rq": s["reqSkills"],
            "rn": s["reqNotes"],
            "sq": s["suggestedSkills"],
            "rcb": s["recCombat"],
            "pr": s["prayers"],
            "mc": s["mechanics"],
            "sup": s["supplies"],
            "sum": s["summary"],
            "lo": compact_loadouts,
        })

    payload = {
        "schemaVersion": 1,
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "source": "oldschool.runescape.wiki + prices.runescape.wiki",
        "quests": quests_out,
        "items": items_out,
        "bosses": final_bosses,
    }

    print(f"6/6 Writing dataset to {OUT_PATH} ...")
    os.makedirs(os.path.dirname(OUT_PATH), exist_ok=True)
    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(payload, f, separators=(",", ":"), ensure_ascii=False)

    size_bytes = os.path.getsize(OUT_PATH)
    import zlib
    with open(OUT_PATH, "rb") as f:
        comp_bytes = len(zlib.compress(f.read(), level=9))

    print("\n=== SCRAPE SUMMARY ===")
    print(f"Bosses written : {len(final_bosses)}")
    print(f"With loadouts  : {len(final_bosses) - len(missing_strat)}/{len(final_bosses)}")
    if missing_strat:
        print(f"No loadouts    : {', '.join(missing_strat)}")
    print(f"Quests written : {len(quests_out)}")
    print(f"Items written  : {len(items_out)} ({priced_count} live GE priced, {reqs_count} w/ level reqs)")
    print(f"Raw JSON size  : {size_bytes:,} bytes ({size_bytes / 1024:.1f} KB)")
    print(f"Deflate size   : {comp_bytes:,} bytes ({comp_bytes / 1024:.1f} KB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
