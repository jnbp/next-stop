package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv78: the operators of the feed list as a person reads them (the tile "Echtzeit", the Regionen page). */
class OperatorNamesTest {
    @Test
    fun knownFeedsGetTheirOperatorsOwnName() {
        assertEquals("opentransportdata.swiss", operatorDisplayName("Opentransportdataswiss"))
        assertEquals("De Lijn", operatorDisplayName("Delijn"))
        assertEquals("VIA Rail", operatorDisplayName("Viarail"))
        assertEquals("OC Transpo", operatorDisplayName("OCTranspo"))
        assertEquals("Sofia", operatorDisplayName("SOFIA"))
    }

    @Test
    fun otherWordsInLowerCaseGetACapital() {
        assertEquals("Volan Ajka", operatorDisplayName("Volan ajka"))
        assertEquals("Transport Victoria Metro Trains", operatorDisplayName("Transport Victoria metro trains"))
        // Short words and words written otherwise stay.
        assertEquals("Transport for New South Wales Sydney Ferries", operatorDisplayName("Transport for New South Wales sydney ferries"))
        assertEquals("RENFE Larga Distancia y AVE", operatorDisplayName("RENFE Larga Distancia y AVE"))
        assertEquals("Àrea Metropolitana de Barcelona (AMB)", operatorDisplayName("Àrea Metropolitana de Barcelona (AMB)"))
        assertEquals("Amarillo bw", operatorDisplayName("Amarillo bw"))
        assertEquals("BKK", operatorDisplayName("BKK"))
        assertEquals("ELRON", operatorDisplayName("ELRON"))
        assertEquals("伊勢市コミュニティバス「おかげバス」", operatorDisplayName("伊勢市コミュニティバス「おかげバス」"))
    }
}
