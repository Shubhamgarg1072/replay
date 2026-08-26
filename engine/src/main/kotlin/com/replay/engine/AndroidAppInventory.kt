package com.replay.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.AppRef
import com.replay.domain.port.AppInventory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The installed-app list, read through `PackageManager`.
 *
 * This is one of the two places `:engine` touches the outside world. Android types stop here:
 * `ApplicationInfo` and `PackageInfo` are mapped to [AppRef] and never escape the module.
 */
@Singleton
class AndroidAppInventory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : AppInventory {

    private val packageManager: PackageManager get() = context.packageManager

    override suspend fun installedApps(includeSystem: Boolean): List<AppRef> = withContext(dispatchers.io) {
        // Launchable apps only: a QA engineer records against things they can open, not services.
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(launchable, 0)
            .asSequence()
            .mapNotNull { it.activityInfo?.applicationInfo }
            .filter { includeSystem || !it.isSystemApp() }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .mapNotNull { it.toAppRef() }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    /**
     * Ordering by "recently targeted" needs the case history, which lives in `:data`. Until the two
     * are joined in `:app`, this is alphabetical — deliberately not a second source of truth.
     */
    override suspend fun recentlyTargeted(): List<AppRef> = installedApps().take(8)

    private fun ApplicationInfo.isSystemApp(): Boolean =
        (flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    private fun ApplicationInfo.toAppRef(): AppRef? = runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        AppRef(
            packageName = packageName,
            label = packageManager.getApplicationLabel(this).toString(),
            versionName = info.versionName,
            versionCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info),
        )
    }.getOrNull()
}
