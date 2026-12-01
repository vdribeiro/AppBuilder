package com.app.builder.ui.nfc

import androidx.compose.runtime.Composable
import com.app.builder.core.nfc.AppleNfcController
import com.app.builder.core.nfc.NfcController
import com.app.builder.ui.getTranslationState

@Composable
internal actual fun RegisterNfcControllerLifecycle(nfcController: NfcController) {
    val appleNfcController = nfcController as? AppleNfcController ?: return
    val translations = getTranslationState()
    appleNfcController.set(
        messages = AppleNfcController.Messages(
            scanning = translations["nfc_scan_tag"].orEmpty(),
            writing = translations["nfc_status_writing"].orEmpty(),
            read = translations["nfc_tag_read"].orEmpty(),
            written = translations["nfc_tag_written"].orEmpty(),
            readFailed = translations["nfc_tag_read_failed"].orEmpty(),
            writeFailed = translations["nfc_tag_write_failed"].orEmpty()
        )
    )
}
