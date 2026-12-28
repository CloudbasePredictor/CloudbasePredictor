// One early return for each error.
@file:Suppress("ReturnCount")

package com.cloudbasepredictor.model

private const val MAX_MANUAL_FAVORITE_NAME_LENGTH = 80

/**
 * A validated manually-entered favorite location. Shared so Android's manual-add dialog and the web
 * map manual-add form apply identical parsing/validation rules.
 */
data class ManualFavoriteInput(
    val name: String,
    val latitude: Double,
    val longitude: Double,
) {
    fun toSavedPlace(): SavedPlace {
        return SavedPlace.fromCoordinates(
            latitude = latitude,
            longitude = longitude,
        ).copy(
            name = name,
            isFavorite = true,
        )
    }
}

enum class ManualFavoriteInputError {
    BLANK_NAME,
    NAME_TOO_LONG,
    BLANK_COORDINATES,
    COORDINATES_FORMAT,
    LATITUDE_OUT_OF_RANGE,
    LONGITUDE_OUT_OF_RANGE,
}

sealed interface ManualFavoriteInputResult {
    data class Valid(val input: ManualFavoriteInput) : ManualFavoriteInputResult
    data class Invalid(val error: ManualFavoriteInputError) : ManualFavoriteInputResult
}

fun parseManualFavoriteInput(
    name: String,
    coordinates: String,
): ManualFavoriteInputResult {
    val normalizedName = name.trim().replace(WhitespaceRegex, " ")
    if (normalizedName.isBlank()) {
        return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.BLANK_NAME)
    }
    if (normalizedName.length > MAX_MANUAL_FAVORITE_NAME_LENGTH) {
        return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.NAME_TOO_LONG)
    }
    if (coordinates.isBlank()) {
        return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.BLANK_COORDINATES)
    }

    val parsedCoordinates = parseManualCoordinates(coordinates)
        ?: return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.COORDINATES_FORMAT)

    if (parsedCoordinates.latitude !in MIN_LATITUDE..MAX_LATITUDE) {
        return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.LATITUDE_OUT_OF_RANGE)
    }
    if (parsedCoordinates.longitude !in MIN_LONGITUDE..MAX_LONGITUDE) {
        return ManualFavoriteInputResult.Invalid(ManualFavoriteInputError.LONGITUDE_OUT_OF_RANGE)
    }

    return ManualFavoriteInputResult.Valid(
        ManualFavoriteInput(
            name = normalizedName,
            latitude = parsedCoordinates.latitude,
            longitude = parsedCoordinates.longitude,
        ),
    )
}

private const val MIN_LATITUDE = -90.0
private const val MAX_LATITUDE = 90.0
private const val MIN_LONGITUDE = -180.0
private const val MAX_LONGITUDE = 180.0

private val WhitespaceRegex = Regex("\\s+")
