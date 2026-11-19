package com.musicglass.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** How far Windows may go to check a signing certificate's revocation (report F4: an explicit policy, not a default). */
internal enum class RevocationPolicy {
    /** No revocation check and no network: the development and test setting. */
    None,
    /** Revocation of the whole chain from Windows' cache only; an uncached answer fails closed. */
    CacheOnly,
    /** Revocation of the whole chain, fetched online when needed. */
    Online,
}

/**
 * A publisher the owner trusts to sign Riff's installers, by the SHA-256 of its signing certificate. The set given to
 * [WindowsAuthenticodeVerifier] carries the current certificate and, during a rotation, the next one too.
 */
internal data class PublisherPin(val name: String, val certificateSha256: String) {
    init { require(Regex("[0-9a-f]{64}").matches(certificateSha256)) { "pin must be lower-case SHA-256 hex" } }
}

/** Report F1: an installer that passed size, hash, Authenticode and publisher checks. Only the verifier mints one. */
internal class AuthenticatedInstaller private constructor(val staged: StagedArtifact, val publisher: PublisherPin) {
    internal companion object { fun mint(staged: StagedArtifact, publisher: PublisherPin) = AuthenticatedInstaller(staged, publisher) }
}

/**
 * PLAN.md Task 11.4 (P5-03): checks a staged installer with Windows' own WinVerifyTrust, then pins its signer. The
 * staged bytes are re-read first, so nothing swapped on disk since the download is accepted. An unsigned or broken
 * signature, or a publisher outside [publishers], is rejected; there is no unsigned path to install.
 */
internal class WindowsAuthenticodeVerifier(
    private val staging: VerifiedStagingStore,
    publishers: Set<PublisherPin>,
    private val revocation: RevocationPolicy = RevocationPolicy.Online,
) {
    private val publishers = publishers.toSet()
    init { require(this.publishers.isNotEmpty()) { "no trusted publisher" } }

    fun verify(staged: StagedArtifact): AuthenticatedInstaller {
        staging.revalidate(staged)
        val signer = Authenticode.verify(staged.file, revocation)
        val pin = publishers.firstOrNull { it.certificateSha256 == signer.sha256 }
            ?: throw UpdateTransportException(UpdateTransportError.PUBLISHER_MISMATCH, signer.subject)
        staging.revalidate(staged) // the check above read the file; make sure it is still the staged one
        return AuthenticatedInstaller.mint(staged, pin)
    }
}

/** The signing certificate WinVerifyTrust accepted. */
internal class AuthenticodeSigner(val subject: String, val sha256: String)

/** WinVerifyTrust through JNA (no new library), plus reading the signer's certificate from the verified state. */
internal object Authenticode {
    private const val WTD_UI_NONE = 2
    private const val WTD_REVOKE_NONE = 0
    private const val WTD_REVOKE_WHOLECHAIN = 1
    private const val WTD_CHOICE_FILE = 1
    private const val WTD_STATEACTION_VERIFY = 1
    private const val WTD_STATEACTION_CLOSE = 2
    private const val WTD_REVOCATION_CHECK_NONE = 0x10
    private const val WTD_REVOCATION_CHECK_CHAIN = 0x40
    private const val WTD_CACHE_ONLY_URL_RETRIEVAL = 0x1000
    private const val TRUST_E_NOSIGNATURE = 0x800B0100.toInt()
    private const val TRUST_E_SUBJECT_FORM_UNKNOWN = 0x800B0003.toInt()
    private const val TRUST_E_PROVIDER_UNKNOWN = 0x800B0001.toInt()

    @Structure.FieldOrder("Data1", "Data2", "Data3", "Data4")
    class Guid : Structure() {
        @JvmField var Data1 = 0x00AAC56B; @JvmField var Data2: Short = 0xCD44.toShort(); @JvmField var Data3: Short = 0x11D0
        @JvmField var Data4 = byteArrayOf(0x8C.toByte(), 0xC2.toByte(), 0x00, 0xC0.toByte(), 0x4F, 0xC2.toByte(), 0x95.toByte(), 0xEE.toByte())
    }

    @Structure.FieldOrder("cbStruct", "pcwszFilePath", "hFile", "pgKnownSubject")
    class FileInfo : Structure() {
        @JvmField var cbStruct = 0; @JvmField var pcwszFilePath: WString? = null
        @JvmField var hFile: Pointer? = null; @JvmField var pgKnownSubject: Pointer? = null
    }

