package com.smolkat.bossdex.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.smolkat.bossdex.R
import com.smolkat.bossdex.core.BossData
import com.smolkat.bossdex.core.BossDrop
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.DropKind
import com.smolkat.bossdex.core.ReadinessStatus
import com.smolkat.bossdex.core.StyleGearClassifier
import com.smolkat.bossdex.data.AppController

class BossDetailScreen(
    private val context: Context,
    private val controller: AppController,
    private val onBack: () -> Unit,
    private val onOpenLoadout: (String) -> Unit
) {
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private var bossId: String = ""
    private var activeDropTab: DropKind = DropKind.UNIQUE

    fun show(id: String, palette: Palette) {
        bossId = id
        activeDropTab = DropKind.UNIQUE
        render(palette)
    }

    fun render(palette: Palette) {
        val boss = controller.db.bossById(bossId) ?: return
        val ev = controller.evaluationFor(boss.id) ?: return
        val profile = controller.profile

        root.removeAllViews()
        root.setBackgroundColor(palette.bg)

        // Top Bar
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 10f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val backBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(palette.textPrimary)
            val p = UiTheme.dp(context, 10f)
            setPadding(p, p, p, p)
            background = UiTheme.rippleBg(0, UiTheme.withAlpha(palette.accent, 50), UiTheme.dp(context, 24f).toFloat())
            setOnClickListener { onBack() }
        }
        topBar.addView(backBtn, LinearLayout.LayoutParams(UiTheme.dp(context, 44f), UiTheme.dp(context, 44f)))
        topBar.addView(
            UiTheme.label(context, boss.name, 19f, palette.textPrimary, bold = true, maxLines = 1),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(context, 4f)
            }
        )
        root.addView(topBar)
        root.addView(UiTheme.divider(context, palette))

        val sv = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 30f))
        }
        sv.addView(col)
        root.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 1. Hero Card
        val hero = UiTheme.card(context, palette, padDp = 16f)
        val heroTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val hText = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val badgeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val tc = boss.tier.colorHex.toInt()
        badgeRow.addView(UiTheme.badge(context, boss.tier.label, tc, UiTheme.withAlpha(tc, 34), 10.5f))
        badgeRow.addView(
            UiTheme.badge(context, boss.category, palette.textSecondary, palette.surfaceAlt, 10.5f),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(context, 6f)
            }
        )
        if (!boss.members) {
            badgeRow.addView(
                UiTheme.badge(context, "F2P", palette.good, UiTheme.withAlpha(palette.good, 30), 10.5f),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = UiTheme.dp(context, 6f)
                }
            )
        }
        hText.addView(badgeRow)
        hText.addView(UiTheme.label(context, boss.location, 13f, palette.textSecondary).apply {
            setPadding(0, UiTheme.dp(context, 8f), 0, 0)
        })
        val statusCol = when (ev.status) {
            ReadinessStatus.READY -> palette.good
            ReadinessStatus.DOABLE -> palette.info
            ReadinessStatus.STRETCH -> palette.warn
            ReadinessStatus.LOCKED -> palette.bad
        }
        hText.addView(UiTheme.label(context, ev.reasonLine, 12.5f, statusCol, bold = true).apply {
            setPadding(0, UiTheme.dp(context, 6f), 0, 0)
        })
        heroTop.addView(hText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val ring = ProgressArcView(context).apply {
            progress = ev.score / 100f
            trackColor = palette.surfaceAlt
            arcColor = statusCol
            textColor = palette.textPrimary
            centerText = "${ev.score}%"
            strokeDp = 4.5f
        }
        heroTop.addView(ring, LinearLayout.LayoutParams(UiTheme.dp(context, 62f), UiTheme.dp(context, 62f)).apply {
            leftMargin = UiTheme.dp(context, 12f)
        })
        hero.addView(heroTop)

        // Stat grid
        val statsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 14f), 0, 0)
        }
        val statItems = listOf(
            "COMBAT" to (if (boss.combatLevel > 0) "${boss.combatLevel}" else "—"),
            "HP" to (if (boss.hp > 0) CombatCalc.formatInt(boss.hp) else "—"),
            "MAX HIT" to (if (boss.maxHit > 0) "${boss.maxHit}" else "—"),
            "YOUR KC" to (if (ev.kc > 0) CombatCalc.formatInt(ev.kc) else "0")
        )
        statItems.forEachIndexed { idx, (lbl, valStr) ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 10f).toFloat())
                setPadding(UiTheme.dp(context, 6f), UiTheme.dp(context, 8f), UiTheme.dp(context, 6f), UiTheme.dp(context, 8f))
            }
            cell.addView(UiTheme.label(context, valStr, 15f, palette.textPrimary, bold = true, tabular = true))
            cell.addView(UiTheme.label(context, lbl, 9.5f, palette.textMuted, bold = true))
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 6f)
            statsRow.addView(cell, lp)
        }
        hero.addView(statsRow)

        // Meta strip
        val metaList = mutableListOf<String>()
        if (boss.defLevel > 0) metaList.add("Def ${boss.defLevel}")
        if (boss.attackSpeed > 0) metaList.add("${boss.attackSpeed}t speed")
        if (boss.poison != "none") metaList.add(boss.poison.replaceFirstChar { it.uppercase() })
        if (boss.slayerTask) metaList.add("Slayer task OK")
        if (boss.caCount > 0) metaList.add("${boss.caCount} CAs")
        if (metaList.isNotEmpty()) {
            hero.addView(UiTheme.label(context, metaList.joinToString(" • "), 11.5f, palette.textMuted, tabular = true).apply {
                setPadding(0, UiTheme.dp(context, 10f), 0, 0)
            })
        }
        col.addView(hero)

        // 2. Action Buttons
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 14f))
        }
        if (StyleGearClassifier.isCombatGearBoss(boss) || boss.loadouts.isNotEmpty()) {
            actions.addView(
                UiTheme.pillButton(context, "GearDex", palette, primary = true) { onOpenLoadout(boss.id) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                    rightMargin = UiTheme.dp(context, 8f)
                }
            )
        }
        actions.addView(
            UiTheme.pillButton(context, "Wiki Page", palette, primary = false) { openUrl(boss.wikiUrl) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = UiTheme.dp(context, 8f)
            }
        )
        actions.addView(
            UiTheme.pillButton(context, "Strategy", palette, primary = false) { openUrl(boss.strategyUrl) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        col.addView(actions)

        // 3. Quests & Requirements Card
        val reqCard = UiTheme.card(context, palette, padDp = 14f)
        reqCard.addView(UiTheme.label(context, "Requirements & Quests", 15.5f, palette.textPrimary, bold = true))

        if (boss.quests.isEmpty() && boss.hardReqSkills.isEmpty() && boss.suggestedSkills.isEmpty()) {
            reqCard.addView(UiTheme.label(context, "No hard quest or skill requirements!", 13f, palette.good).apply {
                setPadding(0, UiTheme.dp(context, 6f), 0, 0)
            })
        }

        // Quests with quest's OWN skill reqs!
        for (qc in ev.questChecks) {
            val qRow = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.rippleBg(
                    UiTheme.withAlpha(if (qc.completed) palette.good else palette.info, 20),
                    UiTheme.withAlpha(palette.accent, 40),
                    UiTheme.dp(context, 12f).toFloat(),
                    UiTheme.withAlpha(if (qc.completed) palette.good else palette.border, 90),
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 10f), UiTheme.dp(context, 12f), UiTheme.dp(context, 10f))
                setOnClickListener {
                    controller.toggleQuestCompleted(qc.questName)
                    render(palette)
                }
            }
            val qt = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            qt.addView(
                UiTheme.label(
                    context,
                    (if (qc.completed) "✓ " else "○ ") + qc.questName,
                    13.5f,
                    if (qc.completed) palette.good else palette.textPrimary,
                    bold = true
                ),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val diffTag = qc.questData?.difficulty?.takeIf { it.isNotEmpty() } ?: "Quest"
            qt.addView(UiTheme.badge(context, if (qc.completed) "Done" else diffTag, if (qc.completed) palette.good else palette.info, palette.surfaceAlt, 10f))
            qRow.addView(qt)

            val qd = qc.questData
            if (qd != null && (qd.qp > 0 || qd.skillReqs.isNotEmpty())) {
                val parts = mutableListOf<String>()
                if (qd.qp > 0) parts.add("${qd.qp} QP")
                for ((sk, lvl) in qd.skillReqs) {
                    val mark = if (profile.isImported) {
                        if (profile.levelOf(sk) >= lvl) "✓" else "✗"
                    } else ""
                    parts.add("$lvl $sk$mark")
                }
                val color = if (!qc.completed && qc.missingSkills.isNotEmpty()) palette.bad else palette.textSecondary
                qRow.addView(UiTheme.label(context, parts.joinToString(" • "), 11.5f, color, tabular = true).apply {
                    setPadding(0, UiTheme.dp(context, 4f), 0, 0)
                })
            } else {
                qRow.addView(UiTheme.label(context, "Tap to mark ${if (qc.completed) "incomplete" else "completed"}", 11f, palette.textMuted).apply {
                    setPadding(0, UiTheme.dp(context, 3f), 0, 0)
                })
            }
            reqCard.addView(qRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(context, 8f)
            })
        }

        // Hard skill requirements
        if (boss.hardReqSkills.isNotEmpty()) {
            reqCard.addView(UiTheme.label(context, "HARD LEVEL REQUIREMENTS", 10.5f, palette.warn, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 4f))
            })
            val line = boss.hardReqSkills.entries.joinToString("   •   ") { (sk, req) ->
                if (profile.isImported) {
                    val cur = profile.levelOf(sk)
                    "$req $sk (${if (cur >= req) "✓ $cur" else "✗ $cur"})"
                } else "$req $sk"
            }
            reqCard.addView(UiTheme.label(context, line, 13f, palette.textPrimary, bold = true, tabular = true))
        }

        // Suggested skills
        if (boss.suggestedSkills.isNotEmpty()) {
            reqCard.addView(UiTheme.label(context, "WIKI SUGGESTED LEVELS", 10.5f, palette.textMuted, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 4f))
            })
            for ((sk, target) in boss.suggestedSkills) {
                val cur = profile.levelOf(sk)
                val met = !profile.isImported || cur >= target
                val r = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiTheme.dp(context, 3f), 0, UiTheme.dp(context, 3f))
                }
                r.addView(UiTheme.label(context, sk, 13f, palette.textSecondary), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val valText = if (profile.isImported) "$cur / $target+" else "$target+"
                r.addView(UiTheme.label(context, valText, 13f, if (met) palette.good else palette.warn, bold = true, tabular = true))
                reqCard.addView(r)
            }
        }

        if (boss.reqNotes.isNotEmpty()) {
            reqCard.addView(UiTheme.label(context, "NOTES", 10.5f, palette.textMuted, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 4f))
            })
            boss.reqNotes.take(4).forEach { note ->
                reqCard.addView(UiTheme.label(context, "• $note", 12f, palette.textSecondary).apply {
                    setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 2f))
                })
            }
        }
        col.addView(reqCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiTheme.dp(context, 12f)
        })

        // 3.5 Money Making Section
        boss.moneyMaking?.let { mm ->
            val mmCard = UiTheme.card(context, palette, padDp = 14f).apply {
                background = UiTheme.roundedBg(
                    UiTheme.withAlpha(palette.good, 16),
                    UiTheme.dp(context, 16f).toFloat(),
                    UiTheme.withAlpha(palette.good, 85),
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
            }
            val mmTop = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val mmLeft = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            mmLeft.addView(UiTheme.label(context, "MONEY MAKING", 10f, palette.good, bold = true))
            mmLeft.addView(UiTheme.label(context, "${CombatCalc.formatGp(mm.gpHr)} / hr", 21f, palette.good, bold = true, tabular = true))
            mmLeft.addView(UiTheme.label(context, "Method: ${mm.method}", 12f, palette.textSecondary))
            mmTop.addView(mmLeft, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            mmTop.addView(UiTheme.chip(context, "Wiki Guide", false, palette, 11.5f, 11f, 6f) { openUrl(mm.wikiUrl) })
            mmCard.addView(mmTop)

            val mmGrid = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiTheme.dp(context, 10f), 0, 0)
            }
            val mmStats = listOf(
                "NET/KILL" to (if (mm.gpKill > 0) CombatCalc.formatGp(mm.gpKill) else "—"),
                "KILLS/HR" to (if (mm.kph > 0.0) formatKph(mm.kph) else "—"),
                "LOOT/KILL" to (if (mm.outKill > 0) CombatCalc.formatGp(mm.outKill) else "—"),
                "COST/KILL" to (if (mm.inKill > 0) CombatCalc.formatGp(mm.inKill) else "—")
            )
            mmStats.forEachIndexed { idx, (lbl, v) ->
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = UiTheme.roundedBg(palette.surface, UiTheme.dp(context, 9f).toFloat())
                    setPadding(UiTheme.dp(context, 4f), UiTheme.dp(context, 7f), UiTheme.dp(context, 4f), UiTheme.dp(context, 7f))
                }
                cell.addView(UiTheme.label(context, v.replace(" gp", ""), 12f, palette.textPrimary, bold = true, tabular = true, maxLines = 1))
                cell.addView(UiTheme.label(context, lbl, 8.5f, palette.textMuted, bold = true, maxLines = 1))
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (idx > 0) lp.leftMargin = UiTheme.dp(context, 5f)
                mmGrid.addView(cell, lp)
            }
            mmCard.addView(mmGrid)

            if (mm.alts.isNotEmpty()) {
                mmCard.addView(UiTheme.label(context, "OTHER METHODS", 9.5f, palette.textMuted, bold = true).apply {
                    setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 3f))
                })
                mm.alts.forEach { alt ->
                    val ar = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, UiTheme.dp(context, 3f), 0, UiTheme.dp(context, 3f))
                        setOnClickListener { openUrl(alt.wikiUrl) }
                    }
                    ar.addView(UiTheme.label(context, alt.method, 12.5f, palette.textSecondary, maxLines = 1), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    val kphTxt = if (alt.kph > 0.0) "${formatKph(alt.kph)}/hr • " else ""
                    ar.addView(UiTheme.label(context, "$kphTxt${CombatCalc.formatGp(alt.gpHr)}/hr", 12f, palette.good, bold = true, tabular = true))
                    mmCard.addView(ar)
                }
            }
            col.addView(mmCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            })
        }

        // 3.6 Boss Pet Card
        boss.pet?.let { pet ->
            val owned = controller.isPetObtained(boss.id)
            val petCard = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.rippleBg(
                    if (owned) UiTheme.withAlpha(palette.good, 24) else palette.surface,
                    UiTheme.withAlpha(palette.accent, 44),
                    UiTheme.dp(context, 16f).toFloat(),
                    if (owned) palette.good else palette.border,
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
                setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 12f), UiTheme.dp(context, 14f), UiTheme.dp(context, 12f))
                UiTheme.attachPressScale(this)
                setOnClickListener {
                    controller.togglePetObtained(boss.id)
                    render(palette)
                }
            }
            val pl = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            pl.addView(UiTheme.label(context, "BOSS PET • ${pet.rate}", 10f, if (owned) palette.good else palette.accent, bold = true))
            pl.addView(UiTheme.label(context, pet.name, 16f, palette.textPrimary, bold = true))
            petCard.addView(pl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            petCard.addView(
                UiTheme.badge(
                    context,
                    if (owned) "✓ Obtained" else "Log Pet",
                    if (owned) palette.good else palette.textSecondary,
                    if (owned) UiTheme.withAlpha(palette.good, 34) else palette.surfaceAlt,
                    11f
                )
            )
            col.addView(petCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            })
        }

        // 3.7 Uniques, Valuable & Related Drops Card
        if (boss.drops.isNotEmpty()) {
            col.addView(buildDropsCard(boss, palette), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 12f)
            })
        }

        // 4. Weaknesses, Mechanics & Strategy Card
        val stratCard = UiTheme.card(context, palette, padDp = 14f)
        stratCard.addView(UiTheme.label(context, "Weaknesses & Fight Overview", 15.5f, palette.textPrimary, bold = true))

        if (boss.weaknesses.isNotEmpty() || boss.attributes.isNotEmpty()) {
            val wkLine = buildString {
                if (boss.weaknesses.isNotEmpty()) append("Weak to: ${boss.weaknesses.joinToString(", ")}")
                if (boss.attributes.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append("Attributes: ${boss.attributes.joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }}")
                }
            }
            stratCard.addView(UiTheme.label(context, wkLine, 12.5f, palette.accent, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 8f), 0, 0)
            })
        }

        if (boss.prayers.isNotEmpty()) {
            stratCard.addView(UiTheme.label(context, "Key Prayers: ${boss.prayers.joinToString(", ")}", 12.5f, palette.info).apply {
                setPadding(0, UiTheme.dp(context, 8f), 0, 0)
            })
        }

        if (boss.mechanics.isNotEmpty()) {
            stratCard.addView(UiTheme.label(context, "Watch for: ${boss.mechanics.joinToString(" • ")}", 12f, palette.warn).apply {
                setPadding(0, UiTheme.dp(context, 6f), 0, 0)
            })
        }

        if (boss.summary.isNotEmpty()) {
            stratCard.addView(UiTheme.label(context, boss.summary, 13f, palette.textSecondary).apply {
                setPadding(0, UiTheme.dp(context, 10f), 0, 0)
                setLineSpacing(0f, 1.18f)
            })
        }

        if (boss.supplies.isNotEmpty()) {
            stratCard.addView(UiTheme.label(context, "RECOMMENDED SUPPLIES", 10.5f, palette.textMuted, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 4f))
            })
            stratCard.addView(UiTheme.label(context, boss.supplies.joinToString("  •  "), 12.5f, palette.textPrimary).apply {
                setLineSpacing(0f, 1.2f)
            })
        }

        col.addView(stratCard)
    }

    private fun buildDropsCard(boss: BossData, palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val uniques = boss.uniqueDrops
        val valuables = boss.valuableDrops
        val related = boss.relatedDrops

        // Auto-select a non-empty tab if active tab has no items
        val tabItems = mapOf(
            DropKind.UNIQUE to uniques,
            DropKind.VALUABLE to valuables,
            DropKind.RELATED to related
        )
        if ((tabItems[activeDropTab] ?: emptyList()).isEmpty()) {
            activeDropTab = tabItems.entries.firstOrNull { it.value.isNotEmpty() }?.key ?: DropKind.UNIQUE
        }

        val loggedUniques = uniques.count { controller.isDropLogged(boss.id, it.name) }
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            UiTheme.label(context, "Drops & Uniques", 15.5f, palette.textPrimary, bold = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (uniques.isNotEmpty()) {
            topRow.addView(
                UiTheme.badge(
                    context,
                    "$loggedUniques/${uniques.size} uniques",
                    if (loggedUniques == uniques.size) palette.good else palette.accent,
                    palette.surfaceAlt,
                    10.5f
                ).apply { fontFeatureSettings = "tnum" }
            )
        }
        card.addView(topRow)

        val chipRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 8f))
        }
        listOf(DropKind.UNIQUE, DropKind.VALUABLE, DropKind.RELATED).forEachIndexed { idx, kind ->
            val count = tabItems[kind]?.size ?: 0
            if (count == 0) return@forEachIndexed
            val chip = UiTheme.chip(
                context,
                "${kind.label} ($count)",
                activeDropTab == kind,
                palette,
                sizeSp = 11.5f, padH = 11f, padV = 5f
            ) {
                activeDropTab = kind
                render(palette)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (chipRow.childCount > 0) lp.leftMargin = UiTheme.dp(context, 7f)
            chipRow.addView(chip, lp)
        }
        card.addView(chipRow)

        val activeList: List<BossDrop> = tabItems[activeDropTab] ?: emptyList()
        if (activeDropTab == DropKind.UNIQUE || activeDropTab == DropKind.RELATED) {
            card.addView(UiTheme.label(context, "Tap any row to log in your collection", 11f, palette.textMuted).apply {
                setPadding(0, 0, 0, UiTheme.dp(context, 4f))
            })
        }

        for (drop in activeList) {
            val logged = controller.isDropLogged(boss.id, drop.name)
            val isLoggable = drop.kind == DropKind.UNIQUE || drop.kind == DropKind.RELATED
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.rippleBg(
                    if (logged && isLoggable) UiTheme.withAlpha(palette.good, 22) else palette.surfaceAlt,
                    UiTheme.withAlpha(palette.accent, 38),
                    UiTheme.dp(context, 10f).toFloat()
                )
                setPadding(UiTheme.dp(context, 10f), UiTheme.dp(context, 8f), UiTheme.dp(context, 10f), UiTheme.dp(context, 8f))
                if (isLoggable) {
                    setOnClickListener {
                        controller.toggleDropLogged(boss.id, drop.name)
                        render(palette)
                    }
                }
            }
            val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val titlePrefix = if (isLoggable && logged) "✓ " else ""
            left.addView(
                UiTheme.label(
                    context,
                    titlePrefix + drop.name,
                    13f,
                    if (logged && isLoggable) palette.good else palette.textPrimary,
                    bold = drop.kind == DropKind.UNIQUE || logged,
                    maxLines = 1
                )
            )
            val subParts = mutableListOf(drop.rarity)
            if (drop.qty.isNotEmpty() && drop.qty != "1") subParts.add("qty ${drop.qty}")
            val ev = drop.evPerKill
            if (ev >= 500L) subParts.add("~${CombatCalc.formatGp(ev)}/kill")
            left.addView(UiTheme.label(context, subParts.joinToString(" • "), 11f, palette.textMuted, tabular = true, maxLines = 1))
            row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val priceText = when {
                drop.price > 0L -> CombatCalc.formatGp(drop.price).replace(" gp", "")
                !drop.tradeable -> "Untrade"
                else -> "—"
            }
            val pColor = if (drop.price >= 1_000_000L) palette.accent else if (drop.price > 0L) palette.textPrimary else palette.textMuted
            row.addView(UiTheme.label(context, priceText, 12.5f, pColor, bold = drop.price >= 1_000_000L, tabular = true))

            card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 5f)
            })
        }
        return card
    }

    private fun formatKph(kph: Double): String {
        val rounded = kotlin.math.round(kph * 10.0).toLong()
        return if (rounded % 10L == 0L) "${rounded / 10L}" else "${rounded / 10L}.${rounded % 10L}"
    }

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No browser available to open link.", Toast.LENGTH_SHORT).show()
        }
    }
}
