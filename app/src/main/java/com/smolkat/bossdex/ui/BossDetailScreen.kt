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
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.ReadinessStatus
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

    fun show(id: String, palette: Palette) {
        bossId = id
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
        if (boss.loadouts.isNotEmpty()) {
            actions.addView(
                UiTheme.pillButton(context, "Gear Loadout", palette, primary = true) { onOpenLoadout(boss.id) },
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

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No browser available to open link.", Toast.LENGTH_SHORT).show()
        }
    }
}
