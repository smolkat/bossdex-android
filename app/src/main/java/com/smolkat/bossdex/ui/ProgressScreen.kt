package com.smolkat.bossdex.ui

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.smolkat.bossdex.core.BossEvaluation
import com.smolkat.bossdex.core.BossRecommender
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.ProgressionTier
import com.smolkat.bossdex.core.ReadinessStatus
import com.smolkat.bossdex.core.StyleGearClassifier
import com.smolkat.bossdex.data.AppController

class ProgressScreen(
    private val context: Context,
    private val controller: AppController,
    private val onOpenBoss: (String) -> Unit,
    private val onOpenLoadout: (String) -> Unit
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

    private var expandedTier: ProgressionTier? = null
    private var lastSignature = ""

    init {
        root.addView(content)
    }

    fun render(palette: Palette, force: Boolean = false) {
        val sig = "${controller.isReady}|${controller.profile.rsn}|${controller.profile.totalBossKc}|${controller.completedQuests.size}|${expandedTier?.name}|${palette.bg}|${palette.accent}"
        if (!force && sig == lastSignature) return
        lastSignature = sig

        root.setBackgroundColor(palette.bg)
        content.removeAllViews()

        content.addView(UiTheme.label(context, "Boss Progression", 22f, palette.textPrimary, bold = true))
        val evals = controller.evaluations()
        val killedCount = evals.count { it.kc > 0 }
        val unlockedCount = evals.count { !it.hasHardLock }
        val subtitle = if (controller.profile.isImported) {
            "$killedCount/${evals.size} defeated • $unlockedCount unlocked • ${CombatCalc.formatInt(controller.profile.totalBossKc)} total KC"
        } else {
            "Early → Master roadmap • Import Hiscores to track KC"
        }
        content.addView(UiTheme.label(context, subtitle, 12.5f, palette.textMuted, tabular = true).apply {
            setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 12f))
        })

        if (!controller.isReady) {
            return
        }

        // Auto-expand the player's current estimated tier on first view
        if (expandedTier == null) {
            expandedTier = BossRecommender.estimatedTier(controller.profile)
        }

        // Recommended Next Boss hero card
        val next = BossRecommender.nextProgressionBoss(evals)
        if (next != null) {
            val hero = UiTheme.card(context, palette, padDp = 16f).apply {
                background = UiTheme.roundedBg(
                    UiTheme.withAlpha(palette.accent, 22),
                    UiTheme.dp(context, 18f).toFloat(),
                    UiTheme.withAlpha(palette.accent, 110),
                    UiTheme.dp(context, 1f).coerceAtLeast(1)
                )
            }
            hero.addView(UiTheme.badge(context, "RECOMMENDED NEXT BOSS", palette.accent, UiTheme.withAlpha(palette.accent, 36), 10.5f))
            hero.addView(UiTheme.label(context, next.boss.name, 20f, palette.textPrimary, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 8f), 0, UiTheme.dp(context, 2f))
            })
            hero.addView(UiTheme.label(context, "${next.boss.tier.label} • ${next.boss.location}", 12.5f, palette.textSecondary))
            hero.addView(UiTheme.label(context, next.reasonLine, 12.5f, palette.accent).apply {
                setPadding(0, UiTheme.dp(context, 6f), 0, UiTheme.dp(context, 12f))
            })
            val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(
                UiTheme.pillButton(context, "Strategy Guide", palette, primary = true) { onOpenBoss(next.boss.id) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = UiTheme.dp(context, 8f)
                }
            )
            if (StyleGearClassifier.isCombatGearBoss(next.boss) || next.boss.loadouts.isNotEmpty()) {
                btnRow.addView(
                    UiTheme.pillButton(context, "Build Loadout", palette, primary = false) { onOpenLoadout(next.boss.id) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
            hero.addView(btnRow)
            content.addView(hero, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(context, 16f)
            })
        }

        // Tier Roadmap cards
        for (tier in ProgressionTier.entries) {
            val tierEvals = evals.filter { it.boss.tier == tier }.sortedBy { it.boss.order }
            if (tierEvals.isEmpty()) continue
            val isExpanded = expandedTier == tier
            val tierCard = buildTierCard(tier, tierEvals, isExpanded, palette)
            content.addView(
                tierCard,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiTheme.dp(context, 12f)
                }
            )
        }
    }

    private fun buildTierCard(
        tier: ProgressionTier,
        evals: List<BossEvaluation>,
        expanded: Boolean,
        palette: Palette
    ): LinearLayout {
        val tierColor = tier.colorHex.toInt()
        val card = UiTheme.card(context, palette, padDp = 14f)

        val killed = evals.count { it.kc > 0 }
        val unlocked = evals.count { !it.hasHardLock }
        val frac = if (controller.profile.isImported) {
            killed.toFloat() / evals.size.coerceAtLeast(1)
        } else {
            unlocked.toFloat() / evals.size.coerceAtLeast(1)
        }
        val pct = (frac * 100).toInt()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            UiTheme.attachPressScale(this)
            setOnClickListener {
                expandedTier = if (expanded) null else tier
                render(palette, force = true)
            }
        }

        val ring = ProgressArcView(context).apply {
            progress = frac
            trackColor = palette.surfaceAlt
            arcColor = tierColor
            textColor = palette.textPrimary
            centerText = "$pct%"
            strokeDp = 4f
        }
        header.addView(ring, LinearLayout.LayoutParams(UiTheme.dp(context, 52f), UiTheme.dp(context, 52f)).apply {
            rightMargin = UiTheme.dp(context, 12f)
        })

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UiTheme.label(context, tier.label, 16f, palette.textPrimary, bold = true))
        val statLine = if (controller.profile.isImported) {
            "$killed/${evals.size} defeated • $unlocked unlocked"
        } else {
            "${evals.size} bosses • Tap to ${if (expanded) "collapse" else "expand"}"
        }
        col.addView(UiTheme.label(context, statLine, 12f, palette.textMuted, tabular = true))
        header.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(
            UiTheme.label(context, if (expanded) "▲" else "▼", 13f, palette.textMuted)
        )
        card.addView(header)

        if (expanded) {
            card.addView(UiTheme.divider(context, palette).apply {
                (layoutParams as LinearLayout.LayoutParams).topMargin = UiTheme.dp(context, 12f)
                (layoutParams as LinearLayout.LayoutParams).bottomMargin = UiTheme.dp(context, 6f)
            })
            evals.forEachIndexed { idx, ev ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.rippleBg(0, UiTheme.withAlpha(palette.accent, 32), UiTheme.dp(context, 10f).toFloat())
                    setPadding(UiTheme.dp(context, 6f), UiTheme.dp(context, 9f), UiTheme.dp(context, 6f), UiTheme.dp(context, 9f))
                    setOnClickListener { onOpenBoss(ev.boss.id) }
                }

                val markerColor = when {
                    ev.kc > 0 -> palette.good
                    ev.status == ReadinessStatus.LOCKED -> palette.bad
                    ev.status == ReadinessStatus.READY -> palette.accent
                    else -> palette.info
                }
                val markerText = when {
                    ev.kc > 0 -> "✓"
                    ev.status == ReadinessStatus.LOCKED -> "!"
                    else -> "${idx + 1}"
                }
                val marker = UiTheme.label(context, markerText, 11f, markerColor, bold = true, tabular = true).apply {
                    gravity = Gravity.CENTER
                    background = UiTheme.roundedBg(UiTheme.withAlpha(markerColor, 34), UiTheme.dp(context, 12f).toFloat())
                }
                row.addView(marker, LinearLayout.LayoutParams(UiTheme.dp(context, 24f), UiTheme.dp(context, 24f)).apply {
                    rightMargin = UiTheme.dp(context, 10f)
                })

                val info = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                info.addView(UiTheme.label(context, ev.boss.name, 14f, palette.textPrimary, bold = true, maxLines = 1))
                val sub = when {
                    ev.kc > 0 -> "${CombatCalc.formatInt(ev.kc)} KC"
                    ev.boss.slayerReq > 0 && ev.boss.quests.isNotEmpty() -> "${ev.boss.slayerReq} Slayer • ${ev.boss.quests.first()}"
                    ev.boss.slayerReq > 0 -> "${ev.boss.slayerReq} Slayer req"
                    ev.boss.quests.isNotEmpty() -> "Quest: ${ev.boss.quests.first()}"
                    else -> ev.boss.category
                }
                info.addView(UiTheme.label(context, sub, 11.5f, palette.textMuted, maxLines = 1))
                row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                if (controller.profile.isImported) {
                    val sCol = when (ev.status) {
                        ReadinessStatus.READY -> palette.good
                        ReadinessStatus.DOABLE -> palette.info
                        ReadinessStatus.STRETCH -> palette.warn
                        ReadinessStatus.LOCKED -> palette.bad
                    }
                    row.addView(UiTheme.badge(context, ev.status.label, sCol, UiTheme.withAlpha(sCol, 28), 10.5f))
                } else {
                    row.addView(UiTheme.label(context, "CB ${ev.boss.combatLevel}", 11.5f, palette.textMuted, tabular = true))
                }
                card.addView(row)
            }
        }

        return card
    }
}
