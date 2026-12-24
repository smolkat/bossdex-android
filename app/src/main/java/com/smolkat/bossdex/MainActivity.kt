package com.smolkat.bossdex

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.smolkat.bossdex.data.AppController
import com.smolkat.bossdex.ui.BossDetailScreen
import com.smolkat.bossdex.ui.BossesScreen
import com.smolkat.bossdex.ui.LoadoutScreen
import com.smolkat.bossdex.ui.Palette
import com.smolkat.bossdex.ui.ProfileScreen
import com.smolkat.bossdex.ui.ProgressScreen
import com.smolkat.bossdex.ui.UiTheme

class MainActivity : Activity(), AppController.Listener {

    private enum class Tab(val label: String, val iconRes: Int) {
        BOSSES("Bosses", R.drawable.ic_nav_bosses),
        PROGRESS("Progress", R.drawable.ic_nav_progress),
        LOADOUT("GearDex", R.drawable.ic_nav_loadout),
        PROFILE("Profile", R.drawable.ic_nav_profile)
    }

    private lateinit var controller: AppController
    private lateinit var rootFrame: FrameLayout
    private lateinit var mainColumn: LinearLayout
    private lateinit var screenContainer: FrameLayout
    private lateinit var navDivider: View
    private lateinit var bottomNav: LinearLayout

    private lateinit var bossesScreen: BossesScreen
    private lateinit var progressScreen: ProgressScreen
    private lateinit var loadoutScreen: LoadoutScreen
    private lateinit var profileScreen: ProfileScreen
    private lateinit var detailScreen: BossDetailScreen

    private var activeTab = Tab.BOSSES
    private var showingDetail = false
    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = AppController(applicationContext)
        palette = UiTheme.resolve(this, controller.themeMode, controller.accent)

        rootFrame = FrameLayout(this)
        mainColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        screenContainer = FrameLayout(this)
        navDivider = UiTheme.divider(this, palette)
        bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(UiTheme.dp(this@MainActivity, 6f), UiTheme.dp(this@MainActivity, 6f), UiTheme.dp(this@MainActivity, 6f), UiTheme.dp(this@MainActivity, 6f))
        }

        mainColumn.addView(screenContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        mainColumn.addView(navDivider)
        mainColumn.addView(bottomNav, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 64f)))

        rootFrame.addView(mainColumn, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Edge-to-edge WindowInsets handling (API 26–35 safe)
        rootFrame.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        bossesScreen = BossesScreen(
            this, controller,
            onOpenBoss = { openBossDetail(it) },
            onGoImport = { switchTab(Tab.PROFILE) }
        )
        progressScreen = ProgressScreen(
            this, controller,
            onOpenBoss = { openBossDetail(it) },
            onOpenLoadout = { openLoadoutForBoss(it) }
        )
        loadoutScreen = LoadoutScreen(
            this, controller,
            onOpenBoss = { openBossDetail(it) }
        )
        profileScreen = ProfileScreen(this, controller)
        detailScreen = BossDetailScreen(
            this, controller,
            onBack = { closeBossDetail() },
            onOpenLoadout = { openLoadoutForBoss(it) }
        )

        setContentView(rootFrame)
        applySystemBars(palette)
        buildBottomNav()
        switchTab(Tab.BOSSES, force = true)

        controller.addListener(this)
        controller.initialize()
    }

    override fun onDestroy() {
        controller.removeListener(this)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (showingDetail) {
            closeBossDetail()
        } else if (activeTab != Tab.BOSSES) {
            switchTab(Tab.BOSSES)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onStateChanged() {
        val nextPalette = UiTheme.resolve(this, controller.themeMode, controller.accent)
        val themeChanged = nextPalette.bg != palette.bg || nextPalette.accent != palette.accent
        palette = nextPalette
        if (themeChanged) {
            applySystemBars(palette)
            buildBottomNav()
        }
        if (showingDetail) {
            detailScreen.render(palette)
        } else {
            renderActiveTab(force = themeChanged)
        }
    }

    override fun onToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun applySystemBars(p: Palette) {
        rootFrame.setBackgroundColor(p.bg)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = p.surface
        navDivider.setBackgroundColor(p.border)
        bottomNav.setBackgroundColor(p.surface)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val valFlags = if (p.isLight) mask else 0
            window.insetsController?.setSystemBarsAppearance(valFlags, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            flags = if (p.isLight) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun buildBottomNav() {
        bottomNav.removeAllViews()
        for (tab in Tab.entries) {
            val selected = !showingDetail && activeTab == tab
            val col = if (selected) palette.accent else palette.textMuted
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = UiTheme.rippleBg(
                    if (selected) palette.accentSoft else Color.TRANSPARENT,
                    UiTheme.withAlpha(palette.accent, 40),
                    UiTheme.dp(this@MainActivity, 14f).toFloat()
                )
                setPadding(0, UiTheme.dp(this@MainActivity, 6f), 0, UiTheme.dp(this@MainActivity, 6f))
                setOnClickListener { switchTab(tab) }
            }
            val icon = ImageView(this).apply {
                setImageResource(tab.iconRes)
                setColorFilter(col)
            }
            item.addView(icon, LinearLayout.LayoutParams(UiTheme.dp(this, 22f), UiTheme.dp(this, 22f)))
            val lbl: TextView = UiTheme.label(this, tab.label, 10.5f, col, bold = selected, maxLines = 1)
            lbl.setPadding(0, UiTheme.dp(this, 3f), 0, 0)
            item.addView(lbl)
            bottomNav.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun switchTab(tab: Tab, force: Boolean = false) {
        showingDetail = false
        activeTab = tab
        screenContainer.removeAllViews()
        val view: View = when (tab) {
            Tab.BOSSES -> bossesScreen.root
            Tab.PROGRESS -> progressScreen.root
            Tab.LOADOUT -> loadoutScreen.root
            Tab.PROFILE -> profileScreen.root
        }
        screenContainer.addView(view)
        buildBottomNav()
        renderActiveTab(force = force)
    }

    private fun renderActiveTab(force: Boolean = false) {
        when (activeTab) {
            Tab.BOSSES -> bossesScreen.render(palette, force = force)
            Tab.PROGRESS -> progressScreen.render(palette, force = force)
            Tab.LOADOUT -> loadoutScreen.render(palette, force = force)
            Tab.PROFILE -> profileScreen.render(palette, force = force)
        }
    }

    private fun openBossDetail(bossId: String) {
        showingDetail = true
        screenContainer.removeAllViews()
        screenContainer.addView(detailScreen.root)
        detailScreen.show(bossId, palette)
        buildBottomNav()
    }

    private fun closeBossDetail() {
        switchTab(activeTab, force = false)
    }

    private fun openLoadoutForBoss(bossId: String) {
        controller.selectBossForLoadout(bossId, 0)
        switchTab(Tab.LOADOUT, force = true)
    }
}
