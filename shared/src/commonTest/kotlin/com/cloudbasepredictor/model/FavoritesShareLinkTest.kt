package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FavoritesShareLinkTest {
    private val brauneck = favorite("Brauneck", 47.6634, 11.5233)
    private val pilatus = favorite("Pilatus Kulm", 46.9792, 8.2555)

    @Test
    fun theLinkHoldsNamesCoordinatesAndTheirNumberAfterTheHash() {
        assertEquals(
            "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
                "#1~47.6634,11.5233,Brauneck~46.9792,8.2555,Pilatus+Kulm~n2",
            FavoritesShareLink.toUrl(listOf(brauneck, pilatus)),
        )
    }

    @Test
    fun lettersOfOtherScriptsStayAsTheyAreAndSeparatorsAreEncoded() {
        val link = FavoritesShareLink.toUrl(
            listOf(favorite("Гора Юца", 43.9581, 43.0217), favorite("A~B, 1+1 #2 & ?", 47.0, 8.0)),
        )

        assertEquals(
            "${FavoritesShareLink.URL_PREFIX}#1~43.9581,43.0217,Гора+Юца~47,8,A%7EB%2C+1%2B1+%232+%26+%3F~n2",
            link,
        )
    }

    @Test
    fun aLinkReadsBackAsThePlacesItWasMadeOf() {
        val places = listOf(
            brauneck,
            favorite("Col de la Forclaz ~ Annecy, 1/2", 45.81234567, 6.24),
            favorite("Гора Юца", 43.9581, 43.0217),
            favorite("ภูเรือ 100%", 17.47, 101.35),
            favorite("南山+", -33.9, -70.5),
            favorite("გუდაური \uD83E\uDE82", 42.4776, 44.4799),
        )

        val decoded = FavoritesShareLink.decode(FavoritesShareLink.toUrl(places))

        assertEquals(
            listOf(
                SharedFavorite("Brauneck", 47.6634, 11.5233),
                SharedFavorite("Col de la Forclaz ~ Annecy, 1/2", 45.81235, 6.24),
                SharedFavorite("Гора Юца", 43.9581, 43.0217),
                SharedFavorite("ภูเรือ 100%", 17.47, 101.35),
                SharedFavorite("南山+", -33.9, -70.5),
                SharedFavorite("გუდაური \uD83E\uDE82", 42.4776, 44.4799),
            ),
            decoded,
        )
    }

    @Test
    fun aLinkThatABrowserPercentEncodedReadsTheSame() {
        val encoded = "1~43.9581,43.0217,%D0%93%D0%BE%D1%80%D0%B0+%D0%AE%D1%86%D0%B0~n1"

        assertEquals(listOf(SharedFavorite("Гора Юца", 43.9581, 43.0217)), FavoritesShareLink.decodePayload(encoded))
    }

    @Test
    fun theWebAppAndAnIntentGiveThePlacesWithoutTheAddress() {
        val payload = FavoritesShareLink.encodePayload(listOf(pilatus))
        val expected = listOf(SharedFavorite("Pilatus Kulm", 46.9792, 8.2555))

        assertEquals(expected, FavoritesShareLink.decode(payload))
        assertEquals(
            expected,
            FavoritesShareLink.decode("${FavoritesShareLink.URL_PREFIX}?x=1&p=$payload"),
        )
    }

    @Test
    fun placesThatCannotBeReadAreLeftOut() {
        val decoded = FavoritesShareLink.decodePayload(
            "1~91,8,Too+far+north~47,181,Too+far+east~abc,8,Not+a+number~47.1,8.2~47.1,8.2,%ZZ+100%~47.5,8.5,~" +
                "47.5d,8,Kotlin+suffix~0x1p5,8,Hex~4e1,8,Exponent~+47,8,Plus~n10",
        )

        assertEquals(
            listOf(
                SharedFavorite("%ZZ 100%", 47.1, 8.2),
                SharedFavorite("47.5000, 8.5000", 47.5, 8.5),
            ),
            decoded,
        )
    }

    @Test
    fun aLinkCutShortGivesNoPlaces() {
        val whole = FavoritesShareLink.encodePayload(listOf(brauneck, pilatus, favorite("Rigi Kulm", 47.0549, 8.4862)))

        assertEquals(3, FavoritesShareLink.decodePayload(whole)?.size)
        (1 until whole.length).map { whole.take(it) }
            .filter { it.length > 1 }
            .forEach { cut -> assertEquals(emptyList(), FavoritesShareLink.decodePayload(cut), cut) }
        assertEquals(emptyList(), FavoritesShareLink.decodePayload("1~47,8,A~47.5,8.5,B~n3"))
        assertEquals(emptyList(), FavoritesShareLink.decodePayload("1~47,8,A"))
    }

    @Test
    fun noCutOfALinkLooksWhole() {
        // The latitude of the place after k whole places starts with the digits of k: a cut just after
        // them would leave a number equal to the places before it, if the count were a bare number.
        val latitudes = listOf(5.0, 1.5, 2.5, 3.5, 4.5, 5.5, 6.5, 7.5, 8.5, 9.5, 10.5, 11.5, 12.5)
        val links = (1..latitudes.size).map { count ->
            FavoritesShareLink.encodePayload(
                latitudes.take(count).mapIndexed { index, latitude -> favorite("P$index", latitude, 8.5) },
            )
        }
        links.forEach { whole ->
            assertEquals(whole.count { it == '~' } - 1, FavoritesShareLink.decodePayload(whole)?.size)
            (2 until whole.length).forEach { end ->
                val cut = whole.take(end)
                assertEquals(emptyList(), FavoritesShareLink.decodePayload(cut), cut)
            }
        }
    }

    @Test
    fun aLinkOfAnotherFormatOrWithoutPlacesIsNone() {
        assertNull(FavoritesShareLink.decode("${FavoritesShareLink.URL_PREFIX}#2~1,2,A~n1"))
        assertNull(FavoritesShareLink.decode("${FavoritesShareLink.URL_PREFIX}#1"))
        assertNull(FavoritesShareLink.decode("${FavoritesShareLink.URL_PREFIX}#1~n0"))
        assertNull(FavoritesShareLink.decode(FavoritesShareLink.URL_PREFIX))
        assertNull(FavoritesShareLink.decode("1~x,y,z~n1"))
        val tooLong = "1~47,8," + "a".repeat(FavoritesShareLink.MAX_PAYLOAD_LENGTH) + "~n1"
        assertNull(FavoritesShareLink.decodePayload(tooLong))
    }

    @Test
    fun aLongNameIsCutAndSpacesAreTidied() {
        val decoded = FavoritesShareLink.decodePayload("1~47,8,+" + "a".repeat(100) + "++b+~n1")

        assertEquals("a".repeat(80), decoded?.single()?.name)
        assertEquals("A B", FavoritesShareLink.decodePayload("1~47,8,++A+%09+B+~n1")?.single()?.name)
    }

    @Test
    fun theCutDoesNotSplitAnEmoji() {
        val name = "a".repeat(79) + "\uD83E\uDE82"

        val decoded = FavoritesShareLink.decode(FavoritesShareLink.toUrl(listOf(favorite(name, 47.0, 8.0))))

        assertEquals("a".repeat(79), decoded?.single()?.name)
    }

    @Test
    fun invisibleCharactersAreLeftOutOfNames() {
        val decoded = FavoritesShareLink.decodePayload("1~47,8,Ab%E2%80%AEcd%00%E2%80%8B+%ED%A0%BD+e~n1")

        assertEquals("Abcd e", decoded?.single()?.name)
    }

    @Test
    fun joinersOfEmojiAndWordsStayInNames() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val persian = "می\u200Cخواهم"
        val names = listOf("Hill $family", persian)
        val decoded = FavoritesShareLink.decode(
            FavoritesShareLink.toUrl(names.mapIndexed { index, name -> favorite(name, 30.0 + index, 50.0) }),
        )

        assertEquals(names, decoded?.map { it.name })
        assertEquals("ab", FavoritesShareLink.decodePayload("1~47,8,a%E2%80%8F%E2%80%AEb~n1")?.single()?.name)
        val joinersOnly = FavoritesShareLink.decodePayload("1~47,8,%E2%80%8D+%E2%80%8C~n1")
        assertEquals("47.0000, 8.0000", joinersOnly?.single()?.name)
    }

    @Test
    fun twentyPlacesFitAQrCode() {
        val places = (1..20).map { index -> favorite("Launch number $index", 46.12345 + index, 8.12345 + index) }

        assertTrue(FavoritesShareLink.fitsQrCode(FavoritesShareLink.toUrl(places)))
        assertFalse(FavoritesShareLink.fitsQrCode(FavoritesShareLink.toUrl(places + places + places)))
    }

    @Test
    fun twentyPlacesWithNamesInOtherScriptsFitAQrCode() {
        val names = listOf("Гора Юца ", "南山滑翔伞起飞场", "გუდაური ", "ภูเรือ ลานบิน")
        names.forEach { base ->
            val places = (1..20).map { index ->
                favorite("$base$index", 46.12345 + index / 10.0, 8.12345 + index / 10.0)
            }

            assertTrue(FavoritesShareLink.fitsQrCode(FavoritesShareLink.toUrl(places)), base)
        }
    }

    @Test
    fun aPlaceFromALinkBecomesAFavoriteLikeOneAddedByHand() {
        val place = SharedFavorite("Rigi Kulm", 47.0549, 8.4862).toSavedPlace()

        assertEquals(SavedPlace("place:47.0549:8.4862", "Rigi Kulm", 47.0549, 8.4862, isFavorite = true), place)
    }

    private fun favorite(name: String, latitude: Double, longitude: Double): SavedPlace =
        SavedPlace.fromCoordinates(latitude, longitude).copy(name = name, isFavorite = true)
}

