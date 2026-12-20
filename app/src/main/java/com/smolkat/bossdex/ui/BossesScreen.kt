package com.smolkat.bossdex.ui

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
import com.smolkat.bossdex.core.BossEvaluation
import com.smolkat.bossdex.core.CombatCalc
import com.smolkat.bossdex.core.ReadinessStatus
import com.smolkat.bossdex.data.AppController

class BossesScreen(
    private val context: Context,
    private val controller: AppController,
    private val onOpenBoss: (String) -> Unit,
    private val onGoImport: () -> Unit
) {
    private enum class Filter(val label: String) {
        ALL("All"), PROFIT("Top GP/hr"), READY("Ready"), DOABLE("Doable"),
        LOCKED("Locked"), SLAYER("Slayer"), SOLO("Solo"), RAIDS("Raids"), WILDY("Wildy")
    }

    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private var activeFilter = Filter.ALL
    private var query = ""
    private var lastSignature = ""

    private lateinit var headerContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var chipRow: LinearLayout
    private lateinit var listContainer: LinearLayout
    private lateinit var countLabel: TextView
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
            append(activeFilter.name).append('|')
            append(query).append('|')
            append(palette.bg).append('|').append(palette.accent)
        }
        if (!force && sig == lastSignature) return
        lastSignature = sig

        if (root.childCount == 0 || force) {
            buildScaffold(palette)
        }
        renderHeader(palette)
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

        val searchWrap = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.roundedBg(
                palette.surface,
                UiTheme.dp(context, 14f).toFloat(),
                palette.border,
                UiTheme.dp(context, 1f).coerceAtLeast(1)
            )
            setPadding(UiTheme.dp(context, 14f), UiTheme.dp(context, 2f), UiTheme.dp(context, 12f), UiTheme.dp(context, 2f))
        }
        searchInput = EditText(context).apply {
            hint = "Search 70 bosses, quests, weaknesses..."
            setText(query)
            setSelection(query.length)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            textSize = 14f
            isSingleLine = true
            background = null
            setPadding(0, UiTheme.dp(context, 10f), 0, UiTheme.dp(context, 10f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val next = s?.toString()?.trim() ?: ""
                    if (next != query) {
                        query = next
                        renderList(palette)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchWrap.addView(searchInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val lpSearch = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(UiTheme.dp(context, 16f), 0, UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
        }
        root.addView(searchWrap, lpSearch)

        val hScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(UiTheme.dp(context, 16f), 0, UiTheme.dp(context, 16f), UiTheme.dp(context, 8f))
            clipToPadding = false
        }
        chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        hScroll.addView(chipRow)
        root.addView(hScroll)

        countLabel = UiTheme.label(context, "", 12f, palette.textMuted, tabular = true).apply {
            setPadding(UiTheme.dp(context, 18f), 0, UiTheme.dp(context, 18f), UiTheme.dp(context, 6f))
        }
        root.addView(countLabel)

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
            "All 70 OSRS bosses • Wiki powered"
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

    private fun renderChips(palette: Palette) {
        chipRow.removeAllViews()
        Filter.entries.forEachIndexed { idx, f ->
            val chip = UiTheme.chip(context, f.label, f == activeFilter, palette, sizeSp = 12f, padH = 12f, padV = 6f) {
                activeFilter = f
                renderChips(palette)
                renderList(palette)
                scrollView?.scrollTo(0, 0)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (idx > 0) lp.leftMargin = UiTheme.dp(context, 7f)
            chipRow.addView(chip, lp)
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

        val q = query.lowercase()
        val baseFiltered = controller.evaluations().filter { ev ->
            val b = ev.boss
            val passFilter = when (activeFilter) {
                Filter.ALL -> true
                Filter.PROFIT -> b.gpPerHour > 0L
                Filter.READY -> ev.status == ReadinessStatus.READY
                Filter.DOABLE -> ev.status == ReadinessStatus.DOABLE || ev.status == ReadinessStatus.STRETCH
                Filter.LOCKED -> ev.status == ReadinessStatus.LOCKED
                Filter.SLAYER -> b.category == "Slayer" || b.slayerReq > 0
                Filter.SOLO -> b.soloable
                Filter.RAIDS -> b.category == "Raid"
                Filter.WILDY -> b.category == "Wilderness"
            }
            val passQuery = q.isEmpty() ||
                b.name.lowercase().contains(q) ||
                b.category.lowercase().contains(q) ||
                b.location.lowercase().contains(q) ||
                b.weaknesses.any { it.lowercase().contains(q) } ||
                b.quests.any { it.lowercase().contains(q) } ||
                b.attributes.any { it.lowercase().contains(q) } ||
                (b.pet?.name?.lowercase()?.contains(q) == true) ||
                b.drops.any { it.name.lowercase().contains(q) }
            passFilter && passQuery
        }
        val filtered = if (activeFilter == Filter.PROFIT) {
            baseFiltered.sortedByDescending { it.boss.gpPerHour }
        } else {
            baseFiltered
        }

        val modeHint = when {
            activeFilter == Filter.PROFIT -> "sorted by Wiki GP/hr"
            controller.profile.isImported -> "ranked for your stats"
            else -> "progression order"
        }
        countLabel.text = "${filtered.size} bosses • $modeHint"

        if (filtered.isEmpty()) {
            val empty = UiTheme.card(context, palette)
            empty.addView(UiTheme.label(context, "No matching bosses", 15f, palette.textPrimary, bold = true))
            empty.addView(UiTheme.label(context, "Try clearing search or picking another filter.", 13f, palette.textMuted))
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

        // Left tier indicator strip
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

        // Row 1: Name + Status Badge
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            UiTheme.label(context, b.name, 16f, palette.textPrimary, bold = true, maxLines = 1),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val badgeText = if (controller.profile.isImported) "${ev.status.label} ${ev.score}%" else b.tier.shortLabel
        val badge = UiTheme.badge(
            context,
            badgeText,
            if (controller.profile.isImported) statusColor else tierColor,
            UiTheme.withAlpha(if (controller.profile.isImported) statusColor else tierColor, 34)
        )
        badge.fontFeatureSettings = "tnum"
        topRow.addView(badge)
        body.addView(topRow)

        // Row 2: Subtitle (category + location + KC)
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

        // Row 4: Compact tags (GP/hr, slayer, quest, weakness)
        val tagRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(context, 8f), 0, 0)
        }
        val tags = mutableListOf<Pair<String, Int>>()
        if (b.gpPerHour > 0L) tags.add("${CombatCalc.formatGp(b.gpPerHour).replace(" gp", "")}/hr" to palette.good)
        if (b.slayerReq > 0) tags.add("Slayer ${b.slayerReq}" to palette.warn)
        if (b.quests.isNotEmpty()) {
            val done = ev.questChecks.all { it.completed }
            tags.add((if (done) "✓ " else "Q: ") + b.quests.first().take(16) to if (done) palette.good else palette.info)
        }
        b.weaknesses.take(2).forEach { w ->
            tags.add(w to palette.textSecondary)
        }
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
}
