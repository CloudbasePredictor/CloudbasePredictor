package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.model.SharedFavorite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedFavoritesInboxTest {
    private val pilatus = SharedFavorite("Pilatus Kulm", 46.9792, 8.2555)
    private val rigi = SharedFavorite("Rigi Kulm", 47.0549, 8.4862)
    private val link = "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
        "#1~46.9792,8.2555,Pilatus+Kulm~47.0549,8.4862,Rigi+Kulm~n2"

    @Test
    fun everyLinkCounts_andTicksAllAgain() {
        val inbox = SharedFavoritesInbox()
        inbox.receive(link)
        inbox.select(inbox.selection.value.toggled(rigi))

        inbox.receive(link)

        assertEquals(2, inbox.received.value)
        assertTrue(inbox.selection.value.isTicked(rigi))
    }

    @Test
    fun theLinkAndItsTicksOutlastTheProcessThroughTheSavedState() {
        val inbox = SharedFavoritesInbox()
        inbox.receive(link)
        inbox.select(inbox.selection.value.toggled(rigi))

        val saved = requireNotNull(inbox.toSaved())
        val restored = SharedFavoritesInbox()
        restored.restore(saved)

        assertEquals(listOf(pilatus, rigi), restored.pending.value)
        assertTrue(restored.selection.value.isTicked(pilatus))
        assertFalse(restored.selection.value.isTicked(rigi))
        // Bringing back what was there is no new link.
        assertEquals(0, restored.received.value)
    }

    @Test
    fun aLinkThatCameInSinceStays() {
        val inbox = SharedFavoritesInbox()
        inbox.receive(link)
        val saved = requireNotNull(inbox.toSaved())
        val restored = SharedFavoritesInbox()
        restored.receive("https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/#1~46.9792,8.2555,P~n1")

        restored.restore(saved)

        assertEquals(listOf(SharedFavorite("P", 46.9792, 8.2555)), restored.pending.value)
    }

    @Test
    fun nothingIsSavedWithoutPlaces() {
        val inbox = SharedFavoritesInbox()
        assertNull(inbox.toSaved())
        inbox.receive(link)
        inbox.clear()
        assertNull(inbox.toSaved())
    }

    @Test
    fun aLinkAfterTheProcessWasEndedCountsAsNewerThanAnySeenBefore() {
        val before = SharedFavoritesInbox()
        before.receive(link)
        before.receive(link)
        val seen = before.received.value

        val after = SharedFavoritesInbox()
        after.restoreReceived(seen)
        after.receive(link)

        assertTrue(after.received.value > seen)
    }
}