class FavoritesImportPlanTest {
    private val wallberg = SavedPlace("place:47.6611:11.7907", "Wallberg", 47.6611, 11.7907, isFavorite = true)
    private val notFavorite = SavedPlace("place:46.9313:8.3473", "46.9313, 8.3473", 46.9313, 8.3473)

    @Test
    fun aPlaceWithin30MetresOfASavedFavoriteIsThatFavorite() {
        val plan = planFavoritesImport(
            saved = listOf(wallberg, notFavorite),
            incoming = listOf(
                // About 22 m north of the saved one, under another name.
                SharedFavorite("Wallberg Nord", 47.6613, 11.7907),
                SharedFavorite("Stanserhorn", 46.9313, 8.3473),
                // About 45 m from the saved one.
                SharedFavorite("Wallberg Ost", 47.6611, 11.7913),
            ),
        )

        assertEquals(
            listOf(SharedFavorite("Stanserhorn", 46.9313, 8.3473), SharedFavorite("Wallberg Ost", 47.6611, 11.7913)),
            plan.newPlaces,
        )
        assertEquals(listOf(wallberg), plan.alreadySaved)
    }

    @Test
    fun aPlaceTwiceInTheLinkIsAddedOnce() {
        val plan = planFavoritesImport(
            saved = listOf(wallberg),
            incoming = listOf(
                SharedFavorite("Tegelberg", 47.5584, 10.7556),
                SharedFavorite("Tegelberg again", 47.5585, 10.7556),
                SharedFavorite("Wallberg", 47.6611, 11.7907),
                SharedFavorite("Wallberg", 47.6611, 11.7907),
            ),
        )

        assertEquals(listOf(SharedFavorite("Tegelberg", 47.5584, 10.7556)), plan.newPlaces)
        assertEquals(listOf(wallberg), plan.alreadySaved)
    }

