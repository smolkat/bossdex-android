#!/usr/bin/env python3
"""
Enriches app/src/main/assets/boss_data.json with:
  1. Money making guides (GP/hr, kills/hr, GP/kill, loot/kill, supply cost/kill, method, wiki page, alternatives)
  2. Boss pets (exact name + drop rate)
  3. Uniques, rare/valuable drops (with live GE prices & EV/kill multiplier), and boss-related items
     (jars, heads, ornament kits, keys, contracts, untradeable unlocks).

Uses oldschool.runescape.wiki Bucket API (dropsline, money_making_guide) + prices.runescape.wiki.
Stdlib Python 3 only.
"""

from __future__ import annotations

import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zlib
from typing import Any

USER_AGENT = "BossDex-OSRS-Companion/1.0 (https://github.com/smolkat/bossdex-android)"
WIKI_API = "https://oldschool.runescape.wiki/api.php"
PRICES_MAPPING_URL = "https://prices.runescape.wiki/api/v1/osrs/mapping"
PRICES_LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest"
DATA_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "assets", "boss_data.json",
)

# Maps boss ID -> one or more Dropsline bucket page_name values
DROPS_SOURCE_MAP: dict[str, list[str]] = {
    "barrows": ["Chest (Barrows)"],
    "moons_of_peril": ["Lunar Chest"],
    "royal_titans": ["Branda the Fire Queen", "Eldric the Ice King"],
    "cox": ["Ancient chest"],
    "tob": ["Monumental chest"],
    "toa": ["Chest (Tombs of Amascut)"],
    "gauntlet": ["Reward Chest (The Gauntlet)"],
    "corrupted_gauntlet": ["Reward Chest (The Gauntlet)"],
    "tempoross": ["Reward pool"],
    "wintertodt": ["Reward cart"],
    "grotesque_guardians": ["Dusk", "Dawn"],
    "fractured_archive": ["Archive Guardian", "Ocellus", "Moia", "Ezekiel"],
    "colosseum": ["Sol Heredit"],
    "tztok_jad": ["TzTok-Jad"],
    "inferno": ["TzKal-Zuk"],
    "shellbane_gryphon": ["Shellbane gryphon"],
    "deranged_arch": ["Deranged archaeologist"],
    "crazy_arch": ["Crazy archaeologist"],
    "thermy": ["Thermonuclear smoke devil"],
    "mimic": ["The Mimic"],
}

# Maps boss ID -> list of keyword matchers against Money making guide page_name
MMG_MATCH_MAP: dict[str, list[str]] = {
    "vorkath": ["killing vorkath"],
    "zulrah": ["killing zulrah"],
    "alchemical_hydra": ["killing the alchemical hydra"],
    "araxxor": ["killing araxxor"],
    "phantom_muspah": ["killing phantom muspah"],
    "nex": ["killing nex"],
    "cox": ["chambers of xeric"],
    "tob": ["theatre of blood"],
    "toa": ["tombs of amascut"],
    "corrupted_gauntlet": ["completing the corrupted gauntlet"],
    "gauntlet": ["completing the gauntlet"],
    "colosseum": ["completing the fortis colosseum"],
    "barrows": ["money making guide/barrows"],
    "moons_of_peril": ["moons of peril", "lunar chest"],
    "nightmare": ["killing the nightmare"],
    "phosani": ["killing phosani's nightmare"],
    "yama": ["killing yama"],
    "doom_of_mokhaiotl": ["doom of mokhaiotl"],
    "duke_sucellus": ["killing duke sucellus"],
    "vardorvis": ["killing vardorvis"],
    "leviathan": ["killing the leviathan"],
    "whisperer": ["killing the whisperer"],
    "graardor": ["killing general graardor"],
    "kril": ["killing k'ril tsutsaroth"],
    "zilyana": ["killing commander zilyana"],
    "kreearra": ["killing kree'arra"],
    "kq": ["killing kalphite queen"],
    "corp": ["killing corporeal beast"],
    "cerberus": ["killing cerberus"],
    "abyssal_sire": ["killing the abyssal sire"],
    "kraken": ["killing kraken"],
    "thermy": ["thermonuclear smoke devil"],
    "grotesque_guardians": ["grotesque guardians"],
    "giant_mole": ["killing the giant mole"],
    "sarachnis": ["killing sarachnis"],
    "scurrius": ["killing scurrius"],
    "amoxliatl": ["killing amoxliatl"],
    "hueycoatl": ["killing hueycoatl", "the hueycoatl"],
    "royal_titans": ["royal titans"],
    "zalcano": ["killing zalcano"],
    "wintertodt": ["wintertodt"],
    "tempoross": ["tempoross"],
    "kbd": ["king black dragon"],
    "calvarion": ["killing calvar'ion"],
    "vetion": ["killing vet'ion"],
    "spindel": ["killing spindel"],
    "venenatis": ["killing venenatis"],
    "artio": ["killing artio"],
    "callisto": ["killing callisto"],
    "scorpia": ["killing scorpia"],
    "chaos_elemental": ["chaos elemental"],
    "chaos_fanatic": ["chaos fanatic"],
    "crazy_arch": ["crazy archaeologist"],
    "deranged_arch": ["deranged archaeologist"],
    "dagannoth_rex": ["dagannoth kings", "dagannoth rex"],
    "dagannoth_prime": ["dagannoth kings", "dagannoth prime"],
    "dagannoth_supreme": ["dagannoth kings", "dagannoth supreme"],
    "maggot_king": ["maggot king"],
    "mad_angel": ["mad angel"],
    "shellbane_gryphon": ["shellbane gryphon"],
    "fractured_archive": ["fractured archive"],
    "brutus": ["killing brutus"],
    "obor": ["killing obor"],
    "bryophyta": ["killing bryophyta"],
}

