package com.app.builder.core.nfc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import android.app.Activity
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import com.app.builder.NfcInfo
import com.app.builder.applicationContext
import com.app.builder.core.flow.Dispatcher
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
    /** The current foreground activity. */
    private var activity: Activity? = null

    override val available: Boolean = adapter != null && adapter.isEnabled

    override fun platformDispose() {
        super.platformDispose()
        activity = null
    }

    override fun platformStop() {
        super.platformStop()
        val activity = this.activity ?: error(message = "No activity")
        val nfcAdapter = adapter ?: error(message = "No adapter")
        nfcAdapter.disableReaderMode(activity)
    }

    override fun platformRead(onResult: (Result) -> Unit) {
        super.platformRead(onResult = onResult)
        scan(onTag = { readTag(tag = it, onResult = onResult) })
    }

    override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
        super.platformWrite(records = records, onResult = onResult)
        scan(onTag = { writeTag(tag = it, records = records, onResult = onResult) })
    }

    /**
     * Enables reader mode against the current foreground activity, targeting NDEF-capable tag technologies.
     *
     * @param onTag Invoked with each tag detected while reader mode is enabled.
     */
    private fun scan(onTag: (Tag) -> Unit) {
        val activity = this.activity ?: error(message = "No activity")
        val nfcAdapter = adapter ?: error(message = "No adapter")
        val flags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        val readerCallback = NfcAdapter.ReaderCallback { tag -> onTag(tag) }
        nfcAdapter.enableReaderMode(activity, readerCallback, flags, null)
    }

    /**
     * Reads [tag]'s NDEF content.
     *
     * @param tag The tag to read.
     * @param onResult Invoked with the outcome of the read.
     */
    private fun readTag(tag: Tag, onResult: (Result) -> Unit) {
        if (!mutex.tryLock()) return
        scope.launch(context = Dispatcher.IO) {
            try {
                val nfcTag = tag.toNfcTag()
                TagProvider.sendTag(tag = nfcTag)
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
     * Writes [records] to [tag], formatting it first if it isn't already NDEF-formatted.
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
                val nfcTag = NfcTag(id = tag.id.toHex(), records = records)
                onResult(Result.Written(tag = nfcTag))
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
     * Converts an [NfcRecord] to a platform [NdefRecord].
     *
     * @return The corresponding [NdefRecord], or null on error.
     */
    private fun NfcRecord.toNdefRecord(): NdefRecord? = runCatching {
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

        /**
         * Reads this [Tag]'s NDEF content into an [NfcTag].
         *
         * @return The decoded [NfcTag].
         */
        internal suspend fun Tag.toNfcTag(): NfcTag = withContext(context = Dispatcher.IO) {
            val records = when (val ndef = Ndef.get(this@toNfcTag)) {
                null -> emptyList()
                else -> ndef.use {
                    it.connect()
                    it.ndefMessage?.records?.mapNotNull { record -> record.toNfcRecord() } ?: emptyList()
                }
            }
            NfcTag(id = id.toHex(), records = records)
        }

        /**
         * Converts a NDEF record to a [NfcRecord], if it carries this app's mime type and decodes successfully.
         *
         * @return The decoded [NfcRecord], or null if this isn't a matching/valid record.
         */
        private fun NdefRecord.toNfcRecord(): NfcRecord? = runCatching {
            if (tnf != NdefRecord.TNF_MIME_MEDIA) return null
            if (String(bytes = type, charset = Charsets.US_ASCII) != NfcInfo.NFC_ACTION_MIME_TYPE) return null
            return decode<NfcRecord>(value = payload.decodeToString())
        }.onFailure {
            Telemetry.error(tag = "AndroidNfc", message = "Unable parse payload", throwable = it)
        }.getOrNull()
    }
}

internal actual fun createNfcController(): NfcController = AndroidNfcController()
