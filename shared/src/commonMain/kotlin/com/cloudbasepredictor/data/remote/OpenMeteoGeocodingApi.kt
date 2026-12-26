package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.PlaceLocation
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable

class OpenMeteoGeocodingDataSource(
    private val httpClient: HttpClient,
    baseUrl: String = OPEN_METEO_GEOCODING_BASE_URL,
) {
    private val searchEndpoint = "${baseUrl.trimEnd('/')}/v1/search"

    /** Places for [query] as one display name each ("Lenggries, Bavaria, Germany"). */
    suspend fun search(query: String, count: Int = DEFAULT_RESULT_COUNT): List<PlaceLocation> =
        searchPlaces(query, count).map(GeocodedPlace::toPlaceLocation)

    /**
     * Places for [query], at most [count], in the geocoder's order. The trimmed [query] is sent to Open-Meteo
     * only from [MINIMUM_GEOCODING_QUERY_LENGTH] characters; a shorter one returns no places without a request.
     */
    suspend fun searchPlaces(query: String, count: Int = DEFAULT_RESULT_COUNT): List<GeocodedPlace> {
        val normalized = query.trim()
        if (normalized.length < MINIMUM_GEOCODING_QUERY_LENGTH) return emptyList()
        val response: OpenMeteoGeocodingResponse = executeJsonRequest {
            httpClient.get(searchEndpoint) {
                parameter("name", normalized)
                parameter("count", count.coerceIn(1, MAXIMUM_RESULT_COUNT))
                parameter("language", "en")
                parameter("format", "json")
            }
        }
        return response.results
            .orEmpty()
            .mapNotNull(OpenMeteoGeocodingResult::toGeocodedPlaceOrNull)
            .distinctBy { place -> place.latitude to place.longitude }
    }
}

/** A place the geocoder found: its own [name] and the [region] and [country] it lies in, when known. */
data class GeocodedPlace(
    val name: String,
    val region: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
) {
    /** The region and country, without repeating the name: "Bavaria, Germany". Null when there is neither. */
    val detail: String?
        get() = listOfNotNull(region, country)
            .filter { it != name }
            .distinct()
            .joinToString(", ")
            .ifEmpty { null }

    fun toPlaceLocation(): PlaceLocation = PlaceLocation(
        latitude = latitude,
        longitude = longitude,
        name = listOfNotNull(name, detail).joinToString(", "),
    )
}

@Serializable
internal data class OpenMeteoGeocodingResponse(
    val results: List<OpenMeteoGeocodingResult>? = null,
)

@Serializable
internal data class OpenMeteoGeocodingResult(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val country: String? = null,
    val admin1: String? = null,
)

private fun OpenMeteoGeocodingResult.toGeocodedPlaceOrNull(): GeocodedPlace? {
    val hasValidCoordinates =
        latitude.isFinite() && latitude in MINIMUM_LATITUDE..MAXIMUM_LATITUDE &&
            longitude.isFinite() && longitude in MINIMUM_LONGITUDE..MAXIMUM_LONGITUDE
    val parts = listOf(name, admin1, country).map { value -> value?.trim()?.takeIf(String::isNotEmpty) }
    val placeName = parts.firstNotNullOfOrNull { it }
    return if (hasValidCoordinates && placeName != null) {
        GeocodedPlace(
            name = placeName,
            region = parts[1],
            country = parts[2],
            latitude = latitude,
            longitude = longitude,
        )
    } else {
        null
    }
}

const val OPEN_METEO_GEOCODING_BASE_URL = "https://geocoding-api.open-meteo.com"

/** The shortest trimmed text sent to the geocoder. */
const val MINIMUM_GEOCODING_QUERY_LENGTH = 2
private const val DEFAULT_RESULT_COUNT = 8
private const val MAXIMUM_RESULT_COUNT = 20
private const val MINIMUM_LATITUDE = -90.0
private const val MAXIMUM_LATITUDE = 90.0
private const val MINIMUM_LONGITUDE = -180.0
private const val MAXIMUM_LONGITUDE = 180.0
