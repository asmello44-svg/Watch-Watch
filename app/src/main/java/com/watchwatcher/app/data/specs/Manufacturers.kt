package com.watchwatcher.app.data.specs

import com.watchwatcher.app.data.catalog.SearchNormalizer

data class Manufacturer(val brand: String, val domain: String, val aliases: List<String> = emptyList()) {
    val homepage: String get() = "https://$domain/"
}

/** Official websites of watch manufacturers, used to pull specifications at the source. */
object Manufacturers {
    val all = listOf(
        Manufacturer("Rolex", "www.rolex.com"),
        Manufacturer("Tudor", "www.tudorwatch.com"),
        Manufacturer("Omega", "www.omegawatches.com"),
        Manufacturer("Seiko", "www.seikowatches.com"),
        Manufacturer("Grand Seiko", "www.grand-seiko.com"),
        Manufacturer("Cartier", "www.cartier.com"),
        Manufacturer("Patek Philippe", "www.patek.com"),
        Manufacturer("Audemars Piguet", "www.audemarspiguet.com", listOf("AP")),
        Manufacturer("Vacheron Constantin", "www.vacheron-constantin.com"),
        Manufacturer("A. Lange & Söhne", "www.alange-soehne.com", listOf("A. Lange & Sohne", "Lange")),
        Manufacturer("IWC", "www.iwc.com", listOf("IWC Schaffhausen")),
        Manufacturer("Jaeger-LeCoultre", "www.jaeger-lecoultre.com", listOf("JLC")),
        Manufacturer("Panerai", "www.panerai.com"),
        Manufacturer("Breitling", "www.breitling.com"),
        Manufacturer("Hublot", "www.hublot.com"),
        Manufacturer("Zenith", "www.zenith-watches.com"),
        Manufacturer("Blancpain", "www.blancpain.com"),
        Manufacturer("Breguet", "www.breguet.com"),
        Manufacturer("TAG Heuer", "www.tagheuer.com", listOf("Heuer")),
        Manufacturer("Longines", "www.longines.com"),
        Manufacturer("Tissot", "www.tissotwatches.com"),
        Manufacturer("Hamilton", "www.hamiltonwatch.com"),
        Manufacturer("Oris", "www.oris.ch"),
        Manufacturer("Sinn", "www.sinn.de"),
        Manufacturer("NOMOS Glashütte", "nomos-glashuette.com", listOf("Nomos")),
        Manufacturer("Glashütte Original", "www.glashuette-original.com"),
        Manufacturer("Junghans", "www.junghans.de"),
        Manufacturer("Chopard", "www.chopard.com"),
        Manufacturer("Montblanc", "www.montblanc.com"),
        Manufacturer("Ulysse Nardin", "www.ulysse-nardin.com"),
        Manufacturer("Girard-Perregaux", "www.girard-perregaux.com"),
        Manufacturer("H. Moser & Cie", "www.h-moser.com", listOf("Moser")),
        Manufacturer("Richard Mille", "www.richardmille.com"),
        Manufacturer("Bell & Ross", "www.bellross.com"),
        Manufacturer("Rado", "www.rado.com"),
        Manufacturer("Mido", "www.midowatches.com"),
        Manufacturer("Certina", "www.certina.com"),
        Manufacturer("Frederique Constant", "frederiqueconstant.com"),
        Manufacturer("Casio", "www.casio.com", listOf("G-Shock", "Casio G-Shock")),
        Manufacturer("Citizen", "www.citizenwatch.com"),
        Manufacturer("Bulova", "www.bulova.com"),
        Manufacturer("Swatch", "www.swatch.com", listOf("Omega x Swatch", "MoonSwatch")),
        Manufacturer("Timex", "www.timex.com"),
        Manufacturer("Doxa", "www.doxawatches.com"),
        Manufacturer("Christopher Ward", "www.christopherward.com"),
        Manufacturer("Baltic", "baltic-watches.com", listOf("Baltic Watches")),
        // Independent microbrands that sell direct from their own stores.
        Manufacturer("Trafford Watch Co.", "www.traffordwatchco.com", listOf("Trafford", "Trafford Watch Company", "Trafford Watch Co")),
        Manufacturer("Wren", "wrenwatches.com", listOf("Wren Watches")),
        Manufacturer("Studio Underd0g", "underd0g.com", listOf("Studio Underdog", "Underd0g", "Underdog")),
        Manufacturer("Monta", "montawatch.com", listOf("Monta Watch")),
        Manufacturer("Kuoe Kyoto", "www.kuoe-en.com", listOf("Kuoe", "KUOE Kyoto")),
        Manufacturer("Kiwame Tokyo", "kiwametokyo.com", listOf("Kiwame", "Kiwame Tokyo Asakusa")),
        Manufacturer("Oak & Oscar", "oakandoscar.com", listOf("Oak and Oscar", "Oak Oscar")),
        Manufacturer("Lorier", "www.lorierwatches.com", listOf("Lorier Watches")),
        Manufacturer("Halios", "www.halioswatches.com", listOf("Halios Watches")),
        Manufacturer("Farer", "www.farer.com", listOf("Farer Watches")),
        Manufacturer("Brew", "www.brew-watches.com", listOf("Brew Watches", "Brew Watch Co")),
        Manufacturer("Zelos", "www.zeloswatches.com", listOf("Zelos Watches")),
        Manufacturer("Serica", "www.serica-watches.com", listOf("Serica Watches")),
        Manufacturer("Vaer", "www.vaerwatches.com", listOf("Vaer Watches")),
        Manufacturer("anOrdain", "www.anordain.com", listOf("an Ordain")),
        Manufacturer("Unimatic", "www.unimaticwatches.com", listOf("Unimatic Watches")),
        Manufacturer("Nodus", "www.noduswatches.com", listOf("Nodus Watches")),
        Manufacturer("Furlan Marri", "www.furlanmarri.com", listOf("Furlan Marri Watches")),
        Manufacturer("Beaubleu", "beaubleu-paris.com", listOf("Beaubleu Paris")),
        Manufacturer("Cincinnati Watch Company", "cincinnatiwatch.com", listOf("Cincinnati Watch Co.", "Cincinnati Watch")),
        Manufacturer("Dennison", "dennisonwatch.com", listOf("Dennison Watch", "ALD")),
        Manufacturer("DuFrane", "dufranewatches.com", listOf("Dufrane Watches")),
        Manufacturer("echo/neutra", "echoneutra.com", listOf("Echo Neutra", "echoneutra")),
        Manufacturer("Hegid", "hegid.com", listOf("Hegid Watches")),
        Manufacturer("Traska", "www.traskawatch.com", listOf("Traska Watch Co.", "Traska Watches")),
        Manufacturer("Isotope", "www.isotopewatches.com", listOf("Isotope Watches")),
        Manufacturer("Albishorn", "albishorn-watches.ch", listOf("Albishorn Watches")),
        Manufacturer("Naoya Hida", "naoyahidawatch.com", listOf("Naoya Hida & Co.", "NH Watch")),
        Manufacturer("Berneron", "www.berneron.ch"),
        Manufacturer("Fleming", "www.fleming.watch", listOf("Fleming Watches")),
        Manufacturer("J.N. Shapiro", "www.jnshapirowatches.com", listOf("JN Shapiro", "Josh Shapiro", "Joshua Shapiro")),
        Manufacturer("F.P. Journe", "www.fpjourne.com", listOf("FP Journe", "F.P.Journe", "FPJourne", "Journe")),
    )

    fun forUrl(url: String): Manufacturer? {
        val host = com.watchwatcher.app.data.net.Urls.host(url) ?: return null
        return all.firstOrNull { com.watchwatcher.app.data.net.Urls.isOnSite(host, it.domain) }
    }

    /** The brand named anywhere in free text, e.g. "omega speedmaster" → Omega. */
    fun detect(text: String): Manufacturer? {
        val t = " " + SearchNormalizer.normalize(text) + " "
        if (t.isBlank()) return null
        return all.sortedByDescending { it.brand.length }.firstOrNull { m ->
            (listOf(m.brand) + m.aliases).any { name -> t.contains(" " + SearchNormalizer.normalize(name) + " ") }
        }
    }

    fun forBrand(brand: String): Manufacturer? {
        val b = SearchNormalizer.normalize(brand)
        return all.firstOrNull { m ->
            SearchNormalizer.normalize(m.brand) == b || m.aliases.any { SearchNormalizer.normalize(it) == b }
        } ?: all.firstOrNull { m -> b.startsWith(SearchNormalizer.normalize(m.brand)) }
    }
}
