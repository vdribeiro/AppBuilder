package com.app.builder.core.nfc

import kotlinx.cinterop.ObjCSignatureOverride
import platform.CoreNFC.NFCFeliCaTagProtocol
import platform.CoreNFC.NFCISO15693TagProtocol
import platform.CoreNFC.NFCISO7816TagProtocol
import platform.CoreNFC.NFCMiFareTagProtocol
import platform.CoreNFC.NFCNDEFMessage
import platform.CoreNFC.NFCNDEFPayload
import platform.CoreNFC.NFCNDEFReaderSession
import platform.CoreNFC.NFCNDEFReaderSessionDelegateProtocol
import platform.CoreNFC.NFCNDEFStatusReadWrite
import platform.CoreNFC.NFCNDEFTagProtocol
import platform.CoreNFC.NFCTypeNameFormatMedia
import platform.CoreNFC.wellKnownTypeTextPayloadWithString
import platform.CoreNFC.wellKnownTypeURIPayloadWithString
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.darwin.NSObject
import com.app.builder.NfcInfo
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.toByteArray
import com.app.builder.toHex
import com.app.builder.toNSData

/** Apple [NfcController] implementation backed by Core NFC's [NFCNDEFReaderSession]. */
@ExcludeFromTesting
internal class AppleNfcController: NfcController() {

    /** The active reader session, while a scan or write is in progress. */
    private var session: NFCNDEFReaderSession? = null
    /** The delegate backing [session], kept alive for the session's lifetime since [NFCNDEFReaderSession.delegate] is a weak reference. */
    private var delegate: ReaderDelegate? = null
    /** The texts shown on the system NFC sheet. */
    private var messages: Messages = Messages()

    override val available: Boolean = NFCNDEFReaderSession.readingAvailable

    override fun platformDispose() {
        super.platformDispose()
        session = null
        delegate = null
    }

    override fun platformStop() {
        super.platformStop()
        session?.invalidateSession()
        session = null
        delegate = null
    }

    override fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {
        super.platformRead(dispatch = dispatch, onResult = onResult)
        scan(message = messages.scanning, onTag = { tag, session -> readTag(tag = tag, session = session, dispatch = dispatch, onResult = onResult) })
    }

