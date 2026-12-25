/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.wallpaper.picker.common.icon.ui.viewbinder.IconViewBinder
import com.android.wallpaper.picker.common.icon.ui.viewmodel.Icon
import com.android.wallpaper.picker.option.ui.viewmodel.OptionItemViewModel2
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * The Shortcuts sheet's choices as NothingOS lists them: one row each, with the shortcut's icon,
 * its name and a radio button, instead of Android's two rows of round icons. The sheet's Left /
 * Right tabs pick the shortcut being changed, as before.
 */
object SomethingShortcutList {

    /**
     * Replaces Android's icon grid in [container] (its views are kept, the binder uses them, but
     * hidden, with the placeholder that sizes it) with the list, following [affordances] (the
     * choices for the shortcut being changed).
     */
    fun bind(
        container: ViewGroup,
        affordances: () -> Flow<List<OptionItemViewModel2<Icon>>>,
        lifecycleOwner: LifecycleOwner,
    ) {
        val context = container.context
        for (i in 0 until container.childCount) container.getChildAt(i).visibility = View.GONE
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        container.addView(
            // A few rows show; the rest scroll, so the preview keeps its room
            object : ScrollView(context) {
                    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                        super.onMeasure(
                            widthMeasureSpec,
                            View.MeasureSpec.makeMeasureSpec(
                                dp(context, MAX_HEIGHT_DP),
                                View.MeasureSpec.AT_MOST,
                            ),
                        )
                    }
                }
                .apply { addView(rows) },
            FrameLayout.LayoutParams(MATCH, WRAP),
        )

        var rowJobs: Job? = null
        lifecycleOwner.lifecycleScope.launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Read each time: the view model makes a new flow when its choices are reset
                affordances().collect { items ->
                    rowJobs?.cancel()
                    rows.removeAllViews()
                    rowJobs = launch {
                        items.forEachIndexed { i, item ->
                            if (i > 0) rows.addView(divider(context), LinearLayout.LayoutParams(MATCH, 1))
                            val radio = RadioView(context)
                            val row = row(context, item, radio)
                            rows.addView(row)
                            launch { item.isSelected.collect { radio.selected = it } }
                            launch {
                                item.onClicked.collect { onClick ->
                                    row.setOnClickListener(
                                        if (onClick == null) null else View.OnClickListener { onClick() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun row(context: Context, item: OptionItemViewModel2<Icon>, radio: RadioView): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), dp(context, 8))
            isClickable = true
            alpha = if (item.isEnabled) 1f else 0.4f
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            foreground = context.getDrawable(outValue.resourceId)
            addView(
                ImageView(context).apply {
                    item.payload?.let { IconViewBinder.bind(this, it) }
                    setColorFilter(attrColor(context, android.R.attr.textColorPrimary))
                },
                LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)).apply {
                    marginEnd = dp(context, 16)
                },
            )
            addView(
                TextView(context).apply {
                    text = item.text.asString(context)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(attrColor(context, android.R.attr.textColorPrimary))
                    maxLines = 1
                },
                LinearLayout.LayoutParams(0, WRAP, 1f),
            )
            addView(radio, LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)))
            contentDescription = item.text.asString(context)
        }

    private fun divider(context: Context): View =
        View(context).apply {
            setBackgroundColor(
                ColorUtils.setAlphaComponent(attrColor(context, android.R.attr.textColorPrimary), 20)
            )
        }

    /** NothingOS's radio button: a ring, filled with a dot when picked. */
    private class RadioView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val colour = attrColor(context, android.R.attr.textColorPrimary)
        var selected = false
            set(value) {
                field = value
                invalidate()
            }

        override fun onDraw(canvas: Canvas) {
            val r = minOf(width, height) / 2f
            val stroke = r * 0.14f
            paint.color = colour
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke
            canvas.drawCircle(width / 2f, height / 2f, r - stroke / 2, paint)
            if (selected) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(width / 2f, height / 2f, r * 0.45f, paint)
            }
        }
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

    private const val MAX_HEIGHT_DP = 300
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
}
