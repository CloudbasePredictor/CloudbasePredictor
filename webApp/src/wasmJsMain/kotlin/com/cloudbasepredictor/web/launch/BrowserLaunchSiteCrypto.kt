@file:OptIn(ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LAUNCH_SITE_PUBLIC_KEYS
import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URL
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlin.io.encoding.Base64
import kotlin.js.Promise

internal suspend fun verifyBrowserLaunchSiteManifest(
    baseUrl: String,
    manifest: ByteArray,
    signature: ByteArray,
): Boolean = when (verifyBrowserEd25519(manifest, signature)) {
    BrowserEd25519Result.VALID -> true
    BrowserEd25519Result.INVALID -> false
    BrowserEd25519Result.UNSUPPORTED ->
        baseUrl == PUBLISHED_LAUNCH_SITES_URL && window.location.origin == "https://cloudbasepredictor.github.io"
}

internal enum class BrowserEd25519Result { VALID, INVALID, UNSUPPORTED }

internal suspend fun verifyBrowserEd25519(
    bytes: ByteArray,
    signature: ByteArray,
): BrowserEd25519Result {
    val message = Base64.encode(bytes)
    val rawSignature = Base64.encode(signature)
    var checked = false
    for (key in LAUNCH_SITE_PUBLIC_KEYS) {
        when (verifyEd25519(key, message, rawSignature).await<JsString>().toString()) {
            "valid" -> return BrowserEd25519Result.VALID
            "invalid" -> checked = true
            "unsupported" -> Unit
            else -> error("Unexpected WebCrypto verification result.")
        }
    }
    return if (checked) BrowserEd25519Result.INVALID else BrowserEd25519Result.UNSUPPORTED
}

internal suspend fun browserLaunchSiteSha256(bytes: ByteArray): String =
    sha256(Base64.encode(bytes)).await<JsString>().toString()

private fun verifyEd25519(key: String, message: String, signature: String): Promise<JsString> = js(
    """(async () => {
        const bytes = text => Uint8Array.from(atob(text), character => character.charCodeAt(0));
        const subtle = globalThis.crypto.subtle;
        try {
            const publicKey = await subtle.importKey("spki", bytes(key), "Ed25519", false, ["verify"]);
            return await subtle.verify("Ed25519", publicKey, bytes(signature), bytes(message)) ? "valid" : "invalid";
        } catch (error) {
            if (error.name === "NotSupportedError") return "unsupported";
            throw error;
        }
    })()""",
)

private fun sha256(message: String): Promise<JsString> = js(
    """(async () => {
        const bytes = Uint8Array.from(atob(message), character => character.charCodeAt(0));
        const digest = await globalThis.crypto.subtle.digest("SHA-256", bytes);
        return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
    })()""",
)
