package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URLS
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowserLaunchSiteCryptoTest {
    @Test
    fun aFalseWebCryptoSignatureIsNotTreatedAsUnsupported() = runTest {
        val result = verifyBrowserEd25519("manifest".encodeToByteArray(), ByteArray(SIGNATURE_BYTES))
        assertEquals(BrowserEd25519Result.INVALID, result)
    }

    @Test
    fun nativeWebCryptoVerifiesThePublishersIndexAndRejectsOneChangedByte() = runTest {
        val index = Base64.decode(SIGNED_INDEX)
        val signature = Base64.decode(INDEX_SIGNATURE)
        assertEquals(BrowserEd25519Result.VALID, verifyBrowserEd25519(index, signature))
        index[0] = (index[0].toInt() xor 1).toByte()
        assertEquals(BrowserEd25519Result.INVALID, verifyBrowserEd25519(index, signature))
    }

    @Test
    fun unsignedCompatibilityRequiresThePrimaryAddressAndThePublishedApp() {
        val (primary, mirror) = PUBLISHED_LAUNCH_SITES_URLS
        val publishedApp = "https://cloudbasepredictor.github.io"
        val otherOrigin = "https://openlaunches.org"
        assertTrue(allowsUnsignedLaunchSiteManifest(primary, publishedApp))
        assertFalse(allowsUnsignedLaunchSiteManifest(primary, otherOrigin))
        assertFalse(allowsUnsignedLaunchSiteManifest(mirror, publishedApp))
        assertFalse(allowsUnsignedLaunchSiteManifest(mirror, otherOrigin))
    }

    private companion object {
        const val SIGNATURE_BYTES = 64
    }
}
