package com.smolkat.bossdex.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.smolkat.bossdex.data.AccentPalette
import com.smolkat.bossdex.data.ThemeMode

data class Palette(
    val isLight: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val accentSoft: Int,
    val onAccent: Int,
    val good: Int,
    val warn: Int,
    val bad: Int,
    val info: Int
)

object UiTheme {

    fun resolve(context: Context, mode: ThemeMode, accent: AccentPalette): Palette {
        val sysDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val useLight = when (mode) {
            ThemeMode.LIGHT -> true
            ThemeMode.DARK, ThemeMode.AMOLED -> false
            ThemeMode.SYSTEM -> !sysDark
        }
        val acc = accent.hex.toInt()
        val accSoft = Color.argb(38, Color.red(acc), Color.green(acc), Color.blue(acc))
        val onAcc = if (luminance(acc) > 0.55) 0xFF101218.toInt() else Color.WHITE

        return if (useLight) {
            Palette(
                isLight = true,
                bg = 0xFFF4F5F8.toInt(),
                surface = 0xFFFFFFFF.toInt(),
                surfaceAlt = 0xFFECEFF4.toInt(),
                border = 0xFFD9DEE8.toInt(),
                textPrimary = 0xFF141824.toInt(),
                textSecondary = 0xFF475066.toInt(),
                textMuted = 0xFF737E96.toInt(),
                accent = if (accent == AccentPalette.GOLD) 0xFFC7860C.toInt() else acc,
                accentSoft = Color.argb(32, Color.red(acc), Color.green(acc), Color.blue(acc)),
                onAccent = if (accent == AccentPalette.GOLD) Color.WHITE else onAcc,
                good = 0xFF139B68.toInt(),
                warn = 0xFFCF7610.toInt(),
                bad = 0xFFD13C3C.toInt(),
                info = 0xFF2B6FD6.toInt()
            )
        } else {
            val isAmoled = mode == ThemeMode.AMOLED
            Palette(
                isLight = false,
                bg = if (isAmoled) 0xFF000000.toInt() else 0xFF0E1016.toInt(),
                surface = if (isAmoled) 0xFF0D0F14.toInt() else 0xFF161923.toInt(),
                surfaceAlt = if (isAmoled) 0xFF151822.toInt() else 0xFF1F2331.toInt(),
                border = if (isAmoled) 0xFF232735.toInt() else 0xFF2A3042.toInt(),
                textPrimary = 0xFFF2F4F8.toInt(),
                textSecondary = 0xFFB0B8CC.toInt(),
                textMuted = 0xFF76809A.toInt(),
                accent = acc,
                accentSoft = accSoft,
                onAccent = onAcc,
                good = 0xFF34D399.toInt(),
                warn = 0xFFFB923C.toInt(),
                bad = 0xFFF87171.toInt(),
                info = 0xFF60A5FA.toInt()
            )
        }
    }

    private fun luminance(color: Int): Double {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        ).toInt()

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun roundedBg(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
            if (strokePx > 0 && strokeColor != 0) {
                setStroke(strokePx, strokeColor)
            }
        }

    fun rippleBg(
        fillColor: Int,
        rippleColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokePx: Int = 0
    ): RippleDrawable {
        val content = roundedBg(fillColor, radiusPx, strokeColor, strokePx)
        val mask = roundedBg(Color.WHITE, radiusPx)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun label(
        context: Context,
        text: String,
        sizeSp: Float = 14f,
        color: Int,
        bold: Boolean = false,
        tabular: Boolean = false,
        maxLines: Int = 0
    ): TextView = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (tabular) fontFeatureSettings = "tnum"
        if (maxLines > 0) {
            this.maxLines = maxLines
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    fun badge(
        context: Context,
        text: String,
        fg: Int,
        bg: Int,
        sizeSp: Float = 11f
    ): TextView = label(context, text, sizeSp, fg, bold = true, maxLines = 1).apply {
        background = roundedBg(bg, dp(context, 7f).toFloat())
        setPadding(dp(context, 8f), dp(context, 3f), dp(context, 8f), dp(context, 3f))
        gravity = Gravity.CENTER
    }

    fun chip(
        context: Context,
        text: String,
        selected: Boolean,
        palette: Palette,
        sizeSp: Float = 12f,
        padH: Float = 12f,
        padV: Float = 6f,
        onClick: () -> Unit
    ): TextView = label(
        context,
        text,
        sizeSp = sizeSp,
        color = if (selected) palette.onAccent else palette.textSecondary,
        bold = selected,
        maxLines = 1
    ).apply {
        gravity = Gravity.CENTER
        background = rippleBg(
            fillColor = if (selected) palette.accent else palette.surfaceAlt,
            rippleColor = withAlpha(palette.accent, 60),
            radiusPx = dp(context, 18f).toFloat(),
            strokeColor = if (selected) 0 else palette.border,
            strokePx = if (selected) 0 else dp(context, 1f).coerceAtLeast(1)
        )
        setPadding(dp(context, padH), dp(context, padV), dp(context, padH), dp(context, padV))
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    fun pillButton(
        context: Context,
        text: String,
        palette: Palette,
        primary: Boolean = true,
        onClick: () -> Unit
    ): TextView = label(
        context,
        text,
        sizeSp = 13f,
        color = if (primary) palette.onAccent else palette.textPrimary,
        bold = true,
        maxLines = 1
    ).apply {
        gravity = Gravity.CENTER
        background = rippleBg(
            fillColor = if (primary) palette.accent else palette.surfaceAlt,
            rippleColor = withAlpha(if (primary) Color.WHITE else palette.accent, 64),
            radiusPx = dp(context, 22f).toFloat(),
            strokeColor = if (primary) 0 else palette.border,
            strokePx = if (primary) 0 else dp(context, 1f).coerceAtLeast(1)
        )
        setPadding(dp(context, 16f), dp(context, 10f), dp(context, 16f), dp(context, 10f))
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    fun card(context: Context, palette: Palette, padDp: Float = 14f): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                color = palette.surface,
                radiusPx = dp(context, 16f).toFloat(),
                strokeColor = palette.border,
                strokePx = dp(context, 1f).coerceAtLeast(1)
            )
            val p = dp(context, padDp)
            setPadding(p, p, p, p)
        }

    fun divider(context: Context, palette: Palette): View = View(context).apply {
        setBackgroundColor(palette.border)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 1f).coerceAtLeast(1)
        )
    }

    fun attachPressScale(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }
            false
        }
    }
}
