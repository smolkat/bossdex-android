package com.smolkat.bossdex.core

enum class BossSort(val label: String, val shortLabel: String) {
    BEST_MATCH("Best Match", "Best Match"),
    PROFIT_DESC("Highest GP/hr", "GP/hr ↓"),
    READINESS_DESC("Readiness Score", "Ready %"),
    COMBAT_ASC("Lowest Combat Lv", "CB ↑"),
    COMBAT_DESC("Highest Combat Lv", "CB ↓"),
    KC_DESC("Most Kill Count", "KC ↓"),
    HIGHEST_DROP("Biggest Unique GP", "Top Drop"),
    NAME_ASC("Name (A–Z)", "A–Z")
}

enum class MinProfit(val label: String, val minGpHr: Long) {
    ANY("Any", 0L),
    K500("500K+", 500_000L),
    M1("1M+", 1_000_000L),
    M3("3M+", 3_000_000L),
    M5("5M+", 5_000_000L)
}

enum class AccessFilter(val label: String) {
    ANY("All"),
    MEMBERS("Members"),
    F2P("F2P")
}

data class BossFilterState(
    val query: String = "",
    val sort: BossSort = BossSort.BEST_MATCH,
    val statuses: Set<ReadinessStatus> = emptySet(),
    val tiers: Set<ProgressionTier> = emptySet(),
    val categories: Set<String> = emptySet(),
    val styles: Set<String> = emptySet(),
    val soloOnly: Boolean = false,
    val groupOnly: Boolean = false,
    val slayerTaskOnly: Boolean = false,
    val noQuestOnly: Boolean = false,
    val unkilledOnly: Boolean = false,
    val killedOnly: Boolean = false,
    val missingPetOnly: Boolean = false,
    val access: AccessFilter = AccessFilter.ANY,
    val minProfit: MinProfit = MinProfit.ANY
) {
    val activeCount: Int
        get() = statuses.size +
            tiers.size +
            categories.size +
            styles.size +
            (if (soloOnly) 1 else 0) +
            (if (groupOnly) 1 else 0) +
            (if (slayerTaskOnly) 1 else 0) +
            (if (noQuestOnly) 1 else 0) +
            (if (unkilledOnly) 1 else 0) +
            (if (killedOnly) 1 else 0) +
            (if (missingPetOnly) 1 else 0) +
            (if (access != AccessFilter.ANY) 1 else 0) +
            (if (minProfit != MinProfit.ANY) 1 else 0)

    val hasAnyActive: Boolean
        get() = activeCount > 0 || sort != BossSort.BEST_MATCH || query.isNotBlank()

    fun cleared(): BossFilterState = BossFilterState()

    fun signature(): String = buildString {
        append(query).append('|')
        append(sort.name).append('|')
        append(statuses.joinToString(",") { it.name }).append('|')
        append(tiers.joinToString(",") { it.name }).append('|')
        append(categories.sorted().joinToString(",")).append('|')
        append(styles.sorted().joinToString(",")).append('|')
        append(soloOnly).append(groupOnly).append(slayerTaskOnly).append(noQuestOnly)
        append(unkilledOnly).append(killedOnly).append(missingPetOnly)
        append(access.name).append('|').append(minProfit.name)
    }
}

object BossFilterEngine {

    val CATEGORIES = listOf(
        "World", "Instanced", "Wilderness", "Slayer",
        "Forgotten Four", "Raid", "Minigame", "Skilling", "Sporadic"
    )

    val STYLE_FILTERS = listOf("Melee", "Ranged", "Magic", "Elemental", "Dragonbane", "Demonbane")

