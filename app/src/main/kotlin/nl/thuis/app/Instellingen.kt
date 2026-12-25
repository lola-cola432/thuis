package nl.thuis.app

/** Eén regel in het paneel rechts. Zonder [doe] kun je hem alleen lezen. */
class Regel(
    val naam: String,
    val staat: String = "",
    /** Een vinkje: aan of uit. Null: geen vinkje. */
    val aan: Boolean? = null,
    /** Een pijltje: hierachter zit nog een lijst. */
    val meer: Boolean = false,
    val doe: () -> Unit,
)

/** Een lijst in het paneel. [plek] onthoudt waar je was als je terugkomt. */
class Lijst(val titel: String, val regels: () -> List<Regel>, var plek: Int = 0)

/** Wat het paneel aan het hoofdscherm vraagt. */
interface Bediening {
    val uiterlijk: Uiterlijk
    val heeftEigenFoto: Boolean
    fun tekst(id: Int, vararg extra: Any): String
    fun keuzes(id: Int): List<String>
    fun open(lijst: Lijst)
    fun kies(nieuw: Uiterlijk)
    /** De apps, op naam: pakket, naam, en of hij op het scherm staat. */
    fun apps(): List<Triple<String, String, Boolean>>
    fun toonOfVerberg(pakket: String)
    fun erIsEenNieuweVersie(): Boolean
    fun werkBij()
    fun nieuweApps()
    fun eigenFoto()
    fun gewoonStartscherm()
    /** Wanneer de laatste kopie is gemaakt, of null. */
    fun kopieVan(): String?
    fun maakKopie()
    fun zetKopieTerug()
    fun kopieNaarTelefoon()
    fun naarStandaard()
}

/**
 * Alle instellingen van Thuis, als lijsten. Een nieuwe instelling is hier één regel erbij.
 * Hoe het paneel eruitziet staat in MainActivity.
 */
class Instellingen(private val b: Bediening) {
    fun begin() = Lijst(b.tekst(R.string.aanpassen), {
        listOf(
            verder(R.string.apps, b.tekst(R.string.apps_uitleg), ::apps),
            verder(R.string.keuze_tegels, namen(R.array.tegels)[b.uiterlijk.tegels.ordinal], ::tegels),
            verder(R.string.keuze_achtergrond, namen(R.array.achtergronden)[b.uiterlijk.achtergrond.ordinal], ::achtergrond),
            verder(R.string.scherm, b.tekst(R.string.scherm_uitleg), ::scherm),
            Regel(b.tekst(R.string.nieuwe_apps), b.tekst(R.string.nieuwe_apps_kort)) { b.nieuweApps() },
            Regel(b.tekst(if (b.erIsEenNieuweVersie()) R.string.nieuwe_versie else R.string.bijwerken), b.tekst(R.string.bijwerken_kort)) { b.werkBij() },
            verder(R.string.kopie, b.kopieVan() ?: b.tekst(R.string.kopie_geen), ::kopie),
            Regel(b.tekst(R.string.gewoon_startscherm)) { b.gewoonStartscherm() },
        )
    })

    private fun apps() = Lijst(b.tekst(R.string.apps), {
        b.apps().map { (pakket, naam, zichtbaar) ->
            Regel(naam, b.tekst(if (zichtbaar) R.string.op_scherm else R.string.verborgen), aan = zichtbaar) { b.toonOfVerberg(pakket) }
        }
    })

    private fun tegels() = Lijst(b.tekst(R.string.keuze_tegels), {
        val nu = b.uiterlijk
        listOf(
            kiezer(R.string.keuze_grootte, R.array.tegels, Tegels.entries, { it.tegels }) { copy(tegels = it) },
            kiezer(R.string.keuze_ruimte, R.array.ruimte, Ruimte.entries, { it.ruimte }) { copy(ruimte = it) },
            kiezer(R.string.keuze_hoeken, R.array.hoeken, Hoeken.entries, { it.hoeken }) { copy(hoeken = it) },
            schakelaar(R.string.keuze_namen, nu.namen) { copy(namen = !namen) },
        )
    })

    private fun achtergrond() = Lijst(b.tekst(R.string.keuze_achtergrond), {
        val kan = Achtergrond.entries.filter { it != Achtergrond.EIGEN || b.heeftEigenFoto }
        val foto = if (b.heeftEigenFoto) R.string.andere_foto else R.string.kies_foto
        opties(R.array.achtergronden, kan, { it.achtergrond }) { copy(achtergrond = it) } +
            Regel(b.tekst(foto), b.tekst(R.string.van_telefoon)) { b.eigenFoto() }
    }, b.uiterlijk.achtergrond.ordinal)

    private fun scherm() = Lijst(b.tekst(R.string.scherm), {
        listOf(
            kiezer(R.string.keuze_letters, R.array.letters, Letters.entries, { it.letters }) { copy(letters = it) },
            schakelaar(R.string.keuze_datum, b.uiterlijk.datum) { copy(datum = !datum) },
            schakelaar(R.string.keuze_uitleg, b.uiterlijk.uitleg) { copy(uitleg = !uitleg) },
        )
    })

    private fun kopie() = Lijst(b.tekst(R.string.kopie), {
        val van = b.kopieVan()
        listOfNotNull(
            Regel(b.tekst(R.string.kopie_maak), van ?: b.tekst(R.string.kopie_geen)) { b.maakKopie() },
            van?.let { Regel(b.tekst(R.string.kopie_terug), it) { b.zetKopieTerug() } },
            Regel(b.tekst(R.string.kopie_telefoon), b.tekst(R.string.kopie_telefoon_uitleg)) { b.kopieNaarTelefoon() },
            Regel(b.tekst(R.string.standaard), b.tekst(R.string.standaard_kort)) { b.naarStandaard() },
        )
    })

    // Bouwstenen

    private fun namen(id: Int) = b.keuzes(id)

    private fun verder(naam: Int, staat: String, lijst: () -> Lijst) =
        Regel(b.tekst(naam), staat, meer = true) { b.open(lijst()) }

    private fun schakelaar(naam: Int, aan: Boolean, om: Uiterlijk.() -> Uiterlijk) =
        Regel(b.tekst(naam), b.tekst(if (aan) R.string.aan else R.string.uit), aan) { b.kies(b.uiterlijk.om()) }

    /** Een regel met de keuze van nu. OK opent alle mogelijkheden. */
    private fun <T : Enum<T>> kiezer(
        naam: Int, namen: Int, uit: List<T>, nu: (Uiterlijk) -> T, zet: Uiterlijk.(T) -> Uiterlijk,
    ) = verder(naam, namen(namen)[nu(b.uiterlijk).ordinal]) {
        Lijst(b.tekst(naam), { opties(namen, uit, nu, zet) }, nu(b.uiterlijk).ordinal)
    }

    /** Alle mogelijkheden, met een vinkje bij de keuze van nu. */
    private fun <T : Enum<T>> opties(namen: Int, uit: List<T>, nu: (Uiterlijk) -> T, zet: Uiterlijk.(T) -> Uiterlijk) =
        uit.map { keuze ->
            Regel(namen(namen)[keuze.ordinal], aan = true.takeIf { nu(b.uiterlijk) == keuze }) { b.kies(b.uiterlijk.zet(keuze)) }
        }
}
