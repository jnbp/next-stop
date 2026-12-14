package io.github.jnbp.nextstop.data

/**
 * Stand-in for the EFA servers of public-transport-enabler in builds without that library
 * (see src/pte/java): no client, so the EFA overlays stay unused there.
 */
object PteEfa {
    @Suppress("UNUSED_PARAMETER")
    fun client(source: OverlaySource): TransitSource? = null
}