    fun apply(
        evaluations: List<BossEvaluation>,
        filter: BossFilterState,
        obtainedPets: Set<String> = emptySet()
    ): List<BossEvaluation> {
        val tokens = filter.query
            .lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        val matched = evaluations.filter { ev ->
            val b = ev.boss

            if (filter.statuses.isNotEmpty() && ev.status !in filter.statuses) return@filter false
            if (filter.tiers.isNotEmpty() && b.tier !in filter.tiers) return@filter false
            if (filter.categories.isNotEmpty() && b.category !in filter.categories) return@filter false

            if (filter.soloOnly && !b.soloable) return@filter false
            if (filter.groupOnly && !b.groupRec) return@filter false
            if (filter.slayerTaskOnly && !(b.slayerTask || b.category == "Slayer" || b.slayerReq > 0)) return@filter false
            if (filter.noQuestOnly && b.quests.isNotEmpty()) return@filter false

            if (filter.unkilledOnly && ev.kc > 0) return@filter false
            if (filter.killedOnly && ev.kc <= 0) return@filter false
            if (filter.missingPetOnly && (b.pet == null || b.id in obtainedPets)) return@filter false

            when (filter.access) {
                AccessFilter.ANY -> {}
                AccessFilter.MEMBERS -> if (!b.members) return@filter false
                AccessFilter.F2P -> if (b.members) return@filter false
            }

            if (filter.minProfit != MinProfit.ANY && b.gpPerHour < filter.minProfit.minGpHr) return@filter false

            if (filter.styles.isNotEmpty()) {
                val matchesStyle = filter.styles.any { st ->
                    when (st) {
                        "Melee" -> b.loadouts.any { it.primaryStyle == "Melee" } ||
                            b.weaknesses.any { it.equals("Stab", true) || it.equals("Slash", true) || it.equals("Crush", true) }
                        "Ranged" -> b.loadouts.any { it.primaryStyle == "Ranged" } ||
                            b.weaknesses.any { it.contains("Ranged", true) }
                        "Magic" -> b.loadouts.any { it.primaryStyle == "Magic" } ||
                            b.weaknesses.any { it.equals("Magic", true) }
                        "Elemental" -> b.elemWeakness.isNotEmpty()
                        "Dragonbane" -> b.attributes.any { it.equals("dragon", true) } ||
                            b.mechanics.any { it.contains("Dragonbane", true) }
                        "Demonbane" -> b.attributes.any { it.equals("demon", true) } ||
                            b.mechanics.any { it.contains("Demonbane", true) }
                        else -> true
                    }
                }
                if (!matchesStyle) return@filter false
            }

            if (tokens.isNotEmpty()) {
                val haystack = buildSearchText(ev)
                if (!tokens.all { haystack.contains(it) }) return@filter false
            }

            true
        }

        return when (filter.sort) {
            BossSort.BEST_MATCH -> matched
            BossSort.PROFIT_DESC -> matched.sortedWith(
                compareByDescending<BossEvaluation> { it.boss.gpPerHour }
                    .thenByDescending { it.score }
            )
            BossSort.READINESS_DESC -> matched.sortedWith(
                compareByDescending<BossEvaluation> { it.score }
                    .thenBy { it.boss.order }
            )
            BossSort.COMBAT_ASC -> matched.sortedWith(
                compareBy<BossEvaluation> { if (it.boss.combatLevel > 0) it.boss.combatLevel else Int.MAX_VALUE }
                    .thenBy { it.boss.order }
            )
            BossSort.COMBAT_DESC -> matched.sortedByDescending { it.boss.combatLevel }
            BossSort.KC_DESC -> matched.sortedWith(
                compareByDescending<BossEvaluation> { it.kc }
                    .thenBy { it.boss.order }
            )
            BossSort.HIGHEST_DROP -> matched.sortedByDescending { ev ->
                ev.boss.uniqueDrops.maxOfOrNull { it.price } ?: 0L
            }
            BossSort.NAME_ASC -> matched.sortedBy { it.boss.name.lowercase() }
        }
    }

    private fun buildSearchText(ev: BossEvaluation): String {
        val b = ev.boss
        return buildString(256) {
            append(b.name).append(' ')
            append(b.category).append(' ')
            append(b.tier.label).append(' ')
            append(b.location).append(' ')
            b.weaknesses.forEach { append(it).append(' ') }
            if (b.elemWeakness.isNotEmpty()) append(b.elemWeakness).append(' ')
            b.attributes.forEach { append(it).append(' ') }
            b.quests.forEach { append(it).append(' ') }
            b.mechanics.forEach { append(it).append(' ') }
            b.pet?.let { append(it.name).append(' ') }
            b.drops.forEach { append(it.name).append(' ') }
            if (!b.members) append("f2p free ")
            if (b.slayerReq > 0 || b.slayerTask) append("slayer ")
            if (b.soloable) append("solo ")
            if (b.groupRec) append("group team ")
        }.lowercase()
    }
}