# Verified canonical boss pet names & base rates (used when Dropsline omits pet row)
PET_MAP: dict[str, tuple[str, str]] = {
    "abyssal_sire": ("Abyssal orphan", "1/2,560"),
    "alchemical_hydra": ("Ikkle hydra", "1/3,000"),
    "amoxliatl": ("Moxi", "1/3,000"),
    "araxxor": ("Nid", "1/3,000"),
    "artio": ("Callisto cub", "1/2,800"),
    "callisto": ("Callisto cub", "1/1,500"),
    "calvarion": ("Vet'ion jr.", "1/2,800"),
    "vetion": ("Vet'ion jr.", "1/1,500"),
    "spindel": ("Venenatis spiderling", "1/2,800"),
    "venenatis": ("Venenatis spiderling", "1/1,500"),
    "cerberus": ("Hellpuppy", "1/3,000"),
    "chaos_elemental": ("Pet chaos elemental", "1/300"),
    "chaos_fanatic": ("Pet chaos elemental", "1/1,000"),
    "zilyana": ("Pet zilyana", "1/5,000"),
    "corp": ("Pet dark core", "1/5,000"),
    "dagannoth_prime": ("Pet dagannoth prime", "1/5,000"),
    "dagannoth_rex": ("Pet dagannoth rex", "1/5,000"),
    "dagannoth_supreme": ("Pet dagannoth supreme", "1/5,000"),
    "doom_of_mokhaiotl": ("Dom", "Varies by delve"),
    "duke_sucellus": ("Baron", "1/2,500"),
    "graardor": ("Pet general graardor", "1/5,000"),
    "giant_mole": ("Baby mole", "1/3,000"),
    "grotesque_guardians": ("Noon", "1/3,000"),
    "hueycoatl": ("Huberte", "1/400"),
    "kq": ("Kalphite princess", "1/3,000"),
    "kbd": ("Prince black dragon", "1/3,000"),
    "kraken": ("Pet kraken", "1/3,000"),
    "kreearra": ("Pet kree'arra", "1/5,000"),
    "kril": ("Pet k'ril tsutsaroth", "1/5,000"),
    "leviathan": ("Lil'viathan", "1/2,500"),
    "nex": ("Nexling", "1/500"),
    "nightmare": ("Little nightmare", "1/4,000"),
    "phosani": ("Little nightmare", "1/1,400"),
    "phantom_muspah": ("Muphin", "1/2,500"),
    "royal_titans": ("Bran", "1/3,000"),
    "sarachnis": ("Sraracha", "1/3,000"),
    "scorpia": ("Scorpia's offspring", "1/2,015.75"),
    "scurrius": ("Scurry", "1/3,000"),
    "skotizo": ("Skotos", "1/65"),
    "colosseum": ("Smol heredit", "1/200"),
    "tempoross": ("Tiny tempor", "1/8,000"),
    "gauntlet": ("Youngllef", "1/2,000"),
    "corrupted_gauntlet": ("Youngllef", "1/800"),
    "thermy": ("Pet smoke devil", "1/3,000"),
    "tob": ("Lil' Zik", "1/650"),
    "cox": ("Olmlet", "1/53 purples"),
    "toa": ("Tumeken's guardian", "1/43 purples"),
    "tztok_jad": ("Tzrek-jad", "1/200"),
    "inferno": ("Jal-nib-rek", "1/100"),
    "vardorvis": ("Butch", "1/3,000"),
    "vorkath": ("Vorki", "1/3,000"),
    "whisperer": ("Wisp", "1/2,000"),
    "wintertodt": ("Phoenix", "1/5,000"),
    "yama": ("Yami", "1/2,500"),
    "zalcano": ("Smolcano", "1/2,250"),
    "zulrah": ("Pet snakeling", "1/4,000"),
}

