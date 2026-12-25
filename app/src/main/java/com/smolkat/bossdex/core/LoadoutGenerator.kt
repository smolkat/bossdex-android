package com.smolkat.bossdex.core

object LoadoutGenerator {

    private val DISPLAY_SLOT_ORDER = listOf(
        EquipSlot.HEAD, EquipSlot.CAPE, EquipSlot.NECK, EquipSlot.AMMO,
        EquipSlot.WEAPON, EquipSlot.BODY, EquipSlot.SHIELD, EquipSlot.LEGS,
        EquipSlot.HANDS, EquipSlot.FEET, EquipSlot.RING, EquipSlot.SPECIAL
    )

    /**
     * Generates an optimal gear loadout for a boss style respecting:
     *  - Attack style compatibility (Melee / Ranged / Magic) & boss weakness
     *  - Budget GP (owned items cost 0 GP!)
     *  - Player skill requirements (when respectLevels == true)
     *  - Manual per-slot overrides/locks (switchable in the interactive equipment grid)
     *  - Two-handed weapon / shield slot freeing and cost refund
     *
     * Uses a greedy marginal-upgrade-value-per-GP optimizer starting from the
     * best free/owned/cheapest eligible option in each slot.
     */
    fun generate(
        boss: BossData,
        loadout: GearLoadout,
        db: BossDatabase,
        profile: PlayerProfile,
        budgetGp: Long,
        ownedItemIds: Set<Int>,
        slotOverrides: Map<EquipSlot, Int> = emptyMap(),
        respectLevels: Boolean = true,
        combatStyle: CombatStyle? = null,
        isCurated: Boolean = true,
        weaknessNote: String = ""
    ): GeneratedLoadout {
        val resolvedStyle = combatStyle ?: StyleGearClassifier.classifyLoadoutStyle(loadout, db)
        val resolvedWeakNote = weaknessNote.ifEmpty {
            resolvedStyle?.let { StyleGearClassifier.bossWeaknessNote(boss, it) } ?: ""
        }
        val candidatesBySlot = linkedMapOf<EquipSlot, List<SlotCandidate>>()

        // 1. Expand all tier candidates per slot (filtering cross-style items when style is known)
        for (slot in DISPLAY_SLOT_ORDER) {
            val tierLists = loadout.slots[slot] ?: continue
            val seen = mutableSetOf<Int>()
            val cands = mutableListOf<SlotCandidate>()
            val fallbackCands = mutableListOf<SlotCandidate>()
            tierLists.forEachIndexed { tierIdx, ids ->
                for (itemId in ids) {
                    if (!seen.add(itemId)) continue
                    val item = db.items[itemId] ?: continue
                    if (StyleGearClassifier.isPlaceholder(item)) continue
                    val owned = itemId in ownedItemIds
                    val meets = !respectLevels || item.meetsLevelReqs(profile)
                    val effCost = if (owned || (!item.tradeable && item.price <= 0L)) 0L else item.price.coerceAtLeast(0L)
                    val cand = SlotCandidate(item, tierIdx + 1, owned, meets, effCost)
                    fallbackCands.add(cand)
                    if (resolvedStyle == null || resolvedStyle in StyleGearClassifier.itemStyles(item, slot)) {
                        cands.add(cand)
                    }
                }
            }
            val finalCands = if (cands.isNotEmpty()) cands else fallbackCands
            if (finalCands.isNotEmpty()) {
                val sorted = if (resolvedStyle != null) {
                    finalCands.sortedWith(
                        compareBy<SlotCandidate> { it.tier }
                            .thenByDescending { StyleGearClassifier.styleItemScore(it.item, slot, resolvedStyle, boss) }
                    )
                } else finalCands
                candidatesBySlot[slot] = sorted
            }
        }

        // 2. Pick baseline per slot (locked override -> best owned -> cheapest eligible -> fallback)
        val chosen = linkedMapOf<EquipSlot, SlotCandidate>()
        val lockedSlots = mutableSetOf<EquipSlot>()

        for ((slot, cands) in candidatesBySlot) {
            val overrideId = slotOverrides[slot]
            if (overrideId != null) {
                val forced = cands.firstOrNull { it.item.id == overrideId }
                    ?: db.items[overrideId]?.let { item ->
                        val owned = item.id in ownedItemIds
                        SlotCandidate(
                            item = item,
                            tier = 0,
                            owned = owned,
                            meetsReqs = !respectLevels || item.meetsLevelReqs(profile),
                            effectiveCost = if (owned || (!item.tradeable && item.price <= 0L)) 0L else item.price.coerceAtLeast(0L)
                        )
                    }
                if (forced != null) {
                    chosen[slot] = forced
                    lockedSlots.add(slot)
                    continue
                }
            }

            // Eligible items (meet level reqs, or fall back to all if nothing eligible)
            val eligible = cands.filter { it.meetsReqs }.ifEmpty { cands }
            // Best owned tradeable/untradeable option (tier first, then style/weakness score)
            val bestOwned = eligible
                .filter { it.owned }
                .minWithOrNull(
                    compareBy<SlotCandidate> { it.tier }
                        .thenByDescending { cand ->
                            resolvedStyle?.let { StyleGearClassifier.styleItemScore(cand.item, slot, it, boss) } ?: 0.0
                        }
                )
            // Cheapest tradeable option (cost > 0 or 0)
            val cheapestTradeable = eligible
                .filter { it.item.tradeable }
                .minWithOrNull(
                    compareBy<SlotCandidate> { it.effectiveCost }
                        .thenBy { it.tier }
                        .thenByDescending { cand ->
                            resolvedStyle?.let { StyleGearClassifier.styleItemScore(cand.item, slot, it, boss) } ?: 0.0
                        }
                )
            // Best untradeable fallback (e.g. if slot only has untradeables like Ava's or Fire cape)
            val bestAny = eligible.minWithOrNull(
                compareBy<SlotCandidate> { it.effectiveCost }
                    .thenBy { it.tier }
                    .thenByDescending { cand ->
                        resolvedStyle?.let { StyleGearClassifier.styleItemScore(cand.item, slot, it, boss) } ?: 0.0
                    }
            )

            chosen[slot] = when {
                bestOwned != null -> bestOwned
                cheapestTradeable != null && cheapestTradeable.effectiveCost <= budgetGp -> cheapestTradeable
                else -> bestAny ?: eligible.last()
            }
        }

        // If baseline weapon is 2H and shield isn't locked, free the shield slot immediately
        if (chosen[EquipSlot.WEAPON]?.item?.twoHanded == true && EquipSlot.SHIELD !in lockedSlots) {
            chosen.remove(EquipSlot.SHIELD)
        }

        // 3. Greedy upgrade loop: repeatedly spend remaining budget on the best
        // value-per-GP upgrade (heavily prioritizing Weapon, Neck, Shield, Ring, Cape).
        var spent = chosen.values.sumOf { it.effectiveCost }
        var iterations = 0
        while (iterations < 60 && spent <= budgetGp) {
            iterations++
            val remaining = budgetGp - spent
            var bestSlot: EquipSlot? = null
            var bestCand: SlotCandidate? = null
            var bestScore = -1.0
            val curWeapon2H = chosen[EquipSlot.WEAPON]?.item?.twoHanded == true

            for ((slot, cands) in candidatesBySlot) {
                if (slot in lockedSlots) continue
                if (slot == EquipSlot.SHIELD && curWeapon2H) continue
                val cur = chosen[slot] ?: continue
                val eligible = cands.filter { it.meetsReqs }
                for (cand in eligible) {
                    // Only consider strict tier improvements OR equal-tier owned items
                    if (cand.tier >= cur.tier && !(cand.tier == cur.tier && cand.owned && !cur.owned)) continue
                    val shieldRefund = if (
                        slot == EquipSlot.WEAPON && cand.item.twoHanded && !curWeapon2H &&
                        EquipSlot.SHIELD !in lockedSlots
                    ) {
                        chosen[EquipSlot.SHIELD]?.effectiveCost ?: 0L
                    } else 0L
                    val deltaCost = cand.effectiveCost - cur.effectiveCost - shieldRefund
                    if (deltaCost > remaining) continue
                    // Always prefer unowned->owned free upgrade
                    val score = if (deltaCost <= 0L) {
                        val tieBoost = resolvedStyle?.let {
                            StyleGearClassifier.styleItemScore(cand.item, slot, it, boss) * 0.01
                        } ?: 0.0
                        1_000_000_000.0 * (cur.tier - cand.tier + 1) * slot.upgradeWeight + tieBoost
                    } else {
                        val tierGain = (cur.tier - cand.tier).coerceAtLeast(1).toDouble()
                        val styleBoost = if (resolvedStyle != null) {
                            1.0 + (StyleGearClassifier.styleItemScore(cand.item, slot, resolvedStyle, boss).coerceAtLeast(0.0) / 1500.0)
                        } else 1.0
                        // Reward big tier jumps in high-impact slots, smooth out over cost
                        (tierGain * slot.upgradeWeight * styleBoost * 1_000_000.0) / (deltaCost.toDouble() + 250_000.0)
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestSlot = slot
                        bestCand = cand
                    }
                }
            }

            if (bestSlot == null || bestCand == null) break
            val prev = chosen[bestSlot]!!
            var shieldRefund = 0L
            if (bestSlot == EquipSlot.WEAPON && bestCand.item.twoHanded && EquipSlot.SHIELD !in lockedSlots) {
                shieldRefund = chosen.remove(EquipSlot.SHIELD)?.effectiveCost ?: 0L
            }
            spent += (bestCand.effectiveCost - prev.effectiveCost - shieldRefund)
            chosen[bestSlot] = bestCand
        }

        // 4. Find best "Next Upgrade" to save up for (smallest tier jump over current budget)
        var nextUpgrade: Pair<EquipSlot, SlotCandidate>? = null
        var bestNextScore = -1.0
        for ((slot, cands) in candidatesBySlot) {
            val cur = chosen[slot] ?: continue
            val eligible = cands.filter { it.meetsReqs && it.tier < cur.tier }
            val nextTier = eligible.maxByOrNull { it.tier } // closest upgrade step above current
            if (nextTier != null) {
                val extra = (nextTier.effectiveCost - cur.effectiveCost).coerceAtLeast(1L)
                val sc = (slot.upgradeWeight * 100_000_000.0) / (extra.toDouble() + 1_000_000.0)
                if (sc > bestNextScore) {
                    bestNextScore = sc
                    nextUpgrade = slot to nextTier
                }
            }
        }

        // 5. Build selections & helpful warnings
        val warnings = mutableListOf<String>()
        val selections = linkedMapOf<EquipSlot, SlotSelection>()
        var totalValue = 0L
        var toBuy = 0L
        var ownedCount = 0

        for ((slot, sel) in chosen) {
            totalValue += sel.item.price
            toBuy += sel.effectiveCost
            if (sel.owned) ownedCount++
            if (!sel.item.tradeable && !sel.owned && sel.item.price == 0L) {
                warnings.add("${sel.item.name} is untradeable — mark Owned if you have it.")
            }
            if (respectLevels && !sel.meetsReqs && !lockedSlots.contains(slot)) {
                warnings.add("Level too low for optimal ${slot.label.lowercase()}: ${sel.item.name}")
            }
            val alts = candidatesBySlot[slot] ?: listOf(sel)
            selections[slot] = SlotSelection(
                slot = slot,
                selected = sel,
                locked = slot in lockedSlots,
                alternatives = alts
            )
        }
        if (toBuy > budgetGp && budgetGp > 0L) {
            warnings.add("Cheapest eligible setup exceeds budget by ${CombatCalc.formatGp(toBuy - budgetGp)}.")
        }

        return GeneratedLoadout(
            boss = boss,
            style = loadout.style,
            combatStyle = resolvedStyle,
            isCurated = isCurated,
            weaknessNote = resolvedWeakNote,
            selections = selections,
            totalValueGp = totalValue,
            toBuyGp = toBuy,
            budgetGp = budgetGp,
            ownedCount = ownedCount,
            nextUpgrade = nextUpgrade,
            warnings = warnings.distinct().take(4)
        )
    }

    val BUDGET_PRESETS: List<Pair<String, Long>> = listOf(
        "500K" to 500_000L,
        "2M" to 2_000_000L,
        "10M" to 10_000_000L,
        "25M" to 25_000_000L,
        "50M" to 50_000_000L,
        "100M" to 100_000_000L,
        "250M" to 250_000_000L,
        "500M" to 500_000_000L,
        "1B" to 1_000_000_000L,
        "BiS" to 10_000_000_000L
    )
}
