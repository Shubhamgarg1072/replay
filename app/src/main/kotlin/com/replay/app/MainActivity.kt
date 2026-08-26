package com.replay.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.app.navigation.ReplayNavHost
import com.replay.app.service.RecordingService
import com.replay.feature.recording.status.RecordingStatusBar
import com.replay.domain.port.PermissionsPort
import com.replay.engine.DeviceProfiles
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var permissions: PermissionsPort

    @Inject lateinit var deviceProfiles: DeviceProfiles

    /**
     * The ongoing-run notification is the primary surface for a suite running with the screen off,
     * so the permission for it is worth asking for up front rather than at the moment a run starts
     * and the user is no longer looking at the phone.
     */
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Declined only costs the notification; runs still work. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val permissionState = permissions.observe()
            .stateIn(lifecycleScope, SharingStarted.Eagerly, com.replay.domain.port.PermissionState())

        setContent {
            ReplayTheme {
                val state by permissionState.collectAsStateWithLifecycle()
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        // Above the nav host rather than inside it: a recording is not a
                        // destination, and it has to stay visible whichever screen the user is on.
                        RecordingStatusBar(onStop = { RecordingService.stop(this@MainActivity) })
                        ReplayNavHost(
                            deviceProfile = deviceProfiles.current(),
                            startAtPermissionGate = !state.allGranted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