# Fallback curated uniques/related items for encounters whose Dropsline pages use custom reward tables
CURATED_FALLBACK_DROPS: dict[str, list[dict[str, Any]]] = {
    "wintertodt": [
        {"n": "Phoenix", "r": "1/5,000", "k": "p"},
        {"n": "Tome of fire (empty)", "r": "1/1,000", "k": "u"},
        {"n": "Dragon axe", "r": "1/10,000", "k": "u"},
        {"n": "Pyromancer garb", "r": "1/150", "k": "u"},
        {"n": "Pyromancer robe", "r": "1/150", "k": "u"},
        {"n": "Pyromancer hood", "r": "1/150", "k": "u"},
        {"n": "Pyromancer boots", "r": "1/150", "k": "u"},
        {"n": "Warm gloves", "r": "1/150", "k": "r"},
        {"n": "Bruma torch", "r": "1/150", "k": "r"},
        {"n": "Burnt page", "r": "1/45", "q": "5–15", "k": "v"},
    ],
    "colosseum": [
        {"n": "Smol heredit", "r": "1/200", "k": "p"},
        {"n": "Dizana's quiver", "r": "Always (Wave 12)", "k": "u"},
        {"n": "Sunfire fanatic helm", "r": "Rare", "k": "u"},
        {"n": "Sunfire fanatic cuirass", "r": "Rare", "k": "u"},
        {"n": "Sunfire fanatic chausses", "r": "Rare", "k": "u"},
        {"n": "Echo crystal", "r": "Rare", "k": "u"},
        {"n": "Tonalztics of ralos (uncharged)", "r": "Very rare", "k": "u"},
        {"n": "Sunfire splinters", "r": "Common", "k": "v"},
    ],
    "tztok_jad": [
        {"n": "Tzrek-jad", "r": "1/200", "k": "p"},
        {"n": "Fire cape", "r": "Always", "k": "u"},
        {"n": "Tokkul", "r": "Always", "q": "8,032", "k": "r"},
    ],
    "inferno": [
        {"n": "Jal-nib-rek", "r": "1/100", "k": "p"},
        {"n": "Infernal cape", "r": "Always", "k": "u"},
        {"n": "Tokkul", "r": "Always", "q": "16,440", "k": "r"},
    ],
    "grotesque_guardians": [
        {"n": "Noon", "r": "1/3,000", "k": "p"},
        {"n": "Black tourmaline core", "r": "1/1,000", "k": "u"},
        {"n": "Granite gloves", "r": "1/500", "k": "u"},
        {"n": "Granite ring", "r": "1/500", "k": "u"},
        {"n": "Granite hammer", "r": "1/750", "k": "u"},
        {"n": "Jar of stone", "r": "1/5,000", "k": "r"},
        {"n": "Granite dust", "r": "Always", "q": "50–100", "k": "r"},
    ],
}

