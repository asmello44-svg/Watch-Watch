package com.watchwatcher.app.data.specs

import com.watchwatcher.app.data.catalog.SearchNormalizer

/** [wikipedia] is the brand's Wikipedia article when its name alone leads elsewhere ("Omega" is the Greek letter). */
data class Manufacturer(
    val brand: String,
    val domain: String,
    val aliases: List<String> = emptyList(),
    val wikipedia: String? = null,
) {
    val homepage: String get() = "https://$domain/"
}

/** Official websites of watch manufacturers, used to pull specifications at the source. */
object Manufacturers {
    val all = listOf(
        Manufacturer("Rolex", "www.rolex.com"),
        Manufacturer("Tudor", "www.tudorwatch.com", wikipedia = "Tudor Watches"),
        Manufacturer("Omega", "www.omegawatches.com", wikipedia = "Omega SA"),
        Manufacturer("Seiko", "www.seikowatches.com"),
        Manufacturer("Grand Seiko", "www.grand-seiko.com"),
        Manufacturer("Cartier", "www.cartier.com", wikipedia = "Cartier (brand)"),
        Manufacturer("Patek Philippe", "www.patek.com"),
        Manufacturer("Audemars Piguet", "www.audemarspiguet.com", listOf("AP")),
        Manufacturer("Vacheron Constantin", "www.vacheron-constantin.com"),
        Manufacturer("A. Lange & Söhne", "www.alange-soehne.com", listOf("A. Lange & Sohne", "Lange")),
        Manufacturer("IWC", "www.iwc.com", listOf("IWC Schaffhausen"), wikipedia = "IWC Schaffhausen"),
        Manufacturer("Jaeger-LeCoultre", "www.jaeger-lecoultre.com", listOf("JLC")),
        Manufacturer("Panerai", "www.panerai.com"),
        Manufacturer("Breitling", "www.breitling.com", wikipedia = "Breitling SA"),
        Manufacturer("Hublot", "www.hublot.com"),
        Manufacturer("Zenith", "www.zenith-watches.com", wikipedia = "Zenith (watchmaker)"),
        Manufacturer("Blancpain", "www.blancpain.com"),
        Manufacturer("Breguet", "www.breguet.com", wikipedia = "Breguet (brand)"),
        Manufacturer("TAG Heuer", "www.tagheuer.com", listOf("Heuer")),
        Manufacturer("Longines", "www.longines.com"),
        Manufacturer("Tissot", "www.tissotwatches.com"),
        Manufacturer("Hamilton", "www.hamiltonwatch.com", wikipedia = "Hamilton Watch Company"),
        Manufacturer("Oris", "www.oris.ch"),
        Manufacturer("Sinn", "www.sinn.de", wikipedia = "Sinn (watchmaker)"),
        Manufacturer("NOMOS Glashütte", "nomos-glashuette.com", listOf("Nomos")),
        Manufacturer("Glashütte Original", "www.glashuette-original.com"),
        Manufacturer("Junghans", "www.junghans.de"),
        Manufacturer("Chopard", "www.chopard.com"),
        Manufacturer("Montblanc", "www.montblanc.com", wikipedia = "Montblanc (company)"),
        Manufacturer("Ulysse Nardin", "www.ulysse-nardin.com"),
        Manufacturer("Girard-Perregaux", "www.girard-perregaux.com"),
        Manufacturer("H. Moser & Cie", "www.h-moser.com", listOf("Moser")),
        Manufacturer("Richard Mille", "www.richardmille.com"),
        Manufacturer("Bell & Ross", "www.bellross.com"),
        Manufacturer("Rado", "www.rado.com", wikipedia = "Rado (watchmaker)"),
        Manufacturer("Mido", "www.midowatches.com"),
        Manufacturer("Certina", "www.certina.com"),
        Manufacturer("Frederique Constant", "frederiqueconstant.com"),
        Manufacturer("Casio", "www.casio.com", listOf("G-Shock", "Casio G-Shock")),
        Manufacturer("Citizen", "www.citizenwatch.com", wikipedia = "Citizen Watch"),
        Manufacturer("Bulova", "www.bulova.com"),
        Manufacturer("Swatch", "www.swatch.com", listOf("Omega x Swatch", "MoonSwatch")),
        Manufacturer("Timex", "www.timex.com", wikipedia = "Timex Group USA"),
        Manufacturer("Doxa", "www.doxawatches.com", wikipedia = "Doxa SA"),
        Manufacturer("Christopher Ward", "www.christopherward.com", wikipedia = "Christopher Ward (watchmaker)"),
        Manufacturer("Baltic", "baltic-watches.com"),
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
