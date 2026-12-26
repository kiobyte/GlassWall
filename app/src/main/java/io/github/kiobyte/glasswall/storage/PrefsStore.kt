package io.github.kiobyte.glasswall.storage

import android.content.Context
import com.highcapable.yukihookapi.hook.factory.preferences
import com.highcapable.yukihookapi.hook.xposed.preference.YukiHookPreferences
import io.github.kiobyte.glasswall.config.AppSpoofProfile
import io.github.kiobyte.glasswall.config.DefaultProfiles
import io.github.kiobyte.glasswall.config.ProfileCodec

object PrefsKeys {
    const val PREFS_NAME = "glasswall_profiles"
    /**
     * Distinct filename for module-private fallback storage so opening it with MODE_PRIVATE
     * NEVER collides in ContextImpl's SharedPreferences cache or strips MODE_WORLD_READABLE
     * from `glasswall_profiles.xml` (Vector/LSPosed New XSharedPreferences safe-zone).
     */
    const val LOCAL_BACKUP_PREFS_NAME = "glasswall_profiles_local"
    const val GLOBAL_MODULE_ENABLED = "global_module_enabled"
    const val GLOBAL_VERBOSE_LOG = "global_verbose_log"
    const val CONFIGURED_PACKAGES = "configured_packages"

    fun profileKey(packageName: String): String = "profile_$packageName"
}

data class HostGlobalConfig(
    val moduleEnabled: Boolean,
    val verboseLog: Boolean
)

/**
 * Read-only configuration loader used inside scoped host processes.
 * Strictly avoids writing to shared preferences (which throws in YukiHook 1.5.1+).
 */
object HostConfigLoader {

    fun loadGlobalConfig(prefs: YukiHookPreferences): HostGlobalConfig {
        val scoped = prefs.name(PrefsKeys.PREFS_NAME)
        return HostGlobalConfig(
            moduleEnabled = scoped.getBoolean(PrefsKeys.GLOBAL_MODULE_ENABLED, true),
            verboseLog = scoped.getBoolean(PrefsKeys.GLOBAL_VERBOSE_LOG, false)
        )
    }

    /**
     * Loads the per-app spoof profile for [packageName].
     *
     * Safety rules:
     * 1. Forbidden system packages always return `null` (zero hooks attached).
     * 2. If explicitly saved in module prefs, decode and return if enabled.
     * 3. If not yet saved in prefs, only [DefaultProfiles.CLAUDE_PACKAGE] falls back
     *    to its built-in safe default; all other apps return `null` until explicitly configured.
     */
    fun loadProfile(prefs: YukiHookPreferences, packageName: String): AppSpoofProfile? {
        if (packageName in DefaultProfiles.FORBIDDEN_PACKAGES) return null

        val scoped = prefs.name(PrefsKeys.PREFS_NAME)
        val key = PrefsKeys.profileKey(packageName)

        if (scoped.contains(key)) {
            val raw = scoped.getString(key, "")
            val profile = ProfileCodec.decode(packageName, raw)
            return if (profile.enabled) profile else null
        }

        // First-run convenience for primary target (Claude) if enabled in LSPosed before opening UI.
        if (packageName == DefaultProfiles.CLAUDE_PACKAGE) {
            return DefaultProfiles.defaultFor(DefaultProfiles.CLAUDE_PACKAGE)
        }

        return null
    }
}

/**
 * Read-write repository used only inside the GlassWall module process.
 *
 * Mirrors writes to both LSPosed shared preferences (`glasswall_profiles`, MODE_WORLD_READABLE)
 * and a distinct private backup file (`glasswall_profiles_local`, MODE_PRIVATE) so configurations
 * made before activating the module are preserved without ever degrading shared file permissions.
 */
class ModulePrefsRepository(private val context: Context) {

    private val shared: YukiHookPreferences
        get() = context.preferences(PrefsKeys.PREFS_NAME)

    private val backup: YukiHookPreferences
        get() = context.preferences(PrefsKeys.LOCAL_BACKUP_PREFS_NAME).native()

    val isSharedStorageAvailable: Boolean
        get() = shared.isAvailable && shared.isWritable

