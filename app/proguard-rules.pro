# YukiHook 1.5.x automatically keeps its generated entry classes via built-in consumer rules.
# Keep our HookEntry and hooker classes readable for stack traces if needed while shrinking UI.
-keep class io.github.kiobyte.glasswall.hook.** { *; }
-dontwarn de.robv.android.xposed.**
