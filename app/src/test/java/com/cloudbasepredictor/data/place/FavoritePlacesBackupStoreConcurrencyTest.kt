package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritePlacesBackupStoreConcurrencyTest {

    @Test
    fun concurrentReadModifyWrites_loseNoUpdate() {
        val store = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
        val start = CyclicBarrier(WRITERS)
        val writers = List(WRITERS) { writer ->
            thread {
                start.await()
                repeat(WRITES_PER_THREAD) { index ->
                    val place = SavedPlace.fromCoordinates(latitude = 40.0 + writer, longitude = index / 100.0)
                        .copy(name = "Site $writer-$index", isFavorite = true)
                    store.updateFavoritePlaces { it + place }
                    // A whole-payload write of another field must not drop a favorite either.
                    store.saveMapLayer(MapLayerPreference.entries[index % MapLayerPreference.entries.size])
                }
            }
        }
        writers.forEach(Thread::join)

        assertEquals(WRITERS * WRITES_PER_THREAD, store.readFavoritePlaces().size)
    }

    private companion object {
        const val WRITERS = 4
        const val WRITES_PER_THREAD = 200
    }
}