    fun ensureInitialized() {
        val sharedAvailable = isSharedStorageAvailable
        val hasSharedPackages = sharedAvailable && shared.contains(PrefsKeys.CONFIGURED_PACKAGES)
        val hasBackupPackages = backup.contains(PrefsKeys.CONFIGURED_PACKAGES)

        if (sharedAvailable && !hasSharedPackages && hasBackupPackages) {
            syncBackupToShared()
            return
        }

        if (!hasSharedPackages && !hasBackupPackages) {
            val claudeDefault = DefaultProfiles.defaultFor(DefaultProfiles.CLAUDE_PACKAGE)
            writeAll {
                putBoolean(PrefsKeys.GLOBAL_MODULE_ENABLED, true)
                putBoolean(PrefsKeys.GLOBAL_VERBOSE_LOG, false)
                putStringSet(PrefsKeys.CONFIGURED_PACKAGES, setOf(DefaultProfiles.CLAUDE_PACKAGE))
                putString(
                    PrefsKeys.profileKey(DefaultProfiles.CLAUDE_PACKAGE),
                    ProfileCodec.encode(claudeDefault)
                )
            }
        }
    }

    fun isModuleEnabled(): Boolean = activeReadStore().getBoolean(PrefsKeys.GLOBAL_MODULE_ENABLED, true)

    fun setModuleEnabled(enabled: Boolean) {
        writeAll { putBoolean(PrefsKeys.GLOBAL_MODULE_ENABLED, enabled) }
    }

    fun isVerboseLogEnabled(): Boolean = activeReadStore().getBoolean(PrefsKeys.GLOBAL_VERBOSE_LOG, false)

    fun setVerboseLogEnabled(enabled: Boolean) {
        writeAll { putBoolean(PrefsKeys.GLOBAL_VERBOSE_LOG, enabled) }
    }

    fun getAllProfiles(): List<AppSpoofProfile> {
        val store = activeReadStore()
        val packages = store.getStringSet(PrefsKeys.CONFIGURED_PACKAGES, emptySet())
            .filter { it !in DefaultProfiles.FORBIDDEN_PACKAGES }
            .sortedWith(
                compareBy<String>(
                    { it != DefaultProfiles.CLAUDE_PACKAGE },
                    { it == DefaultProfiles.SELF_PACKAGE },
                    { it }
                )
            )
        return packages.map { pkg ->
            val raw = store.getString(PrefsKeys.profileKey(pkg), "")
            ProfileCodec.decode(pkg, raw)
        }
    }

    fun getProfile(packageName: String): AppSpoofProfile {
        val raw = activeReadStore().getString(PrefsKeys.profileKey(packageName), "")
        return ProfileCodec.decode(packageName, raw)
    }

    fun saveProfile(profile: AppSpoofProfile) {
        if (profile.packageName in DefaultProfiles.FORBIDDEN_PACKAGES) return
        val currentPackages = activeReadStore()
            .getStringSet(PrefsKeys.CONFIGURED_PACKAGES, emptySet())
            .toMutableSet()
        currentPackages.add(profile.packageName)

        val encoded = ProfileCodec.encode(profile)
        writeAll {
            putStringSet(PrefsKeys.CONFIGURED_PACKAGES, currentPackages)
            putString(PrefsKeys.profileKey(profile.packageName), encoded)
        }
    }

    fun deleteProfile(packageName: String) {
        val currentPackages = activeReadStore()
            .getStringSet(PrefsKeys.CONFIGURED_PACKAGES, emptySet())
            .toMutableSet()
        currentPackages.remove(packageName)

        writeAll {
            putStringSet(PrefsKeys.CONFIGURED_PACKAGES, currentPackages)
            remove(PrefsKeys.profileKey(packageName))
        }
    }

    private fun activeReadStore(): YukiHookPreferences =
        if (isSharedStorageAvailable && shared.contains(PrefsKeys.CONFIGURED_PACKAGES)) {
            shared
        } else {
            backup
        }

    private fun syncBackupToShared() {
        if (!isSharedStorageAvailable) return
        val packages = backup.getStringSet(PrefsKeys.CONFIGURED_PACKAGES, emptySet())
        shared.edit {
            putBoolean(
                PrefsKeys.GLOBAL_MODULE_ENABLED,
                backup.getBoolean(PrefsKeys.GLOBAL_MODULE_ENABLED, true)
            )
            putBoolean(
                PrefsKeys.GLOBAL_VERBOSE_LOG,
                backup.getBoolean(PrefsKeys.GLOBAL_VERBOSE_LOG, false)
            )
            putStringSet(PrefsKeys.CONFIGURED_PACKAGES, packages)
            for (pkg in packages) {
                val key = PrefsKeys.profileKey(pkg)
                if (backup.contains(key)) {
                    putString(key, backup.getString(key, ""))
                }
            }
        }
    }

    private inline fun writeAll(crossinline block: YukiHookPreferences.Editor.() -> Unit) {
        backup.edit(block)
        if (isSharedStorageAvailable) {
            shared.edit(block)
        }
    }
}