    @Test
    fun nothingNewWhenAllPlacesAreSaved() {
        val plan = planFavoritesImport(listOf(wallberg), listOf(SharedFavorite("W", 47.6611, 11.7907)))

        assertTrue(plan.newPlaces.isEmpty())
        assertFalse(plan.isIncompleteLink)
    }

    @Test
    fun aLinkCutShortAddsNothingAndSaysSo() {
        val cutLink = "${FavoritesShareLink.URL_PREFIX}#1~47.6611,11.7907,Wallberg~47.5584,10.75"
        val incoming = FavoritesShareLink.decode(cutLink)

        val plan = planFavoritesImport(listOf(wallberg), incoming.orEmpty())

        assertTrue(plan.newPlaces.isEmpty())
        assertTrue(plan.isIncompleteLink)
    }

    @Test
    fun aFavoriteThatTheLinkHasTwiceIsListedOnceInTheOrderOfTheLink() {
        val tegelberg = SavedPlace("place:47.5584:10.7556", "Tegelberg", 47.5584, 10.7556, isFavorite = true)

        val plan = planFavoritesImport(
            saved = listOf(wallberg, tegelberg),
            incoming = listOf(
                SharedFavorite("Tegelberg", 47.5584, 10.7556),
                SharedFavorite("Wallberg", 47.6611, 11.7907),
                SharedFavorite("Tegelberg", 47.5584, 10.7556),
            ),
        )

        assertEquals(listOf(tegelberg, wallberg), plan.alreadySaved)
    }
}

