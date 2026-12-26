package io.github.kiobyte.glasswall.storage

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Controls visibility of the desktop launcher icon via [LauncherAlias].
 * By default `LauncherAlias` is declared `android:enabled="false"` in AndroidManifest.xml
 * so GlassWall remains hidden from the launcher and is opened via LSPosed Manager.
 */
object LauncherIconController {

    private const val LAUNCHER_ALIAS_CLASS = "io.github.kiobyte.glasswall.LauncherAlias"

    fun isIconVisible(context: Context): Boolean {
        val component = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
        val state = context.packageManager.getComponentEnabledSetting(component)
        // Manifest default is enabled=false, so only explicit ENABLED means visible.
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    fun setIconVisible(context: Context, visible: Boolean) {
        val component = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
        val newState = if (visible) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component,
            newState,
            PackageManager.DONT_KILL_APP
        )
    }
}
