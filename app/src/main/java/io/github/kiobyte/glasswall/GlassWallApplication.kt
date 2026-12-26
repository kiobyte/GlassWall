package io.github.kiobyte.glasswall

import com.highcapable.yukihookapi.hook.xposed.application.ModuleApplication

/**
 * GlassWall module Application entry.
 * Extending [ModuleApplication] initializes YukiHook runtime services in the module process.
 */
class GlassWallApplication : ModuleApplication()
