package com.cloudbasepredictor.ui.places

import androidx.compose.runtime.saveable.SaverScope
import com.cloudbasepredictor.ui.preview.NearMePreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class NearMeStateTest {
    private val device = NearMePreviewData.device
    private val texts = NearMePreviewData.texts

    @Test
    fun allowedWithAFix_goesThereAndShowsMyLocationWithItsCoordinates() {
        val state = NearMeState()
        state.start(LocationAccess.ALLOWED, device)

        assertEquals(NearMeStatus.Found(device), state.status)
        assertEquals(device, state.flyTarget?.location)
        val card = requireNotNull(state.card(texts))
        assertEquals("My location", card.title)
        assertEquals("47.6957, 11.5590", card.message)
        assertEquals(NearMeAction.SHOW_FORECAST, card.action)
        assertFalse(card.isWaiting)
    }

    @Test
    fun notAllowedYet_asksAndGoesThereOnceAllowed() {
        val state = NearMeState()
        state.start(LocationAccess.ASK, null)
        assertEquals(NearMeStatus.Asking, state.status)
        assertEquals(texts.asking, state.card(texts)?.message)
        assertNull(state.card(texts)?.action)

        state.allowed(null)
        assertEquals(NearMeStatus.Waiting, state.status)
        state.locationChanged(device)
        assertEquals(NearMeStatus.Found(device), state.status)
    }

    @Test
    fun aBrowserPrompt_answeredWithAFix_goesThere() {
        val state = NearMeState()
        state.start(LocationAccess.ASK, null)
        state.locationChanged(device)

        assertEquals(NearMeStatus.Found(device), state.status)
    }

    @Test
    fun denied_leadsToTheSettings_orInTheBrowserToTryingAgain() {
        val state = NearMeState()
        state.start(LocationAccess.ASK, null)
        state.denied()

        assertEquals(NearMeAction.OPEN_SETTINGS, state.card(texts)?.action)
        assertEquals(texts.denied, state.card(texts)?.message)
        assertEquals(NearMeAction.RETRY, state.card(NearMePreviewData.browserTexts)?.action)
        // A fix that comes now does not undo the refusal.
        state.locationChanged(device)
        assertEquals(NearMeStatus.Denied, state.status)
    }

    @Test
    fun noFix_waits_thenSaysSo_andAFixThatComesLateStillShows() {
        val state = NearMeState()
        state.start(LocationAccess.ALLOWED, null)
        val card = requireNotNull(state.card(texts))
        assertTrue(card.isWaiting)
        assertEquals(texts.waiting, card.message)

        state.timedOut(state.attempt)
        assertEquals(NearMeStatus.TimedOut, state.status)
        assertEquals(NearMeAction.RETRY, state.card(texts)?.action)

        state.locationChanged(device)
        assertEquals(NearMeStatus.Found(device), state.status)
    }

    @Test
    fun aQuestionThatNeverEnds_timesOutAndOffersToTryAgain() {
        val state = NearMeState()
        state.start(LocationAccess.ASK, null)
        val asking = state.attempt

        state.timedOut(asking)
        assertEquals(NearMeStatus.TimedOut, state.status)
        assertEquals(NearMeAction.RETRY, state.card(texts)?.action)
    }

    @Test
    fun anAnswerToTheQuestion_startsAFreshWait() {
        val state = NearMeState()
        state.start(LocationAccess.ASK, null)
        val asking = state.attempt
        state.allowed(null)

        state.timedOut(asking)
        assertEquals(NearMeStatus.Waiting, state.status)
        state.timedOut(state.attempt)
        assertEquals(NearMeStatus.TimedOut, state.status)
    }

    @Test
    fun theTimeoutOfAnEarlierTap_doesNotEndANewWait() {
        val state = NearMeState()
        state.start(LocationAccess.ALLOWED, null)
        val first = state.attempt
        state.start(LocationAccess.ALLOWED, null)

        state.timedOut(first)
        assertEquals(NearMeStatus.Waiting, state.status)
    }

    @Test
    fun aClosedCard_staysClosedWhenAFixComes() {
        val state = NearMeState()
        state.start(LocationAccess.ALLOWED, null)
        state.dismiss()
        state.locationChanged(device)

        assertFalse(state.isShown)
        assertNull(state.card(texts))
    }

    @Test
    fun aSecondTapAtTheSamePlace_fliesThereAgain() {
        val state = NearMeState()
        state.start(LocationAccess.ALLOWED, device)
        val first = state.flyTarget
        state.dismiss()
        state.start(LocationAccess.ALLOWED, device)

        assertTrue(state.flyTarget != first && state.flyTarget?.location == device)
    }

    @Test
    fun turningTheDevice_keepsTheCardAndTheTimeout() {
        val saver = NearMeState.Saver
        val scope = SaverScope { true }
        NearMePreviewData.statuses.forEach { status ->
            val state = NearMeState(status, timeout = 3.seconds)
            val restored = requireNotNull(saver.restore(requireNotNull(with(saver) { scope.save(state) })))
            assertEquals(status, restored.status)
            assertEquals(3.seconds, restored.timeout)
        }
    }
}
