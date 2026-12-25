/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.android.themepicker.R

/**
 * NothingOS's Icon Pack page, opened from Theme & Style's Icon Pack row: a sheet over the picker
 * with a centred title, a card listing Default (each app's own icon) and the installed packs,
 * each with its icon and a radio button, and a card linking to the app store's icon packs (only
 * when an app store is installed). Picking a pack applies it and closes the page.
 */
object SomethingIconPackPage {

    fun show(
        context: Context,
        packs: List<SomethingThemeStyleViewModel.IconPack>,
        current: String,
        onPick: (String) -> Unit,
    ) {
        val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar)
        val surface = attrColor(context, android.R.attr.colorBackgroundFloating)
        val background = attrColor(context, android.R.attr.colorBackground)

        val page =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(background)
            }

        // The header: the sheet's rounded top with the title, as on NothingOS
        page.addView(
            FrameLayout(context).apply {
                this.background =
                    GradientDrawable().apply {
                        setColor(ColorUtils.blendARGB(surface, Color.WHITE, 0.04f))
                        val r = dp(context, 24).toFloat()
                        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    }
                setPadding(0, dp(context, 18), 0, dp(context, 18))
                addView(
                    TextView(context).apply {
                        setText(R.string.somethingos_theme_style_icon_pack)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                        setTextColor(attrColor(context, android.R.attr.textColorPrimary))
                    },
                    FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER),
                )
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(context, 24) },
        )

        val content =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 24))
            }

        // Default and the installed packs
        val choices =
            listOf(
                SomethingThemeStyleViewModel.IconPack(
                    "",
                    context.getString(R.string.somethingos_theme_style_icon_pack_none),
                )
            ) + packs
        val list = card(context, surface)
        choices.forEachIndexed { i, pack ->
            if (i > 0) list.addView(divider(context), LinearLayout.LayoutParams(MATCH, 1))
            list.addView(
                choiceRow(context, pack, selected = pack.packageName == current) {
                    onPick(pack.packageName)
                    dialog.dismiss()
                }
            )
        }
        content.addView(list)

        // The app store's icon packs, when there is a store
        val store =
            Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=icon%20pack&c=apps"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (store.resolveActivity(context.packageManager) != null) {
            val link = card(context, surface)
            link.addView(
                row(context).apply {
                    addView(
                        text(context, context.getString(R.string.somethingos_theme_style_icon_pack_get)),
                        LinearLayout.LayoutParams(0, WRAP, 1f),
                    )
                    addView(chevron(context))
                    setOnClickListener {
                        try {
                            context.startActivity(store)
                        } catch (e: ActivityNotFoundException) {
                            // The store went away
                        }
                    }
                }
            )
            content.addView(
                link,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(context, 12) },
            )
        }

        page.addView(
            ScrollView(context).apply { addView(content) },
            LinearLayout.LayoutParams(MATCH, 0, 1f),
        )
        dialog.setContentView(page)
        dialog.window?.apply {
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.transparent)
        }
        dialog.show()
    }

    private fun choiceRow(
        context: Context,
        pack: SomethingThemeStyleViewModel.IconPack,
        selected: Boolean,
        onClick: () -> Unit,
    ): View =
        row(context).apply {
            addView(
                ImageView(context).apply { setImageDrawable(icon(context, pack.packageName)) },
                LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)).apply {
                    marginEnd = dp(context, 16)
                },
            )
            addView(text(context, pack.label), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(RadioView(context, selected), LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)))
            setOnClickListener { onClick() }
        }

    /** The pack app's icon; Default gets Android's app icon. */
    private fun icon(context: Context, packageName: String): Drawable? =
        try {
            if (packageName.isEmpty()) context.getDrawable(android.R.drawable.sym_def_app_icon)
            else context.packageManager.getApplicationIcon(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            context.getDrawable(android.R.drawable.sym_def_app_icon)
        }

    private fun card(context: Context, surface: Int): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background =
                GradientDrawable().apply {
                    setColor(surface)
                    cornerRadius = dp(context, 16).toFloat()
                }
            clipToOutline = true
        }

    private fun row(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), dp(context, 8))
            isClickable = true
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            foreground = context.getDrawable(outValue.resourceId)
        }

    private fun text(context: Context, value: CharSequence): TextView =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(attrColor(context, android.R.attr.textColorPrimary))
        }

    private fun chevron(context: Context): TextView =
        TextView(context).apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(attrColor(context, android.R.attr.textColorSecondary))
        }

    private fun divider(context: Context): View =
        View(context).apply {
            setBackgroundColor(
                ColorUtils.setAlphaComponent(attrColor(context, android.R.attr.textColorPrimary), 20)
            )
        }

    /** NothingOS's radio button: a ring, filled with a dot when picked. */
    private class RadioView(context: Context, private val selected: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val colour = attrColor(context, android.R.attr.textColorPrimary)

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

    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
}
