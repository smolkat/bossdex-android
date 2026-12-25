package com.smolkat.bossdex.core

object BossRecommender {

    // Fallback baseline target combat stats by progression tier when a Wiki page
    // omits explicit == Suggested skills ==.
    private val TIER_FALLBACK_COMBAT = mapOf(
        ProgressionTier.EARLY to 55,
        ProgressionTier.MID to 75,
        ProgressionTier.LATE to 85,
        ProgressionTier.ENDGAME to 92,
        ProgressionTier.MASTER to 96
    )

    private val TIER_FALLBACK_HP = mapOf(
        ProgressionTier.EARLY to 50,
        ProgressionTier.MID to 70,
        ProgressionTier.LATE to 82,
        ProgressionTier.ENDGAME to 90,
        ProgressionTier.MASTER to 95
    )

    fun evaluate(
        boss: BossData,
        db: BossDatabase,
        profile: PlayerProfile,
        completedQuests: Set<String>
    ): BossEvaluation {
        val kc = profile.kcFor(boss.hiscoreName)

        // 1. Check hard skill requirements (Slayer level, Mining/Firemaking/Fishing for skilling bosses, etc.)
        val missingHard = boss.hardReqSkills.entries
            .map { (skill, req) -> SkillGap(skill, profile.levelOf(skill), req) }
            .filter { !it.met && profile.isImported }
            .sortedByDescending { it.delta }

        // 2. Check required quests AND each quest's own skill requirements
        val questChecks = boss.quests.map { qName ->
            val done = completedQuests.any { it.equals(qName, ignoreCase = true) }
            val qd = db.quests[qName] ?: db.quests.entries.firstOrNull {
                it.key.equals(qName, ignoreCase = true)
            }?.value
            val missingQSkills = if (!done && profile.isImported && qd != null) {
                qd.skillReqs.entries
                    .filter { (sk, req) -> profile.levelOf(sk) < req }
                    .map { it.key to it.value }
                    .sortedByDescending { it.second }
            } else emptyList()
            QuestRequirementCheck(qName, done, qd, missingQSkills)
        }

        // 3. Pick best combat style label based on player stats & boss loadouts
        val bestStyle = detectBestStyle(boss, db, profile)

        // 4. Compute suggested skill gaps
        val suggestedGaps = mutableListOf<SkillGap>()
        if (profile.isImported) {
            if (boss.suggestedSkills.isNotEmpty()) {
                for ((skill, target) in boss.suggestedSkills) {
                    // For skilling bosses always include; for combat bosses ignore optional PoH Construction > 80
                    if (skill == "Construction" && boss.category != "Skilling") continue
                    // Only compare relevant main combat style if boss offers choice
                    val gap = SkillGap(skill, profile.levelOf(skill), target)
                    if (!gap.met) suggestedGaps.add(gap)
                }
            } else if (boss.category != "Skilling") {
                val targetOff = TIER_FALLBACK_COMBAT[boss.tier] ?: 75
                val targetHp = TIER_FALLBACK_HP[boss.tier] ?: 70
                val bestOffLevel = maxOf(
                    profile.levelOf("Ranged"),
                    profile.levelOf("Magic"),
                    minOf(profile.levelOf("Attack"), profile.levelOf("Strength"))
                )
                if (bestOffLevel < targetOff) {
                    suggestedGaps.add(SkillGap(bestStyle, bestOffLevel, targetOff))
                }
                val hpLvl = profile.levelOf("Hitpoints")
                if (hpLvl < targetHp) {
                    suggestedGaps.add(SkillGap("Hitpoints", hpLvl, targetHp))
                }
                val pryTarget = when (boss.tier) {
                    ProgressionTier.EARLY -> 43
                    ProgressionTier.MID -> 43
                    ProgressionTier.LATE -> 70
                    ProgressionTier.ENDGAME -> 74
                    ProgressionTier.MASTER -> 77
                }
                val pryLvl = profile.levelOf("Prayer")
                if (pryLvl < pryTarget) {
                    suggestedGaps.add(SkillGap("Prayer", pryLvl, pryTarget))
                }
            }
        }
        suggestedGaps.sortByDescending { it.delta }

        // 5. Compute readiness score (0..100) and status
        val totalPenalty: Int
        val status: ReadinessStatus
        val score: Int
        val reason: String

        if (!profile.isImported) {
            // Neutral browse mode when no Hiscores imported yet
            status = when {
                boss.quests.isNotEmpty() || boss.slayerReq >= 75 -> ReadinessStatus.DOABLE
                boss.tier == ProgressionTier.MASTER -> ReadinessStatus.STRETCH
                else -> ReadinessStatus.READY
            }
            score = (100 - boss.tier.rank * 15).coerceIn(30, 95)
            reason = when {
                boss.slayerReq > 0 && boss.quests.isNotEmpty() ->
                    "${boss.slayerReq} Slayer • ${boss.quests.first()}"
                boss.slayerReq > 0 -> "Requires ${boss.slayerReq} Slayer"
                boss.quests.isNotEmpty() -> "Requires ${boss.quests.joinToString(", ")}"
                else -> "Import Hiscores to personalize"
            }
        } else {
            val hardPenalty = missingHard.sumOf { (it.delta * 3).coerceAtMost(45) }
            val unmetQuests = questChecks.filter { !it.completed }
            val questSkillMissing = unmetQuests.sumOf { it.missingSkills.size }
            val softPenalty = suggestedGaps.take(5).sumOf { it.delta.coerceAtMost(30) }

            // Bonus if player already has KC on this boss (proven doable!)
            val kcBonus = if (kc > 0) 12 else 0

            // Check combat level delta against tier expectation
            val tierCbTarget = when (boss.tier) {
                ProgressionTier.EARLY -> 50
                ProgressionTier.MID -> 80
                ProgressionTier.LATE -> 98
                ProgressionTier.ENDGAME -> 110
                ProgressionTier.MASTER -> 116
            }
            val cbGap = if (boss.category == "Skilling") 0 else (tierCbTarget - profile.combatLevel).coerceAtLeast(0)
            totalPenalty = hardPenalty + (if (unmetQuests.isNotEmpty()) 28 + questSkillMissing * 6 else 0) + (softPenalty * 0.9).toInt() + (cbGap * 0.8).toInt()
            score = (100 - totalPenalty + kcBonus).coerceIn(5, 100)

            status = when {
                missingHard.isNotEmpty() || (unmetQuests.isNotEmpty() && kc == 0) -> ReadinessStatus.LOCKED
                kc > 0 -> ReadinessStatus.READY
                score >= 76 && suggestedGaps.none { it.delta > 12 } -> ReadinessStatus.READY
                score >= 52 -> ReadinessStatus.DOABLE
                else -> ReadinessStatus.STRETCH
            }

            reason = when {
                missingHard.isNotEmpty() -> {
                    val g = missingHard.first()
                    "Locked: Need ${g.target} ${g.skill} (you: ${g.current})"
                }
                unmetQuests.isNotEmpty() && kc == 0 -> {
                    val q = unmetQuests.first()
                    if (q.missingSkills.isNotEmpty()) {
                        val ms = q.missingSkills.take(2).joinToString(", ") { "${it.second} ${it.first}" }
                        "Quest: ${q.questName} (need $ms)"
                    } else {
                        "Quest: ${q.questName} (stats met!)"
                    }
                }
                kc > 0 -> "${CombatCalc.formatInt(kc)} KC • ${boss.tier.shortLabel} boss"
                status == ReadinessStatus.READY -> "Great match for ${profile.combatLevel} CB ($bestStyle)"
                suggestedGaps.isNotEmpty() -> {
                    val g = suggestedGaps.first()
                    "Suggested: ${g.target} ${g.skill} (${g.delta} away)"
                }
                else -> "Viable with $bestStyle setup"
            }
        }

        return BossEvaluation(
            boss = boss,
            score = score,
            status = status,
            kc = kc,
            bestStyle = bestStyle,
            missingHardSkills = missingHard,
            suggestedGaps = suggestedGaps,
            questChecks = questChecks,
            reasonLine = reason
        )
    }