class SharedFavoritesSelectionTest {
    private val pilatus = SharedFavorite("Pilatus Kulm", 46.9792, 8.2555)
    private val rigi = SharedFavorite("Rigi Kulm", 47.0549, 8.4862)
    private val stanserhorn = SharedFavorite("Stanserhorn", 46.9313, 8.3473)
    private val plan = planFavoritesImport(saved = emptyList(), incoming = listOf(pilatus, rigi, stanserhorn))

    @Test
    fun everyNewPlaceIsTickedAtFirst() {
        assertEquals(listOf(pilatus, rigi, stanserhorn), SharedFavoritesSelection().tickedIn(plan))
    }

    @Test
    fun aPlaceTakenOffIsLeftOutAndTheOthersKeepTheOrderOfTheLink() {
        val selection = SharedFavoritesSelection().toggled(rigi)

        assertFalse(selection.isTicked(rigi))
        assertEquals(listOf(pilatus, stanserhorn), selection.tickedIn(plan))
    }

    @Test
    fun aPlaceTickedAgainIsAddedAgain() {
        val selection = SharedFavoritesSelection().toggled(rigi).toggled(pilatus).toggled(rigi)

        assertEquals(listOf(rigi, stanserhorn), selection.tickedIn(plan))
    }

    @Test
    fun theSelectionStaysWhenThePlanIsMadeAgain() {
        val selection = SharedFavoritesSelection().toggled(stanserhorn)
        val saved = listOf(pilatus.toSavedPlace())

        val again = planFavoritesImport(saved = saved, incoming = listOf(pilatus, rigi, stanserhorn))

        assertEquals(listOf(rigi), selection.tickedIn(again))
    }

    @Test
    fun allPlacesTakenOffLeaveNothingToAdd() {
        val selection = listOf(pilatus, rigi, stanserhorn).fold(SharedFavoritesSelection()) { taken, place ->
            taken.toggled(place)
        }

        assertTrue(selection.tickedIn(plan).isEmpty())
    }

    @Test
    fun aPlaceOpensOnceUnderItsNameWithoutBeingAFavorite() {
        assertEquals(PlaceLocation(46.9792, 8.2555, "Pilatus Kulm"), pilatus.toPlaceLocation())
    }
}
