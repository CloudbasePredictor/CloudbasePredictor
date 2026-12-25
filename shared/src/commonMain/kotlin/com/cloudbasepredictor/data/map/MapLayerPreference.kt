package com.cloudbasepredictor.data.map

enum class MapLayerPreference(
    val attributionCompact: String,
    val attributionFull: String,
) {
    OPENFREEMAP(
        attributionCompact = "© OpenMapTiles · © OpenStreetMap",
        attributionFull = "Map service: OpenFreeMap\nVector tiles: © OpenMapTiles\n" +
            "Map data: © OpenStreetMap contributors (ODbL)",
    ),
    OPENTOPOMAP(
        attributionCompact = "© OpenTopoMap CC-BY-SA · © OpenStreetMap/SRTM",
        attributionFull = "Map data: © OpenStreetMap contributors (ODbL), SRTM\n" +
            "Map style: © OpenTopoMap (CC-BY-SA)",
    ),
    NASA_GIBS(
        attributionCompact = "NASA GIBS",
        attributionFull = NASA_GIBS_ATTRIBUTION_FULL,
    ),
    ESRI_WORLD_IMAGERY(
        attributionCompact = "Powered by Esri · Sources",
        attributionFull = "Powered by Esri\nSources: Esri, Vantor, GeoEye, Earthstar Geographics, " +
            "CNES/Airbus DS, USDA, USGS, AeroGRID, IGN, © OpenStreetMap contributors, " +
            "TomTom, Garmin, FAO, NOAA, and the GIS User Community",
    ),
}
