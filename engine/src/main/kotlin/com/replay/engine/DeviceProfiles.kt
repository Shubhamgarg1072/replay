package com.replay.engine

import android.content.Context
import android.os.Build
import com.replay.domain.model.DeviceProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The profile a case is stamped with when recorded, and compared against when imported.
 *
 * Cases move between devices as files, so a mismatch here is what drives the import warning: the
 * resolver leans harder on text and geometry when the geometry it recorded no longer holds.
 */
@Singleton
class DeviceProfiles @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun current(): DeviceProfile {
        val metrics = context.resources.displayMetrics
        return DeviceProfile(
            model = Build.MODEL,
            androidRelease = "A${Build.VERSION.RELEASE}",
            widthPx = metrics.widthPixels,
            heightPx = metrics.heightPixels,
            densityDpi = metrics.densityDpi,
            locale = context.resources.configuration.locales[0].toLanguageTag(),
        )
    }
}