# Keywords identifying boss-specific uniques vs jars/heads/keys/related items
# Exact or clear multi-char pet names (avoid short substrings like "dom" matching "Saradomin"!)
PET_EXACT_OR_SUB = (
    "pet ", "vorki", "olmlet", "lil' zik", "tumeken's guardian", "baby mole",
    "prince black dragon", "vet'ion jr.", "spiderling", "callisto cub",
    "scorpia's offspring", "kalphite princess", "nexling", "little nightmare",
    "sraracha", "ikkle hydra", "hellpuppy", "abyssal orphan",
    "youngllef", "skotos", "tiny tempor", "phoenix", "smolcano", "muphin",
    "lil'viathan", "scurry", "huberte",
    "smol heredit", "tzrek-jad", "jal-nib-rek",
)
PET_EXACT = {"dom", "yami", "nid", "moxi", "bran", "wisp", "baron", "butch", "noon", "midnight"}
RELATED_KEYWORDS = (
    "jar of ", "head", "heads", "key", "totem", "shard", "dust", "ornament kit",
    "contract", "scroll", "tablet", "thread", "icon", "pearl", "egg", "essence",
    "ca ", "clue scroll", "brimstone", "larran", "crystal shard", "frozen tear",
    "sunfire splinters", "tokkul", "spirit flakes", "mossy", "giant key",
    "champion scroll", "notes", "journal", "tattered", "diary", "schematic",
    "flyer", "page", "bone", "hide", "chinchompa", "ensouled", "catalyst",
    "maggot egg", "desiccated", "blood shard", "ancient blood", "sanguine",
    "holy ornament", "chromium ingot", "awakener's orb", "vestige",
)
UNIQUE_KEYWORDS = (
    "hilt", "visage", "ring", "mask", "helm", "coif", "hat", "hood", "faceguard",
    "chestplate", "platebody", "body", "top", "hauberk", "cuirass", "leathertop",
    "robetop", "chest", "tassets", "platelegs", "plateskirt", "legs", "chaps",
    "chainskirt", "bottoms", "bottom", "robeskirt", "skirt", "chausses", "legguards",
    "boots", "treads", "gloves", "vambraces", "bracers", "staff", "wand", "sceptre",
    "trident", "shadow", "bow", "crossbow", "blowpipe", "ballista", "atlatl",
    "sword", "blade", "rapier", "scimitar", "mace", "axe", "halberd", "lance",
    "scythe", "fang", "claws", "spear", "hasta", "whip", "bludgeon", "cudgel",
    "maul", "warhammer", "defender", "ward", "shield", "buckler", "tome", "horn",
    "amulet", "necklace", "enhanced crystal", "crystal armour seed", "crystal weapon seed",
    "crystal tool seed", "crystal teleport seed", "elixir", "sigil", "prayer scroll",
    "insignia", "bulwark", "macuahuitl", "noxious", "araxyte", "oathplate",
    "orb", "virtus", "masori", "torva", "ancestral", "inquisitor",
    "justiciar", "armadyl", "bandos", "zamorak", "saradomin", "ahrim", "karil",
    "dharok", "guthan", "torag", "verac", "blood moon", "blue moon", "eclipse moon",
    "dragon chainbody", "dragon pickaxe", "dragon 2h", "dragon axe", "dragon harpoon",
    "dragon limb", "dragonbone", "eternal", "pegasian", "primordial", "smouldering",
    "arcane", "spectral", "elysian", "zenyte", "synapse",
    "eye of ayak", "confliction", "soulflame", "tonalztics", "sunfire fanatic",
    "venator shard", "skeletal", "draconic", "wyvern", "basilisk", "hydra",
    "abyssal dagger", "abyssal whip", "kraken tentacle", "occult", "serpentine",
    "magic fang", "tanzanite", "mutagen", "voidwaker", "gem", "claw",
    "leather", "tail", "pommel", "point", "belle's folly", "quiver", "cape",
    "soulreaper", "magus", "bellator", "ultor", "venator ring", "siren's",
    "leviathan's lure", "executioner's", "eye of the duke", "thread of elidinis",
    "lightbearer", "osmumten", "elidinis", "tumeken", "zaryte", "nihil horn",
    "tormented", "heavy frame", "light frame", "monkey tail", "spring",
    "granite", "tourmaline", "black core", "nightmare staff", "harmonised",
    "eldritch", "volatile", "sarachnis", "giant club", "bryophyta",
    "aether", "diabolic", "surge", "mokhaiotl", "demonic",
    "ring of the gods", "treasonous", "tyrannical", "berserker", "seers", "archers", "warrior ring",
)


def http_get_json(url: str, retries: int = 4) -> Any:
    last_err: Exception | None = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except (urllib.error.HTTPError, urllib.error.URLError, TimeoutError) as e:
            last_err = e
            time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"GET failed for {url}: {last_err}")


def fetch_bucket_all(bucket_name: str, fields: list[str], where_page: str | None = None, limit: int = 500) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    offset = 0
    sel = ",".join(f'"{f}"' for f in fields)
    where_clause = f'.where("page_name","{where_page}")' if where_page else ""
    while True:
        q = f'bucket("{bucket_name}").select({sel}){where_clause}.limit({limit}).offset({offset}).run()'
        params = urllib.parse.urlencode({"action": "bucket", "query": q, "format": "json"})
        data = http_get_json(f"{WIKI_API}?{params}")
        batch = data.get("bucket", [])
        if not batch:
            break
        rows.extend(batch)
        if len(batch) < limit:
            break
        offset += limit
        time.sleep(0.15)
    return rows


