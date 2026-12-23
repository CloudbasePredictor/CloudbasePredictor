package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastShareTest {
    @Test
    fun linkNamesTheShownForecast() {
        val state = PreviewData.forecastReadyUiState.copy(
            selectedModel = ForecastModel.GFS_SEAMLESS,
            selectedForecastMode = ForecastMode.STUVE,
            selectedDayIndex = 3,
            stuveChart = buildPlaceholderStuveChart(hour = 15, dayIndex = 3),
        )

        assertEquals(
            "https://cloudbasepredictor.github.io/CloudbasePredictor/#/forecast" +
                "?lat=46.5582&lon=7.8354&name=Interlaken&model=gfs_seamless&view=stuve" +
                "&date=${state.dayChips[3].date}&hour=15",
            state.toForecastLink()?.toUrl(),
        )
    }

    @Test
    fun linkOfAPointWithoutANameLeavesTheNameOut() {
        val state = PreviewData.forecastErrorUiState.copy(
            selectedPlace = SavedPlace.fromCoordinates(latitude = 46.5582, longitude = 7.8354),
            error = ForecastLoadError.Offline,
        )

        val link = requireNotNull(state.toForecastLink())

        assertNull(link.location.name)
        assertTrue("without a known date", "&day=${state.selectedDayIndex}&" in link.toUrl())
        assertTrue("&date=2026-07-14&" in state.copy(selectedDate = "2026-07-14").toForecastLink()?.toUrl().orEmpty())
        assertEquals(12, link.hour)
    }

    @Test
    fun noPlaceHasNoLink() {
        assertNull(ForecastLoadingUiState().toForecastLink())
    }
}