    /**
     * Ranks bosses specifically for the user's current account level:
     * best-matched unlocked bosses first, then doable/stretch, then locked bosses.
     */
    fun rankForPlayer(
        db: BossDatabase,
        profile: PlayerProfile,
        completedQuests: Set<String>
    ): List<BossEvaluation> {
        val evals = db.bosses.map { evaluate(it, db, profile, completedQuests) }
        if (!profile.isImported) {
            return evals.sortedBy { it.boss.order }
        }
        val playerTier = estimatedTier(profile)
        return evals.sortedWith(
            compareBy<BossEvaluation> { statusRank(it.status) }
                .thenByDescending { ev ->
                    // Favor bosses near the player's current progression sweet spot
                    val tierDist = kotlin.math.abs(ev.boss.tier.rank - playerTier.rank)
                    val sweetSpot = when (tierDist) {
                        0 -> 26
                        1 -> if (ev.boss.tier.rank > playerTier.rank) 18 else 10
                        else -> 0
                    }
                    // Slight nudge for unkilled bosses in the player's tier
                    val freshBonus = if (ev.kc == 0 && ev.status == ReadinessStatus.READY) 8 else 0
                    ev.score + sweetSpot + freshBonus
                }
                .thenBy { it.boss.order }
        )
    }

    fun estimatedTier(profile: PlayerProfile): ProgressionTier {
        if (!profile.isImported) return ProgressionTier.EARLY
        val cb = profile.combatLevel
        return when {
            cb < 72 -> ProgressionTier.EARLY
            cb < 94 -> ProgressionTier.MID
            cb < 109 -> ProgressionTier.LATE
            cb < 118 -> ProgressionTier.ENDGAME
            else -> ProgressionTier.MASTER
        }
    }

