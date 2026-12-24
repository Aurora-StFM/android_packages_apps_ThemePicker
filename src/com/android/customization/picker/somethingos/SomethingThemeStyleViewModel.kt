/*
 * SPDX-FileCopyrightText: 2026 The SomethingOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.customization.picker.somethingos

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Theme & Style sheet's state (docs/design/theme-and-style.md in the vendor repo): the style,
 * dark theme and icon pack, as saved and as picked in the sheet. Nothing changes until Apply, like
 * the picker's other sheets.
 *
 * - Style: the secure setting `somethingos_theme_style` (`classic`, the default, `translucent` or
 *   `dynamic`), read by SystemUI's SomethingPalette: Classic and Translucent keep the system in
 *   NothingOS's greys, Dynamic uses Android's wallpaper colours (the Colours entry).
 * - Dark theme: UiModeManager, as the Colours sheet does it.
 * - Icon pack: the secure setting `somethingos_icon_pack` (a package name, empty for none), read by
 *   the launcher (SomethingIconPack in the Launcher3 fork).
 */
class SomethingThemeStyleViewModel(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    enum class Style(val key: String) {
        CLASSIC("classic"),
        TRANSLUCENT("translucent"),
        DYNAMIC("dynamic"),
    }

    data class IconPack(val packageName: String, val label: CharSequence)

    private val resolver = context.contentResolver
    private val uiModeManager = context.getSystemService(UiModeManager::class.java)

    private val savedStyle = MutableStateFlow(readStyle())
    private val savedDark = MutableStateFlow(readDark())
    private val savedPack = MutableStateFlow(readPack())

    private val pickedStyle = MutableStateFlow<Style?>(null)
    private val pickedDark = MutableStateFlow<Boolean?>(null)
    private val pickedPack = MutableStateFlow<String?>(null)

    /** What's saved now: for the entry's description and whether the Colours entry shows. */
    val appliedStyle: StateFlow<Style> = savedStyle.asStateFlow()
    val appliedPack: StateFlow<String> = savedPack.asStateFlow()

    /** What the sheet shows: the picked value, or the saved one. */
    val style: StateFlow<Style> =
        combine(savedStyle, pickedStyle) { saved, picked -> picked ?: saved }
            .stateIn(scope, SharingStarted.Eagerly, savedStyle.value)
    val dark: StateFlow<Boolean> =
        combine(savedDark, pickedDark) { saved, picked -> picked ?: saved }
            .stateIn(scope, SharingStarted.Eagerly, savedDark.value)
    val pack: StateFlow<String> =
        combine(savedPack, pickedPack) { saved, picked -> picked ?: saved }
            .stateIn(scope, SharingStarted.Eagerly, savedPack.value)

    private val _iconPacks = MutableStateFlow<List<IconPack>>(emptyList())
    /** Installed icon packs, by label. */
    val iconPacks: StateFlow<List<IconPack>> = _iconPacks.asStateFlow()

    fun pickStyle(style: Style) {
        pickedStyle.value = style
    }

    fun pickDark(dark: Boolean) {
        pickedDark.value = dark
    }

    fun pickPack(packageName: String) {
        pickedPack.value = packageName
    }

    /** Called when the sheet opens: start from what's saved, and look for icon packs. */
    fun reset() {
        savedStyle.value = readStyle()
        savedDark.value = readDark()
        savedPack.value = readPack()
        pickedStyle.value = null
        pickedDark.value = null
        pickedPack.value = null
        scope.launch { _iconPacks.value = withContext(Dispatchers.IO) { findIconPacks() } }
    }

    /** The Apply button's action, or null when nothing differs from what's saved. */
    val onApply: Flow<(suspend () -> Unit)?> =
        combine(style, dark, pack, savedStyle, savedDark) { style, dark, pack, sStyle, sDark ->
                Triple(style, dark, pack) to (sStyle to sDark)
            }
            .combine(savedPack) { (picked, saved), sPack ->
                val (style, dark, pack) = picked
                val (sStyle, sDark) = saved
                if (style == sStyle && dark == sDark && pack == sPack) {
                    null
                } else {
                    suspend { save(style, dark, pack) }
                }
            }

    private suspend fun save(style: Style, dark: Boolean, pack: String) {
        withContext(Dispatchers.IO) {
            if (style != savedStyle.value) {
                Settings.Secure.putString(resolver, STYLE_SETTING, style.key)
            }
            if (pack != savedPack.value) {
                Settings.Secure.putString(resolver, ICON_PACK_SETTING, pack)
            }
        }
        if (dark != savedDark.value) {
            uiModeManager?.setNightModeActivated(dark)
        }
        savedStyle.value = style
        savedDark.value = dark
        savedPack.value = pack
        pickedStyle.value = null
        pickedDark.value = null
        pickedPack.value = null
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
                if (pkg !in packages) packages[pkg] = info.activityInfo.applicationInfo.loadLabel(pm)
            }
        }
        return packages.map { (pkg, label) -> IconPack(pkg, label) }.sortedBy { it.label.toString().lowercase() }
    }

    companion object {
        const val STYLE_SETTING = "somethingos_theme_style"
        const val ICON_PACK_SETTING = "somethingos_icon_pack"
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
    }
}
