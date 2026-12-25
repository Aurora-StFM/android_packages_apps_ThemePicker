/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.app.UiModeManager
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import android.util.Log
import com.android.systemui.monet.ColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The Theme & Style page's state (docs/design/theme-and-style.md in the vendor repo). As on
 * NothingOS, every choice applies at once; the picker's Apply button is hidden for this page.
 *
 * - Style: secure setting `somethingos_theme_style` (`classic`, the default, `translucent`,
 *   `dynamic`), read by SystemUI's SomethingPalette.
 * - Dark theme: UiModeManager, as the picker's Colours sheet does it.
 * - Colour (Translucent): one of the wallpaper's colours, `somethingos_translucent_colour` (an ARGB
 *   int), for the translucent surfaces.
 * - Palette (Dynamic): Android's wallpaper or preset colours, written to
 *   `theme_customization_overlay_packages` the way the picker's ColorCustomizationManager does,
 *   keeping the setting's other entries (the font).
 * - Icon pack: `somethingos_icon_pack` (a package name, empty for none) and "Apply icons to Home
 *   screen only", `somethingos_icon_pack_home_only` (default on); read by the launcher.
 */
class SomethingThemeStyleViewModel(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    enum class Style(val key: String) {
        TRANSLUCENT("translucent"),
        CLASSIC("classic"),
        DYNAMIC("dynamic"),
    }

    data class IconPack(val packageName: String, val label: CharSequence)

    /** A Dynamic palette: a seed colour, from the wallpaper (with its index) or a preset. */
    data class Palette(val seed: Int, val fromWallpaper: Boolean, val index: Int)

    private val resolver = context.contentResolver
    private val uiModeManager = context.getSystemService(UiModeManager::class.java)

    private val _style = MutableStateFlow(readStyle())
    private val _dark = MutableStateFlow(readDark())
    private val _pack = MutableStateFlow(readPack())
    private val _homeOnly = MutableStateFlow(readHomeOnly())
    private val _translucentColour = MutableStateFlow(readTranslucentColour())
    private val _wallpaperColours = MutableStateFlow<List<Int>>(emptyList())
    private val _palette = MutableStateFlow(readPaletteSeed())
    private val _iconPacks = MutableStateFlow<List<IconPack>>(emptyList())

    val style: StateFlow<Style> = _style.asStateFlow()
    val dark: StateFlow<Boolean> = _dark.asStateFlow()
    val pack: StateFlow<String> = _pack.asStateFlow()
    val homeOnly: StateFlow<Boolean> = _homeOnly.asStateFlow()
    /** The chosen Translucent colour, or null for the first of the wallpaper's. */
    val translucentColour: StateFlow<Int?> = _translucentColour.asStateFlow()
    /** Up to three colours from the home wallpaper. */
    val wallpaperColours: StateFlow<List<Int>> = _wallpaperColours.asStateFlow()
    /** The seed of the Dynamic palette in use, or null if none was picked. */
    val paletteSeed: StateFlow<Int?> = _palette.asStateFlow()
    val iconPacks: StateFlow<List<IconPack>> = _iconPacks.asStateFlow()

    /** Dynamic palettes: the wallpaper's seeds first, then presets, seven in all. */
    fun palettes(): List<Palette> {
        val fromWallpaper = _wallpaperColours.value.mapIndexed { i, c -> Palette(c, true, i) }
        val presets = PRESETS.mapIndexed { i, c -> Palette(c, false, i) }
        return (fromWallpaper + presets).take(7)
    }

    /** Called when the page opens: read what's saved and look at the wallpaper and icon packs. */
    fun reset() {
        _style.value = readStyle()
        _dark.value = readDark()
        _pack.value = readPack()
        _homeOnly.value = readHomeOnly()
        _translucentColour.value = readTranslucentColour()
        _palette.value = readPaletteSeed()
        scope.launch {
            _wallpaperColours.value = withContext(Dispatchers.IO) { readWallpaperColours() }
            _iconPacks.value = withContext(Dispatchers.IO) { findIconPacks() }
        }
    }

    fun pickStyle(style: Style) {
        if (style == _style.value) return
        _style.value = style
        // Translucent's accent defaults to the wallpaper's first colour (shown picked); saved, so
        // the launcher, SystemUI and the widgets don't each have to work it out
        val firstColour = _wallpaperColours.value.firstOrNull()
        val saveColour = style == Style.TRANSLUCENT && _translucentColour.value == null
        if (saveColour && firstColour != null) _translucentColour.value = firstColour
        write {
            if (saveColour && firstColour != null) {
                Settings.Secure.putInt(resolver, TRANSLUCENT_COLOUR_SETTING, firstColour)
            }
            Settings.Secure.putString(resolver, STYLE_SETTING, style.key)
            notifyWidgets()
        }
    }

    fun pickDark(dark: Boolean) {
        if (dark == _dark.value) return
        _dark.value = dark
        uiModeManager?.setNightModeActivated(dark)
    }

    fun pickPack(packageName: String) {
        if (packageName == _pack.value) return
        _pack.value = packageName
        write { Settings.Secure.putString(resolver, ICON_PACK_SETTING, packageName) }
    }

    fun pickHomeOnly(homeOnly: Boolean) {
        if (homeOnly == _homeOnly.value) return
        _homeOnly.value = homeOnly
        write { Settings.Secure.putInt(resolver, HOME_ONLY_SETTING, if (homeOnly) 1 else 0) }
    }

    fun pickTranslucentColour(colour: Int) {
        _translucentColour.value = colour
        write {
            Settings.Secure.putInt(resolver, TRANSLUCENT_COLOUR_SETTING, colour)
            notifyWidgets()
        }
    }

    /**
     * SomethingWidgets colours its widgets for the style when it sends them, so it's told to send
     * them again (WidgetStyleReceiver). The launcher and SystemUI watch the settings themselves.
     */
    private fun notifyWidgets() {
        context.sendBroadcast(
            Intent(ACTION_WIDGETS_STYLE_CHANGED)
                .setPackage(WIDGETS_PACKAGE)
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        )
    }

    fun pickPalette(palette: Palette) {
        _palette.value = palette.seed
        write { writePalette(palette) }
    }

    private fun write(block: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't save", e)
            }
        }
    }

    /** Like ColorCustomizationManager.applyOverlays: replace the colour entries, keep the rest. */
    private fun writePalette(palette: Palette) {
        val stored = Settings.Secure.getString(resolver, THEME_SETTING).orEmpty().ifEmpty { "{}" }
        val json =
            try {
                JSONObject(stored)
            } catch (e: Exception) {
                JSONObject()
            }
        for (key in COLOR_KEYS) json.remove(key)
        val colour = colourString(palette.seed)
        json.put(KEY_SYSTEM_PALETTE, colour)
        json.put(KEY_THEME_STYLE, "TONAL_SPOT")
        json.put(KEY_COLOR_INDEX, palette.index.toString())
        if (palette.fromWallpaper) {
            json.put(KEY_COLOR_SOURCE, "home_wallpaper")
            json.put(KEY_COLOR_BOTH, "1")
        } else {
            json.put(KEY_ACCENT_COLOR, colour)
            json.put(KEY_COLOR_SOURCE, "preset")
            json.remove(KEY_COLOR_BOTH)
        }
        json.put("_applied_timestamp", System.currentTimeMillis())
        Settings.Secure.putString(resolver, THEME_SETTING, json.toString())
    }

    private fun readStyle(): Style {
        val key = Settings.Secure.getString(resolver, STYLE_SETTING)
        return Style.entries.firstOrNull { it.key == key } ?: Style.CLASSIC
    }

    private fun readDark(): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun readPack(): String =
        Settings.Secure.getString(resolver, ICON_PACK_SETTING)?.trim().orEmpty()

    private fun readHomeOnly(): Boolean = Settings.Secure.getInt(resolver, HOME_ONLY_SETTING, 1) == 1

    private fun readTranslucentColour(): Int? =
        try {
            Settings.Secure.getInt(resolver, TRANSLUCENT_COLOUR_SETTING)
        } catch (e: Settings.SettingNotFoundException) {
            null
        }

    private fun readPaletteSeed(): Int? =
        try {
            val json = JSONObject(Settings.Secure.getString(resolver, THEME_SETTING).orEmpty())
            json.optString(KEY_SYSTEM_PALETTE).takeIf { it.isNotEmpty() }?.let {
                android.graphics.Color.parseColor(if (it.startsWith("#")) it else "#$it")
            }
        } catch (e: Exception) {
            null
        }

    /**
     * Up to three colours from the home wallpaper: the seed colours Android's Dynamic colours use
     * (ColorScheme.getSeedColors), which give several even when the wallpaper reports only a
     * primary colour, else the reported colours.
     */
    private fun readWallpaperColours(): List<Int> =
        try {
            val colours =
                WallpaperManager.getInstance(context)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            val seeds = colours?.let { ColorScheme.getSeedColors(it) }.orEmpty()
            val reported =
                listOfNotNull(colours?.primaryColor, colours?.secondaryColor, colours?.tertiaryColor)
                    .map { it.toArgb() }
            (seeds + reported).distinct().take(3)
        } catch (e: Exception) {
            emptyList()
        }

    /** Apps with an activity for one of the usual icon pack actions (as the launcher reads). */
    private fun findIconPacks(): List<IconPack> {
        val pm = context.packageManager
        val packages = LinkedHashMap<String, CharSequence>()
        for (action in ICON_PACK_ACTIONS) {
            val found =
                try {
                    pm.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(0))
                } catch (e: RuntimeException) {
                    emptyList()
                }
            for (info in found) {
                val pkg = info.activityInfo.packageName
                if (pkg !in packages) {
                    packages[pkg] = info.activityInfo.applicationInfo.loadLabel(pm)
                }
            }
        }
        return packages
            .map { (pkg, label) -> IconPack(pkg, label) }
            .sortedBy { it.label.toString().lowercase() }
    }

    companion object {
        private const val TAG = "SomethingThemeStyle"
        const val STYLE_SETTING = "somethingos_theme_style"
        const val ICON_PACK_SETTING = "somethingos_icon_pack"
        const val HOME_ONLY_SETTING = "somethingos_icon_pack_home_only"
        const val TRANSLUCENT_COLOUR_SETTING = "somethingos_translucent_colour"
        private const val WIDGETS_PACKAGE = "org.somethingos.widgets"
        /** Must match WidgetStyleReceiver in SomethingWidgets. */
        private const val ACTION_WIDGETS_STYLE_CHANGED =
            "org.somethingos.widgets.action.STYLE_CHANGED"
        private const val THEME_SETTING = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES

        private const val KEY_SYSTEM_PALETTE = "android.theme.customization.system_palette"
        private const val KEY_ACCENT_COLOR = "android.theme.customization.accent_color"
        private const val KEY_COLOR_SOURCE = "android.theme.customization.color_source"
        private const val KEY_THEME_STYLE = "android.theme.customization.theme_style"
        private const val KEY_COLOR_INDEX = "android.theme.customization.color_index"
        private const val KEY_COLOR_BOTH = "android.theme.customization.color_both"
        private val COLOR_KEYS =
            listOf(KEY_SYSTEM_PALETTE, KEY_ACCENT_COLOR, KEY_COLOR_SOURCE, KEY_THEME_STYLE)

        /** Preset palette seeds after the wallpaper's: blue, green, purple, orange. */
        private val PRESETS =
            listOf(0xFF1B6EF3.toInt(), 0xFF2E8B57.toInt(), 0xFF7B61D8.toInt(), 0xFFE58A3C.toInt())

        /** The same list as the launcher's SomethingIconPack.ACTIONS. */
        val ICON_PACK_ACTIONS =
            listOf(
                "org.adw.launcher.THEMES",
                "com.novalauncher.THEME",
                "com.teslacoilsw.launcher.THEME",
                "com.anddoes.launcher.THEME",
                "com.gau.go.launcherex.theme",
                "com.dlto.atom.launcher.THEME",
            )

        private fun colourString(argb: Int) = String.format("%06X", 0xFFFFFF and argb)
    }
}
