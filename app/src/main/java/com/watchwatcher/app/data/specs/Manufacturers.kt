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
        Manufacturer("Jaeger-LeCoultre", "www.jaeger-lecoultre.com", listOf("JLC", "Jaeger LeCoultre")),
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
        Manufacturer("Bulgari", "www.bulgari.com", listOf("Bvlgari")),
        Manufacturer("Universal Genève", "www.universalgeneve.com", listOf("Universal Geneve")),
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
        Manufacturer("Accutron", "www.accutronwatch.com"),
        Manufacturer("Alpina", "alpinawatches.com", listOf("Alpina Watches")),
        Manufacturer("Arnold & Son", "www.arnoldandson.com", listOf("Arnold and Son")),
        Manufacturer("Ball", "www.ballwatch.com", listOf("Ball Watch", "Ball Watch Company")),
        Manufacturer("Baume & Mercier", "www.baume-et-mercier.com", listOf("Baume et Mercier", "Baume and Mercier")),
        Manufacturer("Chanel", "www.chanel.com"),
        Manufacturer("Gallet", "www.gallet.com"),
        Manufacturer("Laco", "www.laco.de"),
        Manufacturer("Louis Erard", "www.louiserard.com"),
        Manufacturer("Marathon", "www.marathonwatch.com", listOf("Marathon Watch")),
        Manufacturer("Maurice Lacroix", "www.mauricelacroix.com"),
        Manufacturer("MB&F", "www.mbandf.com", listOf("MB and F", "MBF")),
        Manufacturer("MeisterSinger", "meistersinger.com"),
        Manufacturer("Mühle Glashütte", "www.muehle-glashuette.de", listOf("Muehle Glashuette", "Mühle")),
        Manufacturer("Orient", "www.orientwatchusa.com", listOf("Orient Star", "Orient Watch")),
        Manufacturer("Parmigiani Fleurier", "www.parmigiani.com", listOf("Parmigiani")),
        Manufacturer("Raymond Weil", "www.raymond-weil.com"),
        Manufacturer("RGM", "www.rgmwatches.com", listOf("RGM Watch Co.")),
        Manufacturer("Squale", "www.squale.ch"),
        Manufacturer("Victorinox", "www.victorinox.com", listOf("Victorinox Swiss Army", "Swiss Army")),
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
        // Microbrands from Teddy Baldassarre's guide to microbrand watches.
        Manufacturer("Astor & Banks", "astorandbanks.com", listOf("Astor and Banks")),
        Manufacturer("BA111OD", "ba111od.com"),
        Manufacturer("Fears", "www.fearswatches.com", listOf("Fears Watch Company")),
        Manufacturer("H.G.P.", "www.hgp-watches.com", listOf("HGP", "HGP Watches")),
        Manufacturer("Henry Archer", "henryarcher.com"),
        Manufacturer("Héron", "www.heronwatches.com", listOf("Heron", "Heron Watches")),
        Manufacturer("Jack Mason", "jackmasonbrand.com"),
        Manufacturer("Lorca", "lorcawatches.com"),
        Manufacturer("Markwell", "www.markwellwatches.com", listOf("Markwell Watch Co.")),
        Manufacturer("Prevail", "prevailwatches.com"),
        Manufacturer("RZE", "rzewatches.com", listOf("RZE Watches")),
        Manufacturer("Sheffield", "sheffieldwatches.com", listOf("Sheffield Watches")),
        Manufacturer("Sunrex", "sunrexwatches.com"),
        Manufacturer("TSAO Baltimore", "tsaobaltimore.com", listOf("TSAO")),
        Manufacturer("Marin Instruments", "www.marininstruments.com", listOf("Marin")),
        Manufacturer("Nezumi Studios", "www.nezumistudios.com", listOf("Nezumi")),
        Manufacturer("Airain", "www.airain.com"),
        Manufacturer("Sherpa", "sherpawatches.com", listOf("Sherpa Watches")),
        Manufacturer("Autodromo", "autodromo.com"),
        Manufacturer("Bravur", "bravurwatches.com", listOf("Bravur Watches")),
        Manufacturer("Carpenter", "carpenterwatches.com", listOf("Carpenter Watches")),
        Manufacturer("Dan Henry", "danhenrywatches.com"),
        Manufacturer("MKII", "mkiiwatches.com", listOf("MK II", "Mk II Watches")),
        Manufacturer("Maen", "www.maenwatches.com"),
        Manufacturer("Massena LAB", "massenalab.com", listOf("Massena Lab")),
        Manufacturer("Melbourne Watch Co.", "www.melbournewatch.com.au", listOf("Melbourne Watch Company", "Melbourne Watch")),
        Manufacturer("Mercer", "mercerwatch.co", listOf("Mercer Watch Co.")),
        Manufacturer("Norqain", "norqain.com"),
        Manufacturer("Ocean Crawler", "www.oceancrawler.com"),
        Manufacturer("Santurce", "santurcecollection.com", listOf("Santurce Collection")),
        Manufacturer("Second Hour", "www.secondhour.com.au"),
        Manufacturer("Orion", "orionwatch.com", listOf("Orion Watch Co.")),
        Manufacturer("Minase", "minasewatches.com"),
        Manufacturer("Eza", "ezawatches.com", listOf("Eza Watches")),
        Manufacturer("Magrette", "magrette.com"),
        Manufacturer("Elka", "www.elkawatch.ch", listOf("Elka Watch Co.")),
        Manufacturer("Bausele", "www.bausele.com"),
        Manufacturer("Islander", "longislandwatch.com", listOf("Islander Watches")),
        Manufacturer("Momentum", "momentumwatch.com", listOf("Momentum Watches")),
        Manufacturer("Ollech & Wajs", "ow-watch.ch", listOf("OW", "Ollech and Wajs")),
        Manufacturer("Paulin", "www.paulinwatches.com", listOf("Paulin Watches")),
        Manufacturer("Raven", "ravenwatches.com", listOf("Raven Watches")),
        Manufacturer("Spinnaker", "spinnaker-watches.com"),
        Manufacturer("Straton Watch Co.", "www.stratonwc.com", listOf("Straton", "Straton Watch Company")),
        Manufacturer("Straum", "straum.co"),
        Manufacturer("Tornek-Rayville", "tornek-rayville.us", listOf("Tornek Rayville")),
        Manufacturer("Vero", "vero-watch.com", listOf("Vero Watch Co.")),
        Manufacturer("Vortic", "vorticwatches.com", listOf("Vortic Watch Company")),
        Manufacturer("Weiss", "weisswatchcompany.com", listOf("Weiss Watch Company")),
        Manufacturer("William Wood", "williamwoodwatches.com", listOf("William Wood Watches")),
        Manufacturer("Xeric", "www.xeric.com"),
        Manufacturer("Reservoir", "www.reservoir-watch.com", listOf("Reservoir Watch")),
        Manufacturer("Scurfa", "www.scurfawatches.com", listOf("Scurfa Watches")),
        Manufacturer("Laventure", "laventure.swiss"),
        Manufacturer("Circula", "circulawatches.com", listOf("Circula Watches")),
        Manufacturer("Lüm-Tec", "lum-tec.com", listOf("Lum-Tec", "Lum Tec", "Lumtec")),
        Manufacturer("Shinola", "www.shinola.com", listOf("Shinola Detroit")),
        Manufacturer("Kurono Tokyo", "kuronotokyo.com", listOf("Kurono", "Kurono Tokyo Watch Company", "Kurono Bunkyo Tokyo")),
        Manufacturer("Formex", "formexwatch.com", listOf("Formex Watch")),
        Manufacturer("Sternglas", "sternglas.de"),
    )

    fun forUrl(url: String): Manufacturer? {
        val host = com.watchwatcher.app.data.net.Urls.host(url) ?: return null
        return all.firstOrNull { com.watchwatcher.app.data.net.Urls.isOnSite(host, it.domain) }
    }

    /** The brand named anywhere in free text, e.g. "omega speedmaster" → Omega. */
    fun detect(text: String): Manufacturer? {
        val t = " " + SearchNormalizer.normalize(text) + " "
        if (t.isBlank()) return null
        return namesLongestFirst.firstOrNull { (name, _) -> t.contains(name) }?.second
    }

    fun forBrand(brand: String): Manufacturer? {
        val b = SearchNormalizer.normalize(brand)
        byName[b]?.let { return it }
        // Stores add to the name: "Rolex Certified Pre-Owned", "rolexv7". "Balling" isn't Ball, though.
        return brandKeys.firstOrNull { (key, _) -> b.startsWith(key) && b.substring(key.length).substringBefore(' ').length <= 3 }?.second
    }

    // Worked out once: every watch in the database is looked up here when the database is built.
    private val byName: Map<String, Manufacturer> by lazy {
        buildMap { for (m in all) for (name in listOf(m.brand) + m.aliases) putIfAbsent(SearchNormalizer.normalize(name), m) }
    }
    private val brandKeys: List<Pair<String, Manufacturer>> by lazy { all.map { SearchNormalizer.normalize(it.brand) to it }.sortedByDescending { it.first.length } }
    private val namesLongestFirst: List<Pair<String, Manufacturer>> by lazy {
        all.sortedByDescending { it.brand.length }.flatMap { m -> (listOf(m.brand) + m.aliases).map { " " + SearchNormalizer.normalize(it) + " " to m } }
    }
}
