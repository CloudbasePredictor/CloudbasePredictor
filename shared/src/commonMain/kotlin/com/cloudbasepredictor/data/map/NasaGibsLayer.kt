package com.cloudbasepredictor.data.map

/** Daily true-colour product shown by the NASA GIBS map layer. */
const val NASA_GIBS_TRUE_COLOR_PRODUCT = "VIIRS NOAA-20 Corrected Reflectance (True Color)"

/** Short source name for About screens. */
const val NASA_GIBS_SOURCE_NAME = "NASA GIBS (VIIRS NOAA-20)"

/** Full map attribution; Android string resources repeat it with a localised "Imagery" prefix. */
const val NASA_GIBS_ATTRIBUTION_FULL = "Imagery: NASA GIBS, $NASA_GIBS_TRUE_COLOR_PRODUCT"

/** Deepest level of the GIBS `GoogleMapsCompatible_Level9` tile matrix set. */
const val NASA_GIBS_MAX_NATIVE_ZOOM = 9

/**
 * WMTS REST tile template for [NASA_GIBS_TRUE_COLOR_PRODUCT] on [dateUtc] (`yyyy-MM-dd`),
 * as advertised by the GIBS EPSG:3857 capabilities document.
 */
fun nasaGibsTrueColorTileUrl(dateUtc: String): String =
    "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/" +
        "VIIRS_NOAA20_CorrectedReflectance_TrueColor/default/" +
        "$dateUtc/GoogleMapsCompatible_Level9/{z}/{y}/{x}.jpeg"
