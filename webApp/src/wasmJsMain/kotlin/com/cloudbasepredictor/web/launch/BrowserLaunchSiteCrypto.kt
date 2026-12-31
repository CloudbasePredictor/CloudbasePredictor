@file:OptIn(ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LAUNCH_SITE_PUBLIC_KEYS
import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URL
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.khronos.webgl.Uint8Array
import kotlin.js.Promise

internal suspend fun verifyBrowserLaunchSiteManifest(
    baseUrl: String,
    manifest: ByteArray,
    signature: ByteArray,
): Boolean = when (verifyBrowserEd25519(manifest, signature)) {
    BrowserEd25519Result.VALID -> true
    BrowserEd25519Result.INVALID -> false
    BrowserEd25519Result.UNSUPPORTED -> allowsUnsignedLaunchSiteManifest(baseUrl, window.location.origin)
}

/** For browsers without Ed25519: the published web app trusts the first address, which belongs to this project too. */
internal fun allowsUnsignedLaunchSiteManifest(baseUrl: String, origin: String): Boolean =
    baseUrl == PUBLISHED_LAUNCH_SITES_URL && origin == "https://cloudbasepredictor.github.io"

internal enum class BrowserEd25519Result { VALID, INVALID, UNSUPPORTED }

internal suspend fun verifyBrowserEd25519(
    bytes: ByteArray,
    signature: ByteArray,
): BrowserEd25519Result {
    val message = byteView(*bytes)
    val rawSignature = byteView(*signature)
    var checked = false
    for (spki in LAUNCH_SITE_PUBLIC_KEYS) {
        val key = importEd25519Key(spki).await<JsAny?>() ?: continue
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
    sha256(byteView(*bytes)).await<JsString>().toString()

private fun byteView(vararg bytes: Byte): Uint8Array = js("new Uint8Array(bytes)")

private fun importEd25519Key(key: String): Promise<JsAny?> = js(
    """(async () => {
        const spki = Uint8Array.from(atob(key), character => character.charCodeAt(0));
        try {
            return await globalThis.crypto.subtle.importKey("spki", spki, "Ed25519", false, ["verify"]);
        } catch (error) {
            if (error.name === "NotSupportedError") return null;
            throw error;
        }
    })()""",
)

private fun verifyEd25519(key: JsAny, message: Uint8Array, signature: Uint8Array): Promise<JsString> = js(
    """(async () => {
        try {
            return await globalThis.crypto.subtle.verify("Ed25519", key, signature, message) ? "valid" : "invalid";
        } catch (error) {
            if (error.name === "NotSupportedError") return "unsupported";
            throw error;
        }
    })()""",
)

private fun sha256(message: Uint8Array): Promise<JsString> = js(
    """(async () => {
        const digest = await globalThis.crypto.subtle.digest("SHA-256", message);
        return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
    })()""",
)
