package com.smolkat.bossdex.ui

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.smolkat.bossdex.core.AccessFilter
import com.smolkat.bossdex.core.BossEvaluation
import com.smolkat.bossdex.core.BossFilterEngine
import com.smolkat.bossdex.core.BossFilterState
import com.smolkat.bossdex.core.BossSort
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.MinProfit
import com.smolkat.bossdex.core.ProgressionTier
import com.smolkat.bossdex.core.ReadinessStatus
import com.smolkat.bossdex.data.AppController

class BossesScreen(
    private val context: Context,
    private val controller: AppController,
    private val onOpenBoss: (String) -> Unit,
    private val onGoImport: () -> Unit
) {
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private var filter = BossFilterState()
    private var lastSignature = ""

    private lateinit var headerContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var clearSearchBtn: TextView
    private lateinit var filterBtn: TextView
    private lateinit var chipRow: LinearLayout
    private lateinit var countBar: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var resetBtn: TextView
    private lateinit var listContainer: LinearLayout
    private var scrollView: ScrollView? = null

    fun render(palette: Palette, force: Boolean = false) {
        val sig = buildString {
            append(controller.isReady).append('|')
            append(controller.profile.rsn).append('|')
            append(controller.profile.combatLevel).append('|')
            append(controller.profile.totalBossKc).append('|')
            append(controller.completedQuests.size).append('|')
            append(controller.obtainedPets.size).append('|')
            append(controller.lastPriceSyncMs).append('|')
            append(filter.signature()).append('|')
            append(palette.bg).append('|').append(palette.accent)
        }
        if (!force && sig == lastSignature) return
        lastSignature = sig

        if (root.childCount == 0 || force) {
            buildScaffold(palette)
        }
        renderHeader(palette)
        renderFilterButton(palette)
        renderChips(palette)
        renderList(palette)
    }

    private fun buildScaffold(palette: Palette) {
        root.removeAllViews()
        root.setBackgroundColor(palette.bg)

        headerContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 12f), UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        root.addView(headerContainer)

        // Search row + Filters button
        val searchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiTheme.dp(context, 16f), 0, UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        val searchWrap = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.roundedBg(
                palette.surface,
                UiTheme.dp(context, 14f).toFloat(),
                palette.border,
                UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 2f), UiTheme.dp(context, 8f), UiTheme.dp(context, 2f))
        }
        searchInput = EditText(context).apply {
            hint = "Search boss, drop, pet, quest..."
            setText(filter.query)
            setSelection(filter.query.length)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            textSize = 14f
            isSingleLine = true
            background = null
            setPadding(0, UiTheme.dp(context, 9f), 0, UiTheme.dp(context, 9f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val next = s?.toString() ?: ""
                    if (next != filter.query) {
                        filter = filter.copy(query = next)
                        clearSearchBtn.visibility = if (next.isNotEmpty()) View.VISIBLE else View.GONE
                        renderList(palette)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchWrap.addView(searchInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        clearSearchBtn = UiTheme.label(context, "×", 18f, palette.textMuted, bold = true).apply {
            gravity = Gravity.CENTER
            visibility = if (filter.query.isNotEmpty()) View.VISIBLE else View.GONE
            setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 4f), UiTheme.dp(context, 6f), UiTheme.dp(context, 4f))
            setOnClickListener {
                searchInput.setText("")
            }
        }
        searchWrap.addView(clearSearchBtn)
        searchRow.addView(searchWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        filterBtn = UiTheme.chip(context, "Filters", false, palette, sizeSp = 12f, padH = 12f, padV = 10f) {
            showFilterDialog(palette)
        }
        searchRow.addView(
            filterBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(context, 8f)
            }
        )
        root.addView(searchRow)

        // Combinable quick chips + Sort pill
        val hScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(UiTheme.dp(context, 16f), 0, UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
            clipToPadding = false
        }
        chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        hScroll.addView(chipRow)
        root.addView(hScroll)

        // Count & Reset bar
        countBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiTheme.dp(context, 18f), 0, UiTheme.dp(context, 18f), UiTheme.dp(context, 6f))
        }
        countLabel = UiTheme.label(context, "", 12f, palette.textMuted, tabular = true)
        countBar.addView(countLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        resetBtn = UiTheme.label(context, "Reset", 12f, palette.accent, bold = true).apply {
            setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 2f), UiTheme.dp(context, 4f), UiTheme.dp(context, 2f))
            setOnClickListener {
                filter = BossFilterState()
                searchInput.setText("")
                renderFilterButton(palette)
                renderChips(palette)
                renderList(palette)
                scrollView?.scrollTo(0, 0)
            }
        }
        countBar.addView(resetBtn)
        root.addView(countBar)

        val sv = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 2f), UiTheme.dp(context, 16f), UiTheme.dp(context, 24f))
        }
        sv.addView(listContainer)
        scrollView = sv
        root.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun renderHeader(palette: Palette) {
        headerContainer.removeAllViews()
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(UiTheme.label(context, "BossDex", 22f, palette.textPrimary, bold = true))
        val sub = if (controller.profile.isImported) {
            "Best bosses for ${controller.profile.rsn}"
        } else {
            "All ${controller.db.bosses.size.takeIf { it > 0 } ?: 70} OSRS bosses • Wiki powered"
        }
        titleCol.addView(UiTheme.label(context, sub, 12f, palette.textMuted))
        headerContainer.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val pillText = if (controller.profile.isImported) {
            "CB ${controller.profile.combatLevel} • ${CombatCalc.formatInt(controller.profile.totalLevel)}"
        } else {
            "Import RSN"
        }
        val pill = UiTheme.chip(
            context, pillText, selected = !controller.profile.isImported, palette = palette,
            sizeSp = 12f, padH = 12f, padV = 7f, onClick = onGoImport
        )
        pill.fontFeatureSettings = "tnum"
        headerContainer.addView(pill)
    }

    private fun renderFilterButton(palette: Palette) {
        val count = filter.activeCount
        val active = count > 0
        filterBtn.text = if (active) "Filters ($count)" else "Filters"
        filterBtn.setTextColor(if (active) palette.onAccent else palette.textSecondary)
        filterBtn.typeface = if (active) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        filterBtn.background = UiTheme.rippleBg(
            fillColor = if (active) palette.accent else palette.surface,
            rippleColor = UiTheme.withAlpha(palette.accent, 60),
            radiusPx = UiTheme.dp(context, 14f).toFloat(),
            strokeColor = if (active) 0 else palette.border,
            strokePx = if (active) 0 else UiTheme.dp(context, 1f).coerceAtLeast(1)
        )
    }

    private fun updateFilter(next: BossFilterState, palette: Palette) {
        filter = next
        renderFilterButton(palette)
        renderChips(palette)
        renderList(palette)
        scrollView?.scrollTo(0, 0)
    }

    private fun renderChips(palette: Palette) {
        chipRow.removeAllViews()

        fun addChip(label: String, selected: Boolean, onClick: () -> Unit) {
            val chip = UiTheme.chip(context, label, selected, palette, sizeSp = 12f, padH = 11f, padV = 6f, onClick = onClick)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (chipRow.childCount > 0) lp.leftMargin = UiTheme.dp(context, 7f)
            chipRow.addView(chip, lp)
        }

        // Sort picker pill
        addChip(
            "Sort: ${filter.sort.shortLabel} ▾",
            filter.sort != BossSort.BEST_MATCH
        ) { showSortDialog(palette) }

        // Combinable quick filters
        addChip("Ready", ReadinessStatus.READY in filter.statuses) {
            updateFilter(filter.copy(statuses = toggleSet(filter.statuses, ReadinessStatus.READY)), palette)
        }
        addChip("GP/hr ↓", filter.sort == BossSort.PROFIT_DESC) {
            val nextSort = if (filter.sort == BossSort.PROFIT_DESC) BossSort.BEST_MATCH else BossSort.PROFIT_DESC
            updateFilter(filter.copy(sort = nextSort), palette)
        }
        addChip("Solo", filter.soloOnly) {
            updateFilter(filter.copy(soloOnly = !filter.soloOnly, groupOnly = false), palette)
        }
        addChip("No Quest", filter.noQuestOnly) {
            updateFilter(filter.copy(noQuestOnly = !filter.noQuestOnly), palette)
        }
        addChip("Slayer", "Slayer" in filter.categories || filter.slayerTaskOnly) {
            val on = "Slayer" in filter.categories || filter.slayerTaskOnly
            updateFilter(
                filter.copy(
                    slayerTaskOnly = !on,
                    categories = if (on) filter.categories - "Slayer" else filter.categories
                ),
                palette
            )
        }
        addChip("Raids", "Raid" in filter.categories) {
            updateFilter(filter.copy(categories = toggleSet(filter.categories, "Raid")), palette)
        }
        addChip("Wildy", "Wilderness" in filter.categories) {
            updateFilter(filter.copy(categories = toggleSet(filter.categories, "Wilderness")), palette)
        }
        addChip("0 KC", filter.unkilledOnly) {
            updateFilter(filter.copy(unkilledOnly = !filter.unkilledOnly, killedOnly = false), palette)
        }
        addChip("Missing Pet", filter.missingPetOnly) {
            updateFilter(filter.copy(missingPetOnly = !filter.missingPetOnly), palette)
        }
        addChip("F2P", filter.access == AccessFilter.F2P) {
            updateFilter(filter.copy(access = if (filter.access == AccessFilter.F2P) AccessFilter.ANY else AccessFilter.F2P), palette)
        }
    }

    private fun renderList(palette: Palette) {
        listContainer.removeAllViews()
        if (!controller.isReady) {
            val loading = UiTheme.card(context, palette)
            loading.addView(UiTheme.label(context, "Loading OSRS Wiki dataset...", 14f, palette.textSecondary, bold = true))
            listContainer.addView(loading)
            return
        }

        val allEvals = controller.evaluations()
        val filtered = BossFilterEngine.apply(allEvals, filter, controller.obtainedPets)

        val sortDesc = when {
            filter.sort != BossSort.BEST_MATCH -> filter.sort.shortLabel
            controller.profile.isImported -> "ranked for your stats"
            else -> "progression order"
        }
        countLabel.text = if (filtered.size == allEvals.size) {
            "${filtered.size} bosses • $sortDesc"
        } else {
            "${filtered.size} of ${allEvals.size} bosses • $sortDesc"
        }
        resetBtn.visibility = if (filter.hasAnyActive) View.VISIBLE else View.GONE

        if (filtered.isEmpty()) {
            val empty = UiTheme.card(context, palette)
            empty.addView(UiTheme.label(context, "No matching bosses", 15f, palette.textPrimary, bold = true))
            empty.addView(UiTheme.label(context, "Try removing a filter or clearing search.", 13f, palette.textMuted).apply {
                setPadding(0, UiTheme.dp(context, 4f), 0, UiTheme.dp(context, 12f))
            })
            empty.addView(UiTheme.pillButton(context, "Reset All Filters", palette, primary = false) {
                filter = BossFilterState()
                searchInput.setText("")
                renderFilterButton(palette)
                renderChips(palette)
                renderList(palette)
            })
            listContainer.addView(empty)
            return
        }

        for (ev in filtered) {
            val card = buildBossCard(ev, palette)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = UiTheme.dp(context, 10f) }
            listContainer.addView(card, lp)
        }
    }

    private fun buildBossCard(ev: BossEvaluation, palette: Palette): View {
        val b = ev.boss
        val tierColor = b.tier.colorHex.toInt()
        val statusColor = when (ev.status) {
            ReadinessStatus.READY -> palette.good
            ReadinessStatus.DOABLE -> palette.info
            ReadinessStatus.STRETCH -> palette.warn
            ReadinessStatus.LOCKED -> palette.bad
        }

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiTheme.rippleBg(
                fillColor = palette.surface,
                rippleColor = UiTheme.withAlpha(palette.accent, 40),
                radiusPx = UiTheme.dp(context, 15f).toFloat(),
                strokeColor = palette.border,
                strokePx = UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            UiTheme.attachPressScale(this)
            setOnClickListener { onOpenBoss(b.id) }
        }

        val strip = View(context).apply {
            background = UiTheme.roundedBg(tierColor, UiTheme.dp(context, 4f).toFloat())
        }
        val stripLp = LinearLayout.LayoutParams(
            UiTheme.dp(context, 4f).coerceAtLeast(4),
            LinearLayout.LayoutParams.MATCH_PARENT
        ).apply {
            setMargins(UiTheme.dp(context, 8f), UiTheme.dp(context, 12f), 0, UiTheme.dp(context, 12f))
        }
        outer.addView(strip, stripLp)

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiTheme.dp(context, 12f), UiTheme.dp(context, 12f), UiTheme.dp(context, 12f), UiTheme.dp(context, 12f))
        }

        // Row 1: Name + Status/Highlight Badge
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            UiTheme.label(context, b.name, 16f, palette.textPrimary, bold = true, maxLines = 1),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val badgeText: String
        val badgeColor: Int
        when {
            filter.sort == BossSort.HIGHEST_DROP -> {
                val topDrop = b.uniqueDrops.maxOfOrNull { it.price } ?: 0L
                badgeText = if (topDrop > 0L) CombatCalc.formatGp(topDrop).replace(" gp", "") else "—"
                badgeColor = palette.accent
            }
            controller.profile.isImported -> {
                badgeText = "${ev.status.label} ${ev.score}%"
                badgeColor = statusColor
            }
            else -> {
                badgeText = b.tier.shortLabel
                badgeColor = tierColor
            }
        }
        val badge = UiTheme.badge(context, badgeText, badgeColor, UiTheme.withAlpha(badgeColor, 34))
        badge.fontFeatureSettings = "tnum"
        topRow.addView(badge)
        body.addView(topRow)

        // Row 2: Subtitle
        val metaParts = mutableListOf(b.category)
        if (b.combatLevel > 0) metaParts.add("CB ${b.combatLevel}")
        if (b.hp > 0) metaParts.add("${CombatCalc.formatInt(b.hp)} HP")
        if (ev.kc > 0) metaParts.add("${CombatCalc.formatInt(ev.kc)} KC")
        body.addView(
            UiTheme.label(context, metaParts.joinToString(" • "), 12f, palette.textMuted, tabular = true, maxLines = 1).apply {
                setPadding(0, UiTheme.dp(context, 2f), 0, 0)
            }
        )

        // Row 3: Reason / requirement summary
        val reasonColor = if (ev.status == ReadinessStatus.LOCKED) palette.bad else palette.textSecondary
        body.addView(
            UiTheme.label(context, ev.reasonLine, 12.5f, reasonColor, maxLines = 2).apply {
                setPadding(0, UiTheme.dp(context, 6f), 0, 0)
            }
        )

        // Row 4: Compact tags (GP/hr, slayer, quest, pet/weakness)
        val tagRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 8f), 0, 0)
        }
        val tags = mutableListOf<Pair<String, Int>>()
        if (b.gpPerHour > 0L) tags.add("${CombatCalc.formatGp(b.gpPerHour).replace(" gp", "")}/hr" to palette.good)
        if (b.slayerReq > 0) tags.add("Slayer ${b.slayerReq}" to palette.warn)
        if (filter.missingPetOnly && b.pet != null) tags.add("Pet: ${b.pet.name}" to palette.accent)
        if (b.quests.isNotEmpty()) {
            val done = ev.questChecks.all { it.completed }
            tags.add((if (done) "✓ " else "Q: ") + b.quests.first().take(16) to if (done) palette.good else palette.info)
        }
        b.weaknesses.take(2).forEach { w -> tags.add(w to palette.textSecondary) }
        if (tags.isEmpty() && b.loadouts.isNotEmpty()) {
            tags.add(ev.bestStyle to palette.accent)
        }
        tags.take(3).forEachIndexed { idx, (label, col) ->
            val bg = if (col == palette.textSecondary) palette.surfaceAlt else UiTheme.withAlpha(col, 26)
            val t = UiTheme.badge(context, label, col, bg, sizeSp = 10.5f)
            t.fontFeatureSettings = "tnum"
            val tLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (idx > 0) tLp.leftMargin = UiTheme.dp(context, 6f)
            tagRow.addView(t, tLp)
        }
        body.addView(tagRow)

        outer.addView(body, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return outer
    }

    private fun showSortDialog(palette: Palette) {
        val options = BossSort.entries
        val labels = options.map { it.label }.toTypedArray()
        val currentIdx = options.indexOf(filter.sort).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("Sort Bosses By")
            .setSingleChoiceItems(labels, currentIdx) { dlg, which ->
                updateFilter(filter.copy(sort = options[which]), palette)
                dlg.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFilterDialog(palette: Palette) {
        var draft = filter
        val allEvals = controller.evaluations()

        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(UiTheme.dp(context, 16f), UiTheme.dp(context, 16f), UiTheme.dp(context, 16f), UiTheme.dp(context, 12f))
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            UiTheme.label(context, "Filter & Sort Bosses", 18f, palette.textPrimary, bold = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val clearAllBtn = UiTheme.label(context, "Clear All", 12.5f, palette.bad, bold = true).apply {
            setPadding(UiTheme.dp(context, 8f), UiTheme.dp(context, 4f), UiTheme.dp(context, 4f), UiTheme.dp(context, 4f))
        }
        titleRow.addView(clearAllBtn)
        wrap.addView(titleRow)

        val sv = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 10f))
        }
        sv.addView(body)
        wrap.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(context, 430f)))

        var dlg: AlertDialog? = null
        val applyBtn = UiTheme.pillButton(context, "Show Bosses", palette, primary = true) {
            updateFilter(draft, palette)
            dlg?.dismiss()
        }
        wrap.addView(applyBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiTheme.dp(context, 8f)
        })

        fun addSection(title: String, items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
            body.addView(UiTheme.label(context, title, 10.5f, palette.textMuted, bold = true).apply {
                setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 6f))
            })
            // Wrap chips into clean 3-column rows so nothing clips on narrow phones
            val rows = items.chunked(3)
            rows.forEachIndexed { rIdx, chunk ->
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                chunk.forEachIndexed { cIdx, (label, selected) ->
                    val globalIdx = rIdx * 3 + cIdx
                    val c = UiTheme.chip(context, label, selected, palette, sizeSp = 11.5f, padH = 6f, padV = 7f) {
                        onPick(globalIdx)
                    }
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    if (cIdx > 0) lp.leftMargin = UiTheme.dp(context, 6f)
                    row.addView(c, lp)
                }
                // Pad incomplete row for uniform width
                repeat(3 - chunk.size) {
                    row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply {
                        leftMargin = UiTheme.dp(context, 6f)
                    })
                }
                val rLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                if (rIdx > 0) rLp.topMargin = UiTheme.dp(context, 6f)
                body.addView(row, rLp)
            }
        }

        fun rebuildBody() {
            body.removeAllViews()
            val matchCount = BossFilterEngine.apply(allEvals, draft, controller.obtainedPets).size
            applyBtn.text = "Show $matchCount Boss${if (matchCount == 1) "" else "es"}"

            addSection("SORT BY", BossSort.entries.map { it.shortLabel to (draft.sort == it) }) { idx ->
                draft = draft.copy(sort = BossSort.entries[idx])
                rebuildBody()
            }

            addSection("READINESS", ReadinessStatus.entries.map { it.label to (it in draft.statuses) }) { idx ->
                draft = draft.copy(statuses = toggleSet(draft.statuses, ReadinessStatus.entries[idx]))
                rebuildBody()
            }

            addSection("PROGRESSION TIER", ProgressionTier.entries.map { it.shortLabel to (it in draft.tiers) }) { idx ->
                draft = draft.copy(tiers = toggleSet(draft.tiers, ProgressionTier.entries[idx]))
                rebuildBody()
            }

            addSection("CATEGORY", BossFilterEngine.CATEGORIES.map { it to (it in draft.categories) }) { idx ->
                draft = draft.copy(categories = toggleSet(draft.categories, BossFilterEngine.CATEGORIES[idx]))
                rebuildBody()
            }

            addSection("COMBAT STYLE / WEAKNESS", BossFilterEngine.STYLE_FILTERS.map { it to (it in draft.styles) }) { idx ->
                draft = draft.copy(styles = toggleSet(draft.styles, BossFilterEngine.STYLE_FILTERS[idx]))
                rebuildBody()
            }

            addSection("MINIMUM PROFIT (GP/HR)", MinProfit.entries.map { it.label to (draft.minProfit == it) }) { idx ->
                draft = draft.copy(minProfit = MinProfit.entries[idx])
                rebuildBody()
            }

            addSection("MEMBERSHIP", AccessFilter.entries.map { it.label to (draft.access == it) }) { idx ->
                draft = draft.copy(access = AccessFilter.entries[idx])
                rebuildBody()
            }

            val reqFlags = listOf(
                "Soloable" to draft.soloOnly,
                "Group Rec" to draft.groupOnly,
                "Slayer Task" to draft.slayerTaskOnly,
                "No Quest Req" to draft.noQuestOnly,
                "0 KC Only" to draft.unkilledOnly,
                "Killed (>0)" to draft.killedOnly,
                "Missing Pet" to draft.missingPetOnly
            )
            addSection("MODE, REQUIREMENTS & COLLECTION", reqFlags) { idx ->
                draft = when (idx) {
                    0 -> draft.copy(soloOnly = !draft.soloOnly, groupOnly = false)
                    1 -> draft.copy(groupOnly = !draft.groupOnly, soloOnly = false)
                    2 -> draft.copy(slayerTaskOnly = !draft.slayerTaskOnly)
                    3 -> draft.copy(noQuestOnly = !draft.noQuestOnly)
                    4 -> draft.copy(unkilledOnly = !draft.unkilledOnly, killedOnly = false)
                    5 -> draft.copy(killedOnly = !draft.killedOnly, unkilledOnly = false)
                    else -> draft.copy(missingPetOnly = !draft.missingPetOnly)
                }
                rebuildBody()
            }
        }

        clearAllBtn.setOnClickListener {
            draft = BossFilterState(query = draft.query)
            rebuildBody()
        }
        rebuildBody()

        dlg = AlertDialog.Builder(context)
            .setView(wrap)
            .setNegativeButton("Cancel", null)
            .create()
        dlg.show()
    }

    private fun <T> toggleSet(set: Set<T>, item: T): Set<T> =
        if (item in set) set - item else set + item
}
