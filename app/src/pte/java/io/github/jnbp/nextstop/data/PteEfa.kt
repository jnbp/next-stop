package io.github.jnbp.nextstop.data

import de.schildbach.pte.BayernProvider
import de.schildbach.pte.BsvagProvider
import de.schildbach.pte.DingProvider
import de.schildbach.pte.GvhProvider
import de.schildbach.pte.KvvProvider
import de.schildbach.pte.MvvProvider
import de.schildbach.pte.NetworkProvider
import de.schildbach.pte.NvbwProvider
import de.schildbach.pte.VgnProvider
import de.schildbach.pte.VmvProvider
import de.schildbach.pte.VrnProvider
import de.schildbach.pte.VrrProvider
import de.schildbach.pte.VvmProvider
import de.schildbach.pte.VvoProvider
import de.schildbach.pte.VvsProvider
import java.util.concurrent.ConcurrentHashMap

/**
 * The EFA servers of transit associations through public-transport-enabler, for the realtime
 * overlays (see RealtimeOverlay, OverlayKind.Efa): only providers of the library that need no
 * credentials (no HAFAS client authorization, no client certificate such as VRS). One client
 * per source for the whole process.
 */
object PteEfa {
    private val clients = ConcurrentHashMap<OverlaySource, TransitSource>()

    /** The client of [source]; null for a source that is no EFA server. */
    fun client(source: OverlaySource): TransitSource? {
        clients[source]?.let { return it }
        val provider = providerOf(source) ?: return null
        return clients.getOrPut(source) { PteSource("", provider) }
    }

    private fun providerOf(source: OverlaySource): NetworkProvider? = when (source) {
        OverlaySource.EfaKvv -> KvvProvider()
        OverlaySource.EfaVvs -> VvsProvider()
        OverlaySource.EfaDing -> DingProvider()
        OverlaySource.EfaVrn -> VrnProvider()
        OverlaySource.EfaNvbw -> NvbwProvider()
        OverlaySource.EfaVgn -> VgnProvider()
        OverlaySource.EfaMvv -> MvvProvider()
        OverlaySource.EfaVvm -> VvmProvider()
        OverlaySource.EfaBayern -> BayernProvider()
        OverlaySource.EfaVrr -> VrrProvider()
        OverlaySource.EfaVvo -> VvoProvider()
        OverlaySource.EfaGvh -> GvhProvider()
        OverlaySource.EfaBsvag -> BsvagProvider()
        OverlaySource.EfaVmv -> VmvProvider()
        OverlaySource.VbbRt, OverlaySource.VbnRt, OverlaySource.KvvSiri, OverlaySource.GtfsDeAlerts -> null
    }
}
