package com.app.builder.ui.nfc

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import com.app.builder.core.nfc.AndroidNfcController
import com.app.builder.core.nfc.NfcController
import com.app.builder.ui.lifecycle.Register

@Composable
internal actual fun RegisterNfcControllerLifecycle(nfcController: NfcController) {
    val androidNfcController = nfcController as? AndroidNfcController ?: return
    val activity = LocalActivity.current
    androidNfcController.set(activity = activity)
    Register(
        androidNfcController,
        onBackground = {
            androidNfcController.onBackground()
        },
        onForeground = {
            androidNfcController.onForeground()
        },
        onDispose = {
            androidNfcController.onBackground()
            androidNfcController.set(activity = null)
        }
    )
}
