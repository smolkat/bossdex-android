package com.smolkat.bossdex.core

import kotlin.math.floor
import kotlin.math.max

object CombatCalc {

    val COMBAT_SKILLS = listOf("Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic")

    val ALL_SKILLS = listOf(
        "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic",
        "Cooking", "Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting",
        "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
        "Runecraft", "Hunter", "Construction", "Sailing"
    )

    val SHORT_NAMES = mapOf(
        "Attack" to "ATK", "Defence" to "DEF", "Strength" to "STR",
        "Hitpoints" to "HP", "Ranged" to "RNG", "Prayer" to "PRY", "Magic" to "MAG",
        "Cooking" to "CKG", "Woodcutting" to "WC", "Fletching" to "FLT",
        "Fishing" to "FSH", "Firemaking" to "FM", "Crafting" to "CRF",
        "Smithing" to "SMH", "Mining" to "MIN", "Herblore" to "HRB",
        "Agility" to "AGI", "Thieving" to "THV", "Slayer" to "SLY",
        "Farming" to "FRM", "Runecraft" to "RC", "Hunter" to "HNT",
        "Construction" to "CON", "Sailing" to "SAI"
    )

    /**
     * Exact Old School RuneScape combat level formula.
     */
    fun combatLevel(levels: Map<String, Int>): Int {
        val att = (levels["Attack"] ?: 1).coerceIn(1, 99)
        val def = (levels["Defence"] ?: 1).coerceIn(1, 99)
        val str = (levels["Strength"] ?: 1).coerceIn(1, 99)
        val hp = (levels["Hitpoints"] ?: 10).coerceIn(10, 99)
        val rng = (levels["Ranged"] ?: 1).coerceIn(1, 99)
        val pry = (levels["Prayer"] ?: 1).coerceIn(1, 99)
        val mag = (levels["Magic"] ?: 1).coerceIn(1, 99)

        val base = 0.25 * (def + hp + floor(pry / 2.0))
        val melee = 0.325 * (att + str)
        val ranged = 0.325 * floor(1.5 * rng)
        val magic = 0.325 * floor(1.5 * mag)
        return floor(base + max(melee, max(ranged, magic))).toInt().coerceIn(3, 126)
    }

    fun formatGp(amount: Long): String {
        val abs = if (amount < 0L) -amount else amount
        val prefix = if (amount < 0L) "-" else ""
        return when {
            abs >= 1_000_000_000L -> {
                val b = abs / 1_000_000_000.0
                if (b >= 10.0) "$prefix${formatOneDec(b)}B" else "$prefix${formatTwoDec(b)}B"
            }
            abs >= 1_000_000L -> {
                val m = abs / 1_000_000.0
                if (m >= 100.0) "$prefix${m.toLong()}M" else "$prefix${formatOneDec(m)}M"
            }
            abs >= 1_000L -> {
                val k = abs / 1_000.0
                if (k >= 100.0) "$prefix${k.toLong()}K" else "$prefix${formatOneDec(k)}K"
            }
            else -> "$prefix$abs gp"
        }
    }

    fun formatInt(value: Int): String {
        val s = value.toString()
        val sb = StringBuilder()
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0 && s[i - 1] != '-') {
                sb.append(',')
            }
            sb.append(s[i])
        }
        return sb.toString()
    }

    /**
     * Parses user budget strings like "15m", "2.5b", "500k", "1200000", "50M GP".
     */
    fun parseGp(raw: String): Long? {
        val cleaned = raw.trim().lowercase()
            .replace(",", "")
            .replace(" ", "")
            .removeSuffix("gp")
        if (cleaned.isEmpty()) return null
        val mult = when {
            cleaned.endsWith("b") -> 1_000_000_000.0
            cleaned.endsWith("m") -> 1_000_000.0
            cleaned.endsWith("k") -> 1_000.0
            else -> 1.0
        }
        val numPart = if (mult > 1.0) cleaned.dropLast(1) else cleaned
        val parsed = numPart.toDoubleOrNull() ?: return null
        if (parsed < 0.0) return null
        val result = parsed * mult
        return if (result > Long.MAX_VALUE / 2) 10_000_000_000L else result.toLong()
    }

    fun shortSkill(skill: String): String = SHORT_NAMES[skill] ?: skill.take(3).uppercase()

    private fun formatOneDec(v: Double): String {
        val tenths = kotlin.math.round(v * 10.0).toLong()
        val whole = tenths / 10L
        val frac = tenths % 10L
        return if (frac == 0L) "$whole" else "$whole.$frac"
    }

    private fun formatTwoDec(v: Double): String {
        val hundredths = kotlin.math.round(v * 100.0).toLong()
        val whole = hundredths / 100L
        val frac = hundredths % 100L
        return if (frac == 0L) "$whole" else "$whole.${frac.toString().padStart(2, '0')}"
    }
}
