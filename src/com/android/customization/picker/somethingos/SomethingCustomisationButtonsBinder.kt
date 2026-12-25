/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.themepicker.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * The round buttons under Wallpaper & style's preview, as on NothingOS: a circle with an icon and
 * a label under it. Each button opens a page (a sheet of the picker, via its click flow, which is
 * only set while no sheet is open) or another screen.
 */
object SomethingCustomisationButtonsBinder {

    /** A button: icon, label and either a click flow from the picker or a plain action. */
    class Button(
        val icon: Int,
        val label: Int,
        val clicks: Flow<(() -> Unit)?>? = null,
        val action: (() -> Unit)? = null,
    )

    /**
     * Fills [entry] with [buttons]. [page] is which preview the buttons belong to (0: lock screen,
     * 1: home screen), shown by the two page dots under them, as on NothingOS.
     */
    fun bind(entry: View, buttons: List<Button>, lifecycleOwner: LifecycleOwner, page: Int) {
        val row: LinearLayout = entry.requireViewById(R.id.somethingos_buttons)
        row.removeAllViews()
        // No card behind the buttons (the page gives every entry one): they sit on the page.
        // The card is kept but made invisible, as the picker tints every entry's background
        // (removing it crashes the picker); mutate() so other entries' cards stay visible.
        entry.background?.mutate()?.alpha = 0
        bindDots(entry.requireViewById(R.id.somethingos_page_dots), page)
        for (button in buttons) {
            val view = buttonView(row.context, button)
            row.addView(view, LinearLayout.LayoutParams(dp(row.context, 96), LinearLayout.LayoutParams.WRAP_CONTENT))
            button.action?.let { action -> view.setOnClickListener { action() } }
            button.clicks?.let { clicks ->
                lifecycleOwner.lifecycleScope.launch {
                    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        clicks.collect { onClick ->
                            view.setOnClickListener(if (onClick == null) null else View.OnClickListener { onClick() })
                        }
                    }
                }
            }
        }
    }

    private fun bindDots(dots: LinearLayout, page: Int) {
        dots.removeAllViews()
        val context = dots.context
        val colour = attrColor(context, android.R.attr.textColorPrimary)
        for (i in 0 until PAGES) {
            dots.addView(
                View(context).apply {
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(colour)
                        }
                    alpha = if (i == page) 1f else 0.3f
                },
                LinearLayout.LayoutParams(dp(context, 6), dp(context, 6)).apply {
                    marginStart = dp(context, 3)
                    marginEnd = dp(context, 3)
                },
            )
        }
    }

    /** The lock screen and home screen previews. */
    private const val PAGES = 2

    private fun buttonView(context: Context, button: Button): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            val circle =
                FrameLayout(context).apply {
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(attrColor(context, android.R.attr.colorBackgroundFloating))
                        }
                    addView(
                        ImageView(context).apply { setImageResource(button.icon) },
                        FrameLayout.LayoutParams(dp(context, 24), dp(context, 24), Gravity.CENTER),
                    )
                }
            addView(circle, LinearLayout.LayoutParams(dp(context, 56), dp(context, 56)))
            addView(
                TextView(context).apply {
                    setText(button.label)
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(attrColor(context, android.R.attr.textColorPrimary))
                    maxLines = 1
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(context, 8) },
            )
        }

    /** Opens SystemUI's lock screen editor (exported to privileged apps for this button). */
    fun openLockscreenEditor(context: Context) {
        try {
            context.startActivity(
                Intent()
                    .setComponent(
                        ComponentName(
                            "com.android.systemui",
                            "com.android.systemui.somethingos.SomethingLockscreenEditorActivity",
                        )
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            Log.w("SomethingButtons", "No lock screen editor", e)
        } catch (e: SecurityException) {
            Log.w("SomethingButtons", "Not allowed to open the lock screen editor", e)
        }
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
}
