package io.github.jnbp.nextstop.data

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** rv146: the links of "In Google Maps öffnen" in the menu of a stop. */
class GoogleMapsLinkTest {
    @Test
    fun geoLinkWithThePinNamedAfterTheStop() {
        assertEquals(
            "geo:52.5251,13.369402?q=52.5251,13.369402(S%20Hauptbahnhof)",
            googleMapsGeoUri(52.5251, 13.3694021, "S Hauptbahnhof"),
        )
    }

    @Test
    fun namesAreEncodedUmlautsBracketsAndAll() {
        assertEquals(
            "geo:52.5,13.4?q=52.5,13.4(U%20M%C3%B6ckernbr%C3%BCcke%20%28Berlin%29%20%26%20Stra%C3%9Fe%2C%20Gleis%201%2F2)",
            googleMapsGeoUri(52.5, 13.4, "U Möckernbrücke (Berlin) & Straße, Gleis 1/2"),
        )
    }

    @Test
    fun withoutANameThePinIsTheCoordinates() {
        assertEquals("geo:48.137154,11.576124?q=48.137154,11.576124", googleMapsGeoUri(48.137154, 11.576124, null))
        assertEquals("geo:48.1,11.5?q=48.1,11.5", googleMapsGeoUri(48.1, 11.5, "  "))
    }

    @Test
    fun aDecimalPointWhateverTheLanguageOfTheDevice() {
        val before = Locale.getDefault()
        try {
            for (locale in listOf(Locale.GERMANY, Locale.FRANCE, Locale("ar", "EG"), Locale("hi", "IN"))) {
                Locale.setDefault(locale)
                assertEquals("geo:52.52,-0.125?q=52.52,-0.125(A)", googleMapsGeoUri(52.52, -0.125, "A"))
                assertEquals("https://www.google.com/maps/search/?api=1&query=52.52%2C-0.125", googleMapsSearchUrl(52.52, -0.125))
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun southWestAndRoundedToSixDecimals() {
        assertEquals("https://www.google.com/maps/search/?api=1&query=-33.868821%2C-151.209296", googleMapsSearchUrl(-33.8688214, -151.2092956))
        assertEquals("geo:0,0?q=0,0", googleMapsGeoUri(0.0, 0.0, null))
        assertEquals("1", coordinateText(0.9999999))
    }
}
