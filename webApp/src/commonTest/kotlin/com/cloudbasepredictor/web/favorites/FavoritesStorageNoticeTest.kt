package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoritesStorageNoticeTest {
    private val storage = InMemoryKeyValueStorage()

    @Test
    fun opensOnceAndStaysShownAfterAReload() {
        val notice = openedPage()
        assertFalse(notice.isOpen.value)

        notice.onFavoriteSaved(isDurable = true)
        assertTrue(notice.isOpen.value)
        notice.dismiss()
        notice.onFavoriteSaved(isDurable = true)
        assertFalse(notice.isOpen.value)

        val reloaded = openedPage()
        reloaded.onFavoriteSaved(isDurable = true)
        assertFalse(reloaded.isOpen.value)
    }

    @Test
    fun failedSaveNeitherOpensNorCountsAsShown() {
        val notice = openedPage()
        notice.onFavoriteSaved(isDurable = false)
        assertFalse(notice.isOpen.value)

        notice.onFavoriteSaved(isDurable = true)
        assertTrue(notice.isOpen.value)
    }

    @Test
    fun appleDevicesAreRecognized() {
        val devices = mapOf(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148" to true,
            "Mozilla/5.0 (iPad; CPU OS 18_5 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148" to true,
            // A Mac, and an iPad with the desktop site, its default.
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Safari/605.1.15" to true,
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/140.0.0.0 Mobile Safari/537.36" to false,
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/140.0.0.0 Safari/537.36" to false,
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/140.0.0.0 Safari/537.36" to false,
        )
        assertEquals(devices, devices.mapValues { (userAgent, _) -> isAppleDevice(userAgent) })
    }

    private fun openedPage() = FavoritesStorageNotice(storage, offersAndroidApp = true)
}
