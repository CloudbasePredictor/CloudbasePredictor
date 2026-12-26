package com.cloudbasepredictor.data.map

/**
 * The deepest level of Esri World Imagery that the map loads. Closer, Esri answers most places with its
 * "Map data not yet available" tile, so the map stretches this level instead.
 */
const val ESRI_WORLD_IMAGERY_MAX_NATIVE_ZOOM = 18