def parse_rarity_prob(rarity_text: str) -> float:
    rt = (rarity_text or "").strip().lower().replace(",", "").replace(";", " ")
    if not rt:
        return 0.0
    if "always" in rt:
        return 1.0
    # Match fraction like 1/512 or 2/150 or 1/2015.75
    m = re.search(r"(\d+(?:\.\d+)?)\s*/\s*(\d+(?:\.\d+)?)", rt)
    if m:
        num = float(m.group(1))
        den = float(m.group(2))
        if den > 0:
            return min(1.0, num / den)
    # Match percentage like 5%
    pm = re.search(r"(\d+(?:\.\d+)?)\s*%", rt)
    if pm:
        return min(1.0, float(pm.group(1)) / 100.0)
    return 0.0


def parse_avg_qty(qty_text: str) -> float:
    qt = (qty_text or "1").strip().replace(",", "").replace("–", "-").replace("—", "-")
    if not qt:
        return 1.0
    m = re.search(r"(\d+(?:\.\d+)?)\s*-\s*(\d+(?:\.\d+)?)", qt)
    if m:
        return (float(m.group(1)) + float(m.group(2))) / 2.0
    nm = re.search(r"(\d+(?:\.\d+)?)", qt)
    if nm:
        return max(1.0, float(nm.group(1)))
    return 1.0


def clean_method_label(page_name: str, boss_name: str) -> str:
    label = page_name.replace("Money making guide/", "").strip()
    paren = re.search(r"\(([^)]+)\)", label)
    if paren:
        return paren.group(1).strip()[:32]
    if "killing" in label.lower():
        return "Standard"
    if "completing" in label.lower():
        return "Completion"
    return label[:28] if label.lower() != boss_name.lower() else "Standard"


def lookup_ge(name: str, ge_by_name: dict[str, dict[str, Any]]) -> dict[str, Any] | None:
    low = name.strip().lower()
    if low in ge_by_name:
        return ge_by_name[low]
    # Try stripping (noted), (uncharged), (empty), (damaged), (inactive)
    for suf in (" (noted)", " (uncharged)", " (empty)", " (damaged)", " (inactive)", " (tarnished)", " (f)", " (u)"):
        base = low.replace(suf, "").strip()
        if base in ge_by_name:
            return ge_by_name[base]
    # Try adding common GE suffixes
    for suf in (" (uncharged)", " (empty)", " (10)", " (4)", "(4)", "(6)", " (inactive)"):
        if (low + suf) in ge_by_name:
            return ge_by_name[low + suf]
    return None


def classify_drop(name: str, rarity_text: str, prob: float, ge_price: int, is_tradeable: bool, pet_name_lower: str) -> str:
    low = name.lower()
    # Ignore junk / coins-under-1000 / blank
    if not low or low == "nothing":
        return "ignore"
    if pet_name_lower and low == pet_name_lower:
        return "p"
    if (low in PET_EXACT or any(pk in low for pk in PET_EXACT_OR_SUB)) and prob <= 0.02:
        return "p"
    # Exclude raw fish, farming seeds, and common alchables from Uniques!
    if low.startswith(("raw ", "cooked ", "grimy ", "uncut ", "rune ", "adamant ", "mithril ", "iron ", "steel ", "black ", "bronze ")):
        if "void" not in low and "tourmaline" not in low and "core" not in low and "mask" not in low:
            return "v"
    if low.endswith(" seed") and not any(x in low for x in ("crystal", "enhanced")):
        return "v"
    if low in ("shield left half", "dragon spear", "dragon med helm", "dragon battleaxe", "dragon plateskirt", "dragon platelegs", "dragon dagger", "dragon longsword", "dragon scimitar", "dragonstone", "dragon bones", "superior dragon bones", "black dragonhide", "blue dragonhide", "green dragonhide", "big bones", "bones"):
        return "v"
    # Jars, heads, keys, transmogs, untradeable lore/utility items -> Related
    if "jar of " in low or low.endswith("'s head") or low.endswith(" heads") or "ornament kit" in low or "mutagen" in low or "metamorphic" in low:
        return "r"
    if any(k in low for k in ("clue scroll", "key", "totem", "contract", "tablet", "thread of elidinis", "frozen tear", "chronicle", "schematic", "flyer", "ensouled", "champion scroll", "maggot egg", "desiccated")):
        return "r"
    # Signature uniques (tradeable or iconic untradeables like Fire cape, Infernal cape, Dizana's quiver)
    if any(uk in low for uk in UNIQUE_KEYWORDS):
        # Avoid classifying regular rune/dragon/adamant armour or bolts as boss uniques unless rare
        if low.startswith(("rune ", "adamant ", "mithril ", "iron ", "steel ", "black ", "bronze ")):
            return "v"
        if low.startswith("dragon ") and not any(x in low for x in ("pickaxe", "chainbody", "axe", "harpoon", "hunter", "claws", "warhammer", "limb", "bone", "platebody", "full helm", "kiteshield", "crossbow", "2h sword", "metal lump", "lump")):
            return "v"
        if low in ("uncut dragonstone", "dragon bones", "superior dragon bones", "black dragonhide", "blue dragonhide", "green dragonhide", "big bones", "bones", "dragonstone"):
            return "v"
        if "bolts" in low or "arrow" in low or "dart" in low or "javelin" in low or "rune" in low and ("death rune" in low or "blood rune" in low or "soul rune" in low or "chaos rune" in low or "wrath rune" in low or "nature rune" in low or "law rune" in low or "astral rune" in low or "cosmic rune" in low):
            return "v"
        return "u"
    if not is_tradeable:
        return "r" if (prob <= 0.1 or "always" in rarity_text.lower()) else "ignore"
    return "v"


