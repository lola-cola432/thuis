package nl.thuis.app

/**
 * Hoe groot zijn de tegels? Hoe meer op een rij, hoe kleiner. [tekst] is de grootte van de naam.
 * De volgorde is die van de knop: na GEWOON komt meteen KLEIN.
 */
enum class Tegels(val opRij: Int, val tekst: Int) {
    HEEL_GROOT(4, 46), GROOT(6, 36), GEWOON(8, 29), KLEIN(10, 27)
}

/**
 * De kleuren van het verloop, van linksonder naar rechtsboven. Heeft hij ook een [foto],
 * dan zie je het verloop alleen heel even, tot de foto er is.
 */
enum class Achtergrond(val onder: Int, val boven: Int, val foto: Int = 0) {
    PAARS(0xFF1A1217.toInt(), 0xFF50323F.toInt()),
    BLAUW(0xFF10151C.toInt(), 0xFF294259.toInt()),
    GROEN(0xFF111713.toInt(), 0xFF2C4A3B.toInt()),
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
 * Alles wat je onder Uiterlijk kunt kiezen. Een nieuwe keuze erbij? Zet hem hier,
 * in [Keuze], en gebruik hem in MainActivity.
 */
data class Uiterlijk(
    val tegels: Tegels = Tegels.GEWOON,
    val achtergrond: Achtergrond = Achtergrond.PAARS,
    val namen: Boolean = true,
    val datum: Boolean = true,
    val uitleg: Boolean = true,
) {
    /** OK op een keuze gaat naar de volgende mogelijkheid. Na de laatste komt weer de eerste. */
    fun volgende(keuze: Keuze, heeftEigenFoto: Boolean = false): Uiterlijk = when (keuze) {
        Keuze.TEGELS -> copy(tegels = Tegels.entries[(tegels.ordinal + 1) % Tegels.entries.size])
        Keuze.ACHTERGROND -> {
            val kan = Achtergrond.entries.filter { it != Achtergrond.EIGEN || heeftEigenFoto }
            copy(achtergrond = kan[(kan.indexOf(achtergrond) + 1) % kan.size])
        }
        Keuze.EIGEN_FOTO -> this // Hiervoor opent Thuis een ander scherm.
        Keuze.NAMEN -> copy(namen = !namen)
        Keuze.DATUM -> copy(datum = !datum)
        Keuze.UITLEG -> copy(uitleg = !uitleg)
    }

    fun naarTekst() = listOf(tegels, achtergrond, namen, datum, uitleg).joinToString(",")

    companion object {
        /** Een onbekend of kapot stukje wordt gewoon de standaardkeuze. */
        fun uitTekst(tekst: String): Uiterlijk {
            val d = tekst.split(",")
            val gewoon = Uiterlijk()
            return Uiterlijk(
                Tegels.entries.find { it.name == d.getOrNull(0) } ?: gewoon.tegels,
                Achtergrond.entries.find { it.name == d.getOrNull(1) } ?: gewoon.achtergrond,
                d.getOrNull(2)?.toBooleanStrictOrNull() ?: gewoon.namen,
                d.getOrNull(3)?.toBooleanStrictOrNull() ?: gewoon.datum,
                d.getOrNull(4)?.toBooleanStrictOrNull() ?: gewoon.uitleg,
            )
        }
    }
}

enum class Keuze(val naam: Int) {
    TEGELS(R.string.keuze_tegels),
    ACHTERGROND(R.string.keuze_achtergrond),
    EIGEN_FOTO(R.string.keuze_eigen_foto),
    NAMEN(R.string.keuze_namen),
    DATUM(R.string.keuze_datum),
    UITLEG(R.string.keuze_uitleg),
}
