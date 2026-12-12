package com.nate.skydark

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Launcher icon choices; each is an activity-alias in the manifest. */
enum class AppIcon(val alias: String, val label: String) {
    SKY("com.nate.skydark.IconSky", "Sky"),
    FROST("com.nate.skydark.IconFrost", "Frost"),
    CLASSIC("com.nate.skydark.IconClassic", "Classic"),
}

object AppIcons {
    fun current(ctx: Context): AppIcon = AppIcon.entries.firstOrNull { enabled(ctx, it) } ?: AppIcon.SKY

    private fun enabled(ctx: Context, icon: AppIcon): Boolean =
        when (ctx.packageManager.getComponentEnabledSetting(ComponentName(ctx, icon.alias))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> icon == AppIcon.SKY   // manifest default
        }

    /** Turns on the chosen launcher entry, then turns the others off (so there's never zero). */
    fun set(ctx: Context, icon: AppIcon) {
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(
            ComponentName(ctx, icon.alias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        AppIcon.entries.filter { it != icon }.forEach {
            pm.setComponentEnabledSetting(
                ComponentName(ctx, it.alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