    fun nextProgressionBoss(
        evals: List<BossEvaluation>
    ): BossEvaluation? {
        // Prefer the earliest unkilled boss that is READY or DOABLE
        return evals
            .sortedBy { it.boss.order }
            .firstOrNull { it.kc == 0 && (it.status == ReadinessStatus.READY || it.status == ReadinessStatus.DOABLE) }
            ?: evals.sortedBy { it.boss.order }.firstOrNull { it.kc == 0 && it.status != ReadinessStatus.LOCKED }
            ?: evals.sortedBy { it.boss.order }.firstOrNull { it.kc == 0 }
    }

    private fun statusRank(status: ReadinessStatus): Int = when (status) {
        ReadinessStatus.READY -> 0
        ReadinessStatus.DOABLE -> 1
        ReadinessStatus.STRETCH -> 2
        ReadinessStatus.LOCKED -> 3
    }

    private fun detectBestStyle(boss: BossData, db: BossDatabase, profile: PlayerProfile): String {
        if (boss.category.equals("Skilling", ignoreCase = true)) return "Skilling"
        val curatedStyles = boss.loadouts
            .mapNotNull { StyleGearClassifier.classifyLoadoutStyle(it, db) }
            .distinct()
        if (curatedStyles.isEmpty()) {
            return StyleGearClassifier.recommendedStyle(boss, db, profile).label
        }
        if (curatedStyles.size == 1) return curatedStyles.first().label
        if (!profile.isImported) return curatedStyles.first().label

        val styleScore = mapOf(
            CombatStyle.MELEE to (profile.levelOf("Attack") + profile.levelOf("Strength")) / 2.0,
            CombatStyle.RANGED to profile.levelOf("Ranged").toDouble(),
            CombatStyle.MAGIC to profile.levelOf("Magic").toDouble()
        )
        return (curatedStyles.maxByOrNull { styleScore[it] ?: 0.0 } ?: curatedStyles.first()).label
    }
}