def main() -> int:
    if not os.path.exists(DATA_PATH):
        print(f"ERROR: {DATA_PATH} not found. Run scrape_osrs_wiki.py first.", file=sys.stderr)
        return 1

    with open(DATA_PATH, encoding="utf-8") as f:
        data = json.load(f)
    bosses: list[dict[str, Any]] = data["bosses"]
    print(f"Loaded {len(bosses)} bosses from boss_data.json")

    print("1/4 Fetching live GE mapping & prices...")
    mapping = http_get_json(PRICES_MAPPING_URL)
    latest = http_get_json(PRICES_LATEST_URL).get("data", {})
    ge_by_name: dict[str, dict[str, Any]] = {}
    for row in mapping:
        nm = row.get("name", "")
        if not nm:
            continue
        gid = int(row["id"])
        p_info = latest.get(str(gid), {})
        high = p_info.get("high") or 0
        low = p_info.get("low") or 0
        price = int(round((high + low) / 2)) if (high and low) else int(high or low or row.get("value") or 0)
        ge_by_name[nm.lower()] = {"gid": gid, "name": nm, "price": price}
    print(f"    Loaded {len(ge_by_name)} GE items.")

    print("2/4 Fetching ALL Money Making Guide rows from Wiki Bucket...")
    mmg_rows = fetch_bucket_all("money_making_guide", ["page_name", "value", "json"], limit=500)
    # Deduplicate & parse valid rows
    mmg_parsed: list[dict[str, Any]] = []
    seen_mmg: set[str] = set()
    for row in mmg_rows:
        pn = str(row.get("page_name", "")).strip()
        if not pn or pn.lower() in seen_mmg:
            continue
        seen_mmg.add(pn.lower())
        raw_json = row.get("json") or ""
        try:
            j = json.loads(raw_json) if raw_json else {}
        except json.JSONDecodeError:
            j = {}
        prices = j.get("prices") or {}
        gp_hr = int(round(float(row.get("value") or prices.get("default_value") or 0)))
        if gp_hr <= 0:
            continue
        kph = float(prices.get("default_kph") or 0)
        out_kill = float(prices.get("output_perkill") or 0)
        in_kill = float(prices.get("input_perkill") or 0)
        in_hr = float(prices.get("input_perhour") or 0)
        out_hr = float(prices.get("output_perhour") or 0)
        total_in_kill = in_kill + (in_hr / kph if kph > 0 else 0)
        total_out_kill = out_kill + (out_hr / kph if kph > 0 else 0)
        gp_kill = int(round(gp_hr / kph)) if kph > 0 else 0
        mmg_parsed.append({
            "page": pn,
            "gpHr": gp_hr,
            "kph": round(kph, 1) if kph else 0.0,
            "gpKill": gp_kill,
            "outKill": int(round(total_out_kill)),
            "inKill": int(round(total_in_kill)),
        })
    print(f"    Parsed {len(mmg_parsed)} valid money making guides.")

    # Match each boss to its MMG entries (exclude non-killing guides like "Creating Barrows teleport tablets")
    mmg_matched = 0
    for b in bosses:
        bid = b["id"]
        pats = MMG_MATCH_MAP.get(bid, [b["n"].lower()])
        matches: list[dict[str, Any]] = []
        for m in mmg_parsed:
            low_p = m["page"].lower()
            if any(bad in low_p for bad in ("teleport tablet", "exchanging", "creating ", "contract of ", "wave 1)", "experience")):
                continue
            if any(pat in low_p for pat in pats):
                # Avoid matching "Chambers of Xeric" twice or "Calvar'ion" onto "Vet'ion"
                if bid == "gauntlet" and "corrupted" in low_p:
                    continue
                if bid == "nightmare" and "phosani" in low_p:
                    continue
                matches.append({
                    "method": clean_method_label(m["page"], b["n"]),
                    "page": m["page"],
                    "gpHr": m["gpHr"],
                    "kph": m["kph"],
                    "gpKill": m["gpKill"],
                    "outKill": m["outKill"],
                    "inKill": m["inKill"],
                })
        # Deduplicate identical method names keeping highest gpHr
        by_method: dict[str, dict[str, Any]] = {}
        for x in matches:
            mk = x["method"].lower()
            if mk not in by_method or x["gpHr"] > by_method[mk]["gpHr"]:
                by_method[mk] = x
        sorted_m = sorted(by_method.values(), key=lambda x: x["gpHr"], reverse=True)
        if sorted_m:
            best = sorted_m[0]
            best["alts"] = [
                {"method": a["method"], "gpHr": a["gpHr"], "kph": a["kph"], "gpKill": a["gpKill"], "page": a["page"]}
                for a in sorted_m[1:4]
            ]
            b["mm"] = best
            mmg_matched += 1
        else:
            b.pop("mm", None)
    print(f"    Matched Money Making Guides for {mmg_matched}/{len(bosses)} bosses.")

    print("3/4 Fetching boss Dropsline tables from Wiki Bucket...")
    drops_matched = 0
    pets_matched = 0
    total_uniques = 0
    total_drops = 0

    for idx, b in enumerate(bosses):
        bid = b["id"]
        pet_fallback = PET_MAP.get(bid)
        pet_name_lower = pet_fallback[0].lower() if pet_fallback else ""

        sources = DROPS_SOURCE_MAP.get(bid, [b["wt"]])
        raw_drops: list[dict[str, Any]] = []
        for src in sources:
            try:
                rows = fetch_bucket_all("dropsline", ["item_name", "drop_json"], where_page=src, limit=500)
                raw_drops.extend(rows)
            except Exception as e:
                print(f"    [warn] Dropsline error for {src}: {e}", file=sys.stderr)
            time.sleep(0.08)

        # Deduplicate by item name keeping best/highest-rate entry
        dedup: dict[str, dict[str, Any]] = {}
        for row in raw_drops:
            nm = str(row.get("item_name", "")).strip()
            if not nm or nm.lower() in ("nothing", "blank"):
                continue
            try:
                dj = json.loads(row.get("drop_json") or "{}")
            except json.JSONDecodeError:
                dj = {}
            rarity_txt = str(dj.get("Rarity") or "").strip()
            qty_txt = str(dj.get("Drop Quantity") or "1").strip()
            prob = parse_rarity_prob(rarity_txt)
            avg_qty = parse_avg_qty(qty_txt)
            ge = lookup_ge(nm, ge_by_name)
            is_tradeable = ge is not None
            price = ge["price"] if ge else 0
            gid = ge["gid"] if ge else 0
            # Coins special case
            if nm.lower() == "coins":
                price = 1
                is_tradeable = True

            kind = classify_drop(nm, rarity_txt, prob, price, is_tradeable, pet_name_lower)
            if kind == "ignore":
                continue

            ev_mult = prob * avg_qty if (prob > 0 and avg_qty > 0) else 0.0
            entry = {
                "n": nm,
                "g": gid,
                "p": price,
                "t": is_tradeable,
                "r": rarity_txt[:22] if rarity_txt else "Varies",
                "q": qty_txt[:18] if qty_txt else "1",
                "ev": round(ev_mult, 6),
                "k": kind,
            }
            key = nm.lower()
            prev = dedup.get(key)
            if prev is None or (entry["ev"] * max(entry["p"], 1) > prev["ev"] * max(prev["p"], 1)):
                dedup[key] = entry

        # Apply curated fallback if encounter has no Dropsline rows (or custom reward mechanics like Fight Cave/Inferno/GG)
        if (not dedup or bid in ("tztok_jad", "inferno", "grotesque_guardians")) and bid in CURATED_FALLBACK_DROPS:
            for fd in CURATED_FALLBACK_DROPS[bid]:
                nm = fd["n"]
                ge = lookup_ge(nm, ge_by_name)
                prob = parse_rarity_prob(fd.get("r", ""))
                avg_qty = parse_avg_qty(fd.get("q", "1"))
                dedup[nm.lower()] = {
                    "n": nm,
                    "g": ge["gid"] if ge else 0,
                    "p": ge["price"] if ge else 0,
                    "t": ge is not None,
                    "r": fd.get("r", "Varies"),
                    "q": fd.get("q", "1"),
                    "ev": round(prob * avg_qty, 6) if prob > 0 else 0.0,
                    "k": fd.get("k", "u"),
                }

        # Ensure boss pet is present cleanly (always prefer canonical PET_MAP rate if Dropsline matches weirdly)
        pets = [d for d in dedup.values() if d["k"] == "p"]
        if pet_fallback:
            b["pet"] = {"n": pet_fallback[0], "r": pet_fallback[1]}
        elif pets:
            b["pet"] = {"n": pets[0]["n"], "r": pets[0]["r"]}
        else:
            b.pop("pet", None)

        if "pet" in b:
            pets_matched += 1

        # Partition & sort cleanly, keeping APK tiny and signal super high!
        uniques = sorted(
            [d for d in dedup.values() if d["k"] == "u"],
            key=lambda x: (x["p"], x["ev"]),
            reverse=True,
        )[:16]
        related = sorted(
            [d for d in dedup.values() if d["k"] == "r"],
            key=lambda x: (x["p"], 0 if "jar" in x["n"].lower() else 1, x["n"]),
            reverse=True,
        )[:10]
        # Top valuable drops by EV/kill (with fallback to raw GE price)
        valuable = sorted(
            [d for d in dedup.values() if d["k"] == "v" and (d["p"] * max(parse_avg_qty(d["q"]), 1.0) >= 5_000 or d["ev"] * d["p"] >= 1_000)],
            key=lambda x: (x["ev"] * x["p"], x["p"]),
            reverse=True,
        )[:10]

        combined = uniques + valuable + related
        # Drop zero-valued fields to keep JSON ultra-compact
        compact_drops = []
        for d in combined:
            cd: dict[str, Any] = {"n": d["n"], "k": d["k"], "r": d["r"]}
            if d["g"]:
                cd["g"] = d["g"]
            if d["p"]:
                cd["p"] = d["p"]
            if not d["t"]:
                cd["t"] = False
            if d["q"] and d["q"] != "1":
                cd["q"] = d["q"]
            if d["ev"] > 0 and d["p"] > 0:
                cd["ev"] = d["ev"]
            compact_drops.append(cd)

        b["drops"] = compact_drops
        if compact_drops:
            drops_matched += 1
        total_uniques += len(uniques)
        total_drops += len(compact_drops)

        if (idx + 1) % 15 == 0 or (idx + 1) == len(bosses):
            print(f"    Processed {idx + 1}/{len(bosses)} bosses...")

    # Save enriched JSON
    data["schemaVersion"] = 2
    print(f"4/4 Saving enriched dataset to {DATA_PATH} ...")
    with open(DATA_PATH, "w", encoding="utf-8") as f:
        json.dump(data, f, separators=(",", ":"), ensure_ascii=False)

    raw_size = os.path.getsize(DATA_PATH)
    with open(DATA_PATH, "rb") as f:
        comp_size = len(zlib.compress(f.read(), level=9))

    print("\n=== ENRICHMENT SUMMARY ===")
    print(f"Bosses with MMG profit : {mmg_matched}/{len(bosses)}")
    print(f"Bosses with drops      : {drops_matched}/{len(bosses)}")
    print(f"Bosses with pets       : {pets_matched}/{len(bosses)}")
    print(f"Total uniques stored   : {total_uniques}")
    print(f"Total drops stored     : {total_drops}")
    print(f"Raw JSON size          : {raw_size:,} bytes ({raw_size / 1024:.1f} KB)")
    print(f"Deflate size (in APK)  : {comp_size:,} bytes ({comp_size / 1024:.1f} KB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