    override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
        super.platformWrite(records = records, onResult = onResult)
        scan(message = messages.writing, onTag = { tag, session -> writeTag(tag = tag, session = session, records = records, onResult = onResult) })
    }

    /**
     * Begins a new [NFCNDEFReaderSession], replacing [session]/[delegate] with the new instances.
     *
     * @param message The text the session shows while it waits for a tag.
     * @param onTag Invoked with each tag the session detects and the session itself.
     */
    private fun scan(message: String, onTag: (NFCNDEFTagProtocol, NFCNDEFReaderSession) -> Unit) {
        val newDelegate = ReaderDelegate(
            onTag = onTag,
            onInvalidate = { session -> if (this.session === session) stop() }
        )
        val newSession = NFCNDEFReaderSession(
            delegate = newDelegate,
            queue = null,
            invalidateAfterFirstRead = false
        ).apply {
            alertMessage = message
            beginSession()
        }
        session = newSession
        delegate = newDelegate
    }

    /**
     * Connects to [tag], reads its NDEF status and message, sends the read tag to [TagProvider] if [dispatch] is true and ends the session.
     *
     * @param tag The tag to read.
     * @param session The active reader session.
     * @param dispatch Whether the read tag is sent to [TagProvider].
     * @param onResult Invoked with the read tag or the failure.
     */
    private fun readTag(
        tag: NFCNDEFTagProtocol,
        session: NFCNDEFReaderSession,
        dispatch: Boolean,
        onResult: (Result) -> Unit
    ) {
        session.connectToTag(tag = tag) { connectError ->
            if (connectError != null) {
                invalidateSession(
                    session = session,
                    message = "Unable to connect to tag",
                    error = connectError,
                    onResult = onResult,
                    result = Result.ReadFailed
                )
                return@connectToTag
            }

            tag.queryNDEFStatusWithCompletionHandler { status, capacity, statusError ->
                tag.readNDEFWithCompletionHandler { message, readError ->
                    if (readError != null) {
                        invalidateSession(
                            session = session,
                            message = "Unable to read tag",
                            error = readError,
                            onResult = onResult,
                            result = Result.ReadFailed
                        )
                        return@readNDEFWithCompletionHandler
                    }

                    val payloads = message?.records?.filterIsInstance<NFCNDEFPayload>() ?: emptyList()
                    val nfcTag = NfcTag(
                        id = tag.serialNumber(),
                        records = payloads.mapNotNull { it.toNfcRecord() },
                        contents = payloads.mapNotNull { NfcContent.from(format = it.typeNameFormat.toInt(), type = it.type.toByteArray(), payload = it.payload.toByteArray()) },
                        technologies = listOfNotNull(tag.technology()),
                        size = capacity.toInt().takeIf { statusError == null },
                        writable = (status == NFCNDEFStatusReadWrite).takeIf { statusError == null }
                    )
                    if (dispatch) TagProvider.sendTag(tag = nfcTag)
                    onResult(Result.Read(tag = nfcTag))

                    session.alertMessage = messages.read
                    session.invalidateSession()
                    stop()
                }
            }
        }
    }

    /**
     * Connects to [tag], writes [records] to it and ends the session.
     *
     * @param tag The tag to write to.
     * @param session The active reader session.
     * @param records The records to write.
     * @param onResult Invoked once the records are written or the write fails.
     */
    private fun writeTag(
        tag: NFCNDEFTagProtocol,
        session: NFCNDEFReaderSession,
        records: List<NfcRecord>,
        onResult: (Result) -> Unit
    ) {
        session.connectToTag(tag = tag) { connectError ->
            if (connectError != null) {
                invalidateSession(
                    session = session,
                    message = "Unable to connect to tag",
                    error = connectError,
                    onResult = onResult,
                    result = Result.WriteFailed
                )
                return@connectToTag
            }

            val message = NFCNDEFMessage(nDEFRecords = records.mapNotNull { it.toNdefPayload() })
            tag.writeNDEF(ndefMessage = message) { writeError ->
                if (writeError != null) {
                    invalidateSession(
                        session = session,
                        message = "Unable to write tag",
                        error = writeError,
                        onResult = onResult,
                        result = Result.WriteFailed
                    )
                    return@writeNDEF
                }

                onResult(Result.Written(id = tag.serialNumber(), records = records))
                session.alertMessage = messages.written
                session.invalidateSession()
                stop()
            }
        }
    }

    /**
     * Logs [error] under [message], invalidates [session] showing the user the failure text of [result] from [messages], reports [result] and returns to [State.Idle].
     *
     * @param session The session to invalidate.
     * @param message Logged alongside [error].
     * @param error The underlying Core NFC error.
     * @param onResult Invoked with [result].
     * @param result The failure to report.
     */
    private fun invalidateSession(
        session: NFCNDEFReaderSession,
        message: String,
        error: NSError? = null,
        onResult: (Result) -> Unit,
        result: Result
    ) {
        Telemetry.error(tag = TAG, message = message, throwable = error?.let { Throwable(message = it.localizedDescription) })
        session.invalidateSessionWithErrorMessage(errorMessage = if (result == Result.WriteFailed) messages.writeFailed else messages.readFailed)
        onResult(result)
        stop()
    }

    /**
     * Sets the texts shown on the system NFC sheet.
     *
     * @param messages The texts to show.
     */
    internal fun set(messages: Messages) {
        this.messages = messages
    }

    /**
     * The texts shown on the system NFC sheet.
     *
     * @property scanning Shown while a scan waits for a tag.
     * @property writing Shown while a write waits for a tag.
     * @property read Shown once a tag is read.
     * @property written Shown once a tag is written.
     * @property readFailed Shown when a tag can't be read.
     * @property writeFailed Shown when a tag can't be written.
     */
    internal data class Messages(
        val scanning: String = "",
        val writing: String = "",
        val read: String = "",
        val written: String = "",
        val readFailed: String = "",
        val writeFailed: String = "",
    )

    /**
     * Core NFC reader-session delegate.
     *
     * @property onTag Called with the first detected tag and its session whenever the session detects tags.
     * @property onInvalidate Called with the session once Core NFC invalidates it.
     */
    private class ReaderDelegate(
        private val onTag: (NFCNDEFTagProtocol, NFCNDEFReaderSession) -> Unit,
        private val onInvalidate: (NFCNDEFReaderSession) -> Unit,
    ): NSObject(), NFCNDEFReaderSessionDelegateProtocol {

        @ObjCSignatureOverride
        override fun readerSession(session: NFCNDEFReaderSession, didDetectTags: List<*>) {
            (didDetectTags.firstOrNull() as? NFCNDEFTagProtocol)?.let { onTag(it, session) }
        }

        @ObjCSignatureOverride
        override fun readerSession(session: NFCNDEFReaderSession, didDetectNDEFs: List<*>) {
        }

        override fun readerSession(session: NFCNDEFReaderSession, didInvalidateWithError: NSError) {
            Telemetry.error(tag = TAG, message = "NFC session invalidated: ${didInvalidateWithError.localizedDescription}")
            onInvalidate(session)
        }
    }

    /**
     * Extracts this tag's serial number from its concrete Core NFC tag subtype.
     *
     * @return The identifier or an empty string if the concrete type isn't recognized, or exposes no serial number.
     */
    private fun NFCNDEFTagProtocol.serialNumber(): String {
        val identifier = when (this) {
            is NFCMiFareTagProtocol -> identifier
            is NFCISO7816TagProtocol -> identifier
            is NFCISO15693TagProtocol -> identifier
            is NFCFeliCaTagProtocol -> currentIDm
            else -> null
        }
        return identifier?.toByteArray()?.toHex().orEmpty()
    }

    /**
     * Names this tag's technology from its concrete Core NFC tag subtype.
     *
     * @return The technology, or null if the concrete type isn't recognized.
     */
    private fun NFCNDEFTagProtocol.technology(): String? = when (this) {
        is NFCMiFareTagProtocol -> "MIFARE"
        is NFCISO7816TagProtocol -> "ISO 7816"
        is NFCISO15693TagProtocol -> "ISO 15693"
        is NFCFeliCaTagProtocol -> "FeliCa"
        else -> null
    }

    /**
     * Converts a Core NFC [NFCNDEFPayload] read from a tag to an [NfcRecord]: the decoded instruction for a payload of this app's mime type, a [NfcRecord.Raw] for a URI, text or mime payload of any app.
     *
     * @return The decoded [NfcRecord], or null if this isn't a matching/valid record.
     */
    private fun NFCNDEFPayload.toNfcRecord(): NfcRecord? = runCatching {
        val instruction = typeNameFormat == NFCTypeNameFormatMedia && type.toByteArray().decodeToString() == NfcInfo.NFC_ACTION_MIME_TYPE
        if (!instruction) return NfcContent.raw(format = typeNameFormat.toInt(), type = type.toByteArray(), payload = payload.toByteArray())
        decode<NfcRecord>(value = payload.toByteArray().decodeToString())
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable parse payload", throwable = it)
    }.getOrNull()

    /**
     * Converts an [NfcRecord] to a Core NFC [NFCNDEFPayload]: the standard payload of its format for a [NfcRecord.Raw], a payload of this app's mime type otherwise.
     *
     * @return The converted [NFCNDEFPayload], or null on error.
     */
    private fun NfcRecord.toNdefPayload(): NFCNDEFPayload? = runCatching {
        if (this is NfcRecord.Raw) return@runCatching when (format) {
            NfcRecord.Raw.Format.URI -> NFCNDEFPayload.wellKnownTypeURIPayloadWithString(content)
            NfcRecord.Raw.Format.TEXT -> NFCNDEFPayload.wellKnownTypeTextPayloadWithString(text = content, locale = NSLocale.currentLocale)
            NfcRecord.Raw.Format.MIME -> NFCNDEFPayload(
                format = NFCTypeNameFormatMedia,
                type = mimeType.encodeToByteArray().toNSData(),
                identifier = NSData(),
                payload = content.encodeToByteArray().toNSData(),
            )
        }
        val json = encode(value = this) ?: error(message = "Unable to encode NfcAction")
        NFCNDEFPayload(
            format = NFCTypeNameFormatMedia,
            type = NfcInfo.NFC_ACTION_MIME_TYPE.encodeToByteArray().toNSData(),
            identifier = NSData(),
            payload = json.encodeToByteArray().toNSData(),
        )
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable parse record", throwable = it)
    }.getOrNull()

    companion object {
        private const val TAG = "AppleNfcController"
    }
}

internal actual fun createNfcController(): NfcController = AppleNfcController()
