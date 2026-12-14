package io.github.jnbp.nextstop.data

/**
 * rv161: the word for a ride whose line has no name at all (see unnamedRideName): its product
 * ("Fernbus", "Zug"), else "Fahrt". Shown on its badge, block and chip in place of a bare "?",
 * which told nothing (a night train without number, Berlin, 12.12.). Short enough for a badge.
 */
fun rideWord(product: String, german: Boolean = AppLanguage.german): String = when (product) {
    "express", "regional" -> if (german) "Zug" else "Train"
    "suburban" -> "S-Bahn"
    "subway" -> if (german) "U-Bahn" else "Metro"
    "tram" -> "Tram"
    "bus" -> "Bus"
    "coach" -> if (german) "Fernbus" else "Coach"
    "ferry" -> if (german) "Fähre" else "Ferry"
    else -> if (german) "Fahrt" else "Ride"
}
