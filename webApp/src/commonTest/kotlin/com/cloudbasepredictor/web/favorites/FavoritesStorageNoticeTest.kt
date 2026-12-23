package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FavoritesStorageNoticeTest {
    private val storage = InMemoryKeyValueStorage()

    @Test
    fun opensOnceAndStaysShownAfterAReload() {
        val notice = openedPage()
        assertNull(notice.openNotice.value)

        notice.onFavoriteSaved(isDurable = true)
        assertEquals(StorageNotice.SAVED_IN_BROWSER, notice.openNotice.value)
        notice.dismiss()
        notice.onFavoriteSaved(isDurable = true)
        assertNull(notice.openNotice.value)

        val reloaded = openedPage()
        reloaded.onFavoriteSaved(isDurable = true)
        assertNull(reloaded.openNotice.value)
    }

    @Test
    fun changeThatTheBrowserDoesNotStoreIsToldOncePerPage() {
        listOf(FavoritesStorageNotice::onFavoriteSaved, FavoritesStorageNotice::onFavoriteDeleted).forEach { change ->
            val notice = openedPage()
            change(notice, false)
            assertEquals(StorageNotice.NOT_SAVED, notice.openNotice.value)
            notice.dismiss()
            change(notice, false)
            assertNull(notice.openNotice.value)
        }

        val working = openedPage()
        working.onFavoriteSaved(isDurable = true)
        assertEquals(StorageNotice.SAVED_IN_BROWSER, working.openNotice.value, "a failed save does not count as shown")
    }

    @Test
    fun unreadableFavoritesAreTold() {
        val notice = openedPage()
        notice.onFavoritesUnreadable()
        assertEquals(StorageNotice.UNREADABLE, notice.openNotice.value)
        notice.dismiss()
        notice.onFavoriteSaved(isDurable = true)
        assertEquals(StorageNotice.SAVED_IN_BROWSER, notice.openNotice.value)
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
