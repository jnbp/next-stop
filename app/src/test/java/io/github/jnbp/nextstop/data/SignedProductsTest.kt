package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv99: the signs of a stop in the search follow the sign in its name ("U Alt-Tegel" showed an S too). */
class SignedProductsTest {
    @Test
    fun aSignInTheNameLeavesOutTheOtherNetwork() {
        assertEquals(setOf("subway", "bus"), signedProducts("U Alt-Tegel", setOf("suburban", "subway", "bus")))
        assertEquals(setOf("suburban", "bus"), signedProducts("S Tegel", setOf("suburban", "subway", "bus")))
        assertEquals(setOf("suburban", "subway", "regional", "express"), signedProducts("S+U Berlin Hauptbahnhof", setOf("suburban", "subway", "regional", "express")))
    }

    @Test
    fun withoutASignOrWhereTheSignDisagreesNothingChanges() {
        val both = setOf("suburban", "subway")
        assertEquals(both, signedProducts("Alexanderplatz", both))
        // The provider lacks what the sign says: its products stay, nothing is guessed.
        assertEquals(setOf("suburban"), signedProducts("U Somewhere", setOf("suburban")))
        assertEquals(setOf("subway"), signedProducts("S+U Somewhere", setOf("subway")))
        // "U" alone at the start of a name without a blank is no sign.
        assertEquals(both, signedProducts("Uhlandstr.", both))
    }

    @Test
    fun aRowJoinedFromAnSAndAUStationNearbyKeepsBothSigns() {
        // Review of rv99: "S Example Str." and "U Example Str." 150 m apart are one row with the
        // departures of both (mergeStops); applying the sign of the row's name on the screen hid
        // the U-Bahn that departs there. The sign is applied per provider stop where it is read,
        // so the joined row keeps both.
        val s = Stop("900000990001", "S Example Str.", 52.4000, 13.6000, null, products = signedProducts("S Example Str.", setOf("suburban", "bus")))
        val u = Stop("900000990002", "U Example Str.", 52.4010, 13.6012, null, products = signedProducts("U Example Str.", setOf("subway")))
        val found = listOf(DataSource.Bvg to Result.success(listOf(s, u)))
        val merged = mergeSearch("Example Str", found, Result.success(emptyList()), 8, null, 52.40 to 13.60, covered = { _, _ -> true })
        val row = merged.single { it.kind == PlaceKind.Stop }
        assertTrue(row.products.containsAll(setOf("suburban", "subway")))
    }
}
