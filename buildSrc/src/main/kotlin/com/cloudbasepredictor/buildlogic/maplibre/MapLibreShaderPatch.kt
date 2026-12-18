package com.cloudbasepredictor.buildlogic.maplibre

// Why: MapLibre Native draws symbol layers (labels, launch flags, the favourite) fully transparent
// on SwiftShader GLES, the software renderer of the Android emulator and of some devices without
// a usable GPU driver. Two driver defects are worked around by editing the GLSL embedded in
// libmaplibre.so:
//
// 1. A fragment-only uniform block declared before a block shared with the vertex stage makes the
//    fragment output transparent: https://github.com/maplibre/maplibre-native/issues/3648 and
//    https://github.com/maplibre/maplibre-native/issues/3939. The blocks are reordered as in
//    https://github.com/maplibre/maplibre-native/pull/4625.
// 2. `x = u_is_text ? text : icon;` with a bool from a uniform block mixes up vector components,
//    so SDF icon colours are wrong. The selects become `mix(icon, text, float(u_is_text))`.
//    TODO: link the upstream issue once filed; search maplibre-native issues for
//    "SwiftShader u_is_text ternary" or "SwiftShader SDF icon color".
//
// The two parts are separate: #4625 fixes only the first. Drop each part when a MapLibre Android
// release fixes its defect, and the whole patch only when both are fixed.

/** MapLibre Android SDK version whose shaders this patch matches. */
const val PATCHED_MAPLIBRE_VERSION = "12.0.1"

/** Fragment shaders that get a uniform block swap: 3 symbol, 1 line SDF, 1 background pattern. */
const val EXPECTED_BLOCK_SWAPS = 5

/** `u_is_text` selects in the symbol fragment shaders. */
const val EXPECTED_SELECTS = 11

/** What a maintainer checks in a new MapLibre release before changing the patch. */
const val MAPLIBRE_PATCH_FIXES_TO_CHECK =
    "two separate SwiftShader fixes: (1) uniform block order, " +
        "https://github.com/maplibre/maplibre-native/issues/3648 and " +
        "https://github.com/maplibre/maplibre-native/issues/3939, fixed by " +
        "https://github.com/maplibre/maplibre-native/pull/4625; (2) the `u_is_text ? text : icon` " +
        "selects that give SDF icons wrong colours, not reported upstream yet. Drop only the parts " +
        "whose fix the release contains"

private val blockSwaps = listOf(
    "SymbolTilePropsUBO" to "SymbolEvaluatedPropsUBO",
    "LineSDFTilePropsUBO" to "LineEvaluatedPropsUBO",
    "GlobalPaintParamsUBO" to "BackgroundPatternPropsUBO",
).map { (first, second) ->
    Regex(
        "(layout \\(std140\\) uniform $first \\{[^}]*\\};\\n)(\\n*)" +
            "(layout \\(std140\\) uniform $second \\{[^}]*\\};\\n)",
    )
}
private val select = Regex("""= u_is_text \? (\w+) : (\w+);""")
private val indentation = Regex("""\n[ \t]+""")

/**
 * Returns [binary] with the SwiftShader fixes applied to its NUL-terminated GLSL strings.
 * Every shader keeps its byte length (indentation is stripped and the end padded with spaces),
 * so the binary layout is unchanged. Fails unless exactly [EXPECTED_BLOCK_SWAPS] swaps and
 * [EXPECTED_SELECTS] select rewrites apply.
 */
fun patchMapLibreShaders(binary: ByteArray): ByteArray {
    val charset = Charsets.ISO_8859_1
    val text = binary.toString(charset)
    val out = StringBuilder(text.length)
    var swaps = 0
    var selects = 0
    var start = 0
    while (start < text.length) {
        val end = text.indexOf('\u0000', start).let { if (it < 0) text.length else it }
        var shader = text.substring(start, end)
        if ("fragColor" in shader && "std140" in shader) {
            val originalLength = shader.length
            for (pair in blockSwaps) {
                val match = pair.find(shader) ?: continue
                shader = shader.replaceRange(
                    match.range,
                    match.groupValues[3] + match.groupValues[2] + match.groupValues[1],
                )
                swaps++
            }
            if ("u_is_text ?" in shader) {
                shader = shader.replace(indentation, "\n")
                selects += select.findAll(shader).count()
                shader = select.replace(shader, "= mix($2, $1, float(u_is_text));")
            }
            check(shader.length <= originalLength) { "Patched MapLibre shader grew" }
            shader = shader.padEnd(originalLength, ' ')
        }
        out.append(shader)
        if (end < text.length) out.append('\u0000')
        start = end + 1
    }
    check(swaps == EXPECTED_BLOCK_SWAPS && selects == EXPECTED_SELECTS) {
        "MapLibre shaders do not match the SwiftShader patch for MapLibre $PATCHED_MAPLIBRE_VERSION " +
            "(block swaps $swaps of $EXPECTED_BLOCK_SWAPS, selects $selects of $EXPECTED_SELECTS). " +
            "Check the new MapLibre release for $MAPLIBRE_PATCH_FIXES_TO_CHECK, in " +
            "buildSrc/src/main/kotlin/com/cloudbasepredictor/buildlogic/maplibre/MapLibreShaderPatch.kt."
    }
    return out.toString().toByteArray(charset)
}

/** True when [binary] holds every select rewrite of [patchMapLibreShaders] and none of the originals. */
fun isPatchedMapLibreLibrary(binary: ByteArray): Boolean {
    val text = binary.toString(Charsets.ISO_8859_1)
    return Regex("""= mix\(u_icon_\w+, u_text_\w+, float\(u_is_text\)\);""").findAll(text).count() ==
        EXPECTED_SELECTS && !select.containsMatchIn(text)
}
