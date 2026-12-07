package com.app.builder.core.nfc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import android.app.Activity
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import com.app.builder.NfcInfo
import com.app.builder.applicationContext
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.hardware.Hardware
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.toHex

/** Android [NfcController] implementation backed by [NfcAdapter]. */
@ExcludeFromTesting
internal class AndroidNfcController: NfcController() {

    /** Scope for working with nfc tags. */
    private val scope = CoroutineScope(context = SupervisorJob())
    /** Guards against overlapping reads/writes racing each other against the same tag's hardware I/O channel. */
    private val mutex = Mutex()
    /** The device's NFC adapter, or null if the device has no NFC hardware. */
    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(applicationContext)
    /** The current foreground activity, or null while none is attached. */
    private var activity: Activity? = null
    /** Handles the tags detected during the active scan or write session, or null while there is none. */
    @Volatile
    private var onTag: ((Tag) -> Unit)? = null
    /** Whether the application is in the foreground. */
    @Volatile
    private var foreground: Boolean = false
    /** Enables reader mode again each time NFC is switched on or off, while the application is in the foreground. */
    private val enabledJob: Job = scope.launch(context = Dispatcher.Main) {
        Hardware.NFC.enabledFlow.collect { if (foreground) enableReaderMode() }
    }

    override val available: Boolean = adapter != null && adapter.isEnabled

    override fun platformDispose() {
        super.platformDispose()
        enabledJob.cancel()
        activity = null
    }

    override fun platformStop() {
        super.platformStop()
        onTag = null
    }

    override fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {
        super.platformRead(dispatch = dispatch, onResult = onResult)
        onTag = { readTag(tag = it, dispatch = dispatch, onResult = onResult) }
    }

