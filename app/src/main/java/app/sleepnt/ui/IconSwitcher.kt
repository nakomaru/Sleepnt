package app.sleepnt.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import app.sleepnt.R

/** The launcher icons the user can pick from; each maps to an `<activity-alias>` in the manifest. */
enum class AppIcon(val alias: String, val title: String, @DrawableRes val background: Int, @DrawableRes val foreground: Int, @DrawableRes val mono: Int) {
    CLOCK(".IconClock", "Wide Awake", R.drawable.ic_bg_clock, R.drawable.ic_fg_clock, R.drawable.ic_mono_clock),
    SUN(".IconSun", "Sunrise", R.drawable.ic_bg_sun, R.drawable.ic_fg_sun, R.drawable.ic_mono_sun),
    MOON(".IconMoon", "Moon", R.drawable.ic_bg_moon, R.drawable.ic_fg_moon, R.drawable.ic_mono_moon),
    BELL(".IconBell", "Bell", R.drawable.ic_bg_bell, R.drawable.ic_fg_bell, R.drawable.ic_mono_bell),
    PIXEL(".IconPixel", "Pixel Sun", R.drawable.ic_bg_pixel, R.drawable.ic_fg_pixel, R.drawable.ic_mono_pixel),
}

object IconSwitcher {
    private fun component(ctx: Context, icon: AppIcon) = ComponentName(ctx.packageName, ctx.packageName + icon.alias)

    /** Whichever alias is explicitly enabled; the manifest default (Wide Awake) if none has been chosen yet. */
    fun current(ctx: Context): AppIcon {
        val pm = ctx.packageManager
        return AppIcon.values().firstOrNull { pm.getComponentEnabledSetting(component(ctx, it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            ?: AppIcon.CLOCK
    }

    /** Enable [icon] and disable the rest. The launcher may flicker briefly; the app keeps running. */
    fun set(ctx: Context, icon: AppIcon) {
        val pm = ctx.packageManager
        // enable the new one first so there's never a moment with no launcher entry
        pm.setComponentEnabledSetting(component(ctx, icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (other in AppIcon.values()) if (other != icon) {
            pm.setComponentEnabledSetting(component(ctx, other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
