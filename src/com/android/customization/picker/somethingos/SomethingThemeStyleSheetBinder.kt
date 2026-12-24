/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.customization.picker.somethingos.SomethingThemeStyleViewModel.Style
import com.android.themepicker.R
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Binds the Theme & Style page (somethingos_floating_sheet_theme_style.xml) to
 * [SomethingThemeStyleViewModel], laid out as on NothingOS: a Translucent / Classic / Dynamic
 * switch, then one card with
 * - Translucent: Dark theme, Colour (the wallpaper's colours), Icon Pack, Apply icons to Home
 *   screen only;
 * - Classic: Dark theme, Apply icons to Home screen only;
 * - Dynamic: Dark theme, a row of palettes, Icon Pack, Apply icons to Home screen only.
 */
object SomethingThemeStyleSheetBinder {

    private data class State(
        val style: Style,
        val dark: Boolean,
        val pack: String,
        val homeOnly: Boolean,
        val translucent: Int?,
        val wallpaper: List<Int>,
        val palette: Int?,
        val packs: List<SomethingThemeStyleViewModel.IconPack>,
    )

    fun bindSheet(view: View, viewModel: SomethingThemeStyleViewModel, lifecycleOwner: LifecycleOwner) {
        val context = view.context
        val switchRow: LinearLayout = view.requireViewById(R.id.somethingos_style_options)
        val rows: LinearLayout = view.requireViewById(R.id.somethingos_theme_rows)
        switchRow.background = rounded(context, surface(context), 24)
        rows.background = rounded(context, surface(context), 20)

        val segments =
            Style.entries.associateWith { style ->
                TextView(context).apply {
                    text = context.getString(label(style))
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    maxLines = 1
                    isClickable = true
                    setOnClickListener { viewModel.pickStyle(style) }
                    switchRow.addView(this, LinearLayout.LayoutParams(0, MATCH, 1f))
                }
            }

        lifecycleOwner.lifecycleScope.launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                        combine(viewModel.style, viewModel.dark, viewModel.pack, viewModel.homeOnly) {
                            style,
                            dark,
                            pack,
                            homeOnly ->
                            listOf(style, dark, pack, homeOnly)
                        },
                        combine(
                            viewModel.translucentColour,
                            viewModel.wallpaperColours,
                            viewModel.paletteSeed,
                            viewModel.iconPacks,
                        ) { translucent, wallpaper, palette, packs ->
                            listOf(translucent, wallpaper, palette, packs)
                        },
                    ) { a, b ->
                        @Suppress("UNCHECKED_CAST")
                        State(
                            a[0] as Style,
                            a[1] as Boolean,
                            a[2] as String,
                            a[3] as Boolean,
                            b[0] as Int?,
                            b[1] as List<Int>,
                            b[2] as Int?,
                            b[3] as List<SomethingThemeStyleViewModel.IconPack>,
                        )
                    }
                    .collect { state ->
                        segments.forEach { (style, segment) -> selectSegment(segment, style == state.style) }
                        fillRows(rows, viewModel, state)
                    }
            }
        }
    }

    private fun fillRows(rows: LinearLayout, viewModel: SomethingThemeStyleViewModel, state: State) {
        val context = rows.context
        rows.removeAllViews()
        rows.addView(switchRow(context, context.getString(R.string.somethingos_theme_style_dark), state.dark) {
            viewModel.pickDark(it)
        })
        when (state.style) {
            Style.TRANSLUCENT -> {
                rows.addView(colourRow(context, viewModel, state))
                rows.addView(iconPackRow(context, viewModel, state))
            }
            Style.CLASSIC -> Unit
            Style.DYNAMIC -> {
                rows.addView(paletteRow(context, viewModel, state))
                rows.addView(iconPackRow(context, viewModel, state))
            }
        }
        rows.addView(
            switchRow(context, context.getString(R.string.somethingos_theme_style_home_only), state.homeOnly) {
                viewModel.pickHomeOnly(it)
            }
        )
    }

    // ---- Rows ----------------------------------------------------------------------------------

    private fun row(context: Context, title: CharSequence): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 48)
            setPadding(dp(context, 20), dp(context, 4), dp(context, 16), dp(context, 4))
            addView(
                TextView(context).apply {
                    text = title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(attrColor(context, android.R.attr.textColorPrimary))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f),
            )
        }

    private fun switchRow(context: Context, title: CharSequence, checked: Boolean, onChange: (Boolean) -> Unit): View =
        row(context, title).apply {
            val switch = Switch(context).apply {
                isChecked = checked
                isClickable = false
                isFocusable = false
            }
            addView(switch)
            isClickable = true
            setOnClickListener { onChange(!switch.isChecked) }
        }

    /** Translucent: the wallpaper's colours as dots in a small pill, one picked. */
    private fun colourRow(context: Context, viewModel: SomethingThemeStyleViewModel, state: State): View =
        row(context, context.getString(R.string.somethingos_theme_style_colour)).apply {
            val dots = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
                background = rounded(context, ColorUtils.blendARGB(surface(context), Color.BLACK, 0.4f), 18)
            }
            val picked = state.translucent ?: state.wallpaper.firstOrNull()
            for (colour in state.wallpaper) {
                dots.addView(
                    DotView(context, colour, colour == picked).apply {
                        setOnClickListener { viewModel.pickTranslucentColour(colour) }
                    },
                    LinearLayout.LayoutParams(dp(context, 32), dp(context, 28)),
                )
            }
            addView(dots)
        }

    /** Dynamic: palette circles across the card, one picked. */
    private fun paletteRow(context: Context, viewModel: SomethingThemeStyleViewModel, state: State): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 52)
            setPadding(dp(context, 12), dp(context, 4), dp(context, 12), dp(context, 4))
            viewModel.palettes().forEachIndexed { i, palette ->
                addView(
                    PaletteView(context, palette.seed, palette.seed == state.palette).apply {
                        contentDescription = context.getString(R.string.somethingos_theme_style_palette, i + 1)
                        setOnClickListener { viewModel.pickPalette(palette) }
                    },
                    LinearLayout.LayoutParams(0, dp(context, 40), 1f),
                )
            }
        }

    /** Icon Pack ›: the current pack; tap for the list. */
    private fun iconPackRow(context: Context, viewModel: SomethingThemeStyleViewModel, state: State): View =
        row(context, context.getString(R.string.somethingos_theme_style_icon_pack)).apply {
            val current =
                state.packs.firstOrNull { it.packageName == state.pack }?.label
                    ?: context.getString(R.string.somethingos_theme_style_icon_pack_none)
            addView(
                TextView(context).apply {
                    text = "$current  ›"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(attrColor(context, android.R.attr.textColorSecondary))
                }
            )
            isClickable = true
            setOnClickListener { showIconPacks(context, viewModel, state) }
        }

    /** As NothingOS's Icon Pack page: Default and the installed packs, and a store link. */
    private fun showIconPacks(context: Context, viewModel: SomethingThemeStyleViewModel, state: State) {
        val choices =
            listOf(
                SomethingThemeStyleViewModel.IconPack(
                    "",
                    context.getString(R.string.somethingos_theme_style_icon_pack_none),
                )
            ) + state.packs
        val checked = choices.indexOfFirst { it.packageName == state.pack }.coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle(R.string.somethingos_theme_style_icon_pack)
            .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), checked) { dialog, which ->
                viewModel.pickPack(choices[which].packageName)
                dialog.dismiss()
            }
            .setNeutralButton(R.string.somethingos_theme_style_icon_pack_get) { _, _ ->
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=icon%20pack"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (e: ActivityNotFoundException) {
                    // No app store installed
                }
            }
            .show()
    }

    // ---- Drawing ---------------------------------------------------------------------------------

    /** A colour dot, with a light ring when picked. */
    private class DotView(context: Context, private val colour: Int, private val picked: Boolean) :
        View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            val r = minOf(width, height) / 2f
            val cx = width / 2f
            val cy = height / 2f
            if (picked) {
                paint.color = Color.argb(60, 255, 255, 255)
                canvas.drawCircle(cx, cy, r, paint)
            }
            paint.color = colour
            canvas.drawCircle(cx, cy, r * 0.42f, paint)
        }
    }

    /** A palette circle: the seed with a lighter quarter, ringed when picked. */
    private class PaletteView(context: Context, private val seed: Int, private val picked: Boolean) :
        View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            val size = minOf(width, height).toFloat()
            val r = size / 2f * if (picked) 0.72f else 0.82f
            val cx = width / 2f
            val cy = height / 2f
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.blendARGB(seed, Color.BLACK, 0.25f)
            canvas.drawArc(oval, 90f, 180f, true, paint)
            paint.color = seed
            canvas.drawArc(oval, 270f, 90f, true, paint)
            paint.color = ColorUtils.blendARGB(seed, Color.WHITE, 0.55f)
            canvas.drawArc(oval, 0f, 90f, true, paint)
            if (picked) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = size * 0.06f
                paint.color = attrColor(context, android.R.attr.textColorPrimary)
                canvas.drawCircle(cx, cy, size / 2f * 0.92f, paint)
            }
        }
    }

    private fun selectSegment(segment: TextView, selected: Boolean) {
        val context = segment.context
        segment.background =
            if (selected) rounded(context, ColorUtils.blendARGB(surface(context), Color.WHITE, 0.12f), 20)
            else null
        segment.setTextColor(
            attrColor(context, if (selected) android.R.attr.textColorPrimary else android.R.attr.textColorSecondary)
        )
    }

    private fun label(style: Style) =
        when (style) {
            Style.CLASSIC -> R.string.somethingos_theme_style_classic
            Style.TRANSLUCENT -> R.string.somethingos_theme_style_translucent
            Style.DYNAMIC -> R.string.somethingos_theme_style_dynamic
        }

    /** The card colour: the theme's floating background (dark grey in the dark theme). */
    private fun surface(context: Context) = attrColor(context, android.R.attr.colorBackgroundFloating)

    private fun rounded(context: Context, colour: Int, radiusDp: Int) =
        GradientDrawable().apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(colour)
        }

    private fun attrColor(context: Context, attr: Int): Int {
        val a = context.obtainStyledAttributes(intArrayOf(attr))
        val color = a.getColor(0, 0)
        a.recycle()
        return color
    }

    private fun dp(context: Context, value: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics)
            .toInt()

    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}