    override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
        super.platformWrite(records = records, onResult = onResult)
        onTag = { writeTag(tag = it, records = records, onResult = onResult) }
    }

    /** Enables reader mode. */
    internal fun onForeground() {
        foreground = true
        enableReaderMode()
    }

    /** Stops the active session and disables reader mode. */
    internal fun onBackground() {
        foreground = false
        stop()
        disableReaderMode()
    }

    /**
     * Enables reader mode against the current foreground activity for NFC-A, NFC-B, NFC-F and NFC-V tags.
     * While NFC is enabled, each detected tag goes to the active scan or write session, or to [TagProvider] while there is none.
     * While NFC is not enabled, detected tags are ignored without the platform sounds and without reading them.
     * Does nothing without an attached activity or an adapter.
     */
    private fun enableReaderMode() {
        val activity = this.activity ?: return
        val nfcAdapter = adapter ?: return
        val technologies = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V
        val flags = when {
            Hardware.NFC.enabled -> technologies
            else -> technologies or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        }
        val readerCallback = NfcAdapter.ReaderCallback { tag ->
            if (!Hardware.NFC.enabled) return@ReaderCallback
            onTag?.let { it(tag) } ?: sendTag(tag = tag)
        }
        runCatching {
            nfcAdapter.enableReaderMode(activity, readerCallback, flags, null)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to enable reader mode", throwable = it)
        }
    }

    /** Disables reader mode against the current foreground activity. Does nothing without an attached activity or an adapter. */
    private fun disableReaderMode() {
        val activity = this.activity ?: return
        val nfcAdapter = adapter ?: return
        runCatching {
            nfcAdapter.disableReaderMode(activity)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to disable reader mode", throwable = it)
        }
    }

    /**
     * Reads [tag]'s NDEF content and sends it to [TagProvider]. The tag is ignored while another tag is being handled.
     *
     * @param tag The tag to read.
     */
    private fun sendTag(tag: Tag) {
        if (!mutex.tryLock()) return
        scope.launch(context = Dispatcher.IO) {
            try {
                val nfcTag = tag.toNfcTag()
                TagProvider.sendTag(tag = nfcTag)
            } catch (throwable: Throwable) {
                Telemetry.error(tag = TAG, message = "Unable to read tag", throwable = throwable)
            } finally {
                mutex.unlock()
            }
        }
    }

    /**
     * Reads [tag]'s NDEF content, sends it to [TagProvider] if [dispatch] is true and stops the session. The tag is ignored while another tag is being handled.
     *
     * @param tag The tag to read.
     * @param dispatch Whether the read tag is sent to [TagProvider].
     * @param onResult Invoked with the outcome of the read.
     */
    private fun readTag(tag: Tag, dispatch: Boolean, onResult: (Result) -> Unit) {
        if (!mutex.tryLock()) return
        scope.launch(context = Dispatcher.IO) {
            try {
                val nfcTag = tag.toNfcTag()
                if (dispatch) TagProvider.sendTag(tag = nfcTag)
                onResult(Result.Read(tag = nfcTag))
            } catch (throwable: Throwable) {
                Telemetry.error(tag = TAG, message = "Unable to read tag", throwable = throwable)
                onResult(Result.ReadFailed)
            } finally {
                stop()
                mutex.unlock()
            }
        }
    }

    /**
     * Writes [records] to [tag], formatting it first if it isn't already NDEF-formatted, and stops the session. The tag is ignored while another tag is being handled.
     *
     * @param tag The tag to write to.
     * @param records The records to write.
     * @param onResult Invoked with the outcome of the write.
     */
    private fun writeTag(tag: Tag, records: List<NfcRecord>, onResult: (Result) -> Unit) {
        if (!mutex.tryLock()) return
        scope.launch(context = Dispatcher.IO) {
            try {
                val message = NdefMessage(records.mapNotNull { it.toNdefRecord() }.toTypedArray())
                when (val ndef = Ndef.get(tag)) {
                    null -> NdefFormatable.get(tag)?.use {
                        it.connect()
                        it.format(message)
                    } ?: error(message = "Tag does not support NDEF")

                    else -> ndef.use {
                        it.connect()
                        check(value = it.isWritable) { "Tag is read-only" }
                        check(value = message.toByteArray().size <= it.maxSize) { "NDEF message is too large for this tag" }
                        it.writeNdefMessage(message)
                    }
                }
                onResult(Result.Written(id = tag.id.toHex(), records = records))
            } catch (throwable: Throwable) {
                Telemetry.error(tag = TAG, message = "Unable to write tag", throwable = throwable)
                onResult(Result.WriteFailed)
            } finally {
                stop()
                mutex.unlock()
            }
        }
    }

    /**
     * Attaches or detaches the foreground [Activity] hosting this [NfcController].
     *
     * @param activity The current foreground activity, or null to detach.
     */
    internal fun set(activity: Activity?) {
        this.activity = activity
    }

    /**
     * Converts an [NfcRecord] to a platform [NdefRecord]: the standard record of its format for a [NfcRecord.Raw], a record of this app's mime type otherwise.
     *
     * @return The corresponding [NdefRecord], or null on error.
     */
    private fun NfcRecord.toNdefRecord(): NdefRecord? = runCatching {
        if (this is NfcRecord.Raw) return@runCatching when (format) {
            NfcRecord.Raw.Format.URI -> NdefRecord.createUri(content)
            NfcRecord.Raw.Format.TEXT -> NdefRecord.createTextRecord(null, content)
            NfcRecord.Raw.Format.MIME -> NdefRecord.createMime(mimeType, content.encodeToByteArray())
        }
        val json = encode(value = this) ?: error(message = "Unable to encode NfcRecord")
        NdefRecord.createMime(
            NfcInfo.NFC_ACTION_MIME_TYPE,
            json.encodeToByteArray()
        )
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable parse record", throwable = it)
    }.getOrNull()

    companion object {
        private const val TAG = "AndroidNfcController"
        /** The NTAG21x and MIFARE Ultralight EV1 command that returns the version of the tag. */
        private const val GET_VERSION: Byte = 0x60

        /**
         * Reads this [Tag]'s NDEF content, technologies, size, writable flag and password protection into an [NfcTag].
         *
         * @return The decoded [NfcTag], without records if this tag isn't NDEF-formatted.
         */
        internal suspend fun Tag.toNfcTag(): NfcTag = withContext(context = Dispatcher.IO) {
            val ndef = Ndef.get(this@toNfcTag)
            val size = ndef?.maxSize
            val writable = ndef?.isWritable
            val records = ndef?.use {
                it.connect()
                it.ndefMessage?.records?.toList()
            } ?: emptyList()
            NfcTag(
                id = id.toHex(),
                records = records.mapNotNull { it.toNfcRecord() },
                contents = records.mapNotNull { NfcContent.from(format = it.tnf.toInt(), type = it.type, payload = it.payload) },
                technologies = techList.map { it.substringAfterLast(delimiter = '.') },
                size = size,
                writable = writable,
                passwordProtected = passwordProtected()
            )
        }

        /**
         * Reads whether writing to this tag's memory requires a password, from the configuration pages of an NTAG21x or MIFARE Ultralight EV1 tag.
         *
         * @return Whether a password is required, or null if this tag isn't one of those types or its configuration can't be read.
         */
        private fun Tag.passwordProtected(): Boolean? = runCatching {
            val ultralight = MifareUltralight.get(this) ?: return null
            ultralight.use {
                it.connect()
                val version = it.transceive(byteArrayOf(GET_VERSION))
                val configPage = when (version.getOrNull(index = 6)?.toInt()) {
                    0x0B -> 0x10
                    0x0E -> 0x25
                    0x0F -> 0x29
                    0x11 -> 0x83
                    0x13 -> 0xE3
                    else -> return null
                }
                val firstProtectedPage = it.readPages(configPage)[3].toInt() and 0xFF
                firstProtectedPage < configPage
            }
        }.getOrNull()

        /**
         * Converts a NDEF record to a [NfcRecord]: the decoded instruction for a record of this app's mime type, a [NfcRecord.Raw] for a URI, text or mime record of any app.
         *
         * @return The decoded [NfcRecord], or null if this isn't a matching/valid record.
         */
        private fun NdefRecord.toNfcRecord(): NfcRecord? = runCatching {
            val instruction = tnf == NdefRecord.TNF_MIME_MEDIA && String(bytes = type, charset = Charsets.US_ASCII) == NfcInfo.NFC_ACTION_MIME_TYPE
            if (!instruction) return NfcContent.raw(format = tnf.toInt(), type = type, payload = payload)
            return decode<NfcRecord>(value = payload.decodeToString())
        }.onFailure {
            Telemetry.error(tag = "AndroidNfc", message = "Unable parse payload", throwable = it)
        }.getOrNull()
    }
}

internal actual fun createNfcController(): NfcController = AndroidNfcController()