    @Structure.FieldOrder("cbStruct", "pPolicyCallbackData", "pSIPClientData", "dwUIChoice", "fdwRevocationChecks",
        "dwUnionChoice", "pFile", "dwStateAction", "hWVTStateData", "pwszURLReference", "dwProvFlags", "dwUIContext",
        "pSignatureSettings")
    class TrustData : Structure() {
        @JvmField var cbStruct = 0; @JvmField var pPolicyCallbackData: Pointer? = null; @JvmField var pSIPClientData: Pointer? = null
        @JvmField var dwUIChoice = 0; @JvmField var fdwRevocationChecks = 0; @JvmField var dwUnionChoice = 0
        @JvmField var pFile: Pointer? = null; @JvmField var dwStateAction = 0; @JvmField var hWVTStateData: Pointer? = null
        @JvmField var pwszURLReference: Pointer? = null; @JvmField var dwProvFlags = 0; @JvmField var dwUIContext = 0
        @JvmField var pSignatureSettings: Pointer? = null
    }

    private interface Wintrust : StdCallLibrary {
        fun WinVerifyTrust(hwnd: Pointer?, action: Guid, data: TrustData): Int
        fun WTHelperProvDataFromStateData(state: Pointer?): Pointer?
        fun WTHelperGetProvSignerFromChain(provData: Pointer?, signer: Int, counterSigner: Boolean, counterIndex: Int): Pointer?
        fun WTHelperGetProvCertFromChain(signer: Pointer?, cert: Int): Pointer?
    }

    private val library: Wintrust? by lazy {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) null
        else runCatching { Native.load("wintrust", Wintrust::class.java) }.getOrNull()
    }

    fun verify(file: File, revocation: RevocationPolicy): AuthenticodeSigner {
        val api = library ?: throw UpdateTransportException(UpdateTransportError.UNAVAILABLE, "WinVerifyTrust unavailable")
        val path = WString(file.absolutePath)
        val info = FileInfo().apply { cbStruct = size(); pcwszFilePath = path; write() }
        val data = TrustData().apply {
            cbStruct = size(); dwUIChoice = WTD_UI_NONE; dwUnionChoice = WTD_CHOICE_FILE; pFile = info.pointer
            dwStateAction = WTD_STATEACTION_VERIFY
            when (revocation) {
                RevocationPolicy.None -> { fdwRevocationChecks = WTD_REVOKE_NONE; dwProvFlags = WTD_REVOCATION_CHECK_NONE or WTD_CACHE_ONLY_URL_RETRIEVAL }
                RevocationPolicy.CacheOnly -> { fdwRevocationChecks = WTD_REVOKE_WHOLECHAIN; dwProvFlags = WTD_REVOCATION_CHECK_CHAIN or WTD_CACHE_ONLY_URL_RETRIEVAL }
                RevocationPolicy.Online -> { fdwRevocationChecks = WTD_REVOKE_WHOLECHAIN; dwProvFlags = WTD_REVOCATION_CHECK_CHAIN }
            }
        }
        val action = Guid()
        val invalidHandle = Pointer.createConstant(-1L)
        val status = api.WinVerifyTrust(invalidHandle, action, data)
        try {
            if (status == TRUST_E_NOSIGNATURE || status == TRUST_E_SUBJECT_FORM_UNKNOWN || status == TRUST_E_PROVIDER_UNKNOWN)
                throw UpdateTransportException(UpdateTransportError.NOT_SIGNED, "0x%08X".format(status))
            if (status != 0) throw UpdateTransportException(UpdateTransportError.BAD_SIGNATURE, "0x%08X".format(status))
            val certificate = signerCertificate(api, data.hWVTStateData)
                ?: throw UpdateTransportException(UpdateTransportError.BAD_SIGNATURE, "no signer certificate")
            val sha = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }
            return AuthenticodeSigner(certificate.subjectX500Principal.name, sha)
        } finally {
            data.dwStateAction = WTD_STATEACTION_CLOSE
            api.WinVerifyTrust(invalidHandle, action, data)
        }
    }

    private fun signerCertificate(api: Wintrust, state: Pointer?): X509Certificate? {
        val provider = api.WTHelperProvDataFromStateData(state) ?: return null
        val signer = api.WTHelperGetProvSignerFromChain(provider, 0, false, 0) ?: return null
        val providerCert = api.WTHelperGetProvCertFromChain(signer, 0) ?: return null
        // CRYPT_PROVIDER_CERT { DWORD cbStruct; PCCERT_CONTEXT pCert; ... } and
        // CERT_CONTEXT { DWORD dwCertEncodingType; BYTE* pbCertEncoded; DWORD cbCertEncoded; ... } on x64.
        val context = providerCert.getPointer(Native.POINTER_SIZE.toLong()) ?: return null
        val encoded = context.getPointer(Native.POINTER_SIZE.toLong()) ?: return null
        val length = context.getInt(2L * Native.POINTER_SIZE)
        if (length <= 0 || length > 64 * 1024) return null
        val bytes = encoded.getByteArray(0, length)
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
    }

}
