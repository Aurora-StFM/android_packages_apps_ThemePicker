/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toolbar
import androidx.constraintlayout.motion.widget.MotionLayout
import androidx.core.view.doOnAttach
import com.android.wallpaper.R

/**
 * Wallpaper & style's title, as on NothingOS: centred, and on the main page it names the preview
 * shown ("Lock screen" or "Home screen") instead of the app, following the preview pager. A page
 * (sheet) shows its own title. The labels above the previews go, as the title says it.
 */
class SomethingPickerTitle(private val toolbar: Toolbar) {

    private val title =
        TextView(toolbar.context).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(attrColor(android.R.attr.textColorPrimary))
        }
    private var pageTitle: CharSequence? = null
    private var screenTitle: CharSequence = toolbar.resources.getString(R.string.lock_screen_tab)

    init {
        toolbar.title = null
        toolbar.addView(
            title,
            Toolbar.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        toolbar.doOnAttach { followPreviews(it.rootView) }
        update()
    }

    /** A page's title while it's open; null on the main page. */
    fun setPageTitle(text: CharSequence?) {
        pageTitle = text
        update()
    }

    private fun update() {
        val text = pageTitle ?: screenTitle
        title.text = text
        // Toolbar's own title stays empty (it can't be centred); keep it for accessibility
        toolbar.contentDescription = text
    }

    private fun followPreviews(root: View) {
        val pager = root.findViewById<MotionLayout>(R.id.preview_pager) ?: return
        fun onState(state: Int) {
            screenTitle =
                toolbar.resources.getString(
                    if (state == R.id.home_preview_selected) R.string.home_screen_tab
                    else R.string.lock_screen_tab
                )
            update()
        }
        onState(pager.currentState)
        pager.addTransitionListener(
            object : MotionLayout.TransitionListener {
                override fun onTransitionStarted(layout: MotionLayout, start: Int, end: Int) {}

                override fun onTransitionChange(
                    layout: MotionLayout,
                    start: Int,
                    end: Int,
                    progress: Float,
                ) {}

                override fun onTransitionCompleted(layout: MotionLayout, currentId: Int) {
                    onState(currentId)
                }

                override fun onTransitionTrigger(
                    layout: MotionLayout,
                    triggerId: Int,
                    positive: Boolean,
                    progress: Float,
                ) {}
            }
        )
        hideLabels(root)
    }

    /** The "Lock screen" and "Home screen" labels over the previews: the title says it now. */
    private fun hideLabels(root: View) {
        for (id in listOf(R.id.lock_preview_label, R.id.home_preview_label, R.id.label_placeholder)) {
            root.findViewById<TextView>(id)?.apply {
                // Kept (the pager's layout places the previews under them), but no height
                text = ""
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 1f)
                setPadding(0, 0, 0, 0)
                visibility = View.INVISIBLE
            }
        }
        for (id in listOf(R.id.lock_preview_label_container, R.id.home_preview_label_container)) {
            root.findViewById<View>(id)?.setPadding(0, 0, 0, 0)
        }
    }

    private fun attrColor(attr: Int): Int {
        val a = toolbar.context.obtainStyledAttributes(intArrayOf(attr))
        val color = a.getColor(0, 0)
        a.recycle()
        return color
    }
}
