package com.smolkat.bossdex.ui

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.GameMode
import com.smolkat.bossdex.data.AccentPalette
import com.smolkat.bossdex.data.AppController
import com.smolkat.bossdex.data.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileScreen(
    private val context: Context,
    private val controller: AppController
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
        setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 12f), UiTheme.dp(context, 16f), UiTheme.dp(context, 32f))
    }

    private var selectedMode: GameMode = controller.profile.mode
    private var rsnDraft: String = controller.profile.rsn
    private var lastSignature = ""
    private var rsnEdit: EditText? = null

    init {
        root.addView(content)
    }

    fun render(palette: Palette, force: Boolean = false) {
        val sig = buildString {
            append(controller.isReady).append('|')
            append(controller.profile.rsn).append('|')
            append(controller.profile.lastImportedMs).append('|')
            append(controller.completedQuests.size).append('|')
            append(controller.ownedItemIds.size).append('|')
            append(controller.obtainedPets.size).append('|')
            append(controller.loggedDrops.size).append('|')
            append(controller.isBusyHiscores).append('|')
            append(controller.isBusyPrices).append('|')
            append(controller.isBusyDataset).append('|')
            append(controller.lastPriceSyncMs).append('|')
            append(controller.lastDatasetSyncMs).append('|')
            append(selectedMode.name).append('|')
            append(palette.bg).append('|').append(palette.accent)
        }
        if (!force && sig == lastSignature) return
        lastSignature = sig

        // Preserve unsaved RSN typed text
        rsnEdit?.text?.toString()?.let { if (it.isNotEmpty()) rsnDraft = it }

        root.setBackgroundColor(palette.bg)
        content.removeAllViews()

        content.addView(UiTheme.label(context, "Profile & Data", 22f, palette.textPrimary, bold = true))
        content.addView(UiTheme.label(context, "Hiscores import, quests, owned gear & live Wiki sync", 12f, palette.textMuted).apply {
            setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 12f))
        })

        // 1. Hiscores Import Card
        content.addView(buildHiscoresCard(palette), bottomMarginDp(12f))

        // 2. Quest Checklist Summary Card
        content.addView(buildQuestsCard(palette), bottomMarginDp(12f))

        // 3. Owned Gear Bank Manager Card
        content.addView(buildOwnedBankCard(palette), bottomMarginDp(12f))

        // 3.5 Collection Log & Pets Summary Card
        content.addView(buildCollectionSummaryCard(palette), bottomMarginDp(12f))

        // 4. Data Source & Live Updates Card
        content.addView(buildDataSyncCard(palette), bottomMarginDp(12f))

        // 5. Theme & Accent Card
        content.addView(buildAppearanceCard(palette))
    }

    private fun buildHiscoresCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        card.addView(UiTheme.label(context, "OSRS Hiscores Import", 16f, palette.textPrimary, bold = true))

        val input = EditText(context).apply {
            hint = "Enter RuneScape Name (RSN)"
            setText(rsnDraft)
            setSelection(rsnDraft.length)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            textSize = 14.5f
            isSingleLine = true
            background = UiTheme.roundedBg(
                palette.surfaceAlt, UiTheme.dp(context, 12f).toFloat(),
                palette.border, UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 11f), UiTheme.dp(context, 12f), UiTheme.dp(context, 11f))
        }
        rsnEdit = input
        card.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiTheme.dp(context, 10f)
        })

        // 5 compact GameMode chips on one row
        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 10f))
        }
        GameMode.entries.forEachIndexed { idx, gm ->
            val c = UiTheme.chip(context, gm.shortLabel, gm == selectedMode, palette, sizeSp = 11.5f, padH = 4f, padV = 6f) {
                selectedMode = gm
                render(palette, force = true)
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 5f)
            modeRow.addView(c, lp)
        }
        card.addView(modeRow)

        val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val impLabel = if (controller.isBusyHiscores) "Importing..." else "Import from Hiscores"
        btnRow.addView(
            UiTheme.pillButton(context, impLabel, palette, primary = true) {
                val rsn = input.text?.toString()?.trim() ?: ""
                rsnDraft = rsn
                controller.importHiscores(rsn, selectedMode)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.6f)
        )
        if (controller.profile.isImported) {
            btnRow.addView(
                UiTheme.pillButton(context, "Clear", palette, primary = false) {
                    rsnDraft = ""
                    controller.clearProfile()
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f).apply {
                    leftMargin = UiTheme.dp(context, 8f)
                }
            )
        }
        card.addView(btnRow)

        // Imported profile summary + compact 4-col skills grid
        val p = controller.profile
        if (p.isImported) {
            card.addView(UiTheme.divider(context, palette).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 10f))
            })
            card.addView(
                UiTheme.label(
                    context,
                    "${p.rsn} (${p.mode.shortLabel})  •  CB ${p.combatLevel}  •  Total ${CombatCalc.formatInt(p.totalLevel)}  •  ${CombatCalc.formatInt(p.totalBossKc)} KC",
                    12.5f, palette.accent, bold = true, tabular = true
                )
            )
            // 4-column grid of all 24 skills
            val skills = CombatCalc.ALL_SKILLS
            val grid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, UiTheme.dp(context, 8f), 0, 0)
            }
            for (i in skills.indices step 4) {
                val r = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 2f))
                }
                for (c in 0 until 4) {
                    val sk = skills.getOrNull(i + c)
                    val cell = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 7f).toFloat())
                        setPadding(UiTheme.dp(context, 7f), UiTheme.dp(context, 5f), UiTheme.dp(context, 7f), UiTheme.dp(context, 5f))
                    }
                    if (sk != null) {
                        cell.addView(UiTheme.label(context, CombatCalc.shortSkill(sk), 10f, palette.textMuted, bold = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        val lvl = p.levelOf(sk)
                        cell.addView(UiTheme.label(context, "$lvl", 11.5f, if (lvl >= 99) palette.good else palette.textPrimary, bold = true, tabular = true))
                    }
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    if (c > 0) lp.leftMargin = UiTheme.dp(context, 5f)
                    r.addView(cell, lp)
                }
                grid.addView(r)
            }
            card.addView(grid)
        }
        return card
    }

    private fun buildQuestsCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val totalQ = controller.db.quests.size
        val doneQ = controller.db.quests.keys.count { controller.isQuestCompleted(it) }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UiTheme.label(context, "Quest Requirements", 16f, palette.textPrimary, bold = true))
        col.addView(UiTheme.label(context, "$doneQ / $totalQ boss-unlock quests completed", 12f, palette.textMuted, tabular = true))
        top.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(UiTheme.pillButton(context, "Manage", palette, primary = false) { showQuestsDialog(palette) })
        card.addView(top)
        return card
    }

    private fun buildOwnedBankCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UiTheme.label(context, "Owned Gear Bank", 16f, palette.textPrimary, bold = true))
        col.addView(UiTheme.label(context, "${controller.ownedItemIds.size} items marked owned (0 gp in generator)", 12f, palette.textMuted, tabular = true))
        top.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(UiTheme.pillButton(context, "Browse All", palette, primary = false) { showOwnedItemsDialog(palette, allItems = true) })
        card.addView(top)

        card.addView(UiTheme.pillButton(context, "Quick Toggle Untradeables (Fire cape, Void, etc.)", palette, primary = false) {
            showOwnedItemsDialog(palette, allItems = false)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiTheme.dp(context, 10f)
        })
        return card
    }

    private fun buildCollectionSummaryCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        val totalPets = controller.db.bosses.count { it.pet != null }
        val gotPets = controller.db.bosses.count { it.pet != null && controller.isPetObtained(it.id) }
        val totalUniques = controller.db.bosses.sumOf { it.uniqueDrops.size }
        val gotUniques = controller.db.bosses.sumOf { b ->
            b.uniqueDrops.count { controller.isDropLogged(b.id, it.name) }
        }
        card.addView(UiTheme.label(context, "Collection Log & Pets", 16f, palette.textPrimary, bold = true))
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 10f), 0, 0)
        }
        fun statBox(label: String, value: String, color: Int): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 10f).toFloat())
            setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 9f), UiTheme.dp(context, 8f), UiTheme.dp(context, 9f))
            addView(UiTheme.label(context, value, 16f, color, bold = true, tabular = true))
            addView(UiTheme.label(context, label, 10f, palette.textMuted, bold = true))
        }
        row.addView(statBox("PETS OBTAINED", "$gotPets / $totalPets", palette.accent), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = UiTheme.dp(context, 8f)
        })
        row.addView(statBox("UNIQUES LOGGED", "$gotUniques / $totalUniques", palette.good), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)
        return card
    }

    private fun buildDataSyncCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        card.addView(UiTheme.label(context, "Wiki Data & Live GE Prices", 16f, palette.textPrimary, bold = true))
        val infoLine = "${controller.db.bosses.size} bosses • ${controller.db.items.size} items • ${controller.db.quests.size} quests"
        card.addView(UiTheme.label(context, infoLine, 12.5f, palette.textSecondary, tabular = true).apply {
            setPadding(0, UiTheme.dp(context, 4f), 0, 0)
        })
        val priceInfo = if (controller.lastPriceSyncMs > 0L) {
            "Live prices updated: ${fmtTime(controller.lastPriceSyncMs)} (${controller.lastPriceCount} items)"
        } else {
            "Dataset snapshot: ${controller.db.generatedAt.take(10)}"
        }
        card.addView(UiTheme.label(context, priceInfo, 11.5f, palette.textMuted, tabular = true).apply {
            setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 10f))
        })

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            UiTheme.pillButton(
                context,
                if (controller.isBusyPrices) "Updating..." else "Update GE Prices",
                palette,
                primary = true
            ) { controller.refreshLivePrices() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = UiTheme.dp(context, 8f)
            }
        )
        row.addView(
            UiTheme.pillButton(
                context,
                if (controller.isBusyDataset) "Syncing..." else "Update Boss Data",
                palette,
                primary = false
            ) { controller.refreshBossDataset() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        card.addView(row)
        return card
    }

    private fun buildAppearanceCard(palette: Palette): LinearLayout {
        val card = UiTheme.card(context, palette, padDp = 14f)
        card.addView(UiTheme.label(context, "Appearance", 16f, palette.textPrimary, bold = true))

        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 8f))
        }
        ThemeMode.entries.forEachIndexed { idx, tm ->
            val c = UiTheme.chip(context, tm.label, controller.themeMode == tm, palette, sizeSp = 12f, padH = 4f, padV = 6f) {
                controller.setTheme(tm)
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 6f)
            modeRow.addView(c, lp)
        }
        card.addView(modeRow)

        val accRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        AccentPalette.entries.forEachIndexed { idx, ap ->
            val c = UiTheme.chip(context, ap.label, controller.accent == ap, palette, sizeSp = 11f, padH = 2f, padV = 6f) {
                controller.setAccent(ap)
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 5f)
            accRow.addView(c, lp)
        }
        card.addView(accRow)
        return card
    }

    private fun showQuestsDialog(palette: Palette) {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        wrap.addView(UiTheme.label(context, "Boss-Unlock Quests", 17f, palette.textPrimary, bold = true))
        wrap.addView(UiTheme.label(context, "Tap to toggle completed quests.", 12f, palette.textMuted).apply {
            setPadding(0, UiTheme.dp(context, 2f), 0, UiTheme.dp(context, 8f))
        })

        val sv = ScrollView(context)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        wrap.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 420f)))

        val questNames = controller.db.quests.keys.sorted()
        fun rebuild() {
            list.removeAllViews()
            for (qName in questNames) {
                val qd = controller.db.quests[qName]
                val done = controller.isQuestCompleted(qName)
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = UiTheme.rippleBg(
                        if (done) UiTheme.withAlpha(palette.good, 24) else palette.surfaceAlt,
                        UiTheme.withAlpha(palette.accent, 45),
                        UiTheme.dp(context, 11f).toFloat(),
                        if (done) palette.good else palette.border,
                        UiTheme.dp(context, 1f).coerceAtLeast(1)
                    )
                    setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))
                    setOnClickListener {
                        controller.toggleQuestCompleted(qName)
                        rebuild()
                    }
                }
                val top = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(
                    UiTheme.label(context, (if (done) "✓ " else "○ ") + qName, 13.5f, if (done) palette.good else palette.textPrimary, bold = true),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (qd != null && qd.difficulty.isNotEmpty()) {
                    top.addView(UiTheme.badge(context, qd.difficulty, palette.textSecondary, palette.surface, 10f))
                }
                row.addView(top)
                if (qd != null && (qd.qp > 0 || qd.skillReqs.isNotEmpty())) {
                    val reqParts = mutableListOf<String>()
                    if (qd.qp > 0) reqParts.add("${qd.qp} QP")
                    qd.skillReqs.forEach { (sk, lv) ->
                        val ok = !controller.profile.isImported || controller.profile.levelOf(sk) >= lv
                        reqParts.add("$lv ${CombatCalc.shortSkill(sk)}${if (controller.profile.isImported) (if (ok) "✓" else "✗") else ""}")
                    }
                    row.addView(UiTheme.label(context, reqParts.joinToString(" • "), 11f, palette.textMuted, tabular = true).apply {
                        setPadding(0, UiTheme.dp(context, 3f), 0, 0)
                    })
                }
                list.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiTheme.dp(context, 6f)
                })
            }
        }
        rebuild()

        AlertDialog.Builder(context)
            .setView(wrap)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun showOwnedItemsDialog(palette: Palette, allItems: Boolean) {
        val commonSet = controller.commonUntradeableNames().map { it.lowercase() }.toSet()
        val sourceItems = controller.db.items.values
            .filter { allItems || it.name.lowercase() in commonSet }
            .sortedWith(compareByDescending<com.smolkat.bossdex.core.GearItem> { it.id in controller.ownedItemIds }.thenBy { it.name })

        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 14f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        wrap.addView(UiTheme.label(context, if (allItems) "Owned Gear (${sourceItems.size})" else "Key Untradeables & Staples", 17f, palette.textPrimary, bold = true))

        var query = ""
        val search = EditText(context).apply {
            hint = "Search item name..."
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            textSize = 14f
            isSingleLine = true
            background = UiTheme.roundedBg(palette.surfaceAlt, UiTheme.dp(context, 10f).toFloat())
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))
        }
        if (allItems) {
            wrap.addView(search, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, UiTheme.dp(context, 8f), 0, UiTheme.dp(context, 8f))
            })
        }

        val sv = ScrollView(context)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        wrap.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 400f)))

        fun rebuild() {
            list.removeAllViews()
            val q = query.lowercase()
            val rows = sourceItems.filter { q.isEmpty() || it.name.lowercase().contains(q) }.take(80)
            for (item in rows) {
                val owned = item.id in controller.ownedItemIds
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.rippleBg(
                        if (owned) UiTheme.withAlpha(palette.good, 24) else palette.surfaceAlt,
                        UiTheme.withAlpha(palette.accent, 45),
                        UiTheme.dp(context, 10f).toFloat()
                    )
                    setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 9f), UiTheme.dp(context, 12f), UiTheme.dp(context, 9f))
                    setOnClickListener {
                        controller.toggleOwnedItem(item.id)
                        rebuild()
                    }
                }
                val lc = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                lc.addView(UiTheme.label(context, item.name, 13.5f, if (owned) palette.good else palette.textPrimary, bold = owned, maxLines = 1))
                val pTxt = if (!item.tradeable && item.price == 0L) "Untradeable" else CombatCalc.formatGp(item.price)
                lc.addView(UiTheme.label(context, pTxt, 11f, palette.textMuted, tabular = true))
                row.addView(lc, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(UiTheme.badge(context, if (owned) "✓ Owned" else "+ Own", if (owned) palette.good else palette.textSecondary, palette.surface, 10.5f))
                list.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiTheme.dp(context, 6f)
                })
            }
        }
        rebuild()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString()?.trim() ?: ""
                rebuild()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        AlertDialog.Builder(context)
            .setView(wrap)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun bottomMarginDp(dp: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = UiTheme.dp(context, dp)
        }

    private fun fmtTime(ms: Long): String =
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(ms))
}
