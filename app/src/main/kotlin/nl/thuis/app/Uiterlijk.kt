package nl.thuis.app

/** Hoe groot zijn de tegels? Hoe meer op een rij, hoe kleiner. [tekst] is de grootte van de naam. */
enum class Tegels(val opRij: Int, val tekst: Int) {
    HEEL_GROOT(4, 38), GROOT(6, 32), GEWOON(8, 29), KLEIN(10, 27)
}

/** De ruimte tussen de tegels. */
enum class Ruimte(val maat: Int) { SMAL(16), GEWOON(30), RUIM(46) }

/** Hoe rond zijn de hoeken van de tegels? */
enum class Hoeken(val maat: Int) { RECHT(0), GEWOON(14), ROND(28) }

/** Hoe groot zijn de letters op het hoofdscherm? */
enum class Letters(val keer: Float) { KLEIN(.88f), GEWOON(1f), GROOT(1.2f), HEEL_GROOT(1.4f) }

/** Na hoeveel minuten niets doen zie je alleen nog de achtergrond en de klok? Nul is nooit. */
enum class Rust(val minuten: Int) { UIT(0), KORT(2), GEWOON(5), LANG(10) }

/**
 * De kleuren van het verloop, van linksonder naar rechtsboven. Heeft hij ook een [foto],
 * dan zie je het verloop alleen heel even, tot de foto er is.
 */
enum class Achtergrond(val onder: Int, val boven: Int, val foto: Int = 0) {
    PAARS(0xFF141118.toInt(), 0xFF3D2B40.toInt()),
    BLAUW(0xFF0F141B.toInt(), 0xFF243C53.toInt()),
    GROEN(0xFF101613.toInt(), 0xFF264334.toInt()),
    ZWART(0xFF000000.toInt(), 0xFF000000.toInt()),
    MEER(0xFF191919.toInt(), 0xFF2B2B2B.toInt(), R.drawable.foto_meer),
    BOS(0xFF141912.toInt(), 0xFF222A1C.toInt(), R.drawable.foto_bos),
    AVOND(0xFF1D1408.toInt(), 0xFF13203C.toInt(), R.drawable.foto_avond),
    STERREN(0xFF120E0E.toInt(), 0xFF1D1817.toInt(), R.drawable.foto_sterren),
    /** De foto die je zelf stuurde. Die staat alleen op je eigen Chromecast. */
    EIGEN(0xFF161616.toInt(), 0xFF222222.toInt());

    val isFoto get() = foto != 0 || this == EIGEN
}

/**
 * Alles wat je onder Aanpassen kunt kiezen voor hoe het eruitziet. Een nieuwe keuze erbij?
 * Zet hem hier achteraan, en in Instellingen.kt. Zo blijven bewaarde keuzes geldig.
 */
data class Uiterlijk(
    val tegels: Tegels = Tegels.GEWOON,
    val achtergrond: Achtergrond = Achtergrond.PAARS,
    val namen: Boolean = true,
    val datum: Boolean = true,
    val uitleg: Boolean = true,
    val ruimte: Ruimte = Ruimte.GEWOON,
    val hoeken: Hoeken = Hoeken.GEWOON,
    val letters: Letters = Letters.GEWOON,
    val rust: Rust = Rust.GEWOON,
) {
    fun naarTekst() = listOf(tegels, achtergrond, namen, datum, uitleg, ruimte, hoeken, letters, rust).joinToString(",")

    companion object {
        /** Een onbekend of kapot stukje wordt gewoon de standaardkeuze. */
        fun uitTekst(tekst: String): Uiterlijk {
            val d = tekst.split(",")
            val gewoon = Uiterlijk()
            fun <T : Enum<T>> keuze(plek: Int, uit: List<T>, anders: T) = uit.find { it.name == d.getOrNull(plek) } ?: anders
            fun aan(plek: Int, anders: Boolean) = d.getOrNull(plek)?.toBooleanStrictOrNull() ?: anders
            return Uiterlijk(
                keuze(0, Tegels.entries, gewoon.tegels),
                keuze(1, Achtergrond.entries, gewoon.achtergrond),
                aan(2, gewoon.namen),
                aan(3, gewoon.datum),
                aan(4, gewoon.uitleg),
                keuze(5, Ruimte.entries, gewoon.ruimte),
                keuze(6, Hoeken.entries, gewoon.hoeken),
                keuze(7, Letters.entries, gewoon.letters),
                keuze(8, Rust.entries, gewoon.rust),
            )
        }
    }
}

/**
 * De reservekopie: je indeling en je keuzes, als gewone tekst. Er staan geen persoonlijke
 * gegevens in, alleen welke apps je hebt. Je eigen foto zit er niet in.
 */
data class Kopie(val indeling: Indeling, val uiterlijk: Uiterlijk) {
    fun naarTekst() = listOf(
        KOP, uiterlijk.naarTekst(), indeling.volgorde.joinToString(" "), indeling.verborgen.joinToString(" "),
        indeling.groepenTekst(), indeling.rangordeTekst(),
    ).joinToString("\n")

    companion object {
        private const val KOP = "Thuis reservekopie 1"

        /** Null als dit geen kopie van Thuis is. */
        fun uitTekst(tekst: String): Kopie? {
            val regels = tekst.replace("\r", "").split("\n")
            if (regels.size < 4 || regels[0] != KOP) return null
            // In een kopie uit 0.17 staan nog geen groepen.
            val indeling = Indeling(
                Indeling.leesPakketten(regels[2]), Indeling.leesPakketten(regels[3]).toSet(),
                Indeling.leesGroepen(regels.getOrElse(4) { "" }), Indeling.leesRangorde(regels.getOrElse(5) { "" }),
            )
            return Kopie(indeling, Uiterlijk.uitTekst(regels[1]))
        }
    }
}
