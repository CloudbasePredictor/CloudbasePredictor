package com.cloudbasepredictor.data.search

/**
 * Text as search compares it: lower case, accents removed ("Säntis" and "SANTIS" are both "santis"), every run
 * of characters other than letters and digits one space, trimmed. Kotlin has no Unicode normalisation on every
 * target, so the accents come from a table: Latin (Latin-1, Extended-A and -B, Extended Additional, which holds
 * Vietnamese), plus the accented Greek vowels and the Cyrillic letters with a diacritic.
 */
internal fun String.foldForSearch(): String {
    val builder = StringBuilder(length)
    var pendingSpace = false
    for (char in this) {
        val single = foldSingle(char)
        val separates = single == SEPARATES && char !in COMBINING_MARKS && char !in MULTI_LETTER_FOLDS
        when {
            separates -> pendingSpace = builder.isNotEmpty()
            single == SEPARATES && char in COMBINING_MARKS -> Unit
            else -> {
                if (pendingSpace) builder.append(' ')
                pendingSpace = false
                if (single == SEPARATES) builder.append(MULTI_LETTER_FOLDS.getValue(char)) else builder.append(single)
            }
        }
    }
    return builder.toString()
}

/** The words of a folded text. */
internal fun String.searchWords(): List<String> = if (isEmpty()) emptyList() else split(' ')

/**
 * The one character [char] folds to, or [SEPARATES] for a character that separates words, a combining mark and
 * a letter of [MULTI_LETTER_FOLDS]. Plain ASCII, nearly all of the launch-site names, takes the first branches.
 */
private fun foldSingle(char: Char): Char = when (char) {
    in 'a'..'z', in '0'..'9' -> char
    in 'A'..'Z' -> char + ('a' - 'A')
    else -> foldNonAscii(char)
}

@Suppress("ReturnCount")
private fun foldNonAscii(char: Char): Char {
    if (char in COMBINING_MARKS || char in MULTI_LETTER_FOLDS) return SEPARATES
    if (char.code < LATIN_START) return if (char.isLetterOrDigit()) char.lowercaseChar() else SEPARATES
    val code = char.code
    val tableFold = when (code) {
        in LATIN_START..LATIN_END -> LATIN_FOLDS[code - LATIN_START]
        in LATIN_ADDITIONAL_START..LATIN_ADDITIONAL_END -> LATIN_ADDITIONAL_FOLDS[code - LATIN_ADDITIONAL_START]
        else -> NO_FOLD
    }
    return when {
        tableFold != NO_FOLD -> tableFold
        else -> OTHER_FOLDS[char] ?: if (char.isLetterOrDigit()) char.lowercaseChar() else SEPARATES
    }
}

/** Not a character of any name: marks a separator in [foldSingle]. */
private const val SEPARATES = '\u0000'
private const val NO_FOLD = '.'
private val COMBINING_MARKS = '\u0300'..'\u036f'

// One character per code point from U+00C0: the lower-case letter it folds to, '.' when it has none.
private const val LATIN_START = 0x00C0
private const val LATIN_END = 0x024F
private const val LATIN_FOLDS =
    "aaaaaa.ceeeeiiiidnooooo.ouuuuy..aaaaaa.ceeeeiiiidnooooo.ouuuuy.yaaaaaaccccccccddddeeeeeeeeeegggg" +
        "gggghhhhiiiiiiiiii..jjkkkllllllllllnnnnnnnnnoooooo..rrrrrrssssssssttttttuuuuuuuuuuuuwwyyyzzzzzzs" +
        "b........d.............i........oo.............uu....zz......................aaiioouuuuuuuuuu.aa" +
        "aa....ggkkoooo..j...gg..nnaa....aaaaeeeeiiiioooorrrruuuusstt..hh......aaeeooooooooyy............" +
        "...b............"

// The same from U+1E00.
private const val LATIN_ADDITIONAL_START = 0x1E00
private const val LATIN_ADDITIONAL_END = 0x1EFF
private const val LATIN_ADDITIONAL_FOLDS =
    "aabbbbbbccddddddddddeeeeeeeeeeffgghhhhhhhhhhiiiikkkkkkllllllllmmmmmmnnnnnnnnoooooooopppprrrrrrrr" +
        "ssssssssssttttttttuuuuuuuuuuvvvvwwwwwwwwwwxxxxyyzzzzzzhtwy......aaaaaaaaaaaaaaaaaaaaaaaaeeeeeeee" +
        "eeeeeeeeiiiioooooooooooooooooooooooouuuuuuuuuuuuuuyyyyyyyy......"

private val MULTI_LETTER_FOLDS: Map<Char, String> = mapOf(
    '\u00df' to "ss", '\u1e9e' to "ss", '\u00c6' to "ae", '\u00e6' to "ae",
    '\u0152' to "oe", '\u0153' to "oe", '\u00de' to "th", '\u00fe' to "th",
)

// Greek vowels with tonos or dialytika, and Cyrillic letters with a diacritic, to their plain lower-case letter.
private val OTHER_FOLDS: Map<Char, Char> = mapOf(
    '\u0386' to '\u03b1', '\u0388' to '\u03b5', '\u0389' to '\u03b7', '\u038a' to '\u03b9', '\u038c' to '\u03bf',
    '\u038e' to '\u03c5', '\u038f' to '\u03c9', '\u0390' to '\u03b9', '\u03aa' to '\u03b9', '\u03ab' to '\u03c5',
    '\u03ac' to '\u03b1', '\u03ad' to '\u03b5', '\u03ae' to '\u03b7', '\u03af' to '\u03b9', '\u03b0' to '\u03c5',
    '\u03ca' to '\u03b9', '\u03cb' to '\u03c5', '\u03cc' to '\u03bf', '\u03cd' to '\u03c5', '\u03ce' to '\u03c9',
    '\u03c2' to '\u03c3',
    '\u0400' to '\u0435', '\u0401' to '\u0435', '\u0450' to '\u0435', '\u0451' to '\u0435',
    '\u0403' to '\u0433', '\u0453' to '\u0433', '\u0407' to '\u0456', '\u0457' to '\u0456',
    '\u040c' to '\u043a', '\u045c' to '\u043a', '\u040d' to '\u0438', '\u045d' to '\u0438',
    '\u0419' to '\u0438', '\u0439' to '\u0438', '\u040e' to '\u0443', '\u045e' to '\u0443',
)
