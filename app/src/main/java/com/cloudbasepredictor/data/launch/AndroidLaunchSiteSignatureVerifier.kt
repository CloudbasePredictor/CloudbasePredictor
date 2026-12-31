package com.cloudbasepredictor.data.launch

import org.bouncycastle.math.ec.rfc8032.Ed25519
import kotlin.io.encoding.Base64

/** Uses the lightweight implementation on every Android version, without registering a security provider. */
internal class AndroidLaunchSiteSignatureVerifier(
    spkiKeys: List<String> = LAUNCH_SITE_PUBLIC_KEYS,
) : LaunchSiteSignatureVerifier {
    private val keys = spkiKeys.map { Base64.decode(it).takeLast(Ed25519.PUBLIC_KEY_SIZE).toByteArray() }

    override suspend fun verify(baseUrl: String, manifest: ByteArray, signature: ByteArray): Boolean =
        signature.size == Ed25519.SIGNATURE_SIZE && keys.any {
            Ed25519.verify(signature, 0, it, 0, manifest, 0, manifest.size)
        }
}
