package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.ManualFavoriteInputError
import com.cloudbasepredictor.web.i18n.WebStrings

/** What the form for a place typed in says about what is wrong with it. */
internal fun WebStrings.manualFavoriteErrorMessage(error: ManualFavoriteInputError): String = when (error) {
    ManualFavoriteInputError.BLANK_NAME -> manualErrorBlankName
    ManualFavoriteInputError.NAME_TOO_LONG -> manualErrorNameTooLong
    ManualFavoriteInputError.BLANK_COORDINATES -> manualErrorBlankCoordinates
    ManualFavoriteInputError.COORDINATES_FORMAT -> manualErrorCoordinatesFormat
    ManualFavoriteInputError.LATITUDE_OUT_OF_RANGE -> manualErrorLatitudeRange
    ManualFavoriteInputError.LONGITUDE_OUT_OF_RANGE -> manualErrorLongitudeRange
}
