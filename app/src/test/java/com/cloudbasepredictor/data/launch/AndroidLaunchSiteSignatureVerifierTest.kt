package com.cloudbasepredictor.data.launch

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class AndroidLaunchSiteSignatureVerifierTest {
    @Test
    fun acceptsThePublishersIndexAndRefusesAChangedByte() = runBlocking {
        val index = fixture("index.json")
        val signature = fixture("index.json.sig")
        val verifier = AndroidLaunchSiteSignatureVerifier()

        assertTrue(verifier.verify(PUBLISHED_LAUNCH_SITES_URL, index, signature))
        index[0] = (index[0].toInt() xor 1).toByte()
        assertFalse(verifier.verify(PUBLISHED_LAUNCH_SITES_URL, index, signature))
    }

    @Test
    fun acceptsEitherConfiguredKey() = runBlocking {
        val keys = List(2) { KeyPairGenerator.getInstance("Ed25519").generateKeyPair() }
        val publicKeys = keys.map { Base64.getEncoder().encodeToString(it.public.encoded) }
        val verifier = AndroidLaunchSiteSignatureVerifier(publicKeys)
        val message = "A manifest".encodeToByteArray()

        keys.forEach { key ->
            val signature = Signature.getInstance("Ed25519").run {
                initSign(key.private)
                update(message)
                sign()
            }
            assertTrue(verifier.verify(PUBLISHED_LAUNCH_SITES_URL, message, signature))
        }
    }

    private fun fixture(path: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/launch-sites/$path")).use { it.readBytes() }
}
