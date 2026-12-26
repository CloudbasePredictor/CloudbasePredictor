package com.cloudbasepredictor.model

import com.cloudbasepredictor.util.toFixedDecimalString

/** A place that a [FavoritesShareLink] carries: only its name and where it is. */
data class SharedFavorite(
    val name: String,
    val latitude: Double,
    val longitude: Double,
) {
    /** A new favorite, stored like one that was added by hand. */
    fun toSavedPlace(): SavedPlace =
        SavedPlace.fromCoordinates(latitude = latitude, longitude = longitude)
            .copy(name = name, isFavorite = true)

    /** Its forecast, opened once without saving the place. */
    fun toPlaceLocation(): PlaceLocation = PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

/**
 * The favorites of one device as a link that the web app and the Android app read.
 *
 * The places stand after `#`, which a browser does not send to a server:
 * `…/CloudbasePredictor/favorites/#1~47.6634,11.5233,Brauneck~46.9792,8.2555,Pilatus+Kulm~n2`.
 * `1` is the version of the format, then come the places and last `n` with their number, so that a link cut
 * short by a messenger is told from a whole one. Each place is latitude, longitude and the name. In
 * the name, a space is `+`; ASCII characters other than letters, digits, `-`, `_` and `.`, invisible
 * characters and emoji are percent-encoded, and other letters stay as they are, which keeps a link of
 * Cyrillic, Georgian, Thai or Chinese names short enough for a QR code. The page at [PATH] forwards a
 * browser to the web app. Opened from the web app in the Android app, the places stand in the query
 * parameter [QUERY_PARAMETER] instead, as `#` ends the address of an `intent:` link.
 */
object FavoritesShareLink {
    /** The path of the link below the web app. */
    const val PATH = "favorites/"

    /** The web address of a link with [PATH], without the places. */
    const val URL_PREFIX = "$WEB_APP_URL$PATH"

    const val QUERY_PARAMETER = "p"

    /** At most this many places are read from a link; the rest are left out. */
    const val MAX_PLACES = 500

    /**
     * Longer links, in UTF-8 bytes, make a QR code too dense to be read from a phone screen: at the
     * lowest error correction this is a code of 125 modules a side, which holds 20 places with Thai names.
     */
    const val QR_CODE_MAX_BYTES = 1400

    /** A longer part after `#` is not read at all: [MAX_PLACES] places with long names stay below it. */
    const val MAX_PAYLOAD_LENGTH = 400_000

    fun toUrl(places: List<SavedPlace>): String = URL_PREFIX + "#" + encodePayload(places)

    fun encodePayload(places: List<SavedPlace>): String =
        (listOf(FORMAT_VERSION) + places.map(::encodePlace) + "$COUNT_MARKER${places.size}")
            .joinToString(PLACE_SEPARATOR.toString())

    /** Whether [url] still makes a QR code that a phone camera reads. */
    fun fitsQrCode(url: String): Boolean = url.encodeToByteArray().size <= QR_CODE_MAX_BYTES

    /**
     * The places of a link, with or without its address, or null when it holds none in a known format.
     * A place that cannot be read is left out. A link that was cut short gives an empty list: none of
     * its places are used, so that nothing is added from half a link.
     */
    fun decode(link: String): List<SharedFavorite>? {
        val payload = when {
            '#' in link -> link.substringAfter('#')
            '?' in link -> link.substringAfter('?')
                .split('&')
                .firstOrNull { it.startsWith("$QUERY_PARAMETER=") }
                ?.substringAfter('=')
            else -> link
        } ?: return null
        return decodePayload(payload)
    }

    /** The places of the part after `#` as [decode] reads them. */
    fun decodePayload(payload: String): List<SharedFavorite>? {
        val text = payload.trim()
        val known = text.length <= MAX_PAYLOAD_LENGTH && PLACE_SEPARATOR in text &&
            text.substringBefore(PLACE_SEPARATOR) == FORMAT_VERSION
        if (!known) return null
        val parts = text.split(PLACE_SEPARATOR).drop(1)
        // No latitude starts with the marker, so a link cut right after a separator never looks whole.
        val declaredCount = parts.last().takeIf { it.startsWith(COUNT_MARKER) }?.drop(1)
            ?.takeIf { digits -> digits.isNotEmpty() && digits.all(Char::isDigit) }?.toIntOrNull()
        val places = parts.dropLast(1)
        return when {
            declaredCount != places.size -> emptyList()
            places.isEmpty() -> null
            else -> places.asSequence().take(MAX_PLACES).mapNotNull(::decodePlace).toList()
                .takeIf { it.isNotEmpty() }
        }
    }

    private fun encodePlace(place: SavedPlace): String =
        listOf(
            place.latitude.toCoordinateText(),
            place.longitude.toCoordinateText(),
            FavoriteNameText.encode(place.name.trim()),
        ).joinToString(FIELD_SEPARATOR.toString())

    private fun decodePlace(text: String): SharedFavorite? {
        val fields = text.split(FIELD_SEPARATOR, limit = FIELD_COUNT).takeIf { it.size == FIELD_COUNT }
        val latitude = fields?.get(0)?.toCoordinateOrNull()?.takeIf { it in LATITUDES }
        val longitude = fields?.get(1)?.toCoordinateOrNull()?.takeIf { it in LONGITUDES }
        if (fields == null || latitude == null || longitude == null) return null
        val name = FavoriteNameText.clean(FavoriteNameText.decode(fields[2].take(MAX_ENCODED_NAME_LENGTH)))
            .ifEmpty { SavedPlace.fromCoordinates(latitude, longitude).name }
        return SharedFavorite(name = name, latitude = latitude, longitude = longitude)
    }

    /** The same numbers on every platform: an optional minus, digits and at most one decimal point. */
    private fun String.toCoordinateOrNull(): Double? = takeIf { COORDINATE.matches(it) }?.toDoubleOrNull()

    private fun Double.toCoordinateText(): String =
        toFixedDecimalString(COORDINATE_DECIMAL_PLACES).trimEnd('0').trimEnd('.')

    private const val FORMAT_VERSION = "1"
    private const val PLACE_SEPARATOR = '~'
    private const val FIELD_SEPARATOR = ','
    private const val FIELD_COUNT = 3
    private const val COUNT_MARKER = 'n'

    /** About one metre: far below the 30 m within which two places count as the same. */
    private const val COORDINATE_DECIMAL_PLACES = 5

    /** Enough for [FavoriteNameText.MAX_LENGTH] characters that each are four percent-encoded bytes. */
    private const val MAX_ENCODED_NAME_LENGTH = FavoriteNameText.MAX_LENGTH * 12

    private val LATITUDES = -90.0..90.0
    private val LONGITUDES = -180.0..180.0
    private val COORDINATE = Regex("-?\\d{1,3}(\\.\\d{1,10})?")
}

/** Names in a [FavoritesShareLink]: written so that the separators of the link stay apart, read back tidy. */
private object FavoriteNameText {
    /** Without invisible characters, which could turn a name around, and not ending in half an emoji. */
    fun clean(name: String): String {
        val visible = buildString {
            name.forEachIndexed { index, char ->
                val wholePair = if (char.isHighSurrogate()) {
                    name.getOrNull(index + 1)?.isLowSurrogate() == true
                } else {
                    name.getOrNull(index - 1)?.isHighSurrogate() == true
                }
                when {
                    char.isWhitespace() -> append(' ')
                    // What decoding makes of bytes that are no UTF-8.
                    char == REPLACEMENT_CHARACTER -> Unit
                    char.isSurrogate() -> if (wholePair) append(char)
                    // Joiners build emoji sequences and Persian or Indic words; other format characters,
                    // such as bidi controls, could turn a name around.
                    char.code in JOINER_CODES || char.category !in INVISIBLE -> append(char)
                }
            }
        }
        // Joiners alone are no name: the place then gets the name of its coordinates.
        val tidy = visible.trim().replace(SPACES, " ")
            .takeUnless { text -> text.all { it == ' ' || it.code in JOINER_CODES } }
            .orEmpty()
        val cut = tidy.take(MAX_LENGTH)
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1).trimEnd() else cut
    }

    fun encode(name: String): String = buildString {
        var index = 0
        while (index < name.length) {
            val char = name[index]
            val pairEnd = if (char.isHighSurrogate() && name.getOrNull(index + 1)?.isLowSurrogate() == true) 2 else 1
            val text = name.substring(index, index + pairEnd)
            when {
                char == ' ' -> append('+')
                char in PLAIN_NAME_CHARACTERS -> append(char)
                pairEnd == 1 && char.code >= FIRST_NON_ASCII_LETTER && char.category !in ENCODED_CATEGORIES ->
                    append(char)
                else -> text.encodeToByteArray().forEach { byte ->
                    val code = byte.toInt() and BYTE_MASK
                    append('%').append(code.toString(HEX_RADIX).uppercase().padStart(2, '0'))
                }
            }
            index += pairEnd
        }
    }

    fun decode(text: String): String {
        val bytes = ArrayList<Byte>(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            val escaped = if (char == '%' && index + ESCAPE_LENGTH <= text.length) {
                text.substring(index + 1, index + ESCAPE_LENGTH)
                    .takeIf { digits -> digits.all { it.isHexDigit() } }
                    ?.toInt(HEX_RADIX)
            } else {
                null
            }
            when {
                escaped != null -> {
                    bytes += escaped.toByte()
                    index += ESCAPE_LENGTH
                }
                char == '+' -> {
                    bytes += ' '.code.toByte()
                    index++
                }
                else -> {
                    bytes += char.toString().encodeToByteArray().toList()
                    index++
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || lowercaseChar() in 'a'..'f'

    const val MAX_LENGTH = 80
    private const val PLAIN_NAME_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_."
    /** The first character after the C1 controls and the no-break space. */
    private const val FIRST_NON_ASCII_LETTER = 0xA1
    private const val REPLACEMENT_CHARACTER = '\uFFFD'
    private const val HEX_RADIX = 16
    private const val BYTE_MASK = 0xFF
    private const val ESCAPE_LENGTH = 3
    private val SPACES = Regex(" +")
    /** Zero width non-joiner and joiner, as codes: they are no text that the interface draws. */
    private val JOINER_CODES = 0x200C..0x200D
    private val INVISIBLE = setOf(
        CharCategory.CONTROL,
        CharCategory.FORMAT,
        CharCategory.PRIVATE_USE,
        CharCategory.UNASSIGNED,
    )
    private val ENCODED_CATEGORIES = INVISIBLE + setOf(
        CharCategory.SURROGATE,
        CharCategory.SPACE_SEPARATOR,
        CharCategory.LINE_SEPARATOR,
        CharCategory.PARAGRAPH_SEPARATOR,
    )
}

/** What a link adds to the favorites of this device. */
data class FavoritesImportPlan(
    /** The places to add, in the order of the link. */
    val newPlaces: List<SharedFavorite>,
    /** The saved favorites that the link also has, each once, in the order of the link. */
    val alreadySaved: List<SavedPlace>,
) {
    /**
     * Whether the link was cut short: a whole link has at least one place, so a plan without any
     * comes only from the empty list that [FavoritesShareLink.decode] gives for half a link.
     */
    val isIncompleteLink: Boolean get() = newPlaces.isEmpty() && alreadySaved.isEmpty()
}

/**
 * Adding only: a place of the link within [thresholdMeters] of a saved favorite, or of a place before it
 * in the link, is that one. Nothing saved is renamed or removed.
 */
fun planFavoritesImport(
    saved: List<SavedPlace>,
    incoming: List<SharedFavorite>,
    thresholdMeters: Double = COLOCATED_MARKER_THRESHOLD_METERS,
): FavoritesImportPlan {
    val favorites = saved.filter { it.isFavorite }
    val newPlaces = mutableListOf<SharedFavorite>()
    val alreadySaved = linkedSetOf<SavedPlace>()
    incoming.forEach { place ->
        val savedTwin = favorites.firstOrNull { it.isNearby(place.latitude, place.longitude, thresholdMeters) }
        val newTwin = newPlaces.any { it.toSavedPlace().isNearby(place.latitude, place.longitude, thresholdMeters) }
        when {
            savedTwin != null -> alreadySaved += savedTwin
            !newTwin -> newPlaces += place
        }
    }
    return FavoritesImportPlan(newPlaces = newPlaces, alreadySaved = alreadySaved.toList())
}

/**
 * Which new places of a [FavoritesImportPlan] the user keeps ticked: all of them at first. It names the
 * ones taken off, so that it stays right when the plan is made again from the same link.
 */
data class SharedFavoritesSelection(private val unticked: Set<SharedFavorite> = emptySet()) {
    fun isTicked(place: SharedFavorite): Boolean = place !in unticked

    fun toggled(place: SharedFavorite): SharedFavoritesSelection =
        SharedFavoritesSelection(if (place in unticked) unticked - place else unticked + place)

    /** The ticked places of [plan], in the order of the link. */
    fun tickedIn(plan: FavoritesImportPlan): List<SharedFavorite> = plan.newPlaces.filter(::isTicked)
}
