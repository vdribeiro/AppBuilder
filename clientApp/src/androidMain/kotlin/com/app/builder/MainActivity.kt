package com.app.builder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.push.AndroidPushProvider
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.ui.App

/**
 * The Android entry point activity.
 * Starts the application and renders the Compose UI.
 * Keeps [NfcActivity] enabled only while NFC is enabled, so a tag tapped while it is not never launches the app.
 */
@ExcludeFromTesting
class MainActivity: ComponentActivity() {

    /** Scope observing whether NFC is enabled. */
    private val scope = CoroutineScope(context = SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Application.start()
        AndroidPushProvider.registerFcm()
        scope.launch(context = Dispatcher.Main) {
            NfcController.enabledFlow.collect { setNfcActivityEnabled(enabled = it) }
        }
        handleIntent(intent = intent)
        enableEdgeToEdge()
        setContent { App() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent = intent)
    }

    /**
     * Handle an [intent].
     *
     * @param intent to handle.
     */
    private fun handleIntent(intent: Intent) {
        AndroidPushProvider.handleNotificationPayload(intent = intent)
    }

    /**
     * Enables or disables [NfcActivity] as a target for tapped tags. The setting is kept by the system while the app is not running.
     *
     * @param enabled `true` to let tapped tags launch [NfcActivity], `false` to stop them.
     */
    private fun setNfcActivityEnabled(enabled: Boolean) {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(this, NfcActivity::class.java),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to set the NFC activity enabled as $enabled", throwable = it)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
