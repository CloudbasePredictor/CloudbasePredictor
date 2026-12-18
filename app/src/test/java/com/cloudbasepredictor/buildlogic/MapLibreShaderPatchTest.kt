package com.cloudbasepredictor.buildlogic

import com.cloudbasepredictor.buildlogic.maplibre.isPatchedMapLibreLibrary
import com.cloudbasepredictor.buildlogic.maplibre.patchMapLibreShaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLibreShaderPatchTest {
    @Test
    fun patch_reordersBlocksAndRewritesSelects_keepingEveryByteOffset() {
        val original = fixture(symbolShaders = 3)

        val patched = patchMapLibreShaders(original.toByteArray(Charsets.ISO_8859_1))
            .toString(Charsets.ISO_8859_1)

        assertEquals(original.length, patched.length)
        val shaders = original.split('\u0000')
        val patchedShaders = patched.split('\u0000')
        assertEquals(shaders.map { it.length }, patchedShaders.map { it.length })
        assertEquals(shaders.first(), patchedShaders.first())
        patchedShaders.drop(1).forEach { shader ->
            val tile = Regex("uniform (SymbolTileProps|LineSDFTileProps|GlobalPaintParams)UBO")
            val evaluated = Regex("uniform (SymbolEvaluatedProps|LineEvaluatedProps|BackgroundPatternProps)UBO")
            assertTrue(shader, evaluated.find(shader)!!.range.first < tile.find(shader)!!.range.first)
        }
        assertEquals(11, Regex("""= mix\(u_icon_\w+, u_text_\w+, float\(u_is_text\)\);""").findAll(patched).count())
        assertTrue(patched, "u_is_text ? u_text" !in patched)
        assertTrue(patched, "float fontScale = u_is_text ? size / 24.0 : size;" in patched)
        assertTrue(isPatchedMapLibreLibrary(patched.toByteArray(Charsets.ISO_8859_1)))
        assertFalse(isPatchedMapLibreLibrary(original.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun patch_failsWhenShadersDoNotMatch() {
        val error = assertThrows(IllegalStateException::class.java) {
            patchMapLibreShaders(fixture(symbolShaders = 2).toByteArray(Charsets.ISO_8859_1))
        }
        assertTrue(error.message!!, "block swaps 4 of 5, selects 6 of 11" in error.message!!)
    }

    private fun fixture(symbolShaders: Int): String {
        val symbols = listOf(symbolIcon, symbolText, symbolText).take(symbolShaders)
        return (listOf("\u007fELF\u0002\u0001 binary data") + symbols + lineSdf + backgroundPattern)
            .joinToString("\u0000")
    }
}

// Snippets of the MapLibre Android 12.0.1 fragment shaders, separated by NUL as in libmaplibre.so.
private val symbolBlocks = """
    |layout (std140) uniform SymbolTilePropsUBO {
    |    bool u_is_text;
    |    bool u_is_halo;
    |    highp float u_gamma_scale;
    |    lowp float tileprops_pad1;
    |};
    |
    |layout (std140) uniform SymbolEvaluatedPropsUBO {
    |    highp vec4 u_text_fill_color;
    |    highp vec4 u_text_halo_color;
    |    highp float u_text_opacity;
    |    highp float u_text_halo_width;
    |    highp float u_text_halo_blur;
    |    lowp float props_pad1;
    |    highp vec4 u_icon_fill_color;
    |    highp vec4 u_icon_halo_color;
    |    highp float u_icon_opacity;
    |    highp float u_icon_halo_width;
    |    highp float u_icon_halo_blur;
    |    lowp float props_pad2;
    |};
    |
""".trimMargin()

private val symbolText = symbolBlocks + """
    |void main() {
    |    highp vec4 u_fill_color = u_is_text ? u_text_fill_color : u_icon_fill_color;
    |    highp vec4 u_halo_color = u_is_text ? u_text_halo_color : u_icon_halo_color;
    |    highp float u_opacity = u_is_text ? u_text_opacity : u_icon_opacity;
    |    highp float u_halo_width = u_is_text ? u_text_halo_width : u_icon_halo_width;
    |    highp float u_halo_blur = u_is_text ? u_text_halo_blur : u_icon_halo_blur;
    |    float fontScale = u_is_text ? size / 24.0 : size;
    |    fragColor = u_fill_color * u_opacity;
    |}
    |
""".trimMargin()

private val symbolIcon = symbolBlocks + """
    |void main() {
    |    highp float u_opacity = u_is_text ? u_text_opacity : u_icon_opacity;
    |    fragColor = texture(u_texture, v_tex) * u_opacity;
    |}
    |
""".trimMargin()

private val lineSdf = """
    |layout (std140) uniform LineSDFTilePropsUBO {
    |    highp float u_sdfgamma;
    |};
    |
    |layout (std140) uniform LineEvaluatedPropsUBO {
    |    highp vec4 u_color;
    |};
    |
    |void main() { fragColor = u_color; }
    |
""".trimMargin()

private val backgroundPattern = """
    |layout (std140) uniform GlobalPaintParamsUBO {
    |    highp vec2 u_pattern_atlas_texsize;
    |};
    |
    |layout (std140) uniform BackgroundPatternPropsUBO {
    |    highp float u_opacity;
    |};
    |
    |void main() { fragColor = texture(u_image, v_pos) * u_opacity; }
    |
""".trimMargin()
