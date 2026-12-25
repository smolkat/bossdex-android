package com.smolkat.bossdex.ui

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.CombatStyle
import com.smolkat.bossdex.core.DpsCalc
import com.smolkat.bossdex.core.DpsResult
import com.smolkat.bossdex.core.EquipSlot
import com.smolkat.bossdex.core.GeneratedLoadout
import com.smolkat.bossdex.core.LoadoutGenerator
import com.smolkat.bossdex.core.PrayerUnlock
import com.smolkat.bossdex.core.SlotSelection
import com.smolkat.bossdex.core.StyleGearClassifier
import com.smolkat.bossdex.core.UpgradeRecommendation
import com.smolkat.bossdex.data.AppController
import kotlin.math.roundToInt

class LoadoutScreen(
    private val context: Context,
    private val controller: AppController,
    private val onOpenBoss: (String) -> Unit
) {
    val root: ScrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 12f), UiTheme.dp(context, 16f), UiTheme.dp(context, 28f))
    }

    private var lastSignature = ""
    private var sortUpgradesByEfficiency = true

    init {
        root.addView(content)
    }

    fun render(palette: Palette, force: Boolean = false) {
        val boss = controller.selectedBoss()
        val sig = buildString {
            append(controller.isReady).append('|')
            append(boss?.id).append('|')
            append(controller.selectedCombatStyle.name).append('|')
            append(controller.selectedLoadoutStyleIdx).append('|')
            append(controller.budgetGp).append('|')
            append(controller.respectLevels).append('|')
            append(controller.dpsSlayerTask).append('|')
            append(controller.dpsUsePotions).append('|')
            append(controller.dpsPrayerTier.name).append('|')
            append(controller.ownedPrayers.hashCode()).append('|')
            append(sortUpgradesByEfficiency).append('|')
            append(controller.ownedItemIds.hashCode()).append('|')
            append(controller.slotOverrides.hashCode()).append('|')
            append(controller.profile.combatLevel).append('|')
            append(controller.lastPriceSyncMs).append('|')
            append(palette.bg).append('|').append(palette.accent)
        }
        if (!force && sig == lastSignature) return
        lastSignature = sig

        root.setBackgroundColor(palette.bg)
        content.removeAllViews()

        content.addView(UiTheme.label(context, "GearDex", 22f, palette.textPrimary, bold = true))
        content.addView(UiTheme.label(context, "Budget loadouts, live OSRS DPS & GP-per-DPS upgrades", 12f, palette.textMuted).apply {
            setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 12f))
        })

        if (!controller.isReady || boss == null) {
            val c = UiTheme.card(context, palette)
            c.addView(UiTheme.label(context, "Loading boss loadouts...", 14f, palette.textSecondary))
            content.addView(c)
            return
        }

        // 1. Boss Picker Bar
        val pickerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.rippleBg(
                palette.surface, UiTheme.withAlpha(palette.accent, 40),
                UiTheme.dp(context, 14f).toFloat(), palette.border,
                UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 12f), UiTheme.dp(context, 14f), UiTheme.dp(context, 12f))
            UiTheme.attachPressScale(this)
            setOnClickListener { showBossPickerDialog(palette) }
        }
        val bCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        bCol.addView(UiTheme.label(context, "TARGET BOSS", 9.5f, palette.textMuted, bold = true))
        bCol.addView(UiTheme.label(context, boss.name, 16f, palette.textPrimary, bold = true, maxLines = 1))
        pickerRow.addView(bCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        pickerRow.addView(UiTheme.badge(context, "Change ▼", palette.accent, palette.accentSoft, 11.5f))
        content.addView(pickerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiTheme.dp(context, 10f)
        })

        if (StyleGearClassifier.isCombatGearBoss(boss)) {
            val styleTabs = controller.styleTabsFor(boss)
            val activeStyle = controller.selectedCombatStyle
            val activeVariants = styleTabs[activeStyle] ?: emptyList()

            // 2. Separate Melee / Ranged / Magic Attack Style Tabs
            val tabBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                background = UiTheme.roundedBg(
                    palette.surface,
                    UiTheme.dp(context, 14f).toFloat(),
                    palette.border,
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 4f), UiTheme.dp(context, 4f), UiTheme.dp(context, 4f), UiTheme.dp(context, 4f))
            }
            CombatStyle.entries.forEachIndexed { idx, style ->
                val variants = styleTabs[style] ?: emptyList()
                val isSelected = style == activeStyle
                val hasCurated = variants.any { it.isCurated }
                val weakNote = variants.firstOrNull()?.weaknessNote ?: ""
                val styleCol = style.colorHex.toInt()
                val tab = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = if (isSelected) {
                        UiTheme.roundedBg(
                            UiTheme.withAlpha(styleCol, 38),
                            UiTheme.dp(context, 10f).toFloat(),
                            UiTheme.withAlpha(styleCol, 150),
                            UiTheme.dp(context, 1f).coerceAtLeast(1)
                        )
                    } else {
                        UiTheme.rippleBg(0, UiTheme.withAlpha(styleCol, 28), UiTheme.dp(context, 10f).toFloat())
                    }
                    setPadding(UiTheme.dp(context, 6f), UiTheme.dp(context, 8f), UiTheme.dp(context, 6f), UiTheme.dp(context, 8f))
                    setOnClickListener { controller.selectCombatStyle(style) }
                }
                tab.addView(
                    UiTheme.label(
                        context,
                        style.label,
                        13.5f,
                        if (isSelected) styleCol else palette.textPrimary,
                        bold = isSelected,
                        maxLines = 1
                    ).apply { gravity = Gravity.CENTER }
                )
                val subTxt = when {
                    weakNote.isNotEmpty() -> weakNote.substringBefore(" • ").take(12)
                    hasCurated -> "Wiki"
                    else -> "Tiered"
                }
                tab.addView(
                    UiTheme.label(
                        context,
                        subTxt,
                        9.5f,
                        if (isSelected) UiTheme.withAlpha(styleCol, 220) else palette.textMuted,
                        bold = hasCurated && isSelected,
                        maxLines = 1
                    ).apply { gravity = Gravity.CENTER }
                )
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (idx > 0) lp.leftMargin = UiTheme.dp(context, 4f)
                tabBar.addView(tab, lp)
            }
            content.addView(tabBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, if (activeVariants.size > 1) 8f else 6f)
            })

            // 2b. Optional variant chips when a style has multiple Wiki setups
            if (activeVariants.size > 1) {
                val styleScroll = HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    clipToPadding = false
                }
                val styleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                val safeStyleIdx = controller.selectedLoadoutStyleIdx.coerceIn(0, activeVariants.lastIndex)
                activeVariants.forEachIndexed { idx, v ->
                    val chip = UiTheme.chip(context, v.label, idx == safeStyleIdx, palette, sizeSp = 11.5f, padH = 12f, padV = 6f) {
                        controller.selectLoadoutStyle(idx)
                    }
                    val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    if (idx > 0) lp.leftMargin = UiTheme.dp(context, 7f)
                    styleRow.addView(chip, lp)
                }
                styleScroll.addView(styleRow)
                content.addView(styleScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiTheme.dp(context, 6f)
                })
            }

            // 2c. Concise style metadata line
            val curVariant = activeVariants.getOrNull(controller.selectedLoadoutStyleIdx.coerceIn(0, (activeVariants.size - 1).coerceAtLeast(0)))
            if (curVariant != null) {
                val metaParts = mutableListOf<String>()
                metaParts.add(if (curVariant.isCurated) "Wiki-curated ${activeStyle.label}" else "Auto-tiered ${activeStyle.label} setup")
                if (curVariant.weaknessNote.isNotEmpty()) metaParts.add(curVariant.weaknessNote)
                if (!curVariant.isCurated) {
                    val curatedLabels = CombatStyle.entries.filter { st -> styleTabs[st]?.any { it.isCurated } == true }.map { it.label }
                    if (curatedLabels.isNotEmpty()) metaParts.add("Wiki favors ${curatedLabels.joinToString("/")}")
                }
                content.addView(UiTheme.label(context, metaParts.joinToString(" • "), 11f, palette.textMuted, maxLines = 1).apply {
                    setPadding(UiTheme.dp(context, 4f), 0, 0, UiTheme.dp(context, 10f))
                })
            }
        } else {
            if (boss.loadouts.isEmpty()) {
                val empty = UiTheme.card(context, palette)
                empty.addView(UiTheme.label(context, "No custom gear loadout for ${boss.name}", 15f, palette.textPrimary, bold = true))
                empty.addView(UiTheme.label(context, "This encounter forbids bringing outside gear (like The Gauntlet). Tap below for the strategy guide.", 13f, palette.textSecondary).apply {
                    setPadding(0, UiTheme.dp(context, 6f), 0, UiTheme.dp(context, 12f))
                })
                empty.addView(UiTheme.pillButton(context, "Open Boss Guide", palette) { onOpenBoss(boss.id) })
                content.addView(empty)
                return
            }

            // Skilling / utility boss tabs
            val styleScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
            }
            val styleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            val safeStyleIdx = controller.selectedLoadoutStyleIdx.coerceIn(0, boss.loadouts.lastIndex)
            boss.loadouts.forEachIndexed { idx, lo ->
                val chip = UiTheme.chip(context, lo.style, idx == safeStyleIdx, palette, sizeSp = 12f, padH = 13f, padV = 7f) {
                    controller.selectLoadoutStyle(idx)
                }
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                if (idx > 0) lp.leftMargin = UiTheme.dp(context, 7f)
                styleRow.addView(chip, lp)
            }
            styleScroll.addView(styleRow)
            content.addView(styleScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            })
        }

        // 3. Budget Card
        val budgetCard = UiTheme.card(context, palette, padDp = 12f)
        val bTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bInfo = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        bInfo.addView(UiTheme.label(context, "MAX NEW-SPEND BUDGET", 9.5f, palette.textMuted, bold = true))
        val bLabel = if (controller.budgetGp >= 9_000_000_000L) "Unlimited (BiS)" else CombatCalc.formatGp(controller.budgetGp)
        bInfo.addView(UiTheme.label(context, bLabel, 19f, palette.accent, bold = true, tabular = true))
        bTop.addView(bInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bTop.addView(UiTheme.chip(context, "Custom GP", false, palette, 11.5f, 11f, 6f) { showCustomBudgetDialog(palette) })
        budgetCard.addView(bTop)

        val presetScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, UiTheme.dp(context, 10f), 0, 0)
        }
        val presetRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        LoadoutGenerator.BUDGET_PRESETS.forEachIndexed { idx, (lbl, amt) ->
            val sel = controller.budgetGp == amt
            val chip = UiTheme.chip(context, lbl, sel, palette, sizeSp = 11.5f, padH = 11f, padV = 5f) {
                controller.setBudget(amt)
            }
            chip.fontFeatureSettings = "tnum"
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 6f)
            presetRow.addView(chip, lp)
        }
        presetScroll.addView(presetRow)
        budgetCard.addView(presetScroll)

        // Respect levels toggle row
        val toggleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(context, 10f), 0, 0)
        }
        val lvlSub = if (controller.profile.isImported) {
            "Respect my levels (CB ${controller.profile.combatLevel})"
        } else {
            "Respect my levels (import RSN in Profile)"
        }
        toggleRow.addView(UiTheme.label(context, lvlSub, 12f, palette.textSecondary), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        toggleRow.addView(
            UiTheme.chip(
                context,
                if (controller.respectLevels) "ON" else "OFF",
                controller.respectLevels,
                palette,
                sizeSp = 11f, padH = 12f, padV = 4f
            ) { controller.setRespectLevels(!controller.respectLevels) }
        )
        budgetCard.addView(toggleRow)
        content.addView(budgetCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiTheme.dp(context, 12f)
        })

        // Compute generated loadout & live DPS + upgrade rankings!
        val generated = controller.currentLoadout() ?: return
        val dps = controller.currentDps(generated)
        val upgrades = controller.currentUpgradeRankings(generated)

        // 3.5 Combat Assumptions Bar (Potions / Prayer / Owned Scrolls / Slayer Task)
        content.addView(
            buildCombatAssumptionsBar(generated, palette),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            }
        )

        // 4. Cost, Ownership & Live DPS Summary Card
        content.addView(
            buildSummaryCard(generated, dps, palette),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            }
        )

        // 5. Authentic OSRS-style Paperdoll Equipment Grid (switchable slots!)
        content.addView(UiTheme.label(context, "EQUIPMENT SLOTS (TAP TO SWITCH)", 10.5f, palette.textMuted, bold = true).apply {
            setPadding(UiTheme.dp(context, 4f), 0, 0, UiTheme.dp(context, 8f))
        })
        content.addView(buildPaperdollGrid(generated, dps, palette))

        // 6. GearDex Upgrade Ranker Card (GP-per-DPS Solver)
        if (upgrades.isNotEmpty()) {
            content.addView(
                buildUpgradeRankerCard(generated, upgrades, palette),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiTheme.dp(context, 12f)
                }
            )
        }

        // 7. Warnings
        if (generated.warnings.isNotEmpty()) {
            val wCard = UiTheme.card(context, palette, padDp = 12f).apply {
                background = UiTheme.roundedBg(
                    UiTheme.withAlpha(palette.warn, 20),
                    UiTheme.dp(context, 14f).toFloat(),
                    UiTheme.withAlpha(palette.warn, 85),
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
            }
            wCard.addView(UiTheme.label(context, "GEAR NOTES", 10f, palette.warn, bold = true))
            generated.warnings.forEach { w ->
                wCard.addView(UiTheme.label(context, "• $w", 12f, palette.textSecondary).apply {
                    setPadding(0, UiTheme.dp(context, 3f), 0, 0)
                })
            }
            content.addView(wCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(context, 12f)
            })
        }
    }

    private fun buildCombatAssumptionsBar(gen: GeneratedLoadout, palette: Palette): HorizontalScrollView {
        val scroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

        fun addChip(text: String, selected: Boolean, onClick: () -> Unit) {
            val chip = UiTheme.chip(context, text, selected, palette, sizeSp = 11f, padH = 10f, padV = 5f, onClick = onClick)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (row.childCount > 0) lp.leftMargin = UiTheme.dp(context, 6f)
            row.addView(chip, lp)
        }

        addChip("Potions: ${if (controller.dpsUsePotions) "ON" else "OFF"}", controller.dpsUsePotions) {
            controller.toggleDpsPotions()
        }
        addChip("Prayer: ${controller.dpsPrayerTier.label}", controller.dpsPrayerTier != com.smolkat.bossdex.core.PrayerTier.NONE) {
            controller.cycleDpsPrayerTier()
        }
        if (gen.boss.slayerTask) {
            addChip("Slayer Task", controller.dpsSlayerTask) {
                controller.toggleDpsSlayerTask()
            }
        }
        addChip(if (PrayerUnlock.RIGOUR in controller.ownedPrayers) "Rigour ✓" else "Rigour?", PrayerUnlock.RIGOUR in controller.ownedPrayers) {
            controller.toggleOwnedPrayer(PrayerUnlock.RIGOUR)
        }
        addChip(if (PrayerUnlock.AUGURY in controller.ownedPrayers) "Augury ✓" else "Augury?", PrayerUnlock.AUGURY in controller.ownedPrayers) {
            controller.toggleOwnedPrayer(PrayerUnlock.AUGURY)
        }

        scroll.addView(row)
        return scroll
    }

    private fun buildSummaryCard(gen: GeneratedLoadout, dps: DpsResult?, palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

        fun statCol(lbl: String, value: String, color: Int): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(UiTheme.label(context, lbl, 9.5f, palette.textMuted, bold = true))
            addView(UiTheme.label(context, value, 16f, color, bold = true, tabular = true))
        }

        val toBuyColor = if (gen.isOverBudget) palette.bad else palette.accent
        row.addView(statCol("TO BUY", CombatCalc.formatGp(gen.toBuyGp), toBuyColor), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(statCol("TOTAL VALUE", CombatCalc.formatGp(gen.totalValueGp), palette.textPrimary), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(statCol("OWNED", "${gen.ownedCount}/${gen.totalSlots}", palette.good), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f))
        card.addView(row)

        val ownedValue = (gen.totalValueGp - gen.toBuyGp).coerceAtLeast(0L)
        val barDenom = maxOf(gen.budgetGp, gen.totalValueGp, 1L).toFloat()
        val bar = BudgetBarView(context).apply {
            trackColor = palette.surfaceAlt
            ownedColor = palette.good
            buyColor = palette.accent
            overBudget = gen.isOverBudget
            ownedFraction = if (gen.totalValueGp > 0L) (ownedValue.toFloat() / barDenom).coerceIn(0f, 1f) else 0f
            buyFraction = (gen.toBuyGp.toFloat() / barDenom).coerceIn(0f, 1f)
        }
        card.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 8f)).apply {
            topMargin = UiTheme.dp(context, 10f)
        })

        if (dps != null && dps.dps > 0.0) {
            card.addView(UiTheme.divider(context, palette).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 10f))
            })
            val dpsRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            val hitPct = (dps.hitChance * 100.0).roundToInt().coerceIn(0, 100)
            val ttkTxt = if (dps.ttkSeconds >= 60.0) {
                val mins = (dps.ttkSeconds / 60.0).toInt()
                val secs = (dps.ttkSeconds % 60.0).roundToInt()
                "${mins}m ${secs}s"
            } else {
                "${fmtDec1(dps.ttkSeconds)}s"
            }
            dpsRow.addView(statCol("LIVE DPS", fmtDec2(dps.dps), palette.info), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            dpsRow.addView(statCol("MAX HIT", "${dps.maxHit}", palette.textPrimary), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))
            dpsRow.addView(statCol("ACCURACY", "$hitPct%", palette.good), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
            dpsRow.addView(statCol("EST. TTK", ttkTxt, palette.accent), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))
            card.addView(dpsRow)

            val metaParts = mutableListOf(dps.activeStyle, "${dps.attackSpeedTicks}t atk")
            if (!controller.profile.isImported) metaParts.add("Using suggested stats")
            metaParts.addAll(dps.activeBonuses)
            card.addView(UiTheme.label(context, metaParts.joinToString(" • "), 11f, palette.textMuted, tabular = true).apply {
                setPadding(0, UiTheme.dp(context, 5f), 0, 0)
            })
        }

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 10f), 0, 0)
        }
        btnRow.addView(
            UiTheme.chip(context, "Mark All Owned", false, palette, 11.5f, 12f, 6f) {
                controller.markLoadoutAllOwned(gen)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = UiTheme.dp(context, 8f)
            }
        )
        val hasLocks = gen.selections.values.any { it.locked }
        btnRow.addView(
            UiTheme.chip(context, if (hasLocks) "Reset Locks" else "Boss Guide", false, palette, 11.5f, 12f, 6f) {
                if (hasLocks) controller.clearOverrides(gen.boss.id, controller.currentStyleKey(gen)) else onOpenBoss(gen.boss.id)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        card.addView(btnRow)
        return card
    }

    private fun buildUpgradeRankerCard(
        gen: GeneratedLoadout,
        upgrades: List<UpgradeRecommendation>,
        palette: Palette
    ): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val headRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(UiTheme.label(context, "GEARDEX UPGRADE RANKER", 10.5f, palette.info, bold = true))
        titleCol.addView(UiTheme.label(context, "Ranked by ${if (sortUpgradesByEfficiency) "% DPS per 1M GP" else "Highest +DPS Gain"}", 13.5f, palette.textPrimary, bold = true))
        headRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headRow.addView(
            UiTheme.chip(context, if (sortUpgradesByEfficiency) "DPS / 1M" else "Max +DPS", true, palette, 10.5f, 10f, 5f) {
                sortUpgradesByEfficiency = !sortUpgradesByEfficiency
                render(palette, force = true)
            }
        )
        card.addView(headRow)

        val ordered = if (sortUpgradesByEfficiency) {
            upgrades
        } else {
            upgrades.sortedByDescending { it.dpsGain }
        }.take(6)

        ordered.forEachIndexed { idx, rec ->
            val rowBg = if (rec.isTrapWarning) UiTheme.withAlpha(palette.warn, 18) else palette.surfaceAlt
            val rowBorder = if (rec.isTrapWarning) UiTheme.withAlpha(palette.warn, 90) else palette.border
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.rippleBg(
                    rowBg,
                    UiTheme.withAlpha(palette.accent, 42),
                    UiTheme.dp(context, 11f).toFloat(),
                    rowBorder,
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 11f), UiTheme.dp(context, 9f), UiTheme.dp(context, 11f), UiTheme.dp(context, 9f))
                setOnClickListener {
                    if (rec.prayerUnlock != null) {
                        controller.toggleOwnedPrayer(rec.prayerUnlock)
                    } else if (rec.slot != null) {
                        gen.selections[rec.slot]?.let { showSlotSwitcherDialog(gen, it, palette) }
                    }
                }
            }

            val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val prefix = if (rec.isTrapWarning) "⚠ " else "${idx + 1}. "
            left.addView(UiTheme.label(context, prefix + rec.title, 13.5f, if (rec.isTrapWarning) palette.warn else palette.textPrimary, bold = true, maxLines = 1))
            val costTxt = when {
                rec.candidate?.owned == true -> "Owned (0 gp)"
                rec.deltaCost == 0L -> "Free / Owned"
                else -> "+${CombatCalc.formatGp(rec.deltaCost)}"
            }
            val sub = "${rec.subtitle} • $costTxt"
            left.addView(UiTheme.label(context, sub, 11f, palette.textMuted, maxLines = 1))
            row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val right = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val gainColor = if (rec.isTrapWarning) palette.warn else palette.good
            right.addView(UiTheme.label(context, "+${fmtDec2(rec.dpsGain)} (+${fmtDec1(rec.dpsGainPct)}%)", 12f, gainColor, bold = true, tabular = true))
            val effLabel = when {
                rec.isTrapWarning -> "GP TRAP (${fmtDec2(rec.dpsPctPerMillion)}%/M)"
                rec.deltaCost == 0L -> "FREE UPGRADE"
                else -> "+${fmtDec2(rec.dpsPctPerMillion)}% / 1M"
            }
            right.addView(UiTheme.label(context, effLabel, 10f, if (rec.isTrapWarning) palette.warn else palette.info, bold = true, tabular = true))
            row.addView(right, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(context, 8f)
            })

            card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(context, 7f)
            })
        }
        return card
    }

    private fun buildPaperdollGrid(gen: GeneratedLoadout, dps: DpsResult?, palette: Palette): LinearLayout {
        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val weapon2H = gen.selections[EquipSlot.WEAPON]?.selected?.item?.twoHanded == true
        val rows: List<List<EquipSlot?>> = listOf(
            listOf(null, EquipSlot.HEAD, null),
            listOf(EquipSlot.CAPE, EquipSlot.NECK, EquipSlot.AMMO),
            listOf(EquipSlot.WEAPON, EquipSlot.BODY, EquipSlot.SHIELD),
            listOf(null, EquipSlot.LEGS, null),
            listOf(EquipSlot.HANDS, EquipSlot.FEET, EquipSlot.RING)
        )
        val gap = UiTheme.dp(context, 7f)

        rows.forEachIndexed { rIdx, rSlots ->
            if (rSlots.all { it != null && gen.selections[it] == null }) return@forEachIndexed
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            rSlots.forEachIndexed { cIdx, slot ->
                val lp = LinearLayout.LayoutParams(0, UiTheme.dp(context, 86f), 1f)
                if (cIdx > 0) lp.leftMargin = gap
                val sel = slot?.let { gen.selections[it] }
                if (slot == null) {
                    row.addView(View(context), lp)
                } else if (sel == null) {
                    val emptyLabel = if (slot == EquipSlot.SHIELD && weapon2H) "2H" else "—"
                    row.addView(buildEmptyTile(slot, emptyLabel, palette), lp)
                } else {
                    row.addView(buildSlotTile(gen, sel, palette), lp)
                }
            }
            val rLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (rIdx > 0) rLp.topMargin = gap
            grid.addView(row, rLp)
        }

        // Special Attack full-width slot row
        gen.selections[EquipSlot.SPECIAL]?.let { specSel ->
            val specRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val borderCol = when {
                    specSel.locked -> palette.accent
                    specSel.selected.owned -> palette.good
                    else -> palette.border
                }
                background = UiTheme.rippleBg(
                    palette.surface, UiTheme.withAlpha(palette.accent, 42),
                    UiTheme.dp(context, 13f).toFloat(), borderCol,
                    UiTheme.dp(context, if (specSel.locked || specSel.selected.owned) 1.5f else 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 10f), UiTheme.dp(context, 12f), UiTheme.dp(context, 10f))
                UiTheme.attachPressScale(this)
                setOnClickListener { showSlotSwitcherDialog(gen, specSel, palette) }
            }
            val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            left.addView(UiTheme.label(context, "SPECIAL ATTACK WEAPON" + if (specSel.locked) " • LOCKED" else "", 9.5f, if (specSel.locked) palette.accent else palette.textMuted, bold = true))
            left.addView(UiTheme.label(context, specSel.selected.item.name, 14f, palette.textPrimary, bold = true, maxLines = 1))
            specRow.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val priceTxt = when {
                specSel.selected.owned -> "OWNED"
                !specSel.selected.item.tradeable -> "UNTRADE"
                else -> CombatCalc.formatGp(specSel.selected.item.price)
            }
            val pCol = if (specSel.selected.owned) palette.good else palette.accent
            specRow.addView(UiTheme.badge(context, priceTxt, pCol, UiTheme.withAlpha(pCol, 28), 10.5f))
            grid.addView(specRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gap
            })
        }

        return grid
    }

    private fun buildEmptyTile(slot: EquipSlot, placeholder: String, palette: Palette): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = UiTheme.roundedBg(
                UiTheme.withAlpha(palette.surface, 120),
                UiTheme.dp(context, 13f).toFloat(),
                UiTheme.withAlpha(palette.border, 120),
                UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            addView(UiTheme.label(context, slot.label.uppercase(), 9.5f, palette.textMuted, bold = true))
            addView(UiTheme.label(context, placeholder, 12f, palette.textMuted, bold = placeholder == "2H"))
        }

    private fun buildSlotTile(gen: GeneratedLoadout, sel: SlotSelection, palette: Palette): View {
        val c = sel.selected
        val borderCol = when {
            !c.meetsReqs -> palette.bad
            sel.locked -> palette.accent
            c.owned -> palette.good
            else -> palette.border
        }
        val bgCol = when {
            c.owned -> UiTheme.withAlpha(palette.good, 18)
            sel.locked -> UiTheme.withAlpha(palette.accent, 18)
            else -> palette.surface
        }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = UiTheme.rippleBg(
                bgCol, UiTheme.withAlpha(palette.accent, 45),
                UiTheme.dp(context, 13f).toFloat(), borderCol,
                UiTheme.dp(context, if (sel.locked || c.owned || !c.meetsReqs) 1.5f else 1f).coerceAtLeast(1)
            )
            setPadding(UiTheme.dp(context, 7f), UiTheme.dp(context, 7f), UiTheme.dp(context, 7f), UiTheme.dp(context, 7f))
            UiTheme.attachPressScale(this)
            setOnClickListener { showSlotSwitcherDialog(gen, sel, palette) }

            // Top row: Slot name + lock/tier marker
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(UiTheme.label(context, sel.slot.label.uppercase(), 9f, palette.textMuted, bold = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val marker = when {
                sel.locked -> "PIN"
                c.tier > 0 -> "T${c.tier}"
                else -> ""
            }
            val mCol = if (sel.locked) palette.accent else palette.textMuted
            if (marker.isNotEmpty()) top.addView(UiTheme.label(context, marker, 9f, mCol, bold = true, tabular = true))
            addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            // Item name centered
            val nameTv = UiTheme.label(context, c.item.name, 11.5f, palette.textPrimary, bold = true, maxLines = 2).apply {
                gravity = Gravity.CENTER
            }
            addView(nameTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            // Bottom price / owned badge
            val bText = when {
                c.owned -> "✓ OWNED"
                !c.meetsReqs -> "LOW LVL"
                !c.item.tradeable && c.item.price == 0L -> "UNTRADE"
                else -> CombatCalc.formatGp(c.item.price)
            }
            val bCol = when {
                c.owned -> palette.good
                !c.meetsReqs -> palette.bad
                !c.item.tradeable && c.item.price == 0L -> palette.warn
                else -> palette.accent
            }
            addView(UiTheme.label(context, bText, 10f, bCol, bold = true, tabular = true, maxLines = 1))
        }
    }

    private fun showSlotSwitcherDialog(gen: GeneratedLoadout, sel: SlotSelection, palette: Palette) {
        val dlgView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 16f), UiTheme.dp(context, 16f), UiTheme.dp(context, 10f))
        }

        dlgView.addView(UiTheme.label(context, "${sel.slot.label} Slot — ${gen.boss.name}", 17f, palette.textPrimary, bold = true))
        dlgView.addView(UiTheme.label(context, "Tap an item to equip & lock in slot, or toggle Owned (0 gp).", 12f, palette.textMuted).apply {
            setPadding(0, UiTheme.dp(context, 3f), 0, UiTheme.dp(context, 10f))
        })

        var dialog: AlertDialog? = null

        if (sel.locked) {
            dlgView.addView(
                UiTheme.pillButton(context, "Reset Slot to Auto Best", palette, primary = false) {
                    controller.overrideSlot(gen.boss.id, controller.currentStyleKey(gen), sel.slot, null)
                    dialog?.dismiss()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiTheme.dp(context, 10f)
                }
            )
        }

        val sv = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val baseEquipped = gen.selections.mapValues { it.value.selected.item }
        val dpsOpts = controller.currentDpsOptions()
        val baseDps = if (sel.slot != EquipSlot.SPECIAL) {
            DpsCalc.calculate(gen.boss, gen.style, baseEquipped, controller.profile, dpsOpts).dps
        } else 0.0

        for (cand in sel.alternatives) {
            val isEquipped = cand.item.id == sel.selected.item.id
            val isOwned = cand.item.id in controller.ownedItemIds
            val dpsDeltaText = if (sel.slot != EquipSlot.SPECIAL && !isEquipped && baseDps > 0.0) {
                val simMap = baseEquipped.toMutableMap()
                simMap[sel.slot] = cand.item
                val newDps = DpsCalc.calculate(gen.boss, gen.style, simMap, controller.profile, dpsOpts).dps
                val diff = newDps - baseDps
                val pct = (diff / baseDps) * 100.0
                val sign = if (diff >= 0.0) "+" else ""
                " • $sign${fmtDec2(diff)} DPS ($sign${fmtDec1(pct)}%)"
            } else ""
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.rippleBg(
                    if (isEquipped) palette.accentSoft else palette.surfaceAlt,
                    UiTheme.withAlpha(palette.accent, 50),
                    UiTheme.dp(context, 12f).toFloat(),
                    if (isEquipped) palette.accent else palette.border,
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 10f), UiTheme.dp(context, 10f), UiTheme.dp(context, 10f))
                setOnClickListener {
                    controller.overrideSlot(gen.boss.id, controller.currentStyleKey(gen), sel.slot, cand.item.id)
                    dialog?.dismiss()
                }
            }

            val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val titleTxt = "T${cand.tier} • ${cand.item.name}"
            left.addView(UiTheme.label(context, titleTxt, 13.5f, if (isEquipped) palette.accent else palette.textPrimary, bold = true, maxLines = 1))

            val metaParts = mutableListOf<String>()
            metaParts.add(if (!cand.item.tradeable && cand.item.price == 0L) "Untradeable" else CombatCalc.formatGp(cand.item.price))
            if (cand.item.reqs.isNotEmpty()) {
                val rq = cand.item.reqs.entries.joinToString(", ") { "${it.value} ${CombatCalc.shortSkill(it.key)}" }
                metaParts.add(if (cand.meetsReqs) rq else "NEED: $rq")
            }
            val metaLine = metaParts.joinToString(" • ") + dpsDeltaText
            left.addView(UiTheme.label(context, metaLine, 11f, if (cand.meetsReqs) palette.textSecondary else palette.bad, tabular = true, maxLines = 2))
            row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val ownBtn = UiTheme.chip(
                context,
                if (isOwned) "✓ Own" else "Own?",
                isOwned,
                palette,
                sizeSp = 11f, padH = 10f, padV = 6f
            ) {
                controller.toggleOwnedItem(cand.item.id)
                dialog?.dismiss()
                controller.currentLoadout()?.selections?.get(sel.slot)?.let { updated ->
                    showSlotSwitcherDialog(controller.currentLoadout()!!, updated, palette)
                }
            }
            row.addView(ownBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(context, 8f)
            })

            list.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 7f)
            })
        }
        sv.addView(list)
        dlgView.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 380f)))

        dialog = AlertDialog.Builder(context)
            .setView(dlgView)
            .setNegativeButton("Close", null)
            .create()
        dialog.show()
    }

    private fun showBossPickerDialog(palette: Palette) {
        val bossesWithGear = controller.db.bosses
            .filter { StyleGearClassifier.isCombatGearBoss(it) || it.loadouts.isNotEmpty() }
            .sortedBy { it.name }
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        wrap.addView(UiTheme.label(context, "Select Boss (${bossesWithGear.size})", 17f, palette.textPrimary, bold = true))

        val search = EditText(context).apply {
            hint = "Type boss name..."
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            textSize = 14f
            isSingleLine = true
            background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 10f).toFloat())
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 10f), UiTheme.dp(context, 12f), UiTheme.dp(context, 10f))
        }
        wrap.addView(search, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, UiTheme.dp(context, 8f), 0, UiTheme.dp(context, 8f))
        })

        val sv = ScrollView(context)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        wrap.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 360f)))

        var dlg: AlertDialog? = null
        fun populate(filter: String) {
            list.removeAllViews()
            val q = filter.lowercase()
            bossesWithGear.filter { q.isEmpty() || it.name.lowercase().contains(q) }.forEach { b ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.rippleBg(0, UiTheme.withAlpha(palette.accent, 40), UiTheme.dp(context, 10f).toFloat())
                    setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 10f), UiTheme.dp(context, 10f), UiTheme.dp(context, 10f))
                    setOnClickListener {
                        controller.selectBossForLoadout(b.id, 0)
                        dlg?.dismiss()
                    }
                }
                row.addView(UiTheme.label(context, b.name, 14f, palette.textPrimary, bold = b.id == controller.selectedBossId), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(UiTheme.badge(context, b.tier.shortLabel, b.tier.colorHex.toInt(), palette.surfaceAlt, 10f))
                list.addView(row)
            }
        }
        populate("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                populate(s?.toString()?.trim() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dlg = AlertDialog.Builder(context)
            .setView(wrap)
            .setNegativeButton("Cancel", null)
            .create()
        dlg.show()
    }

    private fun showCustomBudgetDialog(palette: Palette) {
        val input = EditText(context).apply {
            hint = "e.g. 15m, 250k, 1.5b"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(CombatCalc.formatGp(controller.budgetGp).replace(" gp", ""))
            setSelectAllOnFocus(true)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 14f))
        }
        AlertDialog.Builder(context)
            .setTitle("Custom Gear Budget")
            .setMessage("Enter amount using k / m / b (e.g. 500k, 35m, 1.2b):")
            .setView(input)
            .setPositiveButton("Apply") { _, _ ->
                val parsed = CombatCalc.parseGp(input.text.toString())
                if (parsed != null) {
                    controller.setBudget(parsed)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun fmtDec1(v: Double): String {
        val tenths = kotlin.math.round(v * 10.0).toLong()
        return "${tenths / 10L}.${kotlin.math.abs(tenths % 10L)}"
    }

    private fun fmtDec2(v: Double): String {
        val hundredths = kotlin.math.round(v * 100.0).toLong()
        val frac = kotlin.math.abs(hundredths % 100L).toString().padStart(2, '0')
        return "${hundredths / 100L}.$frac"
    }
}
