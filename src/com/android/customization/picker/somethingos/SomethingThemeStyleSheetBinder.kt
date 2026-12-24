/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.customization.picker.somethingos.SomethingThemeStyleViewModel.Style
import com.android.themepicker.R
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Binds the Theme & Style sheet (somethingos_floating_sheet_theme_style.xml) and its entry to
 * [SomethingThemeStyleViewModel]. Plain views: three style buttons, a dark theme switch and a row
 * of icon pack chips.
 */
object SomethingThemeStyleSheetBinder {

    fun bindSheet(view: View, viewModel: SomethingThemeStyleViewModel, lifecycleOwner: LifecycleOwner) {
        val context = view.context
        val styleRow: LinearLayout = view.requireViewById(R.id.somethingos_style_options)
        val description: TextView = view.requireViewById(R.id.somethingos_style_description)
        val darkRow: View = view.requireViewById(R.id.somethingos_dark_theme)
        val darkSwitch: Switch = view.requireViewById(R.id.somethingos_dark_theme_switch)
        val packRow: LinearLayout = view.requireViewById(R.id.somethingos_icon_packs)

        val styleButtons =
            Style.entries.associateWith { style ->
                chip(context, context.getString(label(style))).also { button ->
                    button.setOnClickListener { viewModel.pickStyle(style) }
                    styleRow.addView(
                        button,
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = if (style == Style.entries.last()) 0 else dp(context, 8)
                        },
                    )
                }
            }
        darkRow.setOnClickListener { viewModel.pickDark(!darkSwitch.isChecked) }

        lifecycleOwner.lifecycleScope.launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.style.collect { picked ->
                        styleButtons.forEach { (style, button) -> select(button, style == picked) }
                        description.setText(summary(picked))
                    }
                }
                launch { viewModel.dark.collect { darkSwitch.isChecked = it } }
                launch {
                    combine(viewModel.iconPacks, viewModel.pack) { packs, picked -> packs to picked }
                        .collect { (packs, picked) ->
                            packRow.removeAllViews()
                            val none = context.getString(R.string.somethingos_theme_style_icon_pack_none)
                            val choices =
                                listOf(SomethingThemeStyleViewModel.IconPack("", none)) + packs
                            for (pack in choices) {
                                val chip = chip(context, pack.label)
                                select(chip, pack.packageName == picked)
                                chip.setOnClickListener { viewModel.pickPack(pack.packageName) }
                                packRow.addView(
                                    chip,
                                    LinearLayout.LayoutParams(
                                            LinearLayout.LayoutParams.WRAP_CONTENT,
                                            LinearLayout.LayoutParams.WRAP_CONTENT,
                                        )
                                        .apply { marginEnd = dp(context, 8) },
                                )
                            }
                        }
                }
            }
        }
    }

    /** The entry's second line (style · icon pack) and the Colours entry, shown for Dynamic. */
    fun bindEntry(
        entry: View,
        colorsEntry: View?,
        viewModel: SomethingThemeStyleViewModel,
        lifecycleOwner: LifecycleOwner,
    ) {
        val context = entry.context
        val descriptionView: TextView = entry.requireViewById(R.id.option_entry_description)
        lifecycleOwner.lifecycleScope.launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.appliedStyle, viewModel.appliedPack) { style, pack -> style to pack }
                    .collect { (style, pack) ->
                        val packLabel =
                            if (pack.isEmpty()) {
                                context.getString(R.string.somethingos_theme_style_icon_pack_none)
                            } else {
                                try {
                                    val pm = context.packageManager
                                    pm.getApplicationInfo(pack, 0).loadLabel(pm)
                                } catch (e: Exception) {
                                    context.getString(R.string.somethingos_theme_style_icon_pack_none)
                                }
                            }
                        descriptionView.text =
                            context.getString(
                                R.string.somethingos_theme_style_description,
                                context.getString(label(style)),
                                packLabel,
                            )
                        // Classic and Translucent keep the system in fixed greys, so Android's
                        // colour options would do nothing
                        colorsEntry?.visibility = if (style == Style.DYNAMIC) View.VISIBLE else View.GONE
                    }
            }
        }
    }

    private fun label(style: Style) =
        when (style) {
            Style.CLASSIC -> R.string.somethingos_theme_style_classic
            Style.TRANSLUCENT -> R.string.somethingos_theme_style_translucent
            Style.DYNAMIC -> R.string.somethingos_theme_style_dynamic
        }

    private fun summary(style: Style) =
        when (style) {
            Style.CLASSIC -> R.string.somethingos_theme_style_classic_summary
            Style.TRANSLUCENT -> R.string.somethingos_theme_style_translucent_summary
            Style.DYNAMIC -> R.string.somethingos_theme_style_dynamic_summary
        }

    private fun chip(context: Context, text: CharSequence): TextView =
        TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            minHeight = dp(context, 40)
            setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 1
            isClickable = true
            isFocusable = true
        }

    /** Filled with the accent colour when picked, outlined otherwise. */
    private fun select(chip: TextView, selected: Boolean) {
        val context = chip.context
        val accent = attrColor(context, android.R.attr.colorAccent)
        val outline = attrColor(context, android.R.attr.textColorSecondary)
        chip.background =
            GradientDrawable().apply {
                cornerRadius = dp(context, 20).toFloat()
                if (selected) {
                    setColor(accent)
                } else {
                    setColor(0)
                    setStroke(dp(context, 1), ColorStateList.valueOf(outline))
                }
            }
        chip.setTextColor(
            if (selected) attrColor(context, android.R.attr.textColorPrimaryInverse)
            else attrColor(context, android.R.attr.textColorPrimary)
        )
        chip.isSelected = selected
    }

    private fun attrColor(context: Context, attr: Int): Int {
        val a = context.obtainStyledAttributes(intArrayOf(attr))
        val color = a.getColor(0, 0)
        a.recycle()
        return color
    }

    private fun dp(context: Context, value: Int) =
        TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                context.resources.displayMetrics,
            )
            .toInt()
}
