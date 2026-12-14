package io.github.jnbp.nextstop.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder

/*
 * rv146: the links of "In Google Maps öffnen" in the menu of a stop: a geo: link for the Google
 * Maps app, with the stop's name as the label of its pin, and the website's search for the
 * coordinates where the app is not there. Coordinates always with a decimal point, whatever the
 * language of the device; the name percent-encoded (spaces as %20, brackets too, so a name with
 * "(Berlin)" does not end the label early).
 */

/** The package of the Google Maps app. */
const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

/** [value] with at most six decimals (about 10 cm), a decimal point, no trailing zeros. */
internal fun coordinateText(value: Double): String =
    BigDecimal(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** [text] percent-encoded for a URI's query: UTF-8, spaces as %20 (not +). */
internal fun encodeQueryPart(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20")

/** The geo: link that shows a pin named [name] at ([latitude], [longitude]) in a maps app. */
fun googleMapsGeoUri(latitude: Double, longitude: Double, name: String?): String {
    val at = coordinateText(latitude) + "," + coordinateText(longitude)
    val label = name?.trim()?.takeIf { it.isNotEmpty() }?.let { "(" + encodeQueryPart(it) + ")" } ?: ""
    return "geo:$at?q=$at$label"
}

/** The website's search for ([latitude], [longitude]); opens the app where it takes the link. */
fun googleMapsSearchUrl(latitude: Double, longitude: Double): String =
    "https://www.google.com/maps/search/?api=1&query=" + coordinateText(latitude) + "%2C" + coordinateText(longitude)
